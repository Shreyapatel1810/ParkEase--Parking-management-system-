package com.parkease.app.adapters;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.parkease.app.R;
import com.parkease.app.databinding.ItemAdminActivityBinding;
import com.parkease.app.models.AdminActivity;

/** Step 15 – "Recent activity" on the admin dashboard (booked / cancelled / entry / exit / new customer). */
public class AdminActivityAdapter extends ListAdapter<AdminActivity, AdminActivityAdapter.Holder> {

    public interface Listener {
        void onActivityClick(@NonNull AdminActivity activity);
    }

    private final Listener listener;

    public AdminActivityAdapter(@NonNull Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemAdminActivityBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        AdminActivity a = getItem(position);
        ItemAdminActivityBinding b = holder.b;
        Context c = b.getRoot().getContext();
        @DrawableRes int icon;
        @ColorRes int fg;
        @ColorRes int bg;
        switch (a.type) {
            case CANCELLED: icon = R.drawable.ic_close; fg = R.color.slot_occupied; bg = R.color.slot_occupied_bg; break;
            case ENTRY: icon = R.drawable.ic_car; fg = R.color.slot_available; bg = R.color.slot_available_bg; break;
            case EXIT: icon = R.drawable.ic_logout; fg = R.color.slot_maintenance; bg = R.color.slot_maintenance_bg; break;
            case NEW_CUSTOMER: icon = R.drawable.ic_profile; fg = R.color.accent_navy; bg = R.color.accent_navy_bg; break;
            default: icon = R.drawable.ic_bookings; fg = R.color.brand_on_secondary_container; bg = R.color.brand_secondary_container; break;
        }
        b.imgIcon.setImageResource(icon);
        b.imgIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(c, fg)));
        b.iconBg.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, bg)));
        b.tvTitle.setText(a.title);
        b.tvDetail.setText(a.detail);
        b.tvTime.setText(timeAgo(c, a.time, System.currentTimeMillis()));
        b.row.setOnClickListener(v -> listener.onActivityClick(a));
    }

    /** "just now", "5 min ago", "3 h ago", "2 d ago". */
    @NonNull
    public static String timeAgo(@NonNull Context c, long time, long now) {
        long minutes = Math.max(0, (now - time) / 60_000L);
        if (minutes < 1) return c.getString(R.string.ago_now);
        if (minutes < 60) return c.getString(R.string.ago_minutes, (int) minutes);
        if (minutes < 24 * 60) return c.getString(R.string.ago_hours, (int) (minutes / 60));
        return c.getString(R.string.ago_days, (int) (minutes / (24 * 60)));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemAdminActivityBinding b;

        Holder(@NonNull ItemAdminActivityBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }
    }

    private static final DiffUtil.ItemCallback<AdminActivity> DIFF = new DiffUtil.ItemCallback<AdminActivity>() {
        @Override
        public boolean areItemsTheSame(@NonNull AdminActivity a, @NonNull AdminActivity b) {
            return a.type == b.type && a.time == b.time && a.title.equals(b.title);
        }

        @Override
        public boolean areContentsTheSame(@NonNull AdminActivity a, @NonNull AdminActivity b) {
            return a.detail.equals(b.detail);
        }
    };
}
