package com.parkease.app.ui.admin.booking;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;

import com.parkease.app.R;
import com.parkease.app.adapters.AdminBookingAdapter;
import com.parkease.app.adapters.SpaceItemDecoration;
import com.parkease.app.databinding.ActivityAdminListBinding;
import com.parkease.app.models.Booking;
import com.parkease.app.repository.AdminBookingRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.utils.Constants;

import java.util.ArrayList;
import java.util.List;

/**
 * STEP 16 – Manage bookings: every customer's bookings (live), search by code / customer /
 * vehicle / place, filter by status, tap for details and authorised cancellation.
 */
public class AdminBookingsActivity extends BaseAdminActivity {

    private static final String[] FILTERS = {AdminBookingRepository.FILTER_ALL, Constants.BOOKING_PENDING_PAYMENT,
            Constants.BOOKING_CONFIRMED, Constants.BOOKING_ACTIVE, Constants.BOOKING_COMPLETED,
            Constants.BOOKING_CANCELLED, Constants.BOOKING_EXPIRED};
    private static final int[] LABELS = {R.string.ab_filter_all, R.string.ab_filter_pending,
            R.string.ab_filter_confirmed, R.string.ab_filter_active, R.string.ab_filter_completed,
            R.string.ab_filter_cancelled, R.string.ab_filter_expired};

    private ActivityAdminListBinding binding;
    private AdminBookingRepository repository;
    private AdminBookingAdapter adapter;
    private Subscription subscription = Subscription.EMPTY;
    private List<Booking> all = new ArrayList<>();
    private String status = AdminBookingRepository.FILTER_ALL;
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminBookingRepository(this);

        setupHeader(binding.header, getString(R.string.ab_title), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.recycler);
        binding.searchBar.setHint(getString(R.string.ab_search_hint));
        binding.searchBar.setOnQueryChangeListener(q -> {
            query = q;
            render();
        });
        setupFilterChips(binding.chips, FILTERS, LABELS, key -> {
            status = key;
            render();
        });

        adapter = new AdminBookingAdapter(b -> startActivity(AdminBookingDetailActivity.intent(this, b.getId())));
        binding.recycler.setAdapter(adapter);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(
                getResources().getDimensionPixelSize(R.dimen.card_gap), false));
        binding.stateView.showLoading();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        subscription = repository.observeAll(new DataCallback<List<Booking>>() {
            @Override
            public void onSuccess(List<Booking> data) {
                all = data;
                binding.header.tvHeaderSubtitle.setVisibility(View.VISIBLE);
                binding.header.tvHeaderSubtitle.setText(getString(R.string.ab_subtitle, data.size()));
                render();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.showError(message, v -> recreate());
            }
        });
    }

    @Override
    protected void onStop() {
        subscription.cancel();
        super.onStop();
    }

    private void render() {
        List<Booking> list = AdminBookingRepository.filter(all, status, query);
        adapter.submitList(list);
        if (!list.isEmpty()) {
            binding.stateView.hide();
        } else if (all.isEmpty()) {
            binding.stateView.showEmpty(R.drawable.ic_bookings, getString(R.string.ab_empty_title),
                    getString(R.string.ab_empty_msg), null, null);
        } else {
            binding.stateView.showEmpty(R.drawable.ic_search, getString(R.string.ab_empty_title),
                    getString(R.string.ab_empty_search), null, null);
        }
    }
}
