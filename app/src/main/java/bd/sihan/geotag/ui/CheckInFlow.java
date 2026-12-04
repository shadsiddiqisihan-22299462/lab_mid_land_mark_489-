package bd.sihan.geotag.ui;

import androidx.fragment.app.Fragment;

import bd.sihan.geotag.R;
import bd.sihan.geotag.data.SpotRepository;
import bd.sihan.geotag.model.Spot;
import bd.sihan.geotag.util.GpsReader;

/** Visit flow shared by the map and the list: GPS fix -> save locally -> background sync. */
final class CheckInFlow {
    private CheckInFlow() {
    }

    static void start(Fragment host, Spot spot) {
        if (!GpsReader.hasPermission(host.requireContext())) {
            Feedback.problem(host.requireContext(), host.getString(R.string.need_location));
            ((HomeActivity) host.requireActivity()).askLocationPermission();
            return;
        }
        Feedback.note(host.requireActivity(), host.getString(R.string.getting_gps));
        GpsReader.read(host.requireContext(), location -> {
            if (!host.isAdded()) return;
            if (location == null) {
                Feedback.problem(host.requireContext(), host.getString(R.string.no_gps_fix));
                return;
            }
            SpotRepository.get(host.requireContext()).checkIn(spot, location.getLatitude(), location.getLongitude(),
                    error -> {
                        if (!host.isAdded()) return;
                        if (error == null) {
                            Feedback.note(host.requireActivity(), host.getString(R.string.checked_in, spot.title));
                        } else {
                            Feedback.problem(host.requireContext(), error);
                        }
                    });
        });
    }
}
