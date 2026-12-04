package bd.sihan.geotag.ui;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import bd.sihan.geotag.R;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.model.CheckIn;

/** Activity tab: check-ins newest first with landmark name, time and distance (or sync state). */
public class HistoryPanel extends Fragment implements SpotRepository.Listener {
    private final Rows rows = new Rows();
    private TextView emptyText;

    static String formatDistance(double metres) {
        return metres >= 1000
                ? String.format(Locale.US, "%.2f km", metres / 1000)
                : String.format(Locale.US, "%.0f m", metres);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.panel_history, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        emptyText = view.findViewById(R.id.history_empty);
        RecyclerView recycler = view.findViewById(R.id.history_items);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.addItemDecoration(new DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL));
        recycler.setAdapter(rows);
    }

    @Override
    public void onStart() {
        super.onStart();
        SpotRepository repo = SpotRepository.get(requireContext());
        repo.addListener(this);
        repo.reloadLocal();   // pick up results the background worker wrote
    }

    @Override
    public void onStop() {
        SpotRepository.get(requireContext()).removeListener(this);
        super.onStop();
    }

    @Override
    public void onRepositoryChanged() {
        List<CheckIn> list = SpotRepository.get(requireContext()).checkIns();
        rows.show(list);
        if (emptyText != null) emptyText.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private class Rows extends RecyclerView.Adapter<Rows.Row> {
        private final DateFormat when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        private List<CheckIn> items = new ArrayList<>();

        @SuppressLint("NotifyDataSetChanged")
        void show(List<CheckIn> list) {
            items = list;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Row(LayoutInflater.from(parent.getContext()).inflate(R.layout.row_checkin, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Row row, int position) {
            CheckIn c = items.get(position);
            row.title.setText(c.spotTitle);
            row.time.setText(when.format(new Date(c.createdAt)));
            switch (c.state) {
                case CheckIn.MEASURED:
                    row.result.setText(c.distance == null ? getString(R.string.state_done)
                            : getString(R.string.state_distance, formatDistance(c.distance)));
                    row.result.setTextColor(Color.rgb(27, 120, 55));
                    break;
                case CheckIn.AWAITING:
                    row.result.setText(R.string.state_awaiting);
                    row.result.setTextColor(Color.rgb(30, 90, 170));
                    break;
                case CheckIn.REJECTED:
                    row.result.setText(getString(R.string.state_rejected, c.note == null ? "" : c.note));
                    row.result.setTextColor(Color.rgb(190, 30, 30));
                    break;
                default:
                    row.result.setText(R.string.state_new);
                    row.result.setTextColor(Color.GRAY);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Row extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView time;
            final TextView result;

            Row(View v) {
                super(v);
                title = v.findViewById(R.id.checkin_title);
                time = v.findViewById(R.id.checkin_time);
                result = v.findViewById(R.id.checkin_result);
            }
        }
    }
}
