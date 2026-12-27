package app.template.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

/** The page loading line, drawn along the rounded corners of the address bar. */
public final class LoadingBar {
    private LoadingBar() {}

    static int value;
    /** Set while the address bar is on screen and our line replaces Firefox's. */
    static boolean active;
    static Runnable redraw;

    /** Called with the value Firefox is about to draw; 0 draws nothing. */
    public static int progress(int progress) {
        boolean changed = value != progress;
        value = progress;
        // Firefox now draws nothing, so ask for the frame that moves our line.
        if (active && changed && redraw != null) redraw.run();
        return active ? 0 : progress;
    }

    static void draw(Canvas canvas, float x, float y, float w, float r, boolean top, int color) {
        if (!active || value <= 0 || value >= 100 || r <= 0 || w <= 0) return;
        float dp = android.content.res.Resources.getSystem().getDisplayMetrics().density;
        // Inside the address bar's color, so the line stays visible on any page.
        float edge = top ? y - 1.5f * dp : y + 1.5f * dp;
        float d = 2 * r;
        Path path = new Path();
        if (top) {
            path.moveTo(x, edge + r);
            path.arcTo(new RectF(x, edge, x + d, edge + d), 180, 90);
            path.lineTo(x + w - r, edge);
            path.arcTo(new RectF(x + w - d, edge, x + w, edge + d), 270, 90);
        } else {
            path.moveTo(x, edge - r);
            path.arcTo(new RectF(x, edge - d, x + d, edge), 180, -90);
            path.lineTo(x + w - r, edge);
            path.arcTo(new RectF(x + w - d, edge - d, x + w, edge), 90, -90);
        }
        PathMeasure measure = new PathMeasure(path, false);
        Path done = new Path();
        measure.getSegment(0, measure.getLength() * value / 100f, done, true);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(3 * dp);
        paint.setColor(color);
        canvas.drawPath(done, paint);
    }
}
