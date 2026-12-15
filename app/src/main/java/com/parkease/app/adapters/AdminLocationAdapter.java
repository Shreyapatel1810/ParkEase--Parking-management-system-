package com.parkease.app.adapters;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.parkease.app.R;
import com.parkease.app.databinding.ItemAdminLocationBinding;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.utils.FormatUtils;

import java.util.Objects;

/** Step 16 – Admin list of parking locations (tap = edit, ⋮ = more actions). */
public class AdminLocationAdapter extends ListAdapter<ParkingLocation, AdminLocationAdapter.Holder> {

    public interface Listener {
        void onLocationClick(@NonNull ParkingLocation location);

        void onLocationMore(@NonNull ParkingLocation location, @NonNull android.view.View anchor);
    }

    private final Listener listener;

    public AdminLocationAdapter(@NonNull Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemAdminLocationBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        ParkingLocation l = getItem(position);
        ItemAdminLocationBinding b = holder.b;
        Context c = b.getRoot().getContext();
        b.tvName.setText(l.getName());
        b.tvAddress.setText(l.getAddress());
        b.tvMeta.setText(c.getString(R.string.al_item_meta, l.getCode() == null ? "—" : l.getCode(),
                l.getTotalSlots(), l.getAvailableSlots()));
        b.tvRates.setText(c.getString(R.string.al_item_rates, FormatUtils.money(l.getCarRatePerHour()),
                FormatUtils.money(l.getBikeRatePerHour()), l.getOpenTime(), l.getCloseTime()));
        if (l.isActive()) badge(b.tvStatus, R.string.al_active_badge, R.color.slot_available, R.color.slot_available_bg);
        else badge(b.tvStatus, R.string.al_inactive, R.color.slot_maintenance, R.color.slot_maintenance_bg);
        b.card.setAlpha(l.isActive() ? 1f : 0.75f);
        b.card.setOnClickListener(v -> listener.onLocationClick(l));
        b.btnMore.setContentDescription(c.getString(R.string.cd_vehicle_options, l.getName()));
        b.btnMore.setOnClickListener(v -> listener.onLocationMore(l, v));
    }

    /** Small coloured status badge (shared by the admin adapters). */
    public static void badge(@NonNull TextView view, @StringRes int text, @ColorRes int fg, @ColorRes int bg) {
        Context c = view.getContext();
        view.setText(text);
        view.setTextColor(ContextCompat.getColor(c, fg));
        view.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, bg)));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemAdminLocationBinding b;

        Holder(@NonNull ItemAdminLocationBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }
    }

    private static final DiffUtil.ItemCallback<ParkingLocation> DIFF = new DiffUtil.ItemCallback<ParkingLocation>() {
        @Override
        public boolean areItemsTheSame(@NonNull ParkingLocation a, @NonNull ParkingLocation b) {
            return Objects.equals(a.getId(), b.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull ParkingLocation a, @NonNull ParkingLocation b) {
            return Objects.equals(a.getName(), b.getName()) && Objects.equals(a.getAddress(), b.getAddress())
                    && a.isActive() == b.isActive() && a.getTotalSlots() == b.getTotalSlots()
                    && a.getAvailableSlots() == b.getAvailableSlots()
                    && a.getCarRatePerHour() == b.getCarRatePerHour() && a.getBikeRatePerHour() == b.getBikeRatePerHour()
                    && Objects.equals(a.getOpenTime(), b.getOpenTime()) && Objects.equals(a.getCloseTime(), b.getCloseTime());
        }
    };
}
