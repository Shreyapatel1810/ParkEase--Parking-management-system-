package com.parkease.app.ui.admin;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.parkease.app.R;
import com.parkease.app.databinding.LayoutHeaderToolbarBinding;
import com.parkease.app.models.User;
import com.parkease.app.ui.common.BaseActivity;
import com.parkease.app.ui.components.LoadingView;

/**
 * Base class for every admin screen (Steps 15–16).
 *
 * Access control:
 *  1. While the screen opens, a full-screen "Checking admin access…" overlay blocks it.
 *  2. {@link AdminAccess} reads the user's role from the Firebase SERVER (not the role saved
 *     on the phone). Only role "admin" (and not disabled) removes the overlay; anything else
 *     closes the screen.
 *  3. The Firebase security rules check the admin role again on every read and write, so even
 *     a modified app can't see or change admin data.
 *
 * Subclasses build their UI in onCreate as usual and may override {@link #onAdminVerified}
 * to start loading data only after access is confirmed.
 */
public abstract class BaseAdminActivity extends BaseActivity {

    @Nullable private LoadingView accessOverlay;
    private boolean verified;
    @Nullable private User admin;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            deny(getString(R.string.err_session_expired));
        }
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        if (isFinishing()) return;
        // Cover the screen until the server confirms the admin role
        accessOverlay = new LoadingView(this);
        accessOverlay.setMessage(getString(R.string.admin_checking_access));
        accessOverlay.setVisibility(View.VISIBLE);
        addContentView(accessOverlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        verify();
    }

    private void verify() {
        AdminAccess.verify(this, new AdminAccess.Callback() {
            @Override
            public void onGranted(@NonNull User user) {
                verified = true;
                admin = user;
                if (accessOverlay != null) accessOverlay.hide();
                onAdminVerified(user);
            }

            @Override
            public void onDenied(@NonNull String message, boolean canRetry) {
                if (isFinishing()) return;
                if (canRetry) {
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(BaseAdminActivity.this)
                            .setTitle(R.string.admin_checking_access)
                            .setMessage(message)
                            .setCancelable(false)
                            .setNegativeButton(R.string.action_back, (d, w) -> finish())
                            .setPositiveButton(R.string.action_retry, (d, w) -> verify())
                            .show();
                } else {
                    onAccessDenied(message);
                }
            }
        });
    }

    /** Not an admin (or disabled / logged out): by default show why and close the screen. */
    protected void onAccessDenied(@NonNull String message) {
        deny(message);
    }

    /** Called once the server confirmed this user is an admin. */
    protected void onAdminVerified(@NonNull User admin) { }

    protected boolean isAdminVerified() {
        return verified;
    }

    @Nullable
    protected User verifiedAdmin() {
        return admin;
    }

    /** True if onCreate already closed this screen (subclasses return early). */
    protected boolean denied() {
        return isFinishing();
    }

    private void deny(@NonNull String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }

    /** Navy header with a back arrow, title and subtitle. */
    protected void setupHeader(@NonNull LayoutHeaderToolbarBinding header, @NonNull CharSequence title,
                               @Nullable CharSequence subtitle, boolean compact) {
        applyStatusBarPadding(header.getRoot());
        header.toolbar.setTitle(R.string.app_name);
        header.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        header.toolbar.setNavigationContentDescription(R.string.action_back);
        header.toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        header.tvHeaderTitle.setText(title);
        header.tvHeaderSubtitle.setText(subtitle);
        header.tvHeaderSubtitle.setVisibility(subtitle == null ? View.GONE : View.VISIBLE);
        if (compact) {   // no overlapping card under the header → smaller bottom padding
            header.getRoot().setPaddingRelative(0, header.getRoot().getPaddingTop(), 0,
                    getResources().getDimensionPixelSize(R.dimen.space_xl));
        }
    }

    /**
     * Fills a single-choice ChipGroup with filters; the first one starts selected.
     * @param onChange receives the key of the selected chip
     */
    protected void setupFilterChips(@NonNull com.google.android.material.chip.ChipGroup group,
                                    @NonNull String[] keys, @NonNull int[] labels,
                                    @NonNull java.util.function.Consumer<String> onChange) {
        group.removeAllViews();
        for (int i = 0; i < keys.length; i++) {
            com.google.android.material.chip.Chip chip = (com.google.android.material.chip.Chip)
                    getLayoutInflater().inflate(R.layout.item_filter_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(labels[i]);
            chip.setTag(keys[i]);
            group.addView(chip);
            if (i == 0) chip.setChecked(true);
        }
        group.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            View chip = g.findViewById(ids.get(0));
            if (chip != null) onChange.accept((String) chip.getTag());
        });
    }
}
