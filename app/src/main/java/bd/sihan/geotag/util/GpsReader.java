package bd.sihan.geotag.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/** One GPS fix from Android's own LocationManager (no Google Play Services needed). */
public final class GpsReader {

    public interface Callback {
        void onLocation(@Nullable Location location);
    }

    private GpsReader() {
    }

    public static boolean hasPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Calls back on the main thread with a fresh fix, the last known one, or null. */
    @SuppressLint("MissingPermission")
    public static void read(Context context, Callback callback) {
        if (!hasPermission(context)) {
            callback.onLocation(null);
            return;
        }
        LocationManager manager = context.getSystemService(LocationManager.class);
        String provider = manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
                : manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER
                : null;
        if (provider == null) {
            callback.onLocation(null);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.getCurrentLocation(provider, new CancellationSignal(), ContextCompat.getMainExecutor(context),
                    fix -> callback.onLocation(fix != null ? fix : manager.getLastKnownLocation(provider)));
        } else {
            manager.requestSingleUpdate(provider, callback::onLocation, Looper.getMainLooper());
        }
    }
}
