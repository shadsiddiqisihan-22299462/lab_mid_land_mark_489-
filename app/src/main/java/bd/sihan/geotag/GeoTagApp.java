package bd.sihan.geotag;

import android.app.Application;

import bd.sihan.geotag.sync.CheckInWorker;

public class GeoTagApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Check-ins left over from an earlier session (offline, or app closed) continue syncing.
        CheckInWorker.schedule(this);
    }
}
