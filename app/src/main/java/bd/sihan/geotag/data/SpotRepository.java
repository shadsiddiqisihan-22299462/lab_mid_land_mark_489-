package bd.sihan.geotag.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import bd.sihan.geotag.model.CheckIn;
import bd.sihan.geotag.model.DeletedSpot;
import bd.sihan.geotag.model.Spot;
import bd.sihan.geotag.net.ApiClient;
import bd.sihan.geotag.net.ApiException;
import bd.sihan.geotag.sync.CheckInWorker;

/**
 * Shared data for every screen. The screens only show what is in SQLite;
 * network calls refresh SQLite on a background thread, then listeners are told on the main thread.
 */
public final class SpotRepository {

    /** Screens implement this to redraw when data changes. */
    public interface Listener {
        void onRepositoryChanged();
    }

    /** Result of an action: error is null on success, otherwise a message for the user. */
    public interface Outcome {
        void done(@Nullable String error);
    }

    private static SpotRepository instance;

    public static synchronized SpotRepository get(Context context) {
        if (instance == null) instance = new SpotRepository(context.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final GeoDatabase db;
    private final ApiClient api = new ApiClient();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile List<Spot> spots = Collections.emptyList();
    private volatile List<CheckIn> checkIns = Collections.emptyList();
    private volatile List<DeletedSpot> deleted = Collections.emptyList();
    private volatile boolean offline;

    private SpotRepository(Context app) {
        this.app = app;
        this.db = GeoDatabase.get(app);
        reloadLocal();
    }

    public List<Spot> spots() { return spots; }
    public List<CheckIn> checkIns() { return checkIns; }
    public List<DeletedSpot> deletedSpots() { return deleted; }
    public boolean isOffline() { return offline; }

    /**
     * Position of a score among all landmarks, 0 = lowest, 1 = highest. Server scores range from
     * about -1,000,000 to +40, so a linear scale would paint nearly everything one colour.
     */
    public double rankOf(double score) {
        if (spots.size() < 2) return 0.5;
        int below = 0;
        for (Spot s : spots) if (s.score < score) below++;
        return below / (double) (spots.size() - 1);
    }

    public void addListener(Listener l) { listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    /** Re-reads SQLite (used after the background worker has written results). */
    public void reloadLocal() {
        io.execute(() -> finish(null, null));
    }

    public void refresh(@Nullable Outcome outcome) {
        io.execute(() -> finish(outcome, pullFromServer()));
    }

    /** Saves the check-in locally first; CheckInWorker sends it and polls the job. */
    public void checkIn(Spot spot, double lat, double lon, Outcome outcome) {
        io.execute(() -> {
            db.addCheckIn(spot.id, spot.title, lat, lon);
            CheckInWorker.schedule(app);
            finish(outcome, null);
        });
    }

    public void create(String title, double lat, double lon,
                       @Nullable byte[] image, @Nullable String mime, Outcome outcome) {
        io.execute(() -> {
            String error = null;
            try {
                api.createSpot(title, lat, lon, image, mime);
                pullFromServer();
            } catch (ApiException e) {
                error = e.getMessage();
            } catch (IOException e) {
                error = "Uploading a landmark needs an internet connection.";
            }
            finish(outcome, error);
        });
    }

    public void delete(Spot spot, Outcome outcome) {
        io.execute(() -> {
            String error = null;
            try {
                api.deleteSpot(spot.id);
                db.removeSpot(spot.id);
                db.logDeleted(spot.id, spot.title);
            } catch (ApiException e) {
                error = e.getMessage();
            } catch (IOException e) {
                error = "Deleting needs an internet connection.";
            }
            finish(outcome, error);
        });
    }

    public void restore(DeletedSpot spot, Outcome outcome) {
        io.execute(() -> {
            String error = null;
            try {
                api.restoreSpot(spot.id);
                db.forgetDeleted(spot.id);
                pullFromServer();
            } catch (ApiException e) {
                error = e.getMessage();
            } catch (IOException e) {
                error = "Restoring needs an internet connection.";
            }
            finish(outcome, error);
        });
    }

    // ---- runs on the io thread ----

    @Nullable
    private String pullFromServer() {
        try {
            db.replaceSpots(api.fetchSpots());
            offline = false;
            return null;
        } catch (ApiException e) {
            return "Showing saved landmarks. " + e.getMessage();
        } catch (IOException e) {
            offline = true;
            return "You are offline. Showing saved landmarks.";
        }
    }

    private void finish(@Nullable Outcome outcome, @Nullable String error) {
        spots = db.spots();
        checkIns = db.checkIns(null);
        deleted = db.deletedSpots();
        main.post(() -> {
            for (Listener l : listeners) l.onRepositoryChanged();
            if (outcome != null) outcome.done(error);
        });
    }
}
