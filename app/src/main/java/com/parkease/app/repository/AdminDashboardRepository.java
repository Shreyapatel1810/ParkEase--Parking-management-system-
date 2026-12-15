package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.parkease.app.R;
import com.parkease.app.models.Booking;
import com.parkease.app.models.DashboardStats;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.models.Payment;
import com.parkease.app.models.User;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * STEP 15 – Loads everything the admin dashboard needs from Firebase in parallel
 * (customers, locations, slots, bookings, payments), then works out the numbers with
 * {@link DashboardStats}. Called on open and on every refresh.
 * The rules allow these reads (all users / bookings / payments) for role "admin" only.
 */
public class AdminDashboardRepository {

    private final Context context;

    public AdminDashboardRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public void load(@NonNull DataCallback<DashboardStats> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return;
        }
        if (!NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return;
        }
        DatabaseReference db = FirebaseDatabase.getInstance().getReference();
        Task<DataSnapshot> users = db.child(Constants.NODE_USERS).orderByChild("role").equalTo(Constants.ROLE_CUSTOMER).get();
        Task<DataSnapshot> locations = db.child(Constants.NODE_LOCATIONS).get();
        Task<DataSnapshot> slots = db.child(Constants.NODE_SLOTS).get();
        Task<DataSnapshot> bookings = db.child(Constants.NODE_BOOKINGS).get();
        Task<DataSnapshot> payments = db.child(Constants.NODE_PAYMENTS).get();

        Tasks.whenAllSuccess(users, locations, slots, bookings, payments)
                .addOnSuccessListener(results -> {
                    try {
                        DashboardStats stats = DashboardStats.compute(
                                parseUsers(users.getResult()), parseLocations(locations.getResult()),
                                parseSlots(slots.getResult()), parseBookings(bookings.getResult()),
                                parsePayments(payments.getResult()),
                                System.currentTimeMillis(), ZoneId.systemDefault());
                        callback.onSuccess(stats);
                    } catch (Exception e) {
                        callback.onError(context.getString(R.string.err_generic));
                    }
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    // ================================================================== parsing

    @NonNull
    private static List<User> parseUsers(@NonNull DataSnapshot snap) {
        List<User> list = new ArrayList<>();
        for (DataSnapshot c : snap.getChildren()) {
            User u = c.getValue(User.class);
            if (u != null) {
                if (u.getUid() == null) u.setUid(c.getKey());
                list.add(u);
            }
        }
        return list;
    }

    @NonNull
    private static List<ParkingLocation> parseLocations(@NonNull DataSnapshot snap) {
        List<ParkingLocation> list = new ArrayList<>();
        for (DataSnapshot c : snap.getChildren()) {
            ParkingLocation l = c.getValue(ParkingLocation.class);
            if (l != null) {
                l.setId(c.getKey());
                list.add(l);
            }
        }
        return list;
    }

    /** slots/{locationId}/{slotId} → one flat list. */
    @NonNull
    private static List<DashboardStats.SlotRef> parseSlots(@NonNull DataSnapshot snap) {
        List<DashboardStats.SlotRef> list = new ArrayList<>();
        for (DataSnapshot location : snap.getChildren()) {
            for (DataSnapshot c : location.getChildren()) {
                ParkingSlot s = c.getValue(ParkingSlot.class);
                if (s != null) {
                    s.setId(c.getKey());
                    s.setLocationId(location.getKey());
                    list.add(new DashboardStats.SlotRef(String.valueOf(location.getKey()), s));
                }
            }
        }
        return list;
    }

    @NonNull
    private static List<Booking> parseBookings(@NonNull DataSnapshot snap) {
        List<Booking> list = new ArrayList<>();
        for (DataSnapshot c : snap.getChildren()) {
            Booking b = c.getValue(Booking.class);
            if (b != null) {
                b.setId(c.getKey());
                list.add(b);
            }
        }
        return list;
    }

    @NonNull
    private static List<Payment> parsePayments(@NonNull DataSnapshot snap) {
        List<Payment> list = new ArrayList<>();
        for (DataSnapshot c : snap.getChildren()) {
            Payment p = c.getValue(Payment.class);
            if (p != null) {
                if (p.getTransactionId() == null) p.setTransactionId(c.getKey());
                list.add(p);
            }
        }
        return list;
    }
}
