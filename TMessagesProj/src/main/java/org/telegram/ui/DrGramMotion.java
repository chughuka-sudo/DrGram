package org.telegram.ui;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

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
    private static final int MOTION_STYLES = 5;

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

    /**
     * Called by BaseFragment when a screen becomes visible. The screen and its
     * first visible RecyclerView receive a short, varied entrance sequence.
     */
    public static void onFragmentVisible(View root, String screenName) {
        if (root == null || !isEnabled() || !SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            return;
        }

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
