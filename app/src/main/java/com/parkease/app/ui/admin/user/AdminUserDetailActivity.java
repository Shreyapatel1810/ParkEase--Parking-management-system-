package com.parkease.app.ui.admin.user;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.parkease.app.R;
import com.parkease.app.adapters.AdminBookingAdapter;
import com.parkease.app.adapters.AdminLocationAdapter;
import com.parkease.app.adapters.SpaceItemDecoration;
import com.parkease.app.databinding.ActivityAdminUserDetailBinding;
import com.parkease.app.databinding.ItemProfileRowBinding;
import com.parkease.app.models.Booking;
import com.parkease.app.models.User;
import com.parkease.app.models.Vehicle;
import com.parkease.app.repository.AdminBookingRepository;
import com.parkease.app.repository.AdminUserRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.ui.admin.booking.AdminBookingDetailActivity;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FormatUtils;
import com.parkease.app.utils.ImageUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * STEP 16 – One customer for the admin: profile, booking stats, vehicles, booking list and
 * Disable / Enable account (with a required reason and a confirmation dialog).
 */
public class AdminUserDetailActivity extends BaseAdminActivity {

    public static Intent intent(@NonNull Context c, @NonNull String uid) {
        return new Intent(c, AdminUserDetailActivity.class).putExtra(Constants.EXTRA_USER_ID, uid);
    }

    private ActivityAdminUserDetailBinding binding;
    private AdminUserRepository repository;
    private AdminBookingAdapter bookingAdapter;
    private Subscription userSub = Subscription.EMPTY;
    private String uid;
    @Nullable private User user;
    private List<Booking> bookings = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        uid = getIntent().getStringExtra(Constants.EXTRA_USER_ID);
        if (uid == null) {
            finish();
            return;
        }
        binding = ActivityAdminUserDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminUserRepository(this);

        setupHeader(binding.header, getString(R.string.aud_title), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.content);
        label(binding.rowEmail, R.drawable.ic_email, R.string.field_email);
        label(binding.rowPhone, R.drawable.ic_phone, R.string.field_phone);
        binding.statBookings.tvLabel.setText(R.string.aud_bookings);
        binding.statCompleted.tvLabel.setText(R.string.aud_completed);
        binding.statSpent.tvLabel.setText(R.string.aud_spent);

        bookingAdapter = new AdminBookingAdapter(b -> startActivity(AdminBookingDetailActivity.intent(this, b.getId())));
        binding.rvBookings.setAdapter(bookingAdapter);
        binding.rvBookings.addItemDecoration(new SpaceItemDecoration(
                getResources().getDimensionPixelSize(R.dimen.card_gap), false));
        binding.stateView.showLoading();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        userSub = repository.observeUser(uid, new DataCallback<User>() {
            @Override
            public void onSuccess(User u) {
                user = u;
                if (u == null) {
                    binding.stateView.showEmpty(R.drawable.ic_profile, getString(R.string.au_empty_title), null, null, null);
                    return;
                }
                binding.stateView.hide();
                renderUser(u);
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.showError(message, v -> recreate());
            }
        });
        loadBookingsAndVehicles();
    }

    @Override
    protected void onStop() {
        userSub.cancel();
        super.onStop();
    }

    private void loadBookingsAndVehicles() {
        new AdminBookingRepository(this).loadForUser(uid, new DataCallback<List<Booking>>() {
            @Override
            public void onSuccess(List<Booking> list) {
                bookings = list;
                int completed = 0;
                for (Booking b : list) if (Constants.BOOKING_COMPLETED.equals(b.getStatus())) completed++;
                binding.statBookings.tvValue.setText(String.valueOf(list.size()));
                binding.statCompleted.tvValue.setText(String.valueOf(completed));
                binding.statSpent.tvValue.setText(FormatUtils.money(AdminUserRepository.totalPaid(list)));
                bookingAdapter.submitList(list);
                binding.tvNoBookings.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onError(@NonNull String message) {
                binding.tvNoBookings.setVisibility(View.VISIBLE);
                binding.tvNoBookings.setText(message);
            }
        });
        repository.loadVehicles(uid, new DataCallback<List<Vehicle>>() {
            @Override
            public void onSuccess(List<Vehicle> vehicles) {
                if (vehicles.isEmpty()) {
                    binding.tvVehicles.setText(R.string.aud_no_vehicles);
                    return;
                }
                StringBuilder sb = new StringBuilder();
                for (Vehicle v : vehicles) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(v.getDisplayNumber()).append(" · ").append(getString(v.getTypeLabel()));
                    if (v.getNickname() != null && !v.getNickname().isEmpty()) sb.append(" · ").append(v.getNickname());
                }
                binding.tvVehicles.setText(sb);
            }

            @Override
            public void onError(@NonNull String message) {
                binding.tvVehicles.setText(message);
            }
        });
    }

    private void renderUser(@NonNull User u) {
        ImageUtils.showAvatar(binding.imgPhoto, binding.tvInitials, u);
        binding.tvName.setText(u.getFullName());
        binding.tvJoined.setText(u.getCreatedAt() > 0 ? getString(R.string.aud_joined, FormatUtils.day(u.getCreatedAt())) : "");
        value(binding.rowEmail, u.getEmail());
        value(binding.rowPhone, u.getPhone() == null ? "—" : "+91 " + u.getPhone());

        if (u.isBlocked()) {
            AdminLocationAdapter.badge(binding.tvStatus, R.string.au_disabled_badge, R.color.slot_occupied, R.color.slot_occupied_bg);
            binding.tvDisabledInfo.setVisibility(View.VISIBLE);
            binding.tvDisabledInfo.setText(getString(R.string.aud_disabled_info,
                    u.getBlockedAt() > 0 ? FormatUtils.dateTime(u.getBlockedAt()) : "",
                    u.getBlockedReason() == null ? "—" : u.getBlockedReason()));
        } else {
            AdminLocationAdapter.badge(binding.tvStatus, R.string.au_active_badge, R.color.slot_available, R.color.slot_available_bg);
            binding.tvDisabledInfo.setVisibility(View.GONE);
        }

        // Admin accounts can't be disabled (also enforced by the database rules)
        binding.btnToggle.setVisibility(u.isAdmin() ? View.GONE : View.VISIBLE);
        binding.btnToggle.setText(u.isBlocked() ? R.string.aud_enable : R.string.aud_disable);
        binding.btnToggle.setOnClickListener(v -> {
            if (u.isBlocked()) confirmEnable(u);
            else confirmDisable(u);
        });
    }

    // ================================================================== disable / enable

    private void confirmDisable(@NonNull User u) {
        int upcoming = 0;
        long now = System.currentTimeMillis();
        for (Booking b : bookings) if (b.isConfirmed() && b.getEndTime() > now) upcoming++;

        TextInputLayout layout = new TextInputLayout(this);
        int pad = getResources().getDimensionPixelSize(R.dimen.screen_padding);
        layout.setPadding(pad, 0, pad, 0);
        layout.setHint(R.string.aud_disable_reason);
        layout.setCounterEnabled(true);
        layout.setCounterMaxLength(200);
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        layout.addView(input);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.aud_disable_title, u.getFirstName()))
                .setMessage(getString(R.string.aud_disable_msg, upcoming))
                .setView(layout)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.aud_disable_confirm, null)
                .create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = input.getText() == null ? "" : input.getText().toString().trim();
            if (reason.length() < 3 || reason.length() > 200) {
                layout.setError(getString(R.string.abd_err_reason));
                return;
            }
            dialog.dismiss();
            setDisabled(u, true, reason);
        }));
        dialog.show();
    }

    private void confirmEnable(@NonNull User u) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.aud_enable_title, u.getFirstName()))
                .setMessage(R.string.aud_enable_msg)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.aud_enable_confirm, (d, w) -> setDisabled(u, false, null))
                .show();
    }

    private void setDisabled(@NonNull User u, boolean disabled, @Nullable String reason) {
        binding.loading.show();
        repository.setDisabled(u, disabled, reason, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void data) {
                binding.loading.hide();
                showMessage(disabled ? R.string.aud_disabled : R.string.aud_enabled);
            }

            @Override
            public void onError(@NonNull String message) {
                binding.loading.hide();
                showMessage(message);
            }
        });
    }

    // ================================================================== helpers

    private static void label(@NonNull ItemProfileRowBinding row, @DrawableRes int icon, @StringRes int text) {
        row.imgIcon.setImageResource(icon);
        row.tvLabel.setText(text);
    }

    private static void value(@NonNull ItemProfileRowBinding row, @Nullable String text) {
        row.tvValue.setText(text == null ? "—" : text);
    }
}
