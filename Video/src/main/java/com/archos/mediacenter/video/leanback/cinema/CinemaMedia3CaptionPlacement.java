package com.archos.mediacenter.video.leanback.cinema;

import android.graphics.Rect;
import android.view.View;

import com.archos.mediacenter.video.player.SubtitleTextView;
import com.meedx.providers.UnifiedSubtitleConfig;

/**
 * Media3-exclusive descender-safe caption placement engine for {@link CinemaHlsActivity}.
 *
 * <p>Allows captions at default {@code vpos == 0} to sit right at the physical bottom edge of the
 * screen viewport (inside letterbox bars rather than stopping above them), dynamically clamping
 * against measured text layout height, rounded line pill padding, outline stroke, and Arabic/Latin
 * glyph descender bounds (e.g. {@code م}, {@code ي}, {@code ق}, {@code و}) while preserving
 * {@link CinemaToolbarPlacement}'s smooth 10dp upward shift whenever any bottom bar is visible and
 * clean vertical separation when dual subtitles are active.
 */
public final class CinemaMedia3CaptionPlacement {
    private final int[] rootLocation = new int[2];
    private final int[] viewLocation = new int[2];
    private final Rect primaryVisual = new Rect();
    private final Rect secondaryVisual = new Rect();
    private View previousPrimary;
    private View previousSecondary;

    public void update(View root, View primary, View secondary, boolean dualActive, int dualOrder,
                       int primaryInsetPx, int secondaryInsetPx, int reservedBottomPx) {
        if (primary != previousPrimary) translate(previousPrimary, 0);
        if (secondary != previousSecondary) translate(previousSecondary, 0);
        previousPrimary = primary;
        previousSecondary = secondary;

        if (root == null) return;
        int screenHeight = root.getHeight();
        if (screenHeight <= 0) return;
        root.getLocationOnScreen(rootLocation);

        float density = root.getResources().getDisplayMetrics().density;
        int bottomGuardPx = Math.max(2, Math.round(2f * density));
        int topGuardPx = Math.max(4, Math.round(8f * density));
        int dualGapPx = Math.round(10f * density);

        boolean primaryShown = measureVisual(primary, primaryVisual);
        boolean secondaryShown = dualActive && measureVisual(secondary, secondaryVisual);

        if (!dualActive || (!primaryShown && !secondaryShown)) {
            if (primaryShown) {
                placeBottomAnchored(primary, primaryVisual, screenHeight, primaryInsetPx,
                        reservedBottomPx, bottomGuardPx, topGuardPx);
            } else {
                translate(primary, 0);
            }
            translate(secondary, 0);
            return;
        }

        if (!primaryShown || !secondaryShown) {
            if (primaryShown) {
                if (dualOrder == UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP) {
                    placeTopAnchored(primary, primaryVisual, screenHeight, primaryInsetPx,
                            reservedBottomPx, bottomGuardPx, topGuardPx);
                } else {
                    placeBottomAnchored(primary, primaryVisual, screenHeight, primaryInsetPx,
                            reservedBottomPx, bottomGuardPx, topGuardPx);
                }
            } else {
                translate(primary, 0);
            }
            if (secondaryShown) {
                if (dualOrder == UnifiedSubtitleConfig.SPLIT_SECONDARY_TOP) {
                    placeTopAnchored(secondary, secondaryVisual, screenHeight, secondaryInsetPx,
                            reservedBottomPx, bottomGuardPx, topGuardPx);
                } else {
                    placeBottomAnchored(secondary, secondaryVisual, screenHeight, secondaryInsetPx,
                            reservedBottomPx, bottomGuardPx, topGuardPx);
                }
            } else {
                translate(secondary, 0);
            }
            return;
        }

        // Both Primary and Secondary subtitles have active visible content
        if (dualOrder == UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP
                || dualOrder == UnifiedSubtitleConfig.SPLIT_SECONDARY_TOP) {
            boolean primaryTop = dualOrder == UnifiedSubtitleConfig.SPLIT_PRIMARY_TOP;
            if (primaryTop) {
                placeTopAnchored(primary, primaryVisual, screenHeight, primaryInsetPx,
                        reservedBottomPx, bottomGuardPx, topGuardPx);
                placeBottomAnchored(secondary, secondaryVisual, screenHeight, secondaryInsetPx,
                        reservedBottomPx, bottomGuardPx, topGuardPx);
            } else {
                placeBottomAnchored(primary, primaryVisual, screenHeight, primaryInsetPx,
                        reservedBottomPx, bottomGuardPx, topGuardPx);
                placeTopAnchored(secondary, secondaryVisual, screenHeight, secondaryInsetPx,
                        reservedBottomPx, bottomGuardPx, topGuardPx);
            }
            return;
        }

        // Stacked at bottom (STACK_SECONDARY_ABOVE or STACK_PRIMARY_ABOVE)
        boolean primaryAbove = dualOrder == UnifiedSubtitleConfig.STACK_PRIMARY_ABOVE;
        View lowerView = primaryAbove ? secondary : primary;
        View upperView = primaryAbove ? primary : secondary;
        Rect lowerRect = primaryAbove ? secondaryVisual : primaryVisual;
        Rect upperRect = primaryAbove ? primaryVisual : secondaryVisual;
        int lowerInset = primaryAbove ? secondaryInsetPx : primaryInsetPx;
        int upperInset = primaryAbove ? primaryInsetPx : secondaryInsetPx;

        int lowerVisualH = Math.max(1, lowerRect.height());
        int upperVisualH = Math.max(1, upperRect.height());

        int maxBottomFloor = screenHeight - Math.max(bottomGuardPx, reservedBottomPx);
        int desiredLowerVisualBottom = screenHeight - Math.max(bottomGuardPx + lowerInset, reservedBottomPx);
        int lowerVisualBottom = Math.min(maxBottomFloor, desiredLowerVisualBottom);
        int minLowerTop = topGuardPx + upperVisualH + dualGapPx;
        if (lowerVisualBottom - lowerVisualH < minLowerTop) {
            lowerVisualBottom = Math.min(maxBottomFloor, minLowerTop + lowerVisualH);
        }
        int lowerVisualTop = Math.max(topGuardPx, lowerVisualBottom - lowerVisualH);
        lowerVisualBottom = Math.min(maxBottomFloor, lowerVisualTop + lowerVisualH);

        int desiredUpperVisualBottom = screenHeight - Math.max(bottomGuardPx + upperInset, reservedBottomPx);
        int upperVisualBottom = Math.min(desiredUpperVisualBottom, lowerVisualTop - dualGapPx);
        int upperVisualTop = Math.max(topGuardPx, upperVisualBottom - upperVisualH);
        upperVisualBottom = upperVisualTop + upperVisualH;
        if (upperVisualBottom + dualGapPx > lowerVisualTop) {
            lowerVisualTop = Math.min(maxBottomFloor - lowerVisualH, upperVisualBottom + dualGapPx);
            lowerVisualBottom = lowerVisualTop + lowerVisualH;
        }

        applyVisualBottomTarget(lowerView, lowerRect, lowerVisualBottom);
        applyVisualBottomTarget(upperView, upperRect, upperVisualBottom);
    }

    private void placeBottomAnchored(View view, Rect visual, int screenHeight, int insetPx,
                                     int reservedBottomPx, int bottomGuardPx, int topGuardPx) {
        int visualH = Math.max(1, visual.height());
        int maxBottomFloor = screenHeight - Math.max(bottomGuardPx, reservedBottomPx);
        int desiredBottom = screenHeight - Math.max(bottomGuardPx + insetPx, reservedBottomPx);
        int clampedBottom = Math.min(maxBottomFloor, desiredBottom);
        if (clampedBottom - visualH < topGuardPx) {
            clampedBottom = Math.min(maxBottomFloor, topGuardPx + visualH);
        }
        applyVisualBottomTarget(view, visual, clampedBottom);
    }

    private void placeTopAnchored(View view, Rect visual, int screenHeight, int insetPx,
                                  int reservedBottomPx, int bottomGuardPx, int topGuardPx) {
        float density = view.getResources().getDisplayMetrics().density;
        int topTarget = Math.max(topGuardPx, Math.round(16f * density) + insetPx / 3);
        int visualH = Math.max(1, visual.height());
        int maxBottomFloor = screenHeight - Math.max(bottomGuardPx, reservedBottomPx);
        int clampedBottom = Math.min(maxBottomFloor, topTarget + visualH);
        applyVisualBottomTarget(view, visual, clampedBottom);
    }

    private void applyVisualBottomTarget(View view, Rect visual, int targetVisualBottomY) {
        view.getLocationOnScreen(viewLocation);
        int untranslatedViewTop = viewLocation[1] - rootLocation[1] - Math.round(view.getTranslationY());
        int untranslatedVisualBottom = untranslatedViewTop + visual.bottom;
        translate(view, targetVisualBottomY - untranslatedVisualBottom);
    }

    private static boolean measureVisual(View view, Rect out) {
        if (!SubtitleTextView.captionVisible(view)) return false;
        if (view instanceof SubtitleTextView stv) {
            return stv.measureVisualVerticalBounds(out);
        }
        out.set(0, 0, view.getWidth(), view.getHeight());
        return view.getHeight() > 0;
    }

    private static void translate(View view, int translationPx) {
        if (view == null || Math.round(view.getTranslationY()) == translationPx) return;
        view.setTranslationY(translationPx);
    }
}
