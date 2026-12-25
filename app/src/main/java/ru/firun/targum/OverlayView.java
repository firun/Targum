package ru.firun.targum;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Draws translated labels at the position of the original text. Never receives touches. */
final class OverlayView extends View {
    static final class Label {
        final Block block;
        final String text;
        private StaticLayout layout;
        private RectF box;

        Label(Block block, String text) {
            this.block = block;
            this.text = text;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Label && ((Label) o).block.equals(block) && ((Label) o).text.equals(text);
        }

        @Override public int hashCode() { return block.hashCode(); }
    }

    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int[] origin = new int[2];
    private List<Label> labels = new ArrayList<Label>();

    OverlayView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        background.setColor(0xF5203A38);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    boolean hasLabels() { return !labels.isEmpty(); }

    void setLabels(List<Label> next) {
        if (next.equals(labels)) return;
        labels = next;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        for (Label l : labels) l.layout = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        getLocationOnScreen(origin);
        float pad = 3 * density;
        for (Label l : labels) {
            if (l.layout == null) fit(l, pad);
            canvas.save();
            canvas.translate(-origin[0], -origin[1]);
            canvas.drawRoundRect(l.box, 3 * density, 3 * density, background);
            canvas.translate(l.box.left + pad, l.box.top + (l.box.height() - l.layout.getHeight()) / 2f);
            l.layout.draw(canvas);
            canvas.restore();
        }
    }

    /** Picks the largest readable size that fits; if none does, the label grows past the original. */
    private void fit(Label l, float pad) {
        Block b = l.block;
        float width = b.right - b.left;
        float height = b.bottom - b.top;
        float min = 10 * density;
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(min);

        // A narrow button may need more room than the shorter Hebrew word had.
        float widest = 0;
        for (String word : l.text.split("\\s+")) widest = Math.max(widest, paint.measureText(word));
        float boxWidth = Math.max(width, widest + 2 * pad + 1);
        if (getWidth() > 0) boxWidth = Math.min(boxWidth, getWidth());
        int inner = Math.max(1, (int) (boxWidth - 2 * pad));

        StaticLayout layout = null;
        for (float size = 16 * density; size >= min - 0.01f; size -= density) {
            paint.setTextSize(size);
            layout = new StaticLayout(l.text, paint, inner, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
            if (layout.getHeight() <= height && noBrokenWords(l.text, paint, inner)) break;
        }
        float boxHeight = Math.max(height, layout.getHeight());
        float left = b.left - (boxWidth - width) / 2f;
        float top = b.top;
        if (getWidth() > 0) {
            left = Math.max(origin[0], Math.min(left, origin[0] + getWidth() - boxWidth));
            top = Math.max(origin[1], Math.min(top, origin[1] + getHeight() - boxHeight));
        }
        l.layout = layout;
        l.box = new RectF(left, top, left + boxWidth, top + boxHeight);
    }

    private static boolean noBrokenWords(String text, TextPaint paint, int width) {
        for (String word : text.split("\\s+")) if (paint.measureText(word) > width) return false;
        return true;
    }
}
