package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathEffect;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;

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
    private static final String THICKNESS_KEY = "drgram_outline_thickness";
    private static final String OPACITY_KEY = "drgram_outline_opacity";
    private static final String RADIUS_KEY = "drgram_outline_radius";
    private static final String COLOR_KEY = "drgram_outline_color";
    private static final String DASHED_KEY = "drgram_outline_dashed";

    private static final WeakHashMap<View, OutlineDrawable> OUTLINES = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> ROOTS = new WeakHashMap<>();
    private static final WeakHashMap<RecyclerView, RecyclerView.OnChildAttachStateChangeListener> WATCHED_RECYCLERS = new WeakHashMap<>();
    private static final Paint SURFACE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint MESSAGE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF MESSAGE_RECT = new RectF();

    private static final int[] LINE_COLORS = {
            Color.WHITE, Color.rgb(80, 220, 255), Color.rgb(110, 150, 255), Color.rgb(255, 170, 80)
    };

    static {
        SURFACE_PAINT.setStyle(Paint.Style.STROKE);
        SURFACE_PAINT.setStrokeJoin(Paint.Join.ROUND);
        SURFACE_PAINT.setStrokeCap(Paint.Cap.ROUND);
        MESSAGE_PAINT.setStyle(Paint.Style.STROKE);
        MESSAGE_PAINT.setStrokeJoin(Paint.Join.ROUND);
        MESSAGE_PAINT.setStrokeCap(Paint.Cap.ROUND);
    }

    private DrGramOutline() {}

    public static boolean isEnabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(PREFERENCE_KEY, false);
    }

    public static void setEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREFERENCE_KEY, enabled).apply();
        refreshAll();
    }

    public static float getThickness() {
        return Math.max(.5f, Math.min(4f, MessagesController.getGlobalMainSettings().getFloat(THICKNESS_KEY, 1f)));
    }

    public static int getOpacity() {
        return Math.max(10, Math.min(100, MessagesController.getGlobalMainSettings().getInt(OPACITY_KEY, 88)));
    }

    public static float getCornerRadius() {
        return Math.max(0, Math.min(28f, MessagesController.getGlobalMainSettings().getFloat(RADIUS_KEY, 10f)));
    }

    public static int getColorIndex() {
        return Math.max(0, Math.min(LINE_COLORS.length - 1, MessagesController.getGlobalMainSettings().getInt(COLOR_KEY, 0)));
    }

    public static int getLineColor() {
        return LINE_COLORS[getColorIndex()];
    }

    public static boolean isDashed() {
        return MessagesController.getGlobalMainSettings().getBoolean(DASHED_KEY, false);
    }

    public static void setSettings(float thickness, int opacity, float radius, int colorIndex, boolean dashed) {
        MessagesController.getGlobalMainSettings().edit()
                .putFloat(THICKNESS_KEY, Math.max(.5f, Math.min(4f, thickness)))
                .putInt(OPACITY_KEY, Math.max(10, Math.min(100, opacity)))
                .putFloat(RADIUS_KEY, Math.max(0, Math.min(28f, radius)))
                .putInt(COLOR_KEY, Math.max(0, Math.min(LINE_COLORS.length - 1, colorIndex)))
                .putBoolean(DASHED_KEY, dashed)
                .apply();
        refreshAll();
    }

    public static void onFragmentVisible(View root) {
        if (root == null) return;
        ROOTS.put(root, Boolean.TRUE);
        applyTree(root, root, 0);
        watchRecyclerViews(root, 0);
        ViewTreeObserver observer = root.getViewTreeObserver();
        if (observer.isAlive()) {
            WeakReference<View> reference = new WeakReference<>(root);
            observer.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    if (observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
                    View target = reference.get();
                    if (target != null) {
                        applyTree(target, target, 0);
                        watchRecyclerViews(target, 0);
                    }
                }
            });
        }
    }

    private static void refreshAll() {
        ArrayList<View> roots = new ArrayList<>(ROOTS.keySet());
        for (View root : roots) {
            if (root != null) {
                applyTree(root, root, 0);
                watchRecyclerViews(root, 0);
                root.invalidate();
            }
        }
    }

    private static void applyTree(View view, View root, int depth) {
        if (view == null || depth > 20 || view.getVisibility() != View.VISIBLE) return;
        if (view != root && isSurface(view)) attachOutline(view);
        else removeOutline(view);
        if (view instanceof RecyclerView) watchRecyclerView((RecyclerView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) applyTree(group.getChildAt(i), root, depth + 1);
        }
    }

    /**
     * A caller may register the exact local-coordinate path for a view whose geometry is not
     * expressible as an Android Outline (for example an oval or a custom card with unequal corners).
     * The provider must rebuild the path from the current view dimensions on every request.
     */
    public interface ShapeProvider {
        void getPath(@NonNull View view, @NonNull Path outPath);
    }

    private static final WeakHashMap<View, ShapeProvider> EXPLICIT_SHAPES = new WeakHashMap<>();

    public static void setShapeProvider(@NonNull View view, @Nullable ShapeProvider provider) {
        if (provider == null) {
            EXPLICIT_SHAPES.remove(view);
            removeOutline(view);
        } else {
            EXPLICIT_SHAPES.put(view, provider);
            if (isEnabled() && view.getWidth() > 0 && view.getHeight() > 0) {
                attachOutline(view);
            }
        }
        view.invalidate();
    }

    public static void setOvalShape(@NonNull View view) {
        setShapeProvider(view, (target, path) ->
                path.addOval(0, 0, target.getWidth(), target.getHeight(), Path.Direction.CW));
    }

    public static void setRoundRectShape(@NonNull View view, float radiusPx) {
        setShapeProvider(view, (target, path) ->
                path.addRoundRect(0, 0, target.getWidth(), target.getHeight(),
                        Math.max(0, radiusPx), Math.max(0, radiusPx), Path.Direction.CW));
    }

    private static boolean isSurface(View view) {
        if (!isEnabled() || view.getWidth() < AndroidUtilities.dp(12)
                || view.getHeight() < AndroidUtilities.dp(12)
                || view instanceof RecyclerView || view instanceof ChatMessageCell
                || view instanceof DialogCell) {
            return false;
        }
        // A surface is eligible only when its owner supplies real shape geometry.
        // Clickability/focusability and parent-size heuristics are deliberately not used.
        return hasShapeOutline(view);
    }

    private static boolean populateOutline(View view, Outline outline) {
        outline.setEmpty();

        Drawable background = view.getBackground();
        // A flat ColorDrawable only describes a filled rectangle, not a component's intended border.
        if (background != null && !(background instanceof ColorDrawable)) {
            background.getOutline(outline);
        }

        if (outline.isEmpty()) {
            ViewOutlineProvider provider = view.getOutlineProvider();
            if (provider != null && provider != ViewOutlineProvider.BACKGROUND) {
                provider.getOutline(view, outline);
            }
        }
        return !outline.isEmpty();
    }

    private static boolean hasShapeOutline(View view) {
        if (EXPLICIT_SHAPES.containsKey(view)) {
            return true;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return false;
        }
        Outline outline = new Outline();
        Rect bounds = new Rect();
        return populateOutline(view, outline)
                && outline.getRect(bounds)
                && outline.getRadius() >= 0f;
    }

    private static void attachOutline(View view) {
        OutlineDrawable drawable = OUTLINES.get(view);
        if (drawable == null) {
            drawable = new OutlineDrawable(view);
            OUTLINES.put(view, drawable);
            view.getOverlay().add(drawable);
            OutlineDrawable tracked = drawable;
            view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> tracked.updateBounds());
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
        if (view == null || depth > 20 || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof RecyclerView) watchRecyclerView((RecyclerView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) watchRecyclerViews(group.getChildAt(i), depth + 1);
        }
    }

    private static void watchRecyclerView(RecyclerView recyclerView) {
        if (WATCHED_RECYCLERS.containsKey(recyclerView)) return;
        WeakReference<RecyclerView> reference = new WeakReference<>(recyclerView);
        RecyclerView.OnChildAttachStateChangeListener listener = new RecyclerView.OnChildAttachStateChangeListener() {
            @Override public void onChildViewAttachedToWindow(@NonNull View child) {
                RecyclerView target = reference.get();
                if (target != null) {
                    applyTree(child, null, 0);
                    watchRecyclerViews(child, 0);
                }
            }
            @Override public void onChildViewDetachedFromWindow(@NonNull View child) {
                removeTreeOutlines(child, 0);
            }
        };
        WATCHED_RECYCLERS.put(recyclerView, listener);
        recyclerView.addOnChildAttachStateChangeListener(listener);
        for (int i = 0; i < recyclerView.getChildCount(); i++) {
            View child = recyclerView.getChildAt(i);
            applyTree(child, null, 0);
            watchRecyclerViews(child, 0);
        }
    }

    private static void removeTreeOutlines(View view, int depth) {
        if (view == null || depth > 20) return;
        removeOutline(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) removeTreeOutlines(group.getChildAt(i), depth + 1);
        }
    }

    private static PathEffect getPathEffect() {
        if (!isDashed()) return null;
        float width = AndroidUtilities.dp(getThickness());
        return new DashPathEffect(new float[] { width * 4f, width * 2.5f }, 0f);
    }

    private static void configurePaint(Paint paint, float alpha) {
        paint.setColor(getLineColor());
        paint.setStrokeWidth(AndroidUtilities.dp(getThickness()));
        paint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * (getOpacity() / 100f) * alpha))));
        paint.setPathEffect(getPathEffect());
    }

    public static void drawMessageBubble(Canvas canvas, MessageDrawable drawable, float alpha) {
        if (!isEnabled() || canvas == null || drawable == null || alpha <= 0f || drawable.getBounds().isEmpty()) return;
        Path path = drawable.makePath();
        if (path == null) return;
        configurePaint(MESSAGE_PAINT, alpha);
        canvas.drawPath(path, MESSAGE_PAINT);
    }

    public static void drawSurfaceOutline(Canvas canvas, int width, int height, float radius, float alpha) {
        if (!isEnabled() || canvas == null || width <= 0 || height <= 0 || alpha <= 0f) return;
        float stroke = AndroidUtilities.dp(getThickness());
        float horizontalInset = stroke * .5f;
        // Keep adjacent chat borders visually separated even when RecyclerView rows
        // are packed tightly. The content layout remains unchanged.
        float verticalInset = AndroidUtilities.dp(3f) + stroke * .5f;
        float corner = AndroidUtilities.dp(getCornerRadius());
        MESSAGE_RECT.set(horizontalInset, verticalInset, width - horizontalInset, height - verticalInset);
        configurePaint(SURFACE_PAINT, alpha);
        canvas.drawRoundRect(MESSAGE_RECT, corner, corner, SURFACE_PAINT);
    }

    private static final class OutlineDrawable extends Drawable {
        private final WeakReference<View> target;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Rect rect = new Rect();
        private final Outline shape = new Outline();
        private boolean shapeValid;

        OutlineDrawable(View view) {
            target = new WeakReference<>(view);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            updateBounds();
        }

        void updateBounds() {
            View view = target.get();
            if (view == null) return;
            setBounds(0, 0, Math.max(0, view.getWidth()), Math.max(0, view.getHeight()));
            shapeValid = resolvePath(view);
            invalidateSelf();
        }

        private boolean resolvePath(View view) {
            path.rewind();

            ShapeProvider explicitProvider = EXPLICIT_SHAPES.get(view);
            if (explicitProvider != null) {
                explicitProvider.getPath(view, path);
                return !path.isEmpty();
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N
                    || !populateOutline(view, shape)
                    || !shape.getRect(rect)) {
                return false;
            }

            // Outline exposes rectangle/round-rectangle bounds and radius. A negative radius
            // denotes geometry that cannot be reconstructed from these public getters; do not
            // replace it with a guessed rectangle. Such views must register an explicit Path.
            float radius = shape.getRadius();
            if (radius < 0f || rect.isEmpty()) {
                return false;
            }
            if (radius > 0f) {
                path.addRoundRect(rect.left, rect.top, rect.right, rect.bottom,
                        radius, radius, Path.Direction.CW);
            } else {
                path.addRect((float) rect.left, (float) rect.top, (float) rect.right, (float) rect.bottom, Path.Direction.CW);
            }
            return true;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            View view = target.get();
            if (view == null || !isEnabled()) return;

            // Resolve again while drawing so drawable/provider geometry changes are followed
            // even when a view keeps the same measured size.
            shapeValid = resolvePath(view);
            if (!shapeValid || path.isEmpty()) return;

            Rect bounds = getBounds();
            if (bounds.width() <= 0 || bounds.height() <= 0) return;

            configurePaint(paint, 1f);
            int save = canvas.save();
            canvas.clipRect(0, 0, bounds.width(), bounds.height());
            canvas.drawPath(path, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { invalidateSelf(); }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}