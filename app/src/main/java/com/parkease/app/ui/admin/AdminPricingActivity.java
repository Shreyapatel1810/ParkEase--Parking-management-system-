package com.parkease.app.ui.admin;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.chip.Chip;
import com.google.android.material.textfield.TextInputLayout;
import com.parkease.app.R;
import com.parkease.app.databinding.ActivityAdminPricingBinding;
import com.parkease.app.models.Booking;
import com.parkease.app.models.PricingPolicy;
import com.parkease.app.models.User;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.PricingRepository;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FormatUtils;

/**
 * STEP 17 – Pricing rules (admin only): SUV surcharge, billing increment, grace period,
 * overdue multiplier and the optional maximum daily charge per vehicle type.
 * Saved at appConfig/pricing; the example at the top updates as you type.
 */
public class AdminPricingActivity extends BaseAdminActivity {

    private ActivityAdminPricingBinding binding;
    private PricingRepository repository;
    private PricingPolicy policy = new PricingPolicy();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminPricingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new PricingRepository(this);

        setupHeader(binding.header, getString(R.string.pr_title), getString(R.string.pr_subtitle), false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.content);

        for (int minutes : PricingPolicy.INCREMENT_CHOICES) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, binding.chipsIncrement, false);
            chip.setId(View.generateViewId());
            chip.setText(getString(R.string.pr_increment_value, minutes));
            chip.setTag(minutes);
            binding.chipsIncrement.addView(chip);
        }
        binding.chipsIncrement.setOnCheckedStateChangeListener((g, ids) -> updateExample());
        binding.switchCap.setOnCheckedChangeListener((s, on) -> {
            binding.capGroup.setVisibility(on ? View.VISIBLE : View.GONE);
            updateExample();
        });
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { updateExample(); }
        };
        for (EditText e : new EditText[]{binding.etSuv, binding.etGrace, binding.etMultiplier,
                binding.etCapCar, binding.etCapSuv, binding.etCapBike}) {
            e.addTextChangedListener(watcher);
        }
        binding.btnSave.setOnClickListener(v -> save());
        binding.btnSave.setEnabled(false);
    }

    @Override
    protected void onAdminVerified(@NonNull User admin) {
        repository.load(new DataCallback<PricingPolicy>() {
            @Override
            public void onSuccess(PricingPolicy p) {
                policy = p;
                fill(p);
                binding.btnSave.setEnabled(true);
            }

            @Override
            public void onError(@NonNull String message) {
                showMessage(message);
            }
        });
    }

    private void fill(@NonNull PricingPolicy p) {
        binding.etSuv.setText(String.valueOf(p.getSuvSurchargePercent()));
        binding.etGrace.setText(String.valueOf(p.getGraceMinutes()));
        binding.etMultiplier.setText(String.valueOf(p.getOverdueMultiplier()));
        binding.switchCap.setChecked(p.isMaxDailyEnabled());
        binding.capGroup.setVisibility(p.isMaxDailyEnabled() ? View.VISIBLE : View.GONE);
        binding.etCapCar.setText(String.valueOf((int) p.getMaxDailyCar()));
        binding.etCapSuv.setText(String.valueOf((int) p.getMaxDailySuv()));
        binding.etCapBike.setText(String.valueOf((int) p.getMaxDailyBike()));
        for (int i = 0; i < binding.chipsIncrement.getChildCount(); i++) {
            Chip chip = (Chip) binding.chipsIncrement.getChildAt(i);
            chip.setChecked((int) chip.getTag() == p.increment());
        }
        updateExample();
    }

    /** Reads the form; null (with field errors shown) if something is invalid. */
    @Nullable
    private PricingPolicy readForm(boolean showErrors) {
        Integer suv = intOf(binding.etSuv);
        Integer grace = intOf(binding.etGrace);
        Double multiplier = doubleOf(binding.etMultiplier);
        Integer capCar = intOf(binding.etCapCar);
        Integer capSuv = intOf(binding.etCapSuv);
        Integer capBike = intOf(binding.etCapBike);
        boolean cap = binding.switchCap.isChecked();

        boolean ok = check(binding.tilSuv, suv != null && suv >= 0 && suv <= 200, R.string.pr_err_percent, showErrors);
        ok &= check(binding.tilGrace, grace != null && grace >= 0 && grace <= 60, R.string.pr_err_grace, showErrors);
        ok &= check(binding.tilMultiplier, multiplier != null && multiplier >= 1.0 && multiplier <= 5.0, R.string.pr_err_multiplier, showErrors);
        if (cap) {
            ok &= check(binding.tilCapCar, capCar != null && capCar >= 1 && capCar <= 10000, R.string.pr_err_cap, showErrors);
            ok &= check(binding.tilCapSuv, capSuv != null && capSuv >= 1 && capSuv <= 10000, R.string.pr_err_cap, showErrors);
            ok &= check(binding.tilCapBike, capBike != null && capBike >= 1 && capBike <= 10000, R.string.pr_err_cap, showErrors);
        }
        if (!ok) return null;

        PricingPolicy p = new PricingPolicy();
        p.setSuvSurchargePercent(suv);
        p.setGraceMinutes(grace);
        p.setOverdueMultiplier(multiplier);
        p.setMaxDailyEnabled(cap);
        p.setMaxDailyCar(cap ? capCar : policy.getMaxDailyCar());
        p.setMaxDailySuv(cap ? capSuv : policy.getMaxDailySuv());
        p.setMaxDailyBike(cap ? capBike : policy.getMaxDailyBike());
        int checked = binding.chipsIncrement.getCheckedChipId();
        Chip chip = checked == View.NO_ID ? null : binding.chipsIncrement.findViewById(checked);
        p.setBillingIncrementMinutes(chip == null ? 30 : (int) chip.getTag());
        return p;
    }

    /** "A car booked 2 h at ₹50/h that leaves 45 min late pays …" */
    private void updateExample() {
        PricingPolicy p = readForm(false);
        if (p == null) return;
        Booking sample = new Booking();
        long start = 0;
        sample.setStartTime(start);
        sample.setEndTime(start + 120 * 60_000L);
        sample.setEntryTime(start);
        sample.setAmount(100);
        sample.setVehicleType(Constants.VEHICLE_CAR);
        PricingPolicy.Settlement s = p.settle(sample, sample.getEndTime() + 45 * 60_000L, false);
        binding.tvExample.setText(getString(R.string.pr_example, FormatUtils.money(s.finalCharge),
                FormatUtils.money(s.bookedCharge), FormatUtils.money(s.overdueCharge)));
    }

    private void save() {
        hideKeyboard();
        PricingPolicy p = readForm(true);
        if (p == null) return;
        binding.loading.show();
        repository.save(p, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void data) {
                binding.loading.hide();
                policy = p;
                showMessage(R.string.pr_saved);
                finish();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.loading.hide();
                showMessage(message);
            }
        });
    }

    // ================================================================== helpers

    private boolean check(@NonNull TextInputLayout til, boolean valid, int error, boolean show) {
        if (show) til.setError(valid ? null : getString(error));
        return valid;
    }

    @Nullable
    private static Integer intOf(@NonNull EditText e) {
        try {
            return Integer.parseInt(String.valueOf(e.getText()).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @Nullable
    private static Double doubleOf(@NonNull EditText e) {
        try {
            return Double.parseDouble(String.valueOf(e.getText()).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
