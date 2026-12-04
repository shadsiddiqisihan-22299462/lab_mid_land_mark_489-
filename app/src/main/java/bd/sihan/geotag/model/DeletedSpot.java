package bd.sihan.geotag.model;

/** A landmark this phone soft-deleted, kept so it can be restored later. */
public final class DeletedSpot {
    public final int id;
    public final String title;
    public final long deletedAt;

    public DeletedSpot(int id, String title, long deletedAt) {
        this.id = id;
        this.title = title;
        this.deletedAt = deletedAt;
    }
}
