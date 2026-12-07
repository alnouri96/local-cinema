package com.archos.mediacenter.video.leanback.cinema;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** Wrap whole controls onto centered rows at the measured TV window width. */
public class CinemaPlayerControls extends ViewGroup {
    private final List<Row> rows = new ArrayList<>();
    private final int gap;

    private static final class Row {
        final List<View> controls = new ArrayList<>();
        int width;
        int height;
    }

    public CinemaPlayerControls(Context context) {
        super(context);
        FocusGlowHelper.watch(this);
        gap = CinemaUi.dp(context, 5);
        int pad = CinemaUi.dp(context, 10);
        setPadding(pad, pad, pad, pad);
        setBackground(CinemaUi.rounded(CinemaSettingsStyle.GLASS,
                CinemaUi.dp(context, 16), CinemaSettingsStyle.EDGE));
        setClipChildren(false);
        setClipToPadding(false);
        syncLocaleDirection();
    }

    public void syncLocaleDirection() {
        Context context = getContext();
        int dir = context != null && CinemaUi.arabic(context) ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR;
        if (getLayoutDirection() != dir) setLayoutDirection(dir);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof PlayerActionButton action) {
                action.syncLocaleDirection();
            } else if (child != null && child.getLayoutDirection() != dir) {
                child.setLayoutDirection(dir);
            }
        }
    }

    @Override public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (child instanceof PlayerActionButton action) {
            action.syncLocaleDirection();
        } else if (child != null) {
            Context context = getContext();
            int dir = context != null && CinemaUi.arabic(context) ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR;
            if (child.getLayoutDirection() != dir) child.setLayoutDirection(dir);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncLocaleDirection();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        syncLocaleDirection();
        rows.clear();
        int width = MeasureSpec.getSize(widthSpec);
        int room = Math.max(1, width - getPaddingLeft() - getPaddingRight());
        Row row = null;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            child.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = child.getMeasuredWidth();
            if (row == null || row.width + gap + w > room) {
                row = new Row();
                rows.add(row);
            }
            if (!row.controls.isEmpty()) row.width += gap;
            row.controls.add(child);
            row.width += w;
            row.height = Math.max(row.height, child.getMeasuredHeight());
        }
        int h = getPaddingTop() + getPaddingBottom() + Math.max(0, rows.size() - 1) * gap;
        int widest = 0;
        for (Row line : rows) {
            widest = Math.max(widest, line.width);
            h += line.height;
        }
        int desiredWidth = widest + getPaddingLeft() + getPaddingRight();
        setMeasuredDimension(resolveSize(desiredWidth, widthSpec), resolveSize(h, heightSpec));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int y = getPaddingTop();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (Row row : rows) {
            int x = (getWidth() - row.width) / 2;
            if (rtl) x += row.width;
            for (View child : row.controls) {
                int w = child.getMeasuredWidth();
                int h = child.getMeasuredHeight();
                int left = rtl ? x - w : x;
                int top = y + (row.height - h) / 2;
                child.layout(left, top, left + w, top + h);
                x += rtl ? -(w + gap) : w + gap;
            }
            y += row.height + gap;
        }
    }

    boolean moveDown() {
        View current = findFocus();
        View next = current == null ? null : current.focusSearch(View.FOCUS_DOWN);
        return next != null && next.getParent() == this && next.requestFocus();
    }
}
