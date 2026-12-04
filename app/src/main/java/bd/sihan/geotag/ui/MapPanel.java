package bd.sihan.geotag.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

import bd.sihan.geotag.R;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.model.Spot;

/** Map tab: a Leaflet map (assets/map.html) in a WebView; pins call back into Java when tapped. */
public class MapPanel extends Fragment implements SpotRepository.Listener {
    private WebView web;
    private boolean pageReady;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.panel_map, container, false);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        web = view.findViewById(R.id.map_web);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(), "GeoTagBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                pageReady = true;
                pushSpots();
            }
        });
        web.loadUrl("file:///android_asset/map.html");
        view.findViewById(R.id.map_recenter).setOnClickListener(v -> web.evaluateJavascript("recenter()", null));
    }

    @Override
    public void onStart() {
        super.onStart();
        SpotRepository.get(requireContext()).addListener(this);
        pushSpots();
    }

    @Override
    public void onStop() {
        SpotRepository.get(requireContext()).removeListener(this);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        pageReady = false;
        if (web != null) web.destroy();
        web = null;
        super.onDestroyView();
    }

    @Override
    public void onRepositoryChanged() {
        pushSpots();
    }

    private void pushSpots() {
        if (!pageReady || web == null) return;
        JSONArray list = new JSONArray();
        try {
            for (Spot s : SpotRepository.get(requireContext()).spots()) {
                list.put(new JSONObject().put("id", s.id).put("lat", s.lat).put("lon", s.lon).put("score", s.score));
            }
        } catch (JSONException ignored) {
            return;
        }
        web.evaluateJavascript("showSpots(" + list + ")", null);
    }

    private void showDetails(int spotId) {
        if (!isAdded()) return;
        SpotRepository repo = SpotRepository.get(requireContext());
        Spot spot = null;
        for (Spot s : repo.spots()) if (s.id == spotId) spot = s;
        if (spot == null) return;

        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View v = getLayoutInflater().inflate(R.layout.sheet_spot, null, false);
        ((TextView) v.findViewById(R.id.sheet_title)).setText(spot.title);
        TextView score = v.findViewById(R.id.sheet_score);
        score.setText(getString(R.string.score_value, ScoreColors.format(spot.score)));
        score.setBackground(ScoreColors.pill(repo.rankOf(spot.score)));
        String meta = String.format(Locale.US, "%.4f, %.4f  •  %d check-ins", spot.lat, spot.lon, spot.visitCount);
        if (spot.avgDistance != null) meta += String.format(Locale.US, "\nAverage visitor distance: %s",
                HistoryPanel.formatDistance(spot.avgDistance));
        ((TextView) v.findViewById(R.id.sheet_meta)).setText(meta);
        Glide.with(this).load(spot.imageUrl()).placeholder(android.R.drawable.ic_menu_gallery)
                .error(android.R.drawable.ic_menu_report_image).centerCrop()
                .into((ImageView) v.findViewById(R.id.sheet_photo));
        Spot chosen = spot;
        v.findViewById(R.id.sheet_checkin).setOnClickListener(b -> {
            sheet.dismiss();
            CheckInFlow.start(this, chosen);
        });
        sheet.setContentView(v);
        sheet.show();
    }

    /** Methods called from JavaScript run on a WebView thread, so hop to the UI thread. */
    private class Bridge {
        @JavascriptInterface
        public void openSpot(int id) {
            Activity activity = getActivity();
            if (activity != null) activity.runOnUiThread(() -> showDetails(id));
        }
    }
}
