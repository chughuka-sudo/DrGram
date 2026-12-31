package org.telegram.ui;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.Interpolator;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.RecyclerListView;

/**
 * Optional app-wide motion profile for DrGram.
 *
 * The profile only changes presentation. It does not alter message state,
 * navigation data, network requests, or any chat behavior.
 */
public final class DrGramMotion {

    private static final String PREFERENCE_KEY = "drgram_motion_v2";
    private static final int MOTION_STYLES = 5;
    private static final Interpolator NAVIGATION_OPEN_INTERPOLATOR = new OvershootInterpolator(0.42f);
    private static final WeakHashMap<RecyclerView, RecyclerView.Adapter<?>> WATCHED_ADAPTERS = new WeakHashMap<>();
    private static final WeakHashMap<RecyclerView, RecyclerView.AdapterDataObserver> WATCHED_OBSERVERS = new WeakHashMap<>();

    private DrGramMotion() {
    }

    public static boolean isEnabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(PREFERENCE_KEY, false);
    }

    public static void setEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings()
                .edit()
                .putBoolean(PREFERENCE_KEY, enabled)
                .apply();
    }

    public static boolean shouldAnimate() {
        if (!isEnabled() || !SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()) {
            return false;
        }
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    public static float navigationInterpolation(float progress, boolean opening) {
        return opening
                ? NAVIGATION_OPEN_INTERPOLATOR.getInterpolation(progress)
                : CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(progress);
    }

    /**
     * Attach insertion observers to ordinary RecyclerViews used by sheets and
     * custom screens. RecyclerListView has its own adapter observer.
     */
    public static void watchRecyclerViews(View root) {
        if (!shouldAnimate() || root == null) {
            return;
        }
        watchRecyclerViewsInternal(root, 0);
    }

    private static void watchRecyclerViewsInternal(View view, int depth) {
        if (view == null || view.getVisibility() != View.VISIBLE || depth > 8) {
            return;
        }
        if (view instanceof RecyclerView) {
            RecyclerView recyclerView = (RecyclerView) view;
            if (!(recyclerView instanceof RecyclerListView)) {
                watchRecyclerView(recyclerView);
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                watchRecyclerViewsInternal(group.getChildAt(i), depth + 1);
            }
        }
    }

    private static void watchRecyclerView(RecyclerView recyclerView) {
        RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
        if (adapter == null || WATCHED_ADAPTERS.get(recyclerView) == adapter) {
            return;
        }
        RecyclerView.AdapterDataObserver oldObserver = WATCHED_OBSERVERS.remove(recyclerView);
        RecyclerView.Adapter<?> oldAdapter = WATCHED_ADAPTERS.remove(recyclerView);
        if (oldObserver != null && oldAdapter != null) {
            oldAdapter.unregisterAdapterDataObserver(oldObserver);
        }

        WeakReference<RecyclerView> recyclerReference = new WeakReference<>(recyclerView);
        RecyclerView.AdapterDataObserver observer = new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                RecyclerView target = recyclerReference.get();
                if (target != null && itemCount > 0) {
                    target.post(() -> animateInsertedItems(target, positionStart, itemCount));
                }
            }
        };
        adapter.registerAdapterDataObserver(observer);
        WATCHED_ADAPTERS.put(recyclerView, adapter);
        WATCHED_OBSERVERS.put(recyclerView, observer);
    }

    public static void animateInsertedItems(RecyclerView recyclerView, int positionStart, int itemCount) {
        if (!shouldAnimate() || recyclerView == null || itemCount <= 0) {
            return;
        }
        int end = positionStart + Math.min(itemCount, 12);
        int sequence = 0;
        for (int i = 0; i < recyclerView.getChildCount(); i++) {
            View child = recyclerView.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) {
                continue;
            }
            int position = recyclerView.getChildAdapterPosition(child);
            if (position >= positionStart && position < end) {
                animateInsertedRow(child, Math.floorMod(position, MOTION_STYLES), sequence++);
            }
        }
    }

    private static void animateInsertedRow(View row, int style, int index) {
        row.animate().cancel();
        row.setPivotX(row.getWidth() * 0.5f);
        row.setPivotY(row.getHeight() * 0.5f);
        switch (style) {
            case 0:
                row.setScaleX(0.93f);
                row.setScaleY(0.93f);
                break;
            case 1:
                row.setScaleX(0.955f);
                row.setScaleY(0.985f);
                break;
            case 2:
                row.setScaleX(0.985f);
                row.setScaleY(0.94f);
                break;
            case 3:
                row.setScaleX(0.945f);
                row.setScaleY(0.975f);
                break;
            default:
                row.setScaleX(0.975f);
                row.setScaleY(0.945f);
                break;
        }
        row.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(Math.min(index * 16L, 96L))
                .setDuration(240 + (style % 3) * 35L)
                .setInterpolator(style == 0 || style == 3
                        ? new OvershootInterpolator(0.7f)
                        : CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    public static void animateListPress(View view, boolean pressed) {
        if (!shouldAnimate() || view == null || view.getStateListAnimator() != null) {
            return;
        }
        view.animate().cancel();
        if (pressed) {
            view.animate()
                    .scaleX(0.965f)
                    .scaleY(0.965f)
                    .setDuration(75)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                    .start();
        } else {
            view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(new OvershootInterpolator(0.65f))
                    .start();
        }
    }

    /**
     * Called by BaseFragment when a screen becomes visible. The screen and its
     * first visible RecyclerView receive a short, varied entrance sequence.
     */
    public static void onFragmentVisible(View root, String screenName) {
        if (root == null || !shouldAnimate()) {
            return;
        }

        watchRecyclerViews(root);
        final int style = Math.floorMod(screenName == null ? 0 : screenName.hashCode(), MOTION_STYLES);
        root.post(() -> {
            if (!root.isAttachedToWindow() || !isEnabled()) {
                return;
            }
            animateScreen(root, style);
            animateFirstRecycler(root, style, 0);
        });
    }

    private static void animateScreen(View view, int style) {
        view.animate().cancel();
        view.setAlpha(style == 2 ? 0.82f : 0.9f);
        view.setTranslationX(style == 1 ? AndroidUtilities.dp(18) : style == 3 ? -AndroidUtilities.dp(12) : 0);
        view.setTranslationY(style == 0 ? AndroidUtilities.dp(22) : style == 2 ? -AndroidUtilities.dp(14) : style == 4 ? AndroidUtilities.dp(10) : 0);
        view.setScaleX(style == 3 ? 0.975f : style == 4 ? 0.985f : 0.992f);
        view.setScaleY(style == 3 ? 0.975f : style == 4 ? 0.985f : 0.992f);
        view.animate()
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(style == 2 ? 420 : 360)
                .setInterpolator(style == 0 || style == 4
                        ? new OvershootInterpolator(0.45f)
                        : CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    private static boolean animateFirstRecycler(View view, int style, int depth) {
        if (view == null || view.getVisibility() != View.VISIBLE || depth > 7) {
            return false;
        }
        if (view instanceof RecyclerView) {
            RecyclerView recyclerView = (RecyclerView) view;
            final int childCount = recyclerView.getChildCount();
            for (int i = 0; i < childCount; i++) {
                View child = recyclerView.getChildAt(i);
                if (child == null || child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                animateRow(child, (style + i) % MOTION_STYLES, i);
            }
            return childCount > 0;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (animateFirstRecycler(group.getChildAt(i), style, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void animateRow(View row, int style, int index) {
        row.animate().cancel();
        final float horizontal = AndroidUtilities.dp(index % 2 == 0 ? 16 : -16);
        switch (style) {
            case 0:
                row.setAlpha(0f);
                row.setTranslationY(AndroidUtilities.dp(18));
                row.setScaleX(0.975f);
                row.setScaleY(0.975f);
                break;
            case 1:
                row.setAlpha(0.25f);
                row.setTranslationX(horizontal);
                row.setScaleX(0.99f);
                row.setScaleY(0.99f);
                break;
            case 2:
                row.setAlpha(0.35f);
                row.setTranslationY(-AndroidUtilities.dp(14));
                row.setScaleX(0.985f);
                row.setScaleY(0.985f);
                break;
            case 3:
                row.setAlpha(0f);
                row.setTranslationX(horizontal * 0.7f);
                row.setTranslationY(AndroidUtilities.dp(8));
                row.setScaleX(0.955f);
                row.setScaleY(0.955f);
                break;
            default:
                row.setAlpha(0.2f);
                row.setTranslationY(AndroidUtilities.dp(10));
                row.setScaleX(0.965f);
                row.setScaleY(0.965f);
                break;
        }

        row.animate()
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(Math.min(index * 18L, 126L))
                .setDuration(300 + (index % 3) * 35L)
                .setInterpolator(style == 0 || style == 3
                        ? new OvershootInterpolator(0.55f)
                        : style == 2
                        ? new AccelerateDecelerateInterpolator()
                        : new DecelerateInterpolator(1.7f))
                .start();
    }
}
