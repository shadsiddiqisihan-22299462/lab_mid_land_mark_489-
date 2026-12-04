package bd.sihan.geotag.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import bd.sihan.geotag.model.CheckIn;
import bd.sihan.geotag.model.DeletedSpot;
import bd.sihan.geotag.model.Spot;

/**
 * Local SQLite store, written with plain SQLiteOpenHelper.
 *   spots       - copy of the last landmark list from the server (offline display)
 *   checkins    - every visit and its sync state (the offline queue)
 *   deleted_log - landmarks this phone soft-deleted, for the Restore list
 */
public final class GeoDatabase extends SQLiteOpenHelper {
    private static GeoDatabase instance;

    public static synchronized GeoDatabase get(Context context) {
        if (instance == null) instance = new GeoDatabase(context.getApplicationContext());
        return instance;
    }

    private GeoDatabase(Context context) {
        super(context, "sihan_geotag.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE spots (id INTEGER PRIMARY KEY, title TEXT NOT NULL, lat REAL, lon REAL, "
                + "image TEXT, score REAL, visit_count INTEGER, avg_distance REAL)");
        db.execSQL("CREATE TABLE checkins (local_id INTEGER PRIMARY KEY AUTOINCREMENT, spot_id INTEGER, "
                + "spot_title TEXT, lat REAL, lon REAL, created_at INTEGER, state TEXT, job_id INTEGER, "
                + "distance REAL, note TEXT)");
        db.execSQL("CREATE TABLE deleted_log (spot_id INTEGER PRIMARY KEY, title TEXT, deleted_at INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS spots");
        db.execSQL("DROP TABLE IF EXISTS checkins");
        db.execSQL("DROP TABLE IF EXISTS deleted_log");
        onCreate(db);
    }

    // ---- spots ----

    /** Replaces the whole cache, so soft-deleted landmarks drop out after a refresh. */
    public synchronized void replaceSpots(List<Spot> spots) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("spots", null, null);
            for (Spot s : spots) {
                ContentValues v = new ContentValues();
                v.put("id", s.id);
                v.put("title", s.title);
                v.put("lat", s.lat);
                v.put("lon", s.lon);
                v.put("image", s.imagePath);
                v.put("score", s.score);
                v.put("visit_count", s.visitCount);
                v.put("avg_distance", s.avgDistance);
                db.insertWithOnConflict("spots", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public synchronized List<Spot> spots() {
        List<Spot> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("spots", null, null, null, null, null, "title COLLATE NOCASE")) {
            while (c.moveToNext()) {
                list.add(new Spot(
                        c.getInt(c.getColumnIndexOrThrow("id")),
                        c.getString(c.getColumnIndexOrThrow("title")),
                        c.getDouble(c.getColumnIndexOrThrow("lat")),
                        c.getDouble(c.getColumnIndexOrThrow("lon")),
                        c.getString(c.getColumnIndexOrThrow("image")),
                        c.getDouble(c.getColumnIndexOrThrow("score")),
                        c.getInt(c.getColumnIndexOrThrow("visit_count")),
                        nullableDouble(c, "avg_distance")));
            }
        }
        return list;
    }

    public synchronized void removeSpot(int id) {
        getWritableDatabase().delete("spots", "id = ?", new String[]{String.valueOf(id)});
    }

    // ---- check-ins ----

    public synchronized void addCheckIn(int spotId, String spotTitle, double lat, double lon) {
        ContentValues v = new ContentValues();
        v.put("spot_id", spotId);
        v.put("spot_title", spotTitle);
        v.put("lat", lat);
        v.put("lon", lon);
        v.put("created_at", System.currentTimeMillis());
        v.put("state", CheckIn.NEW);
        getWritableDatabase().insert("checkins", null, v);
    }

    /** All check-ins newest first, or only those in {@code state} (oldest first). */
    public synchronized List<CheckIn> checkIns(@Nullable String state) {
        List<CheckIn> list = new ArrayList<>();
        String where = state == null ? null : "state = ?";
        String[] args = state == null ? null : new String[]{state};
        String order = state == null ? "created_at DESC" : "created_at ASC";
        try (Cursor c = getReadableDatabase().query("checkins", null, where, args, null, null, order)) {
            while (c.moveToNext()) {
                int jobCol = c.getColumnIndexOrThrow("job_id");
                list.add(new CheckIn(
                        c.getLong(c.getColumnIndexOrThrow("local_id")),
                        c.getInt(c.getColumnIndexOrThrow("spot_id")),
                        c.getString(c.getColumnIndexOrThrow("spot_title")),
                        c.getDouble(c.getColumnIndexOrThrow("lat")),
                        c.getDouble(c.getColumnIndexOrThrow("lon")),
                        c.getLong(c.getColumnIndexOrThrow("created_at")),
                        c.getString(c.getColumnIndexOrThrow("state")),
                        c.isNull(jobCol) ? null : c.getInt(jobCol),
                        nullableDouble(c, "distance"),
                        c.getString(c.getColumnIndexOrThrow("note"))));
            }
        }
        return list;
    }

    public synchronized void markAwaiting(long localId, int jobId) {
        ContentValues v = new ContentValues();
        v.put("state", CheckIn.AWAITING);
        v.put("job_id", jobId);
        updateCheckIn(localId, v);
    }

    public synchronized void markMeasured(long localId, @Nullable Double distance) {
        ContentValues v = new ContentValues();
        v.put("state", CheckIn.MEASURED);
        v.put("distance", distance);
        updateCheckIn(localId, v);
    }

    public synchronized void markRejected(long localId, String note) {
        ContentValues v = new ContentValues();
        v.put("state", CheckIn.REJECTED);
        v.put("note", note);
        updateCheckIn(localId, v);
    }

    private void updateCheckIn(long localId, ContentValues v) {
        getWritableDatabase().update("checkins", v, "local_id = ?", new String[]{String.valueOf(localId)});
    }

    // ---- deleted log ----

    public synchronized void logDeleted(int spotId, String title) {
        ContentValues v = new ContentValues();
        v.put("spot_id", spotId);
        v.put("title", title);
        v.put("deleted_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("deleted_log", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized List<DeletedSpot> deletedSpots() {
        List<DeletedSpot> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("deleted_log", null, null, null, null, null, "deleted_at DESC")) {
            while (c.moveToNext()) {
                list.add(new DeletedSpot(
                        c.getInt(c.getColumnIndexOrThrow("spot_id")),
                        c.getString(c.getColumnIndexOrThrow("title")),
                        c.getLong(c.getColumnIndexOrThrow("deleted_at"))));
            }
        }
        return list;
    }

    public synchronized void forgetDeleted(int spotId) {
        getWritableDatabase().delete("deleted_log", "spot_id = ?", new String[]{String.valueOf(spotId)});
    }

    @Nullable
    private static Double nullableDouble(Cursor c, String column) {
        int i = c.getColumnIndexOrThrow(column);
        return c.isNull(i) ? null : c.getDouble(i);
    }
}
