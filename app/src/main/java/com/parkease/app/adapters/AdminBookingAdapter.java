package com.parkease.app.adapters;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.parkease.app.R;
import com.parkease.app.databinding.ItemAdminBookingBinding;
import com.parkease.app.models.Booking;
import com.parkease.app.utils.FormatUtils;
import com.parkease.app.utils.VehicleNumberUtils;

/** Step 16 – Admin list of bookings (all customers). Also used on the customer details screen. */
public class AdminBookingAdapter extends ListAdapter<Booking, AdminBookingAdapter.Holder> {

    public interface Listener {
        void onBookingClick(@NonNull Booking booking);
    }

    private final Listener listener;

    public AdminBookingAdapter(@NonNull Listener listener) {
        super(MyBookingAdapter.DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemAdminBookingBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Booking bk = getItem(position);
        ItemAdminBookingBinding b = holder.b;
        Context c = b.getRoot().getContext();
        b.tvCode.setText(bk.getBookingCode());
        BookingAdapter.bindStatus(b.tvStatus, bk);
        b.tvPlace.setText(c.getString(R.string.ab_item_place, safe(bk.getLocationName()), safe(bk.getSlotNumber())));
        b.tvCustomer.setText(c.getString(R.string.ab_item_customer,
                TextUtils.isEmpty(bk.getUserName()) ? "—" : bk.getUserName(),
                bk.getVehicleNumber() == null ? "—" : VehicleNumberUtils.format(bk.getVehicleNumber())));
        b.tvTime.setText(FormatUtils.timeRange(bk.getStartTime(), bk.getEndTime()));
        b.tvAmount.setText(FormatUtils.money(bk.getAmount()));
        b.card.setOnClickListener(v -> listener.onBookingClick(bk));
    }

    private static String safe(String s) {
        return s == null ? "—" : s;
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemAdminBookingBinding b;

        Holder(@NonNull ItemAdminBookingBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }
    }
}
