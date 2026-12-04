package bd.sihan.geotag.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import bd.sihan.geotag.data.GeoDatabase;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.model.CheckIn;
import bd.sihan.geotag.net.ApiClient;
import bd.sihan.geotag.net.ApiException;

/**
 * WorkManager job that (1) sends check-ins saved offline and (2) polls get_job_status
 * until each job is done. Runs only with a network connection. If something is still
 * pending, or the network fails, it returns retry() and WorkManager runs it again
 * after a linear back-off (10 s, 20 s, 30 s ...).
 */
public class CheckInWorker extends Worker {
    private static final String UNIQUE_NAME = "sihan-checkin-sync";
    private static final int MAX_ATTEMPTS = 30;

    public CheckInWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    /** APPEND_OR_REPLACE: a new check-in queues one more run after the current one. */
    public static void schedule(Context context) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(CheckInWorker.class)
                .setConstraints(new Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .build();
        WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        GeoDatabase db = GeoDatabase.get(getApplicationContext());
        ApiClient api = new ApiClient();
        boolean stillOpen = false;
        try {
            for (CheckIn c : db.checkIns(CheckIn.NEW)) {
                try {
                    db.markAwaiting(c.localId, api.requestVisit(c.spotId, c.lat, c.lon));
                } catch (ApiException e) {
                    if (e.code >= 500) throw e;          // server trouble: try again later
                    db.markRejected(c.localId, e.getMessage());   // 400/403/404 will not improve
                }
            }
            for (CheckIn c : db.checkIns(CheckIn.AWAITING)) {
                if (c.jobId == null) continue;
                try {
                    ApiClient.JobResult job = api.jobResult(c.jobId);
                    if (job.isDone()) db.markMeasured(c.localId, job.distance);
                    else stillOpen = true;
                } catch (ApiException e) {
                    if (e.code != 404) throw e;
                    db.markRejected(c.localId, "job_not_found");
                }
            }
            // A check-in saved while this run was busy must not be left behind.
            if (!db.checkIns(CheckIn.NEW).isEmpty()) stillOpen = true;
        } catch (IOException | ApiException e) {
            stillOpen = true;
        }
        SpotRepository.get(getApplicationContext()).reloadLocal();

        if (!stillOpen) return Result.success();
        return getRunAttemptCount() < MAX_ATTEMPTS ? Result.retry() : Result.failure();
    }
}
