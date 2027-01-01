package org.telegram.ui;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * Optional app-wide motion profile for DrGram.
 *
 * The profile only changes presentation. It does not alter message state,
 * navigation data, network requests, or any chat behavior.
 */
public final class DrGramMotion {

    private static final String PREFERENCE_KEY = "drgram_motion_v2";
    private static final String MOTION_STYLE_KEY = "drgram_motion_style_v1";
    private static final String PAGE_TRANSITIONS_KEY = "drgram_page_transitions_v1";
    private static final String AMOLED_KEY = "drgram_amoled_mode_v1";
    private static final int MOTION_STYLES = 5;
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

    public static int getStyle() {
        return Math.max(0, Math.min(MOTION_STYLES - 1,
                MessagesController.getGlobalMainSettings().getInt(MOTION_STYLE_KEY, 0)));
    }

    public static void setStyle(int style) {
        MessagesController.getGlobalMainSettings()
                .edit()
                .putInt(MOTION_STYLE_KEY, Math.max(0, Math.min(MOTION_STYLES - 1, style)))
                .apply();
    }

    public static boolean arePageTransitionsEnabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(PAGE_TRANSITIONS_KEY, false);
    }

    public static void setPageTransitionsEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings()
                .edit()
                .putBoolean(PAGE_TRANSITIONS_KEY, enabled)
                .apply();
    }

    public static float navigationInterpolation(float progress, boolean opening) {
        return opening
                ? new OvershootInterpolator(0.42f).getInterpolation(progress)
                : CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(progress);
    }

    public static boolean isAmoledEnabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(AMOLED_KEY, false);
    }

    public static boolean isAmoledTextColorKey(String key) {
        if (key == null || key.isEmpty()) return false;
        String name = key.toLowerCase(java.util.Locale.US);
        if (name.contains("background") || name.contains("selection") || name.contains("cursor")
                || name.contains("selector") || name.contains("shadow") || name.contains("progress")
                || name.contains("icon") || name.contains("underline") || name.contains("border")
                || name.contains("stroke") || name.contains("gradient") || name.contains("checkbox")
                || name.contains("radiobutton")) return false;
        return name.contains("text") || name.contains("name") || name.contains("message")
                || name.contains("title") || name.contains("subtitle") || name.contains("hint")
                || name.contains("link") || name.contains("header") || name.contains("value")
                || name.contains("caption") || name.contains("status") || name.contains("phone")
                || name.contains("duration") || name.contains("performer") || name.contains("empty")
                || name.contains("description") || name.contains("time") || name.contains("author")
                || name.contains("label");
    }

    public static void setAmoledEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(AMOLED_KEY, enabled).apply();
        AndroidUtilities.runOnUIThread(() -> {
            // Re-resolve every bound theme background immediately, including the Contacts tab.
            org.telegram.ui.ActionBar.ThemeBind.updateAll();
            org.telegram.messenger.NotificationCenter.getGlobalInstance()
                    .postNotificationName(org.telegram.messenger.NotificationCenter.needCheckSystemBarColors);
        });
    }

    public static boolean shouldAnimate() {
        if (!isEnabled() || !SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()) {
            return false;
        }
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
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
            watchRecyclerView(recyclerView);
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
                animateInsertedRow(child, getStyle(), sequence++);
            }
        }
    }

    private static void animateInsertedRow(View row, int style, int index) {
        row.animate().cancel();
        row.setPivotX(row.getWidth() * 0.5f);
        row.setPivotY(row.getHeight() * 0.5f);
        row.setAlpha(1f);
        row.setTranslationX(0f);
        row.setTranslationY(0f);
        row.setRotation(0f);
        row.setScaleX(1f);
        row.setScaleY(1f);

        // Native Android adaptations of patterns catalogued in Motion:
        // AOS fade-up, CSSFX scale, Hover.css bob, Magic.css swash and CSShake.
        switch (style) {
            case 0: // AOS — Fade Up
                row.setAlpha(0f);
                row.setTranslationY(AndroidUtilities.dp(14));
                row.setScaleX(0.985f);
                row.setScaleY(0.985f);
                break;
            case 1: // CSSFX — Scale
                row.setScaleX(0.86f);
                row.setScaleY(1.10f);
                row.setRotation(2.5f);
                break;
            case 2: // Hover.css — Bob
                row.setTranslationY(AndroidUtilities.dp(10));
                row.setScaleX(0.98f);
                row.setScaleY(0.98f);
                break;
            case 3: // Magic.css — Swash
                row.setAlpha(0.15f);
                row.setScaleX(0.78f);
                row.setScaleY(0.78f);
                row.setRotation(-7f);
                break;
            default: // CSShake — short shake settle
                row.setTranslationX(AndroidUtilities.dp(index % 2 == 0 ? 9 : -9));
                row.setRotation(index % 2 == 0 ? 1.8f : -1.8f);
                break;
        }

        row.animate()
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .rotation(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(Math.min(index * 14L, 70L))
                .setDuration(style == 4 ? 190L : 260L)
                .setInterpolator(style == 1 || style == 3
                        ? new OvershootInterpolator(0.9f)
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
     * Register list observers without animating the page root or existing rows.
     * Page changes are intentionally static; Motion only affects newly inserted UI.
     */
    public static void onFragmentVisible(View root, String screenName) {
        watchRecyclerViews(root);
        DrGramOutline.onFragmentVisible(root);
        org.telegram.messenger.DrGramPluginManager.dispatchEvent(
                "fragment_visible", "{\"screen\":\"" + screenName + "\"}"
        );
    }
}
