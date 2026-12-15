package com.parkease.app.adapters;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.parkease.app.R;
import com.parkease.app.databinding.ItemAdminUserBinding;
import com.parkease.app.models.User;
import com.parkease.app.utils.ImageUtils;

import java.util.Objects;

/** Step 16 – Admin list of customers. */
public class AdminUserAdapter extends ListAdapter<User, AdminUserAdapter.Holder> {

    public interface Listener {
        void onUserClick(@NonNull User user);
    }

    private final Listener listener;

    public AdminUserAdapter(@NonNull Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemAdminUserBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        User u = getItem(position);
        ItemAdminUserBinding b = holder.b;
        ImageUtils.showAvatar(b.imgPhoto, b.tvInitials, u);
        b.tvName.setText(u.getFullName());
        b.tvEmail.setText(u.getEmail());
        b.tvPhone.setText(u.getPhone() == null ? "—" : "+91 " + u.getPhone());
        if (u.isBlocked()) {
            AdminLocationAdapter.badge(b.tvStatus, R.string.au_disabled_badge, R.color.slot_occupied, R.color.slot_occupied_bg);
        } else {
            AdminLocationAdapter.badge(b.tvStatus, R.string.au_active_badge, R.color.slot_available, R.color.slot_available_bg);
        }
        b.card.setOnClickListener(v -> listener.onUserClick(u));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemAdminUserBinding b;

        Holder(@NonNull ItemAdminUserBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }
    }

    private static final DiffUtil.ItemCallback<User> DIFF = new DiffUtil.ItemCallback<User>() {
        @Override
        public boolean areItemsTheSame(@NonNull User a, @NonNull User b) {
            return Objects.equals(a.getUid(), b.getUid());
        }

        @Override
        public boolean areContentsTheSame(@NonNull User a, @NonNull User b) {
            return Objects.equals(a.getFullName(), b.getFullName()) && Objects.equals(a.getEmail(), b.getEmail())
                    && Objects.equals(a.getPhone(), b.getPhone()) && a.isBlocked() == b.isBlocked()
                    && Objects.equals(a.getPhoto(), b.getPhoto());
        }
    };
}
