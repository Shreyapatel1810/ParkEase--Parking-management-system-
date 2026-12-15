package com.parkease.app.ui.admin.slot;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.parkease.app.R;
import com.parkease.app.adapters.SlotGridAdapter;
import com.parkease.app.databinding.ActivityAdminSlotsBinding;
import com.parkease.app.databinding.DialogAdminAddSlotsBinding;
import com.parkease.app.databinding.DialogAdminSlotBinding;
import com.parkease.app.databinding.ItemAdminStatBinding;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.repository.AdminLocationRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.LocationRepository;
import com.parkease.app.repository.SlotRepository;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.ui.components.ParkingSlotView;
import com.parkease.app.utils.Constants;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * STEP 16 – Manage one location's slots (admin only):
 *  - availability counts (total / free / reserved / occupied / maintenance), live
 *  - grid by floor and zone (same colours as the customer screen)
 *  - tap a slot → edit label, vehicle type, price, maintenance on/off, or delete it
 *  - "Add slots" → add N slots to a floor + zone
 */
public class AdminSlotsActivity extends BaseAdminActivity implements SlotGridAdapter.Listener {

    private static final String ALL_FLOORS = "*";

    public static Intent intent(@NonNull Context c, @NonNull String locationId) {
        return new Intent(c, AdminSlotsActivity.class).putExtra(Constants.EXTRA_LOCATION_ID, locationId);
    }

    private ActivityAdminSlotsBinding binding;
    private AdminLocationRepository repository;
    private SlotGridAdapter adapter;
    private Subscription locationSub = Subscription.EMPTY;
    private Subscription slotsSub = Subscription.EMPTY;
    private String locationId;
    @Nullable private ParkingLocation location;
    private List<ParkingSlot> slots = new ArrayList<>();
    private String floorFilter = ALL_FLOORS;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        locationId = getIntent().getStringExtra(Constants.EXTRA_LOCATION_ID);
        if (locationId == null) {
            finish();
            return;
        }
        binding = ActivityAdminSlotsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminLocationRepository(this);

        setupHeader(binding.header, getString(R.string.as_title, "…"), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.rvSlots);
        label(binding.statTotal, R.string.as_total);
        label(binding.statFree, R.string.as_available);
        label(binding.statReserved, R.string.as_reserved);
        label(binding.statOccupied, R.string.as_occupied);
        label(binding.statMaintenance, R.string.as_maintenance);

        adapter = new SlotGridAdapter(this);
        int columns = getResources().getInteger(R.integer.slot_grid_columns);
        GridLayoutManager glm = new GridLayoutManager(this, columns);
        glm.setSpanSizeLookup(adapter.spanSizeLookup(columns));
        binding.rvSlots.setLayoutManager(glm);
        binding.rvSlots.setAdapter(adapter);
        binding.fabAdd.setOnClickListener(v -> showAddSlots());
        binding.stateView.showLoading();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        locationSub = new LocationRepository(this).observeLocation(locationId, new DataCallback<ParkingLocation>() {
            @Override
            public void onSuccess(ParkingLocation l) {
                if (l == null) {
                    finish();
                    return;
                }
                location = l;
                binding.header.tvHeaderTitle.setText(getString(R.string.as_title, l.getName()));
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.showError(message, v -> recreate());
            }
        });
        slotsSub = new SlotRepository(this).observeSlots(locationId, new DataCallback<List<ParkingSlot>>() {
            @Override
            public void onSuccess(List<ParkingSlot> data) {
                slots = data;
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
        locationSub.cancel();
        slotsSub.cancel();
        super.onStop();
    }

    // ================================================================== screen

    private void render() {
        int free = 0, reserved = 0, occupied = 0, maintenance = 0;
        for (ParkingSlot s : slots) {
            switch (String.valueOf(s.getStatus())) {
                case Constants.SLOT_RESERVED: reserved++; break;
                case Constants.SLOT_OCCUPIED: occupied++; break;
                case Constants.SLOT_MAINTENANCE: maintenance++; break;
                default: free++; break;
            }
        }
        binding.statTotal.tvValue.setText(String.valueOf(slots.size()));
        binding.statFree.tvValue.setText(String.valueOf(free));
        binding.statReserved.tvValue.setText(String.valueOf(reserved));
        binding.statOccupied.tvValue.setText(String.valueOf(occupied));
        binding.statMaintenance.tvValue.setText(String.valueOf(maintenance));

        // Group by floor, then zone (TreeMap keeps them in order)
        Map<String, Map<String, List<ParkingSlot>>> byFloor = new TreeMap<>((a, b) ->
                "G".equals(a) ? ("G".equals(b) ? 0 : -1) : "G".equals(b) ? 1 : a.compareTo(b));
        for (ParkingSlot s : slots) {
            String floor = s.getFloor() == null ? "G" : s.getFloor();
            String zone = s.getZone() == null ? "?" : s.getZone();
            byFloor.computeIfAbsent(floor, k -> new TreeMap<>()).computeIfAbsent(zone, k -> new ArrayList<>()).add(s);
        }
        buildFloorChips(new ArrayList<>(byFloor.keySet()));

        List<SlotGridAdapter.Item> items = new ArrayList<>();
        for (Map.Entry<String, Map<String, List<ParkingSlot>>> f : byFloor.entrySet()) {
            if (!ALL_FLOORS.equals(floorFilter) && !floorFilter.equals(f.getKey())) continue;
            for (Map.Entry<String, List<ParkingSlot>> z : f.getValue().entrySet()) {
                int zoneFree = AdminLocationRepository.countAvailable(z.getValue());
                String floorLabel = z.getValue().get(0).getFloorLabel();
                items.add(SlotGridAdapter.Item.header(floorLabel + " · "
                        + getString(R.string.slots_zone_header, z.getKey(), zoneFree)));
                for (ParkingSlot s : z.getValue()) items.add(SlotGridAdapter.Item.slot(s, statusOf(s)));
            }
        }
        adapter.submitList(items);
        binding.tvHint.setVisibility(slots.isEmpty() ? View.GONE : View.VISIBLE);
        if (slots.isEmpty()) {
            binding.stateView.showEmpty(R.drawable.ic_parkease_logo, getString(R.string.as_empty_title),
                    getString(R.string.as_empty_msg), getString(R.string.as_add), v -> showAddSlots());
        } else {
            binding.stateView.hide();
        }
    }

    private void buildFloorChips(@NonNull List<String> floors) {
        // Rebuild only when the floors change (keeps the selection while counts update)
        StringBuilder key = new StringBuilder();
        for (String f : floors) key.append(f).append(',');
        if (key.toString().equals(binding.chipFloors.getTag())) return;
        binding.chipFloors.setTag(key.toString());
        binding.chipFloors.setOnCheckedStateChangeListener(null);
        binding.chipFloors.removeAllViews();
        addFloorChip(ALL_FLOORS, getString(R.string.as_floor_all));
        for (String f : floors) addFloorChip(f, getString(R.string.as_floor_chip, f));
        if (!ALL_FLOORS.equals(floorFilter) && !floors.contains(floorFilter)) floorFilter = ALL_FLOORS;
        for (int i = 0; i < binding.chipFloors.getChildCount(); i++) {
            Chip c = (Chip) binding.chipFloors.getChildAt(i);
            c.setChecked(floorFilter.equals(c.getTag()));
        }
        binding.chipFloors.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            View chip = g.findViewById(ids.get(0));
            floorFilter = (String) chip.getTag();
            render();
        });
    }

    private void addFloorChip(@NonNull String tag, @NonNull String text) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, binding.chipFloors, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setTag(tag);
        binding.chipFloors.addView(chip);
    }

    @NonNull
    private static ParkingSlotView.Status statusOf(@NonNull ParkingSlot s) {
        switch (String.valueOf(s.getStatus())) {
            case Constants.SLOT_RESERVED: return ParkingSlotView.Status.RESERVED;
            case Constants.SLOT_OCCUPIED: return ParkingSlotView.Status.OCCUPIED;
            case Constants.SLOT_MAINTENANCE: return ParkingSlotView.Status.MAINTENANCE;
            default: return ParkingSlotView.Status.AVAILABLE;
        }
    }

    private static void label(@NonNull ItemAdminStatBinding stat, @StringRes int text) {
        stat.tvLabel.setText(text);
    }

    // ================================================================== slot tapped → edit

    @Override
    public void onSlotSelected(@NonNull ParkingSlot slot) {
        showEditSlot(slot);
    }

    @Override
    public void onUnavailableSlotClick(@NonNull ParkingSlot slot, @NonNull ParkingSlotView.Status status) {
        showEditSlot(slot);
    }

    private void showEditSlot(@NonNull ParkingSlot slot) {
        if (location == null) return;
        DialogAdminSlotBinding d = DialogAdminSlotBinding.inflate(getLayoutInflater());
        d.tvInfo.setText("ID " + slot.getId() + " · " + slot.getFloorLabel() + " · Zone " + slot.getZone() + "\n"
                + getString(R.string.as_status_now, statusLabel(slot.getStatus())));
        d.etLabel.setText(slot.getSlotNumber());
        d.toggleType.check(Constants.VEHICLE_BIKE.equals(slot.getVehicleType()) ? R.id.btnBike : R.id.btnCar);
        d.etPrice.setText(String.valueOf((int) slot.getPricePerHour()));
        d.switchMaintenance.setChecked(slot.isMaintenance());

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.as_edit_title, slot.getSlotNumber()))
                .setView(d.getRoot())
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.as_save, null)   // set below, so errors keep it open
                .create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String label = text(d.etLabel).toUpperCase(Locale.ROOT);
            Integer price = number(text(d.etPrice));
            d.tilLabel.setError(label.isEmpty() ? getString(R.string.as_err_label) : null);
            d.tilPrice.setError(price == null || price > 1000 ? getString(R.string.as_err_price) : null);
            if (label.isEmpty() || price == null || price > 1000) return;
            String type = d.toggleType.getCheckedButtonId() == R.id.btnBike ? Constants.VEHICLE_BIKE : Constants.VEHICLE_CAR;
            boolean maintenance = d.switchMaintenance.isChecked();
            dialog.dismiss();
            if (maintenance && !slot.isMaintenance()) {
                warnThenSave(slot, label, type, price, true);
            } else {
                saveSlot(slot, label, type, price, maintenance);
            }
        }));
        d.btnDelete.setOnClickListener(v -> {
            dialog.dismiss();
            confirmDeleteSlot(slot);
        });
        dialog.show();
    }

    /** Before putting a slot under maintenance, warn if bookings still use it. */
    private void warnThenSave(@NonNull ParkingSlot slot, @NonNull String label, @NonNull String type,
                              int price, boolean maintenance) {
        binding.loading.show();
        repository.countLiveBookings(locationId, slot.getId(), new DataCallback<Integer>() {
            @Override
            public void onSuccess(Integer live) {
                binding.loading.hide();
                if (live == 0) {
                    saveSlot(slot, label, type, price, maintenance);
                    return;
                }
                new MaterialAlertDialogBuilder(AdminSlotsActivity.this)
                        .setTitle(getString(R.string.as_maintenance_warn_title, slot.getSlotNumber()))
                        .setMessage(getString(R.string.as_maintenance_warn_msg, live))
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.as_save, (dd, w) -> saveSlot(slot, label, type, price, maintenance))
                        .show();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.loading.hide();
                snack(message);
            }
        });
    }

    private void saveSlot(@NonNull ParkingSlot slot, @NonNull String label, @NonNull String type,
                          int price, boolean maintenance) {
        if (location == null) return;
        binding.loading.show();
        repository.updateSlot(location, slot, label, type, price, maintenance, slots, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void data) {
                binding.loading.hide();
                snack(getString(R.string.as_saved));
            }

            @Override
            public void onError(@NonNull String message) {
                binding.loading.hide();
                snack(message);
            }
        });
    }

    private void confirmDeleteSlot(@NonNull ParkingSlot slot) {
        if (location == null) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.as_delete_title, slot.getSlotNumber()))
                .setMessage(R.string.as_delete_msg)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.as_delete, (d, w) -> {
                    binding.loading.show();
                    repository.deleteSlot(location, slot, slots, new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void data) {
                            binding.loading.hide();
                            snack(getString(R.string.as_deleted));
                        }

                        @Override
                        public void onError(@NonNull String message) {
                            binding.loading.hide();
                            new MaterialAlertDialogBuilder(AdminSlotsActivity.this)
                                    .setMessage(message)
                                    .setPositiveButton(R.string.action_ok, null)
                                    .show();
                        }
                    });
                })
                .show();
    }

    // ================================================================== add slots

    private void showAddSlots() {
        if (location == null) return;
        DialogAdminAddSlotsBinding d = DialogAdminAddSlotsBinding.inflate(getLayoutInflater());
        boolean carsAccepted = location.getCarRatePerHour() > 0;
        d.toggleType.check(carsAccepted ? R.id.btnCar : R.id.btnBike);
        d.etPrice.setText(String.valueOf((int) (carsAccepted ? location.getCarRatePerHour() : location.getBikeRatePerHour())));
        d.toggleType.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            d.etPrice.setText(String.valueOf((int) (id == R.id.btnBike
                    ? location.getBikeRatePerHour() : location.getCarRatePerHour())));
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.as_add_title)
                .setView(d.getRoot())
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.as_add_confirm, null)
                .create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String floor = text(d.etFloor).toUpperCase(Locale.ROOT);
            String zone = text(d.etZone).toUpperCase(Locale.ROOT);
            Integer count = number(text(d.etCount));
            Integer price = number(text(d.etPrice));
            boolean ok = true;
            ok &= setError(d.tilFloor, floor.matches("^[A-Z0-9]{1,2}$"), R.string.as_err_floor);
            ok &= setError(d.tilZone, zone.matches("^[A-Z]$"), R.string.as_err_zone);
            ok &= setError(d.tilCount, count != null && count >= 1 && count <= 100, R.string.as_err_count);
            ok &= setError(d.tilPrice, price != null && price <= 1000, R.string.as_err_price);
            if (!ok) return;
            dialog.dismiss();
            String type = d.toggleType.getCheckedButtonId() == R.id.btnBike ? Constants.VEHICLE_BIKE : Constants.VEHICLE_CAR;
            binding.loading.show();
            repository.addSlots(location, floor, zone, type, count, price, slots, new DataCallback<Integer>() {
                @Override
                public void onSuccess(Integer added) {
                    binding.loading.hide();
                    snack(getString(R.string.as_added, added));
                }

                @Override
                public void onError(@NonNull String message) {
                    binding.loading.hide();
                    snack(message);
                }
            });
        }));
        dialog.show();
    }

    // ================================================================== helpers

    private boolean setError(@NonNull com.google.android.material.textfield.TextInputLayout til, boolean ok, @StringRes int err) {
        til.setError(ok ? null : getString(err));
        return ok;
    }

    @NonNull
    private String statusLabel(@Nullable String status) {
        switch (String.valueOf(status)) {
            case Constants.SLOT_RESERVED: return getString(R.string.as_reserved);
            case Constants.SLOT_OCCUPIED: return getString(R.string.as_occupied);
            case Constants.SLOT_MAINTENANCE: return getString(R.string.as_maintenance);
            default: return getString(R.string.as_available);
        }
    }

    private void snack(@NonNull String message) {
        Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
    }

    @NonNull
    private static String text(@NonNull android.widget.EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    @Nullable
    private static Integer number(@NonNull String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
