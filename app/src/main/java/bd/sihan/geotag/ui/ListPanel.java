package bd.sihan.geotag.ui;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import bd.sihan.geotag.R;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.model.Spot;

/** Landmarks tab: cards with photo/title/score, sort chips, minimum-score box, pull to refresh. */
public class ListPanel extends Fragment implements SpotRepository.Listener {
    private final SpotCards cards = new SpotCards();
    private SwipeRefreshLayout refresher;
    private TextView offlineBanner;
    private TextView emptyText;
    private EditText minBox;
    private ChipGroup sortChips;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.panel_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        refresher = view.findViewById(R.id.list_refresh);
        offlineBanner = view.findViewById(R.id.list_offline);
        emptyText = view.findViewById(R.id.list_empty);
        minBox = view.findViewById(R.id.list_min);
        sortChips = view.findViewById(R.id.list_sort);

        RecyclerView recycler = view.findViewById(R.id.list_items);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(cards);

        refresher.setOnRefreshListener(() -> SpotRepository.get(requireContext()).refresh(error -> {
            if (!isAdded()) return;
            refresher.setRefreshing(false);
            if (error != null) Feedback.note(requireActivity(), error);
        }));
        sortChips.setOnCheckedStateChangeListener((group, ids) -> render());
        minBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { render(); }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        SpotRepository.get(requireContext()).addListener(this);
        render();
    }

    @Override
    public void onStop() {
        SpotRepository.get(requireContext()).removeListener(this);
        super.onStop();
    }

    @Override
    public void onRepositoryChanged() {
        render();
    }

    private void render() {
        if (getView() == null) return;
        SpotRepository repo = SpotRepository.get(requireContext());

        // Empty or unparsable box = no filter (scores can be hugely negative, so no fixed default fits).
        double minimum = Double.NEGATIVE_INFINITY;
        try {
            minimum = Double.parseDouble(String.valueOf(minBox.getText()).trim());
        } catch (NumberFormatException ignored) {
        }

        List<Spot> shown = new ArrayList<>();
        for (Spot s : repo.spots()) if (s.score >= minimum) shown.add(s);
        int checked = sortChips.getCheckedChipId();
        if (checked == R.id.sort_low) shown.sort(Comparator.comparingDouble(s -> s.score));
        else if (checked == R.id.sort_name) shown.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        else shown.sort((a, b) -> Double.compare(b.score, a.score));

        cards.show(shown, repo);
        offlineBanner.setVisibility(repo.isOffline() ? View.VISIBLE : View.GONE);
        emptyText.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private class SpotCards extends RecyclerView.Adapter<SpotCards.Card> {
        private List<Spot> items = new ArrayList<>();
        private SpotRepository repo;

        @SuppressLint("NotifyDataSetChanged")
        void show(List<Spot> list, SpotRepository repo) {
            this.items = list;
            this.repo = repo;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Card onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Card(LayoutInflater.from(parent.getContext()).inflate(R.layout.row_spot, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Card card, int position) {
            Spot s = items.get(position);
            card.title.setText(s.title);
            card.score.setText(ScoreColors.format(s.score));
            card.score.setBackground(ScoreColors.pill(repo.rankOf(s.score)));
            card.visits.setText(getString(R.string.visit_count, s.visitCount));
            Glide.with(card.photo).load(s.imageUrl()).placeholder(android.R.drawable.ic_menu_gallery)
                    .error(android.R.drawable.ic_menu_report_image).centerCrop().into(card.photo);
            card.checkIn.setOnClickListener(v -> CheckInFlow.start(ListPanel.this, s));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Card extends RecyclerView.ViewHolder {
            final ImageView photo;
            final TextView title;
            final TextView score;
            final TextView visits;
            final Button checkIn;

            Card(View v) {
                super(v);
                photo = v.findViewById(R.id.spot_photo);
                title = v.findViewById(R.id.spot_title);
                score = v.findViewById(R.id.spot_score);
                visits = v.findViewById(R.id.spot_visits);
                checkIn = v.findViewById(R.id.spot_checkin);
            }
        }
    }
}
