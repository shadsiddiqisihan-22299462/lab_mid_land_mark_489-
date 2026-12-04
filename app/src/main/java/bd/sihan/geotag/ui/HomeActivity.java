package bd.sihan.geotag.ui;

import android.Manifest;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import bd.sihan.geotag.R;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.util.GpsReader;

/** Single activity. The bottom bar shows/hides four panels, so each keeps its state. */
public class HomeActivity extends AppCompatActivity {
    private static final String[] TAGS = {"map", "list", "history", "add"};

    private final ActivityResultLauncher<String[]> locationRequest = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), granted -> { });

    private MaterialToolbar toolbar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        // Android 15+ draws behind the system bars; pad the layout (and lift it above the keyboard).
        View root = findViewById(R.id.home_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        toolbar = findViewById(R.id.toolbar);
        BottomNavigationView tabs = findViewById(R.id.bottom_tabs);
        tabs.setOnItemSelectedListener(item -> {
            open(item.getItemId());
            return true;
        });

        if (savedInstanceState == null) {
            open(R.id.tab_map);
            SpotRepository.get(this).refresh(error -> {
                if (error != null) Feedback.note(this, error);
            });
        } else {
            toolbar.setTitle(titleFor(tabs.getSelectedItemId()));
        }

        if (!GpsReader.hasPermission(this)) askLocationPermission();
    }

    void askLocationPermission() {
        locationRequest.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
    }

    private void open(int tabId) {
        String tag = tagFor(tabId);
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();
        for (String t : TAGS) {
            Fragment f = fm.findFragmentByTag(t);
            if (f != null && !t.equals(tag)) tx.hide(f);
        }
        Fragment target = fm.findFragmentByTag(tag);
        if (target == null) tx.add(R.id.panel_host, create(tag), tag);
        else tx.show(target);
        tx.commit();
        toolbar.setTitle(titleFor(tabId));
    }

    // Resource ids are not compile-time constants, so if/else instead of switch.
    private static String tagFor(int tabId) {
        if (tabId == R.id.tab_list) return "list";
        if (tabId == R.id.tab_history) return "history";
        if (tabId == R.id.tab_add) return "add";
        return "map";
    }

    private String titleFor(int tabId) {
        if (tabId == R.id.tab_list) return getString(R.string.title_list);
        if (tabId == R.id.tab_history) return getString(R.string.title_history);
        if (tabId == R.id.tab_add) return getString(R.string.title_add);
        return getString(R.string.title_map);
    }

    private static Fragment create(String tag) {
        switch (tag) {
            case "list": return new ListPanel();
            case "history": return new HistoryPanel();
            case "add": return new AddPanel();
            default: return new MapPanel();
        }
    }
}
