package bd.sihan.geotag.model;

import androidx.annotation.Nullable;

/**
 * A visit ("check-in") recorded on this phone.
 * State flow: NEW (saved, not sent) -> AWAITING (server gave a job id)
 * -> MEASURED (distance known) or REJECTED (server refused it).
 */
public final class CheckIn {
    public static final String NEW = "new";
    public static final String AWAITING = "awaiting";
    public static final String MEASURED = "measured";
    public static final String REJECTED = "rejected";

    public final long localId;
    public final int spotId;
    public final String spotTitle;
    public final double lat;
    public final double lon;
    public final long createdAt;
    public final String state;
    @Nullable public final Integer jobId;
    @Nullable public final Double distance;
    @Nullable public final String note;

    public CheckIn(long localId, int spotId, String spotTitle, double lat, double lon, long createdAt,
                   String state, @Nullable Integer jobId, @Nullable Double distance, @Nullable String note) {
        this.localId = localId;
        this.spotId = spotId;
        this.spotTitle = spotTitle;
        this.lat = lat;
        this.lon = lon;
        this.createdAt = createdAt;
        this.state = state;
        this.jobId = jobId;
        this.distance = distance;
        this.note = note;
    }
}
