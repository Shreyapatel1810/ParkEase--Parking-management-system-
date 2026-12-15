package com.parkease.app.ui.admin.user;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;

import com.parkease.app.R;
import com.parkease.app.adapters.AdminUserAdapter;
import com.parkease.app.adapters.SpaceItemDecoration;
import com.parkease.app.databinding.ActivityAdminListBinding;
import com.parkease.app.models.User;
import com.parkease.app.repository.AdminUserRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;

import java.util.ArrayList;
import java.util.List;

/** STEP 16 – Manage customers: live list, search (name / email / phone), Active / Disabled filter. */
public class AdminUsersActivity extends BaseAdminActivity {

    private ActivityAdminListBinding binding;
    private AdminUserRepository repository;
    private AdminUserAdapter adapter;
    private Subscription subscription = Subscription.EMPTY;
    private List<User> all = new ArrayList<>();
    private String filter = AdminUserRepository.FILTER_ALL;
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminUserRepository(this);

        setupHeader(binding.header, getString(R.string.au_title), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.recycler);
        binding.searchBar.setHint(getString(R.string.au_search_hint));
        binding.searchBar.setOnQueryChangeListener(q -> {
            query = q;
            render();
        });
        setupFilterChips(binding.chips,
                new String[]{AdminUserRepository.FILTER_ALL, AdminUserRepository.FILTER_ACTIVE, AdminUserRepository.FILTER_DISABLED},
                new int[]{R.string.au_filter_all, R.string.au_filter_active, R.string.au_filter_disabled}, key -> {
                    filter = key;
                    render();
                });

        adapter = new AdminUserAdapter(u -> startActivity(AdminUserDetailActivity.intent(this, u.getUid())));
        binding.recycler.setAdapter(adapter);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(
                getResources().getDimensionPixelSize(R.dimen.card_gap), false));
        binding.stateView.showLoading();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        subscription = repository.observeCustomers(new DataCallback<List<User>>() {
            @Override
            public void onSuccess(List<User> data) {
                all = data;
                binding.header.tvHeaderSubtitle.setVisibility(View.VISIBLE);
                binding.header.tvHeaderSubtitle.setText(getString(R.string.au_subtitle, data.size()));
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
        List<User> list = AdminUserRepository.filter(all, filter, query);
        adapter.submitList(list);
        if (!list.isEmpty()) {
            binding.stateView.hide();
        } else if (all.isEmpty()) {
            binding.stateView.showEmpty(R.drawable.ic_profile, getString(R.string.au_empty_title),
                    getString(R.string.au_empty_msg), null, null);
        } else {
            binding.stateView.showEmpty(R.drawable.ic_search, getString(R.string.au_empty_title),
                    getString(R.string.au_empty_search), null, null);
        }
    }
}
