package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.DialogCell;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

public final class DrGramOutline {

    private static final String PREFERENCE_KEY = "drgram_white_outline_v1";
    private static final WeakHashMap<View, OutlineDrawable> OUTLINES = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> ROOTS = new WeakHashMap<>();
    private static final WeakHashMap<RecyclerView, RecyclerView.Adapter<?>> WATCHED_ADAPTERS = new WeakHashMap<>();
    private static final WeakHashMap<RecyclerView, RecyclerView.AdapterDataObserver> WATCHED_OBSERVERS = new WeakHashMap<>();

    private static final Paint SURFACE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint MESSAGE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF MESSAGE_RECT = new RectF();

    static {
        SURFACE_PAINT.setStyle(Paint.Style.STROKE);
        SURFACE_PAINT.setColor(Color.WHITE);
        SURFACE_PAINT.setStrokeJoin(Paint.Join.ROUND);
        SURFACE_PAINT.setStrokeCap(Paint.Cap.ROUND);
        MESSAGE_PAINT.setStyle(Paint.Style.STROKE);
        MESSAGE_PAINT.setColor(Color.WHITE);
        MESSAGE_PAINT.setStrokeJoin(Paint.Join.ROUND);
        MESSAGE_PAINT.setStrokeCap(Paint.Cap.ROUND);
    }

    private DrGramOutline() {
    }

    public static boolean isEnabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(PREFERENCE_KEY, false);
    }

    public static void setEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREFERENCE_KEY, enabled).apply();
        refreshAll();
    }

    public static void onFragmentVisible(View root) {
        if (root == null) return;
        ROOTS.put(root, Boolean.TRUE);
        applyTree(root, root, 0);
        watchRecyclerViews(root, 0);
    }

    private static void refreshAll() {
        ArrayList<View> roots = new ArrayList<>(ROOTS.keySet());
        for (View root : roots) {
            if (root != null) {
                applyTree(root, root, 0);
                watchRecyclerViews(root, 0);
            }
        }
    }

    private static void applyTree(View view, View root, int depth) {
        if (view == null || depth > 18 || view.getVisibility() != View.VISIBLE) return;
        if (view != root && isSurface(view)) attachOutline(view);
        else removeOutline(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) applyTree(group.getChildAt(i), root, depth + 1);
        }
    }

    private static boolean isSurface(View view) {
        if (!isEnabled() || view.getWidth() <= 0 || view.getHeight() <= 0
                || view instanceof RecyclerView || view instanceof ChatMessageCell || view instanceof DialogCell) {
            return false;
        }
        ViewParent parent = view.getParent();
        if (parent instanceof View) {
            View parentView = (View) parent;
            if (parentView.getWidth() > 0 && parentView.getHeight() > AndroidUtilities.dp(100)
                    && view.getWidth() >= parentView.getWidth() - AndroidUtilities.dp(2)
                    && view.getHeight() >= parentView.getHeight() - AndroidUtilities.dp(2)) return false;
        }
        if (view.getBackground() != null) return true;
        return view instanceof ImageView
                && ((ImageView) view).getDrawable() != null
                && view.getWidth() >= AndroidUtilities.dp(28)
                && view.getHeight() >= AndroidUtilities.dp(28);
    }

    private static void attachOutline(View view) {
        OutlineDrawable drawable = OUTLINES.get(view);
        if (drawable == null) {
            drawable = new OutlineDrawable(view);
            OUTLINES.put(view, drawable);
            view.getOverlay().add(drawable);
            OutlineDrawable tracked = drawable;
            view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> tracked.updateBounds());
        }
        drawable.updateBounds();
    }

    private static void removeOutline(View view) {
        OutlineDrawable drawable = OUTLINES.remove(view);
        if (drawable != null) {
            view.getOverlay().remove(drawable);
            view.invalidate();
        }
    }

    private static void watchRecyclerViews(View view, int depth) {
        if (view == null || depth > 18 || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof RecyclerView) watchRecyclerView((RecyclerView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) watchRecyclerViews(group.getChildAt(i), depth + 1);
        }
    }

    private static void watchRecyclerView(RecyclerView recyclerView) {
        RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
        if (adapter == null || WATCHED_ADAPTERS.get(recyclerView) == adapter) return;
        RecyclerView.AdapterDataObserver oldObserver = WATCHED_OBSERVERS.remove(recyclerView);
        RecyclerView.Adapter<?> oldAdapter = WATCHED_ADAPTERS.remove(recyclerView);
        if (oldObserver != null && oldAdapter != null) oldAdapter.unregisterAdapterDataObserver(oldObserver);

        WeakReference<RecyclerView> reference = new WeakReference<>(recyclerView);
        RecyclerView.AdapterDataObserver observer = new RecyclerView.AdapterDataObserver() {
            private void refresh() {
                RecyclerView target = reference.get();
                if (target != null) target.post(() -> applyTree(target, target, 0));
            }
            @Override public void onChanged() { refresh(); }
            @Override public void onItemRangeChanged(int positionStart, int itemCount) { refresh(); }
            @Override public void onItemRangeChanged(int positionStart, int itemCount, @Nullable Object payload) { refresh(); }
            @Override public void onItemRangeInserted(int positionStart, int itemCount) { refresh(); }
            @Override public void onItemRangeRemoved(int positionStart, int itemCount) { refresh(); }
            @Override public void onItemRangeMoved(int fromPosition, int toPosition, int itemCount) { refresh(); }
        };
        adapter.registerAdapterDataObserver(observer);
        WATCHED_ADAPTERS.put(recyclerView, adapter);
        WATCHED_OBSERVERS.put(recyclerView, observer);
    }

    public static void drawMessageBubble(Canvas canvas, MessageDrawable drawable, float alpha) {
        if (!isEnabled() || canvas == null || drawable == null || alpha <= 0f || drawable.getBounds().isEmpty()) return;
        Path path = drawable.makePath();
        if (path == null) return;
        MESSAGE_PAINT.setStrokeWidth(AndroidUtilities.dp(1.15f));
        MESSAGE_PAINT.setAlpha(Math.max(0, Math.min(255, (int) (235f * alpha))));
        canvas.drawPath(path, MESSAGE_PAINT);
    }

    public static void drawSurfaceOutline(Canvas canvas, int width, int height, float radius, float alpha) {
        if (!isEnabled() || canvas == null || width <= 0 || height <= 0 || alpha <= 0f) return;
        float stroke = AndroidUtilities.dp(1.1f);
        float inset = stroke * 0.5f;
        MESSAGE_RECT.set(inset, inset, width - inset, height - inset);
        SURFACE_PAINT.setStrokeWidth(stroke);
        SURFACE_PAINT.setAlpha(Math.max(0, Math.min(255, (int) (235f * alpha))));
        canvas.drawRoundRect(MESSAGE_RECT, radius, radius, SURFACE_PAINT);
    }

    private static final class OutlineDrawable extends Drawable {
        private final WeakReference<View> target;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean circular;
        private int drawableAlpha = 235;

        OutlineDrawable(View view) {
            target = new WeakReference<>(view);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.WHITE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            updateBounds();
        }

        void updateBounds() {
            View view = target.get();
            if (view == null) return;
            setBounds(0, 0, Math.max(0, view.getWidth()), Math.max(0, view.getHeight()));
            circular = view instanceof ImageView
                    && Math.abs(view.getWidth() - view.getHeight()) <= AndroidUtilities.dp(8);
            invalidateSelf();
        }

        @Override public void draw(@NonNull Canvas canvas) {
            View view = target.get();
            if (view == null || !isEnabled()) return;
            Rect bounds = getBounds();
            if (bounds.width() <= 0 || bounds.height() <= 0) return;
            float stroke = AndroidUtilities.dp(1.1f);
            float inset = stroke * 0.5f;
            paint.setStrokeWidth(stroke);
            paint.setAlpha(drawableAlpha);
            if (circular) {
                float radius = Math.min(bounds.width(), bounds.height()) * 0.5f - inset;
                canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), radius, paint);
            } else {
                float radius = Math.min(AndroidUtilities.dp(14), bounds.height() * 0.22f);
                rect.set(inset, inset, bounds.width() - inset, bounds.height() - inset);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
        }

        @Override public void setAlpha(int alpha) { drawableAlpha = alpha; invalidateSelf(); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { paint.setColorFilter(colorFilter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
