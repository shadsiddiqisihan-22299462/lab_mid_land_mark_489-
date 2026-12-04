package bd.sihan.geotag.ui;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

import java.util.Locale;

/** Same blue -> yellow -> red scale as the map pins; input is the score's rank (0..1). */
final class ScoreColors {
    private static final int[][] STOPS = {{44, 123, 182}, {255, 255, 191}, {215, 25, 28}};

    private ScoreColors() {
    }

    static int forRank(double rank) {
        double t = Math.max(0, Math.min(1, rank));
        double x = t * 2;
        int i = Math.min(1, (int) Math.floor(x));
        double f = x - i;
        int[] a = STOPS[i];
        int[] b = STOPS[i + 1];
        return Color.rgb(mix(a[0], b[0], f), mix(a[1], b[1], f), mix(a[2], b[2], f));
    }

    static GradientDrawable pill(double rank) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(48f);
        d.setColor(forRank(rank));
        d.setStroke(2, Color.argb(60, 0, 0, 0));
        return d;
    }

    static String format(double score) {
        return String.format(Locale.US, "%.1f", score);
    }

    private static int mix(int a, int b, double f) {
        return (int) Math.round(a + (b - a) * f);
    }
}
