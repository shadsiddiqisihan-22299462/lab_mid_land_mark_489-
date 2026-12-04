package bd.sihan.geotag.ui;

import android.app.Activity;
import android.content.Context;
import android.view.View;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import bd.sihan.geotag.R;

/** Success messages as a Snackbar above the bottom bar; problems as a dialog. */
final class Feedback {
    private Feedback() {
    }

    static void note(Activity activity, String message) {
        View host = activity.findViewById(R.id.panel_host);
        if (host == null) return;
        Snackbar bar = Snackbar.make(host, message, Snackbar.LENGTH_LONG);
        View tabs = activity.findViewById(R.id.bottom_tabs);
        if (tabs != null) bar.setAnchorView(tabs);
        bar.show();
    }

    static void problem(Context context, String message) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.problem_title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
