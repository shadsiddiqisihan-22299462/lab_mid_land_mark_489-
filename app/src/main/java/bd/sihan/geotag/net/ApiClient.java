package bd.sihan.geotag.net;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import bd.sihan.geotag.model.Spot;

/**
 * Talks to api.php with plain HttpURLConnection and org.json (no extra libraries).
 * Methods block, so call them from a background thread.
 * IOException = no connection / timeout; ApiException = the server answered with an error.
 */
public final class ApiClient {
    public static final String ENDPOINT = "https://labs.anontech.info/cse489/exm3/api.php";
    public static final String IMAGE_BASE = "https://labs.anontech.info/cse489/exm3/";
    /** Student ID of MD. Shad Siddiqi Sihan, sent as "key" on every request. */
    public static final String STUDENT_KEY = "22299462";

    private static final int TIMEOUT_MS = 20_000;

    public List<Spot> fetchSpots() throws IOException, ApiException {
        String body = send("GET", link("get_landmarks", ""), null, null);
        try {
            JSONArray array = new JSONArray(body);
            List<Spot> spots = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) spots.add(Spot.fromJson(item));
            }
            return spots;
        } catch (JSONException e) {
            throw new ApiException(-1, "The server sent a landmark list the app could not read");
        }
    }

    /** Returns the job id. The distance is NOT in this reply; poll {@link #jobResult(int)}. */
    public int requestVisit(int spotId, double lat, double lon) throws IOException, ApiException {
        JSONObject json = new JSONObject();
        try {
            json.put("landmark_id", spotId);
            json.put("user_lat", lat);
            json.put("user_lon", lon);
        } catch (JSONException e) {
            throw new ApiException(-1, "Could not build the visit request");
        }
        JSONObject reply = asObject(send("POST", link("visit_landmark", ""),
                "application/json", json.toString().getBytes(StandardCharsets.UTF_8)));
        int jobId = reply.optInt("job_id", -1);
        if (jobId < 0) throw new ApiException(-1, "The server did not return a job id");
        return jobId;
    }

    public JobResult jobResult(int jobId) throws IOException, ApiException {
        JSONObject reply = asObject(send("GET", link("get_job_status", "&job_id=" + jobId), null, null));
        double distance = reply.optDouble("distance", Double.NaN);
        return new JobResult(reply.optString("status", "unknown"), Double.isNaN(distance) ? null : distance);
    }

    /** multipart/form-data, built by hand, so PHP finds the file in $_FILES. */
    public void createSpot(String title, double lat, double lon,
                           @Nullable byte[] image, @Nullable String mime) throws IOException, ApiException {
        String boundary = "SihanGeoTag" + System.nanoTime();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        formField(body, boundary, "title", title);
        formField(body, boundary, "lat", String.valueOf(lat));
        formField(body, boundary, "lon", String.valueOf(lon));
        if (image != null) {
            String type = mime == null ? "image/jpeg" : mime;
            String ext = type.endsWith("png") ? "png" : type.endsWith("webp") ? "webp" : "jpg";
            write(body, "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"image\"; filename=\"photo." + ext + "\"\r\n"
                    + "Content-Type: " + type + "\r\n\r\n");
            body.write(image, 0, image.length);
            write(body, "\r\n");
        }
        write(body, "--" + boundary + "--\r\n");
        send("POST", link("create_landmark", ""), "multipart/form-data; boundary=" + boundary, body.toByteArray());
    }

    public void deleteSpot(int id) throws IOException, ApiException {
        sendForm("delete_landmark", id);
    }

    public void restoreSpot(int id) throws IOException, ApiException {
        sendForm("restore_landmark", id);
    }

    public static final class JobResult {
        public final String status;
        @Nullable public final Double distance;

        JobResult(String status, @Nullable Double distance) {
            this.status = status;
            this.distance = distance;
        }

        public boolean isDone() {
            return "done".equals(status);
        }
    }

    // ---- plumbing ----

    private void sendForm(String action, int id) throws IOException, ApiException {
        send("POST", link(action, ""), "application/x-www-form-urlencoded",
                ("id=" + id).getBytes(StandardCharsets.UTF_8));
    }

    private static String link(String action, String extra) {
        return ENDPOINT + "?action=" + action + "&key=" + STUDENT_KEY + extra;
    }

    private static String send(String method, String url, @Nullable String contentType,
                               @Nullable byte[] body) throws IOException, ApiException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/json");
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", contentType);
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
            }
            int code = connection.getResponseCode();
            InputStream in = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = in == null ? "" : readAll(in);
            if (code == 403) throw new ApiException(403, "The server rejected student key " + STUDENT_KEY + " (403)");
            if (code == 404) throw new ApiException(404, "Not found on the server (404)");
            if (code >= 400) throw new ApiException(code, "Server error " + code);
            return text;
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject asObject(String body) throws ApiException {
        try {
            return new JSONObject(body);
        } catch (JSONException e) {
            throw new ApiException(-1, "The server sent a reply the app could not read");
        }
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = stream.read(chunk)) != -1) buffer.write(chunk, 0, n);
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void formField(ByteArrayOutputStream out, String boundary, String name, String value) {
        write(out, "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n");
    }

    private static void write(ByteArrayOutputStream out, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        out.write(bytes, 0, bytes.length);
    }
}
