package com.parkease.app.ui.admin.location;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.parkease.app.R;
import com.parkease.app.adapters.AdminLocationAdapter;
import com.parkease.app.adapters.SpaceItemDecoration;
import com.parkease.app.databinding.ActivityAdminListBinding;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.repository.AdminLocationRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.ui.admin.slot.AdminSlotsActivity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * STEP 16 – Manage parking locations: live list (active + inactive), search, filter,
 * add (button), view / edit (tap), and ⋮ menu: Manage slots, Activate/Deactivate, Delete.
 */
public class AdminLocationsActivity extends BaseAdminActivity implements AdminLocationAdapter.Listener {

    private static final String ALL = "all", ACTIVE = "active", INACTIVE = "inactive";

    private ActivityAdminListBinding binding;
    private AdminLocationRepository repository;
    private AdminLocationAdapter adapter;
    private Subscription subscription = Subscription.EMPTY;
    private List<ParkingLocation> all = new ArrayList<>();
    private String filter = ALL;
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminLocationRepository(this);

        setupHeader(binding.header, getString(R.string.al_title), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.recycler);
        binding.searchBar.setHint(getString(R.string.al_search_hint));
        binding.searchBar.setOnQueryChangeListener(q -> {
            query = q;
            render();
        });
        setupFilterChips(binding.chips, new String[]{ALL, ACTIVE, INACTIVE},
                new int[]{R.string.al_filter_all, R.string.al_filter_active, R.string.al_filter_inactive}, key -> {
                    filter = key;
                    render();
                });

        adapter = new AdminLocationAdapter(this);
        binding.recycler.setAdapter(adapter);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(
                getResources().getDimensionPixelSize(R.dimen.card_gap), false));

        binding.fabAdd.setVisibility(View.VISIBLE);
        binding.fabAdd.setText(R.string.al_add);
        binding.fabAdd.setOnClickListener(v -> startActivity(AdminLocationEditActivity.addIntent(this)));
        binding.stateView.showLoading();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        subscription = repository.observeAll(new DataCallback<List<ParkingLocation>>() {
            @Override
            public void onSuccess(List<ParkingLocation> data) {
                all = data;
                binding.header.tvHeaderSubtitle.setVisibility(View.VISIBLE);
                binding.header.tvHeaderSubtitle.setText(getString(R.string.al_subtitle, data.size()));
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
        List<ParkingLocation> list = new ArrayList<>();
        for (ParkingLocation l : all) {
            if (ACTIVE.equals(filter) && !l.isActive()) continue;
            if (INACTIVE.equals(filter) && l.isActive()) continue;
            String code = l.getCode() == null ? "" : l.getCode().toLowerCase(java.util.Locale.ROOT);
            if (!l.matches(query) && !code.contains(query.trim().toLowerCase(java.util.Locale.ROOT))) continue;
            list.add(l);
        }
        adapter.submitList(list);
        if (!list.isEmpty()) {
            binding.stateView.hide();
        } else if (all.isEmpty()) {
            binding.stateView.showEmpty(R.drawable.ic_location, getString(R.string.al_empty_title),
                    getString(R.string.al_empty_msg), getString(R.string.al_add),
                    v -> startActivity(AdminLocationEditActivity.addIntent(this)));
        } else {
            binding.stateView.showEmpty(R.drawable.ic_search, getString(R.string.al_empty_title),
                    getString(R.string.ab_empty_search), null, null);
        }
    }

    // ================================================================== actions

    @Override
    public void onLocationClick(@NonNull ParkingLocation location) {
        startActivity(AdminLocationEditActivity.editIntent(this, location.getId()));
    }

    @Override
    public void onLocationMore(@NonNull ParkingLocation location, @NonNull View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.ale_manage_slots);
        menu.getMenu().add(0, 2, 1, R.string.ale_edit_title);
        menu.getMenu().add(0, 3, 2, location.isActive() ? R.string.al_deactivate : R.string.al_activate);
        menu.getMenu().add(0, 4, 3, R.string.ale_delete);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: startActivity(AdminSlotsActivity.intent(this, location.getId())); return true;
                case 2: onLocationClick(location); return true;
                case 3:
                    if (location.isActive()) {
                        new MaterialAlertDialogBuilder(this)
                                .setTitle(getString(R.string.al_deactivate_title, location.getName()))
                                .setMessage(R.string.al_deactivate_msg)
                                .setNegativeButton(R.string.action_cancel, null)
                                .setPositiveButton(R.string.al_deactivate, (d, w) -> setActive(location, false))
                                .show();
                    } else {
                        setActive(location, true);
                    }
                    return true;
                case 4: confirmDelete(this, repository, location, () ->
                        Snackbar.make(binding.getRoot(), R.string.ale_deleted, Snackbar.LENGTH_SHORT).show(),
                        msg -> Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_LONG).show());
                    return true;
                default: return false;
            }
        });
        menu.show();
    }

    private void setActive(@NonNull ParkingLocation location, boolean active) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("active", active);
        repository.save(location, fields, new DataCallback<String>() {
            @Override
            public void onSuccess(String id) {
                Snackbar.make(binding.getRoot(), R.string.ale_saved, Snackbar.LENGTH_SHORT).show();
            }

            @Override
            public void onError(@NonNull String message) {
                Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
            }
        });
    }

    /**
     * Destructive → two confirmations: a dialog explaining what is deleted, where the admin
     * must type the location code. The repository also refuses if live bookings exist.
     */
    static void confirmDelete(@NonNull BaseAdminActivity activity, @NonNull AdminLocationRepository repo,
                              @NonNull ParkingLocation location, @NonNull Runnable onDeleted,
                              @NonNull java.util.function.Consumer<String> onError) {
        TextInputLayout layout = new TextInputLayout(activity);
        int pad = activity.getResources().getDimensionPixelSize(R.dimen.screen_padding);
        layout.setPadding(pad, 0, pad, 0);
        layout.setHint(activity.getString(R.string.ale_delete_confirm_hint, location.getCode()));
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setSingleLine(true);
        layout.addView(input);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getString(R.string.ale_delete_title, location.getName()))
                .setMessage(activity.getString(R.string.ale_delete_msg, location.getTotalSlots()))
                .setView(layout)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.ale_delete, null)
                .create();
        dialog.setOnShowListener(d -> {
            View delete = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
            delete.setEnabled(false);
            input.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    delete.setEnabled(String.valueOf(location.getCode()).equalsIgnoreCase(s.toString().trim()));
                }
            });
            delete.setOnClickListener(v -> {
                dialog.dismiss();
                repo.delete(location, new DataCallback<Void>() {
                    @Override
                    public void onSuccess(Void data) {
                        onDeleted.run();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        onError.accept(message);
                    }
                });
            });
        });
        dialog.show();
    }
}
