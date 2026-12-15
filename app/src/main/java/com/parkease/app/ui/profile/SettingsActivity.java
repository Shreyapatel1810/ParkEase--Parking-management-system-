package com.parkease.app.ui.profile;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.parkease.app.R;
import com.parkease.app.databinding.ActivitySettingsBinding;
import com.parkease.app.databinding.ItemMenuRowBinding;
import com.parkease.app.ui.common.BaseActivity;
import com.parkease.app.utils.NotificationPreferences;
import com.parkease.app.utils.ThemeManager;

/** Preferences and product information shared by customer and admin accounts. */
public class SettingsActivity extends BaseActivity {

    private ActivitySettingsBinding binding;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        applyStatusBarPadding(binding.header.getRoot());
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.scroll);

        binding.header.toolbar.setTitle(R.string.app_name);
        binding.header.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.header.toolbar.setNavigationContentDescription(R.string.action_back);
        binding.header.toolbar.setNavigationOnClickListener(v -> finish());
        binding.header.tvHeaderTitle.setText(R.string.settings_title);
        binding.header.tvHeaderSubtitle.setText(R.string.settings_subtitle);

        setupThemeSelector();
        binding.switchBookingUpdates.setChecked(NotificationPreferences.isBookingUpdatesEnabled(this));
        binding.switchAccountUpdates.setChecked(NotificationPreferences.isAccountUpdatesEnabled(this));
        binding.switchBookingUpdates.setOnCheckedChangeListener((button, checked) ->
                NotificationPreferences.setBookingUpdatesEnabled(this, checked));
        binding.switchAccountUpdates.setOnCheckedChangeListener((button, checked) ->
                NotificationPreferences.setAccountUpdatesEnabled(this, checked));

        setupMenuRow(binding.rowHelp, R.drawable.ic_email,
                R.string.settings_help_title, R.string.settings_help_sub);
        setupMenuRow(binding.rowAbout, R.drawable.ic_bolt,
                R.string.settings_about_title, R.string.settings_about_sub);
        setupMenuRow(binding.rowPrivacy, R.drawable.ic_shield,
                R.string.settings_privacy_title, R.string.settings_privacy_sub);
        setupMenuRow(binding.rowTerms, R.drawable.ic_receipt,
                R.string.settings_terms_title, R.string.settings_terms_sub);
        binding.rowHelp.getRoot().setOnClickListener(v -> showHelp());
        binding.rowAbout.getRoot().setOnClickListener(v ->
                showInfo(R.string.settings_about_title, R.string.settings_about_body));
        binding.rowPrivacy.getRoot().setOnClickListener(v ->
                showInfo(R.string.settings_privacy_title, R.string.settings_privacy_body));
        binding.rowTerms.getRoot().setOnClickListener(v ->
                showInfo(R.string.settings_terms_title, R.string.settings_terms_body));
    }

    private void setupMenuRow(@NonNull ItemMenuRowBinding row,
                              int icon, int title, int subtitle) {
        row.imgIcon.setImageResource(icon);
        row.tvTitle.setText(title);
        row.tvSubtitle.setText(subtitle);
    }

    private void setupThemeSelector() {
        MaterialButtonToggleGroup group = binding.themeGroup;
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        int selected = ThemeManager.getMode(this) == ThemeManager.MODE_LIGHT
                ? R.id.themeLight
                : ThemeManager.getMode(this) == ThemeManager.MODE_DARK
                ? R.id.themeDark : R.id.themeSystem;
        group.check(selected);
        group.addOnButtonCheckedListener((toggleGroup, checkedId, isChecked) -> {
            if (!isChecked) return;
            int mode = checkedId == R.id.themeLight ? ThemeManager.MODE_LIGHT
                    : checkedId == R.id.themeDark ? ThemeManager.MODE_DARK
                    : ThemeManager.MODE_SYSTEM;
            if (ThemeManager.getMode(this) != mode) ThemeManager.setMode(this, mode);
        });
    }

    private void showHelp() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_help_title)
                .setMessage(R.string.settings_help_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.settings_email_support, (dialog, which) -> emailSupport())
                .show();
    }

    private void emailSupport() {
        Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"));
        intent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.settings_support_subject));
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.settings_email_support)));
        } catch (ActivityNotFoundException e) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.settings_help_title)
                    .setMessage(R.string.settings_no_email_app)
                    .setPositiveButton(R.string.action_ok, null)
                    .show();
        }
    }

    private void showInfo(int title, int body) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(body)
                .setPositiveButton(R.string.action_ok, null)
                .show();
    }
}
