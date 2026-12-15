package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.parkease.app.R;
import com.parkease.app.models.AnalyticsReport;
import com.parkease.app.models.Booking;
import com.parkease.app.models.DashboardStats;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.models.Payment;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Loads admin report inputs from Firebase and aggregates actual stored records. */
public class AnalyticsRepository {

    private final Context context;

    public AnalyticsRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public void load(@NonNull LocalDate startDate, @NonNull LocalDate endDate,
                     @NonNull DataCallback<AnalyticsReport> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return;
        }
        if (!NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return;
        }

        DatabaseReference db = FirebaseDatabase.getInstance().getReference();
        Task<DataSnapshot> locations = db.child(Constants.NODE_LOCATIONS).get();
        Task<DataSnapshot> slots = db.child(Constants.NODE_SLOTS).get();
        Task<DataSnapshot> bookings = db.child(Constants.NODE_BOOKINGS).get();
        Task<DataSnapshot> payments = db.child(Constants.NODE_PAYMENTS).get();
        Tasks.whenAllSuccess(locations, slots, bookings, payments)
                .addOnSuccessListener(ignored -> {
                    try {
                        AnalyticsReport report = AnalyticsReport.compute(
                                parseBookings(bookings.getResult()),
                                parsePayments(payments.getResult()),
                                parseLocations(locations.getResult()),
                                parseSlots(slots.getResult()),
                                startDate, endDate, System.currentTimeMillis(),
                                ZoneId.systemDefault());
                        callback.onSuccess(report);
                    } catch (Exception e) {
                        callback.onError(context.getString(R.string.err_generic));
                    }
                })
                .addOnFailureListener(error ->
                        callback.onError(FirebaseErrorMapper.fromDatabase(context, error)));
    }

    @NonNull
    private static List<Booking> parseBookings(@NonNull DataSnapshot snapshot) {
        List<Booking> list = new ArrayList<>();
        for (DataSnapshot child : snapshot.getChildren()) {
            Booking booking = child.getValue(Booking.class);
            if (booking != null) {
                booking.setId(child.getKey());
                list.add(booking);
            }
        }
        return list;
    }

    @NonNull
    private static List<Payment> parsePayments(@NonNull DataSnapshot snapshot) {
        List<Payment> list = new ArrayList<>();
        for (DataSnapshot child : snapshot.getChildren()) {
            Payment payment = child.getValue(Payment.class);
            if (payment != null) {
                if (payment.getTransactionId() == null) payment.setTransactionId(child.getKey());
                list.add(payment);
            }
        }
        return list;
    }

    @NonNull
    private static List<ParkingLocation> parseLocations(@NonNull DataSnapshot snapshot) {
        List<ParkingLocation> list = new ArrayList<>();
        for (DataSnapshot child : snapshot.getChildren()) {
            ParkingLocation location = child.getValue(ParkingLocation.class);
            if (location != null) {
                location.setId(child.getKey());
                list.add(location);
            }
        }
        return list;
    }

    @NonNull
    private static List<DashboardStats.SlotRef> parseSlots(@NonNull DataSnapshot snapshot) {
        List<DashboardStats.SlotRef> list = new ArrayList<>();
        for (DataSnapshot location : snapshot.getChildren()) {
            for (DataSnapshot child : location.getChildren()) {
                ParkingSlot slot = child.getValue(ParkingSlot.class);
                if (slot != null) {
                    slot.setId(child.getKey());
                    slot.setLocationId(location.getKey());
                    list.add(new DashboardStats.SlotRef(String.valueOf(location.getKey()), slot));
                }
            }
        }
        return list;
    }
}
