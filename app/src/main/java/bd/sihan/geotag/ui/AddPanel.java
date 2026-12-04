package bd.sihan.geotag.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import bd.sihan.geotag.R;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.model.DeletedSpot;
import bd.sihan.geotag.model.Spot;
import bd.sihan.geotag.util.GpsReader;

/**
 * Add/View tab: upload a new landmark (title, GPS-filled coordinates, image),
 * delete existing ones, and restore any landmark this phone deleted.
 */
public class AddPanel extends Fragment implements SpotRepository.Listener {
    private static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;

    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final ManageRows manageRows = new ManageRows();
    private final DeletedRows deletedRows = new DeletedRows();
    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::onImagePicked);

    private TextInputLayout titleBox, latBox, lonBox;
    private TextInputEditText titleInput, latInput, lonInput;
    private ImageView preview;
    private TextView imageInfo, deletedEmpty;
    private Button gpsButton, uploadButton;
    private LinearProgressIndicator progress;
    @Nullable private Uri imageUri;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.panel_add, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        titleBox = view.findViewById(R.id.add_title_box);
        latBox = view.findViewById(R.id.add_lat_box);
        lonBox = view.findViewById(R.id.add_lon_box);
        titleInput = view.findViewById(R.id.add_title);
        latInput = view.findViewById(R.id.add_lat);
        lonInput = view.findViewById(R.id.add_lon);
        preview = view.findViewById(R.id.add_preview);
        imageInfo = view.findViewById(R.id.add_image_info);
        deletedEmpty = view.findViewById(R.id.add_deleted_empty);
        gpsButton = view.findViewById(R.id.add_gps);
        uploadButton = view.findViewById(R.id.add_upload);
        progress = view.findViewById(R.id.add_progress);

        gpsButton.setOnClickListener(v -> fillFromGps());
        view.findViewById(R.id.add_pick).setOnClickListener(v -> pickImage.launch("image/*"));
        uploadButton.setOnClickListener(v -> upload());

        RecyclerView manageList = view.findViewById(R.id.add_list);
        manageList.setLayoutManager(new LinearLayoutManager(requireContext()));
        manageList.setAdapter(manageRows);
        RecyclerView deletedList = view.findViewById(R.id.add_deleted);
        deletedList.setLayoutManager(new LinearLayoutManager(requireContext()));
        deletedList.setAdapter(deletedRows);

        if (state == null) fillFromGps();   // auto-fetch GPS for a new entry
    }

    @Override
    public void onStart() {
        super.onStart();
        SpotRepository.get(requireContext()).addListener(this);
        onRepositoryChanged();
    }

    @Override
    public void onStop() {
        SpotRepository.get(requireContext()).removeListener(this);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        reader.shutdown();
        super.onDestroy();
    }

    @Override
    public void onRepositoryChanged() {
        SpotRepository repo = SpotRepository.get(requireContext());
        manageRows.show(repo.spots());
        deletedRows.show(repo.deletedSpots());
        if (deletedEmpty != null) {
            deletedEmpty.setVisibility(repo.deletedSpots().isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void fillFromGps() {
        if (!GpsReader.hasPermission(requireContext())) {
            imageInfo.setText(R.string.allow_location_hint);
            return;
        }
        gpsButton.setEnabled(false);
        gpsButton.setText(R.string.locating);
        GpsReader.read(requireContext(), location -> {
            if (!isAdded()) return;
            gpsButton.setEnabled(true);
            gpsButton.setText(R.string.refresh_gps);
            if (location == null) {
                Feedback.note(requireActivity(), getString(R.string.no_gps_fix));
                return;
            }
            latInput.setText(String.format(Locale.US, "%.6f", location.getLatitude()));
            lonInput.setText(String.format(Locale.US, "%.6f", location.getLongitude()));
        });
    }

    private void onImagePicked(@Nullable Uri uri) {
        if (uri == null) return;
        long size = sizeOf(uri);
        if (size > MAX_IMAGE_BYTES) {
            Feedback.problem(requireContext(), getString(R.string.image_too_big));
            return;
        }
        imageUri = uri;
        preview.setVisibility(View.VISIBLE);
        preview.setImageURI(uri);
        imageInfo.setText(size > 0 ? getString(R.string.image_size, size / 1024) : getString(R.string.image_chosen));
    }

    private void upload() {
        titleBox.setError(null);
        latBox.setError(null);
        lonBox.setError(null);
        String title = text(titleInput);
        Double lat = number(latInput, 90);
        Double lon = number(lonInput, 180);
        boolean ok = true;
        if (TextUtils.isEmpty(title)) { titleBox.setError(getString(R.string.error_title)); ok = false; }
        if (lat == null) { latBox.setError(getString(R.string.error_lat)); ok = false; }
        if (lon == null) { lonBox.setError(getString(R.string.error_lon)); ok = false; }
        if (!ok) return;

        busy(true);
        Uri uri = imageUri;
        ContentResolver resolver = requireContext().getContentResolver();
        Activity activity = requireActivity();
        String tooBig = getString(R.string.image_too_big);
        String unreadable = getString(R.string.image_unreadable);
        reader.execute(() -> {
            byte[] bytes = null;
            String mime = null;
            String readError = null;
            if (uri != null) {
                try {
                    bytes = readBytes(resolver, uri);
                    mime = resolver.getType(uri);
                    if (bytes.length > MAX_IMAGE_BYTES) readError = tooBig;
                } catch (IOException e) {
                    readError = unreadable;
                }
            }
            String finalReadError = readError;
            byte[] finalBytes = bytes;
            String finalMime = mime;
            activity.runOnUiThread(() -> {
                if (!isAdded()) return;
                if (finalReadError != null) {
                    busy(false);
                    Feedback.problem(requireContext(), finalReadError);
                    return;
                }
                SpotRepository.get(requireContext()).create(title, lat, lon, finalBytes, finalMime, error -> {
                    if (!isAdded()) return;
                    busy(false);
                    if (error != null) {
                        Feedback.problem(requireContext(), error);
                        return;
                    }
                    Feedback.note(requireActivity(), getString(R.string.uploaded));
                    titleInput.setText("");
                    imageUri = null;
                    preview.setVisibility(View.GONE);
                    imageInfo.setText(R.string.no_image);
                });
            });
        });
    }

    private void confirmDelete(Spot spot) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.delete_title, spot.title))
                .setMessage(R.string.delete_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) ->
                        SpotRepository.get(requireContext()).delete(spot, error -> {
                            if (!isAdded()) return;
                            if (error == null) Feedback.note(requireActivity(), getString(R.string.deleted, spot.title));
                            else Feedback.problem(requireContext(), error);
                        }))
                .show();
    }

    private void restore(DeletedSpot spot) {
        SpotRepository.get(requireContext()).restore(spot, error -> {
            if (!isAdded()) return;
            if (error == null) Feedback.note(requireActivity(), getString(R.string.restored, spot.title));
            else Feedback.problem(requireContext(), error);
        });
    }

    private void busy(boolean on) {
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        uploadButton.setEnabled(!on);
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }

    @Nullable
    private static Double number(TextInputEditText input, double limit) {
        try {
            double v = Double.parseDouble(text(input));
            return Math.abs(v) <= limit ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private long sizeOf(Uri uri) {
        try (Cursor c = requireContext().getContentResolver().query(uri, new String[]{OpenableColumns.SIZE},
                null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (RuntimeException ignored) {
            // some providers do not report a size; the upload re-checks the real byte count
        }
        return -1;
    }

    private static byte[] readBytes(ContentResolver resolver, Uri uri) throws IOException {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("no stream");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[16 * 1024];
            int n;
            while ((n = in.read(chunk)) != -1) {
                out.write(chunk, 0, n);
                if (out.size() > MAX_IMAGE_BYTES) break;   // too big anyway; stop reading
            }
            return out.toByteArray();
        }
    }

    // ---- lists ----

    private class ManageRows extends RecyclerView.Adapter<ManageRows.Row> {
        private List<Spot> items = new ArrayList<>();

        @SuppressLint("NotifyDataSetChanged")
        void show(List<Spot> list) {
            items = list;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Row(LayoutInflater.from(parent.getContext()).inflate(R.layout.row_manage, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Row row, int position) {
            Spot s = items.get(position);
            row.title.setText(s.title);
            row.detail.setText(getString(R.string.score_value, ScoreColors.format(s.score)));
            row.action.setOnClickListener(v -> confirmDelete(s));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Row extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView detail;
            final View action;

            Row(View v) {
                super(v);
                title = v.findViewById(R.id.manage_title);
                detail = v.findViewById(R.id.manage_detail);
                action = v.findViewById(R.id.manage_delete);
            }
        }
    }

    private class DeletedRows extends RecyclerView.Adapter<DeletedRows.Row> {
        private final DateFormat when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        private List<DeletedSpot> items = new ArrayList<>();

        @SuppressLint("NotifyDataSetChanged")
        void show(List<DeletedSpot> list) {
            items = list;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Row(LayoutInflater.from(parent.getContext()).inflate(R.layout.row_deleted, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Row row, int position) {
            DeletedSpot d = items.get(position);
            row.title.setText(d.title);
            row.detail.setText(getString(R.string.deleted_on, when.format(new Date(d.deletedAt))));
            row.action.setOnClickListener(v -> restore(d));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Row extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView detail;
            final View action;

            Row(View v) {
                super(v);
                title = v.findViewById(R.id.deleted_title);
                detail = v.findViewById(R.id.deleted_detail);
                action = v.findViewById(R.id.deleted_restore);
            }
        }
    }
}
