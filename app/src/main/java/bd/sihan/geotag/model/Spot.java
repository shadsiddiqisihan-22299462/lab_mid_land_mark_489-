package bd.sihan.geotag.model;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import bd.sihan.geotag.net.ApiClient;

/** One landmark ("spot") as returned by get_landmarks and kept in the local spots table. */
public final class Spot {
    public final int id;
    public final String title;
    public final double lat;
    public final double lon;
    @Nullable public final String imagePath;
    public final double score;
    public final int visitCount;
    @Nullable public final Double avgDistance;

    public Spot(int id, String title, double lat, double lon, @Nullable String imagePath,
                double score, int visitCount, @Nullable Double avgDistance) {
        this.id = id;
        this.title = title;
        this.lat = lat;
        this.lon = lon;
        this.imagePath = imagePath;
        this.score = score;
        this.visitCount = visitCount;
        this.avgDistance = avgDistance;
    }

    /** optInt/optDouble also accept numbers sent as strings, e.g. "id": "11". */
    public static Spot fromJson(JSONObject o) {
        double avg = o.optDouble("avg_distance", Double.NaN);
        return new Spot(
                o.optInt("id"),
                o.isNull("title") ? "Untitled" : o.optString("title"),
                o.optDouble("lat", 0),
                o.optDouble("lon", 0),
                o.isNull("image") ? null : o.optString("image"),
                o.optDouble("score", 0),
                o.optInt("visit_count", 0),
                Double.isNaN(avg) ? null : avg);
    }

    @Nullable
    public String imageUrl() {
        if (imagePath == null || imagePath.isEmpty()) return null;
        if (imagePath.startsWith("http")) return imagePath;
        String path = imagePath;
        while (path.startsWith("/")) path = path.substring(1);
        return ApiClient.IMAGE_BASE + path;
    }
}
