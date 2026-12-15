package com.parkease.app.ui.admin.scan;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;

import com.parkease.app.R;
import com.parkease.app.adapters.AdminActivityAdapter;
import com.parkease.app.adapters.AdminBookingAdapter;
import com.parkease.app.adapters.SpaceItemDecoration;
import com.parkease.app.databinding.ActivityAdminListBinding;
import com.parkease.app.models.AdminActivity;
import com.parkease.app.models.Booking;
import com.parkease.app.repository.AdminBookingRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.GateRepository;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.ui.admin.booking.AdminBookingDetailActivity;
import com.parkease.app.utils.Constants;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STEP 17 – Entry & exit management (admin / gate staff):
 *  - "Parked now": every vehicle inside (status ACTIVE), overdue ones first. Tap one to open
 *    the ticket check and record its exit with the final bill (e.g. when the customer's phone
 *    is flat – find the booking by vehicle number).
 *  - "Parking log": the latest entries and exits saved in Firebase (entryExitLogs).
 *  - "Scan ticket" button for the normal QR flow.
 */
public class GateActivity extends BaseAdminActivity {

    private static final String PARKED = "parked", LOG = "log";
    private static final int LOG_LIMIT = 100;

    private ActivityAdminListBinding binding;
    private AdminBookingAdapter parkedAdapter;
    private AdminActivityAdapter logAdapter;
    private Subscription bookingsSub = Subscription.EMPTY;
    private Subscription logSub = Subscription.EMPTY;
    private List<Booking> parked = new ArrayList<>();
    private List<AdminActivity> logs = new ArrayList<>();
    private boolean parkedLoaded, logsLoaded;
    private String tab = PARKED;
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupHeader(binding.header, getString(R.string.gate_title), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.recycler);
        binding.searchBar.setHint(getString(R.string.gate_search_hint));
        binding.searchBar.setOnQueryChangeListener(q -> {
            query = q;
            render();
        });
        setupFilterChips(binding.chips, new String[]{PARKED, LOG},
                new int[]{R.string.gate_filter_parked, R.string.gate_filter_log}, key -> {
                    tab = key;
                    render();
                });

        // Tap a parked vehicle → ticket check by booking code → record exit with the bill
        parkedAdapter = new AdminBookingAdapter(b -> startActivity(
                VerifyTicketActivity.forCode(this, String.valueOf(b.getBookingCode()))));
        logAdapter = new AdminActivityAdapter(a -> {
            if (a.bookingId != null) startActivity(AdminBookingDetailActivity.intent(this, a.bookingId));
        });
        binding.recycler.addItemDecoration(new SpaceItemDecoration(
                getResources().getDimensionPixelSize(R.dimen.card_gap), false));

        binding.fabAdd.setVisibility(View.VISIBLE);
        binding.fabAdd.setText(R.string.nav_admin_scan);
        binding.fabAdd.setIconResource(R.drawable.ic_qr_scan);
        binding.fabAdd.setOnClickListener(v -> startActivity(new Intent(this, ScanTicketActivity.class)));
        binding.stateView.showLoading();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        bookingsSub = new AdminBookingRepository(this).observeAll(new DataCallback<List<Booking>>() {
            @Override
            public void onSuccess(List<Booking> all) {
                List<Booking> inside = new ArrayList<>();
                for (Booking b : all) if (b.isActive()) inside.add(b);
                inside.sort((a, b) -> Long.compare(a.getEndTime(), b.getEndTime()));   // overdue first
                parked = inside;
                parkedLoaded = true;
                binding.header.tvHeaderSubtitle.setVisibility(View.VISIBLE);
                binding.header.tvHeaderSubtitle.setText(getString(R.string.gate_subtitle, inside.size()));
                render();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.showError(message, v -> recreate());
            }
        });
        logSub = new GateRepository(this).observeLogs(LOG_LIMIT, new DataCallback<List<AdminActivity>>() {
            @Override
            public void onSuccess(List<AdminActivity> list) {
                logs = list;
                logsLoaded = true;
                render();
            }

            @Override
            public void onError(@NonNull String message) {
                logsLoaded = true;
                if (LOG.equals(tab)) binding.stateView.showError(message, v -> recreate());
            }
        });
    }

    @Override
    protected void onStop() {
        bookingsSub.cancel();
        logSub.cancel();
        super.onStop();
    }

    private void render() {
        String q = query.trim().toLowerCase(Locale.ROOT);
        String compact = q.replaceAll("[^a-z0-9]", "");
        if (PARKED.equals(tab)) {
            if (binding.recycler.getAdapter() != parkedAdapter) binding.recycler.setAdapter(parkedAdapter);
            if (!parkedLoaded) return;
            List<Booking> list = AdminBookingRepository.filter(parked, Constants.BOOKING_ACTIVE, query);
            parkedAdapter.submitList(list);
            empty(list.isEmpty(), R.string.gate_empty_parked, R.string.gate_empty_parked_msg);
        } else {
            if (binding.recycler.getAdapter() != logAdapter) binding.recycler.setAdapter(logAdapter);
            if (!logsLoaded) return;
            List<AdminActivity> list = new ArrayList<>();
            for (AdminActivity a : logs) {
                String text = (a.title + " " + a.detail).toLowerCase(Locale.ROOT);
                if (q.isEmpty() || text.contains(q) || (!compact.isEmpty() && text.replaceAll("[^a-z0-9]", "").contains(compact))) {
                    list.add(a);
                }
            }
            logAdapter.submitList(list);
            empty(list.isEmpty(), R.string.gate_empty_log, R.string.gate_empty_log_msg);
        }
    }

    private void empty(boolean isEmpty, int title, int message) {
        if (!isEmpty) {
            binding.stateView.hide();
            return;
        }
        binding.stateView.showEmpty(query.isEmpty() ? R.drawable.ic_car : R.drawable.ic_search,
                getString(title), query.isEmpty() ? getString(message) : getString(R.string.ab_empty_search), null, null);
    }
}
