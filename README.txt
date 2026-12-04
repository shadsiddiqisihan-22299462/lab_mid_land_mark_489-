CSE489 Lab Exam - GeoTag Explorer (native Android, Java)
=========================================================
Student : MD. Shad Siddiqi Sihan
ID      : 22299462
Package : bd.sihan.geotag

1. What the app does
--------------------
GeoTag Explorer shows the course landmarks of Bangladesh on a map, lets the
user "check in" at a landmark from their current GPS position, and lets them
add, delete and restore landmarks. Everything keeps working offline: the last
landmark list is stored on the phone and check-ins made without internet are
sent later by a background job.

2. Screens (bottom navigation)
------------------------------
Map        Leaflet map inside a WebView, centred on Bangladesh. Each landmark is a
           circle coloured from blue (lowest score) through yellow to red
           (highest score). Tapping a circle opens a bottom sheet with photo,
           score, coordinates, number of check-ins, average distance and a
           "Check in here" button. A floating button jumps back to Bangladesh.
Landmarks  Card list with photo, title and score badge. Chips sort by highest
           score, lowest score or name. A "Minimum score" box hides landmarks
           below the typed value (empty = show all). Pull down to refresh.
           A yellow banner appears when the data comes from the offline copy.
Activity   Every check-in made on this phone: landmark name, date/time and the
           result (waiting / distance in m or km / failure reason).
Add/View   Form to create a landmark: title, latitude and longitude (filled in
           automatically from GPS, can be edited) and an optional image picked
           from the gallery (refused if larger than 2 MB). Below it, the list of
           landmarks on the server with a Delete button (asks for confirmation),
           and the list of landmarks deleted from this phone with a Restore button.

Success messages use a Snackbar; errors use a Material dialog.

3. API usage
------------
Base URL: https://labs.anontech.info/cse489/exm3/api.php?action=<action>&key=22299462
All calls are made with java.net.HttpURLConnection and parsed with org.json
(class net/ApiClient.java). No networking library is used.

get_landmarks     GET   -> JSON array of landmarks (cached into SQLite).
visit_landmark    POST  JSON {landmark_id, user_lat, user_lon} -> {job_id, status}.
get_job_status    GET   &job_id=... -> {status: pending|done, distance}.
                        404 job_not_found marks the check-in as failed.
create_landmark   POST  multipart/form-data (title, lat, lon, image). The
                        multipart body is written by hand with a random boundary.
delete_landmark   POST  application/x-www-form-urlencoded id=...
restore_landmark  POST  application/x-www-form-urlencoded id=...
HTTP 403 is shown as "invalid or expired key"; other 4xx/5xx codes are turned
into an ApiException carrying the status code.

4. Check-in flow
----------------
1. The user taps Check in. Location permission is requested if needed.
2. LocationManager returns one fresh fix (getCurrentLocation on Android 11+,
   requestSingleUpdate on older versions).
3. The check-in is saved in SQLite with state "new" and appears in Activity.
4. A WorkManager job (CheckInWorker) is enqueued with a "network connected"
   constraint. It sends every "new" check-in to visit_landmark and stores the
   returned job_id (state "awaiting"), then asks get_job_status for every
   "awaiting" check-in. When the server says done, the distance is saved
   (state "measured"). While anything is still pending the job returns
   Result.retry().
5. The Activity tab re-reads SQLite whenever the worker finishes.

5. Offline strategy
-------------------
- Landmark cache: each successful get_landmarks replaces the "spots" table. If
  the request fails, the app shows the stored rows and the offline banner.
- Queued check-ins: a check-in never needs the network at the moment it is made;
  it is stored first and sent by WorkManager when a connection exists.
- Retry/backoff: LINEAR backoff starting at 10 seconds, at most 30 attempts.
  Server errors (5xx) and network failures are retried; a 4xx answer to
  visit_landmark marks that check-in as failed so it is not retried forever.
- New work is chained with APPEND_OR_REPLACE so a second check-in does not
  cancel the first one.
- Images are cached by Glide; the map tiles need internet (a message is shown
  inside the map if Leaflet cannot load).

6. Architecture
---------------
Single activity (HomeActivity) + four fragments that are shown/hidden, so each
tab keeps its scroll position.

  ui/        HomeActivity, MapPanel, ListPanel, HistoryPanel, AddPanel,
             CheckInFlow (permission -> GPS -> save), Feedback (Snackbar/dialog),
             ScoreColors (colour scale)
  data/      GeoDatabase (SQLiteOpenHelper: spots, checkins, deleted_log)
             SpotRepository (single source of truth; runs work on one background
             thread and notifies screens through a small Listener interface)
  net/       ApiClient, ApiException
  sync/      CheckInWorker (WorkManager)
  model/     Spot, CheckIn, DeletedSpot
  util/      GpsReader
  assets/    map.html (Leaflet 1.9.4, Esri street tiles, JavaScript bridge
             "GeoTagBridge" that calls back into Java when a circle is tapped)

Libraries: AndroidX AppCompat, Material Components, RecyclerView,
SwipeRefreshLayout, WorkManager, Glide. Language level Java 17, minSdk 26,
targetSdk 35.

7. Challenges and how they were solved
--------------------------------------
- Scores on the server range from about -1,000,000 to +36, so colouring by raw
  value painted almost every marker the same colour, and a 0-based slider hid
  most landmarks. Colours are now based on each landmark's rank among all
  landmarks, and the minimum filter is a free number box.
- The free CARTO tiles started returning "API key required"; switched the map to
  Esri World Street Map tiles, which need no key.
- The job status has to be polled after the app may already be closed. Using
  WorkManager with Result.retry() and a linear backoff makes polling survive
  app restarts and reboots.
- Uploading an image without any networking library meant writing the multipart body
  manually (boundary lines, Content-Disposition headers, CRLF endings).
- Soft-deleted landmarks disappear from get_landmarks, so the app keeps its own
  "deleted_log" table to be able to offer a Restore button.
- Android 15+ draws behind the system bars; window insets are applied to the
  root view so the toolbar and bottom bar are not covered.

8. How to run
-------------
Open the folder in Android Studio (File > Open), let Gradle sync, choose an
emulator or phone and press Run. Allow location when asked. On an emulator set
a location in Extended controls > Location before checking in.
