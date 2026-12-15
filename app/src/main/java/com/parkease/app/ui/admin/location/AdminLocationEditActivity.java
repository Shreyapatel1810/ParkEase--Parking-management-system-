package com.parkease.app.ui.admin.location;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.parkease.app.R;
import com.parkease.app.databinding.ActivityAdminLocationEditBinding;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.repository.AdminLocationRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.LocationRepository;
import com.parkease.app.repository.SlotRepository;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.ui.admin.slot.AdminSlotsActivity;
import com.parkease.app.utils.Constants;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * STEP 16 – Add, view and edit a parking location (admin only).
 * Edit mode also shows live slot counts with "Manage slots", and "Delete location".
 */
public class AdminLocationEditActivity extends BaseAdminActivity {

    /** Facilities the admin can tick. */
    private static final List<String> AMENITIES = Arrays.asList(Constants.AMENITY_EV, Constants.AMENITY_COVERED,
            Constants.AMENITY_CCTV, "Security Guard", "Wheelchair Access", "Washroom");

    public static Intent addIntent(@NonNull Context c) {
        return new Intent(c, AdminLocationEditActivity.class);
    }

    public static Intent editIntent(@NonNull Context c, @NonNull String locationId) {
        return new Intent(c, AdminLocationEditActivity.class).putExtra(Constants.EXTRA_LOCATION_ID, locationId);
    }

    private ActivityAdminLocationEditBinding binding;
    private AdminLocationRepository repository;
    private Subscription locationSub = Subscription.EMPTY;
    private Subscription slotsSub = Subscription.EMPTY;
    @Nullable private String locationId;
    @Nullable private ParkingLocation location;   // null while adding
    private boolean filled;
    private boolean dirty;
    private String openTime = "06:00";
    private String closeTime = "23:00";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminLocationEditBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminLocationRepository(this);
        locationId = getIntent().getStringExtra(Constants.EXTRA_LOCATION_ID);
        boolean adding = locationId == null;

        setupHeader(binding.header, getString(adding ? R.string.ale_add_title : R.string.ale_edit_title), null, adding);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.content);

        for (String a : AMENITIES) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, binding.chipsAmenities, false);
            chip.setText(a);
            chip.setTag(a);
            chip.setOnCheckedChangeListener((c, checked) -> markDirty());
            binding.chipsAmenities.addView(chip);
        }
        binding.btnOpen.setOnClickListener(v -> pickTime(true));
        binding.btnClose.setOnClickListener(v -> pickTime(false));
        binding.btnSave.setOnClickListener(v -> save());
        binding.switchActive.setOnCheckedChangeListener((s, c) -> markDirty());
        for (EditText e : new EditText[]{binding.etCode, binding.etName, binding.etAddress, binding.etCity,
                binding.etLat, binding.etLng, binding.etCarRate, binding.etBikeRate, binding.etImage}) {
            e.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { markDirty(); }
            });
        }

        // Ask before throwing away unsaved changes
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!dirty) {
                    finish();
                    return;
                }
                new MaterialAlertDialogBuilder(AdminLocationEditActivity.this)
                        .setTitle(R.string.ale_discard_title)
                        .setNegativeButton(R.string.ale_keep_editing, null)
                        .setPositiveButton(R.string.ale_discard, (d, w) -> finish())
                        .show();
            }
        });

        if (adding) {
            binding.etCity.setText("Ahmedabad");
            binding.etCarRate.setText("40");
            binding.etBikeRate.setText("15");
            showTimes();
            filled = true;
        } else {
            binding.tilCode.setEnabled(false);       // the code is part of every slot ID
            binding.tilCode.setHelperText(null);
            binding.statsCard.setVisibility(View.VISIBLE);
            binding.btnDelete.setVisibility(View.VISIBLE);
            binding.btnSlots.setOnClickListener(v -> startActivity(AdminSlotsActivity.intent(this, locationId)));
            binding.btnDelete.setOnClickListener(v -> {
                if (location != null) {
                    AdminLocationsActivity.confirmDelete(this, repository, location, () -> {
                        showMessage(R.string.ale_deleted);
                        finish();
                    }, this::showMessage);
                }
            });
            binding.stateView.setVisibility(View.VISIBLE);
            binding.stateView.showLoading();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null || locationId == null) return;
        locationSub = new LocationRepository(this).observeLocation(locationId, new DataCallback<ParkingLocation>() {
            @Override
            public void onSuccess(ParkingLocation l) {
                if (l == null) {           // deleted (maybe by another admin)
                    finish();
                    return;
                }
                location = l;
                binding.stateView.hide();
                if (!filled) fill(l);
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.showError(message, v -> recreate());
            }
        });
        slotsSub = new SlotRepository(this).observeSlots(locationId, new DataCallback<List<ParkingSlot>>() {
            @Override
            public void onSuccess(List<ParkingSlot> slots) {
                int maintenance = 0;
                for (ParkingSlot s : slots) if (s.isMaintenance()) maintenance++;
                binding.tvStats.setText(getString(R.string.ale_stats, slots.size(),
                        AdminLocationRepository.countAvailable(slots), maintenance));
            }

            @Override
            public void onError(@NonNull String message) { }
        });
    }

    @Override
    protected void onStop() {
        locationSub.cancel();
        slotsSub.cancel();
        super.onStop();
    }

    private void fill(@NonNull ParkingLocation l) {
        binding.etCode.setText(l.getCode());
        binding.etName.setText(l.getName());
        binding.etAddress.setText(l.getAddress());
        binding.etCity.setText(l.getCity());
        binding.etLat.setText(l.getLatitude() == 0 ? "" : String.valueOf(l.getLatitude()));
        binding.etLng.setText(l.getLongitude() == 0 ? "" : String.valueOf(l.getLongitude()));
        binding.etCarRate.setText(String.valueOf((int) l.getCarRatePerHour()));
        binding.etBikeRate.setText(String.valueOf((int) l.getBikeRatePerHour()));
        binding.etImage.setText(l.getImageUrl());
        binding.switchActive.setChecked(l.isActive());
        if (l.getOpenTime() != null) openTime = l.getOpenTime();
        if (l.getCloseTime() != null) closeTime = l.getCloseTime();
        showTimes();
        for (int i = 0; i < binding.chipsAmenities.getChildCount(); i++) {
            Chip chip = (Chip) binding.chipsAmenities.getChildAt(i);
            chip.setChecked(l.getAmenities() != null && l.getAmenities().contains((String) chip.getTag()));
        }
        filled = true;
        dirty = false;
    }

    private void markDirty() {
        if (filled) dirty = true;
    }

    private void showTimes() {
        binding.btnOpen.setText(openTime);
        binding.btnClose.setText(closeTime);
    }

    private void pickTime(boolean open) {
        LocalTime t;
        try {
            t = LocalTime.parse(open ? openTime : closeTime);
        } catch (Exception e) {
            t = LocalTime.of(open ? 6 : 23, 0);
        }
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(t.getHour())
                .setMinute(t.getMinute())
                .setTitleText(open ? R.string.ale_open : R.string.ale_close)
                .build();
        picker.addOnPositiveButtonClickListener(v -> {
            String value = String.format(Locale.US, "%02d:%02d", picker.getHour(), picker.getMinute());
            if (open) openTime = value;
            else closeTime = value;
            showTimes();
            markDirty();
        });
        picker.show(getSupportFragmentManager(), "time");
    }

    // ================================================================== save

    private void save() {
        hideKeyboard();
        String code = text(binding.etCode).toUpperCase(Locale.ROOT);
        String name = text(binding.etName);
        String address = text(binding.etAddress);
        String city = text(binding.etCity);
        String image = text(binding.etImage);
        boolean ok = true;

        if (location == null) ok &= check(binding.tilCode, AdminLocationRepository.validateCode(code) == 0, R.string.ale_err_code);
        ok &= check(binding.tilName, name.length() >= 3 && name.length() <= 80, R.string.ale_err_name);
        ok &= check(binding.tilAddress, address.length() >= 5, R.string.ale_err_address);
        ok &= check(binding.tilCity, city.length() >= 2, R.string.ale_err_city);
        Double lat = parse(text(binding.etLat), true);
        Double lng = parse(text(binding.etLng), true);
        ok &= check(binding.tilLat, lat != null && lat >= -90 && lat <= 90, R.string.ale_err_coordinate);
        ok &= check(binding.tilLng, lng != null && lng >= -180 && lng <= 180, R.string.ale_err_coordinate);
        Double car = parse(text(binding.etCarRate), false);
        Double bike = parse(text(binding.etBikeRate), false);
        ok &= check(binding.tilCarRate, car != null && car >= 0 && car <= 1000, R.string.ale_err_rate);
        ok &= check(binding.tilBikeRate, bike != null && bike >= 0 && bike <= 1000, R.string.ale_err_rate);
        if (ok && car == 0 && bike == 0) ok = check(binding.tilCarRate, false, R.string.ale_err_no_rate);
        ok &= check(binding.tilImage, image.isEmpty() || image.startsWith("https://"), R.string.ale_err_url);
        if (!ok) return;
        if (!LocalTime.parse(openTime).isBefore(LocalTime.parse(closeTime))) {
            showMessage(R.string.time_err_hours);
            return;
        }

        List<String> amenities = new ArrayList<>();
        for (int i = 0; i < binding.chipsAmenities.getChildCount(); i++) {
            Chip chip = (Chip) binding.chipsAmenities.getChildAt(i);
            if (chip.isChecked()) amenities.add((String) chip.getTag());
        }
        Map<String, Object> fields = new HashMap<>();
        if (location == null) fields.put("code", code);
        fields.put("name", name);
        fields.put("address", address);
        fields.put("city", city);
        fields.put("latitude", lat);
        fields.put("longitude", lng);
        fields.put("carRatePerHour", car);
        fields.put("bikeRatePerHour", bike);
        fields.put("openTime", openTime);
        fields.put("closeTime", closeTime);
        fields.put("amenities", amenities);
        fields.put("imageUrl", image.isEmpty() ? null : image);
        fields.put("active", binding.switchActive.isChecked());

        binding.loading.show();
        repository.save(location, fields, new DataCallback<String>() {
            @Override
            public void onSuccess(String id) {
                binding.loading.hide();
                dirty = false;
                showMessage(R.string.ale_saved);
                if (location == null) {
                    // New place → straight to adding its slots
                    startActivity(AdminSlotsActivity.intent(AdminLocationEditActivity.this, id));
                }
                finish();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.loading.hide();
                if (message.equals(getString(R.string.ale_err_code_taken))) binding.tilCode.setError(message);
                else showMessage(message);
            }
        });
    }

    private static boolean check(@NonNull TextInputLayout til, boolean valid, int error) {
        til.setError(valid ? null : til.getContext().getString(error));
        return valid;
    }

    @Nullable
    private static Double parse(@NonNull String s, boolean allowEmptyAsZero) {
        if (TextUtils.isEmpty(s)) return allowEmptyAsZero ? 0d : null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @NonNull
    private static String text(@NonNull EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
