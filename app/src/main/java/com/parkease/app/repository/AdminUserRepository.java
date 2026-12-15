package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.parkease.app.R;
import com.parkease.app.models.User;
import com.parkease.app.models.Vehicle;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * STEP 16 – Admin: customers (view, search, details, disable / enable).
 * Reading all users and changing "blocked" is allowed for role "admin" only, and the rules
 * never let an admin account be disabled.
 */
public class AdminUserRepository {

    public static final String FILTER_ALL = "all";
    public static final String FILTER_ACTIVE = "active";
    public static final String FILTER_DISABLED = "disabled";

    private final Context context;

    public AdminUserRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** All customers (role "customer"), A→Z, updated live. */
    @NonNull
    public Subscription observeCustomers(@NonNull DataCallback<List<User>> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return Subscription.EMPTY;
        }
        return Subscription.listen(db().child(Constants.NODE_USERS).orderByChild("role").equalTo(Constants.ROLE_CUSTOMER),
                new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<User> list = new ArrayList<>();
                        for (DataSnapshot child : snapshot.getChildren()) {
                            User u = child.getValue(User.class);
                            if (u != null) {
                                if (u.getUid() == null) u.setUid(child.getKey());
                                list.add(u);
                            }
                        }
                        list.sort((a, b) -> String.valueOf(a.getFullName()).compareToIgnoreCase(String.valueOf(b.getFullName())));
                        callback.onSuccess(list);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
                    }
                });
    }

    /** One user, updated live (blocked status changes show at once). */
    @NonNull
    public Subscription observeUser(@NonNull String uid, @NonNull DataCallback<User> callback) {
        return Subscription.listen(db().child(Constants.NODE_USERS).child(uid), new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                User u = snapshot.getValue(User.class);
                if (u != null && u.getUid() == null) u.setUid(snapshot.getKey());
                callback.onSuccess(u);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
            }
        });
    }

    /** The customer's saved vehicles. */
    public void loadVehicles(@NonNull String uid, @NonNull DataCallback<List<Vehicle>> callback) {
        db().child(Constants.NODE_VEHICLES).child(uid).get()
                .addOnSuccessListener(snapshot -> {
                    List<Vehicle> list = new ArrayList<>();
                    for (DataSnapshot child : snapshot.getChildren()) {
                        Vehicle v = child.getValue(Vehicle.class);
                        if (v != null) list.add(v);
                    }
                    callback.onSuccess(list);
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /**
     * Disables (blocked = true, with a reason) or re-enables a customer account and sends them
     * a notification. Disabled users can't log in (AuthRepository) and the rules stop them
     * from holding slots or creating bookings.
     */
    public void setDisabled(@NonNull User user, boolean disabled, @Nullable String reason,
                            @NonNull DataCallback<Void> callback) {
        if (!FirebaseHelper.isConfigured(context) || !NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return;
        }
        if (user.isAdmin()) {
            callback.onError(context.getString(R.string.aud_err_admin));
            return;
        }
        FirebaseUser admin = FirebaseAuth.getInstance().getCurrentUser();
        String p = Constants.NODE_USERS + "/" + user.getUid();
        Map<String, Object> u = new HashMap<>();
        u.put(p + "/blocked", disabled);
        u.put(p + "/blockedReason", disabled ? reason : null);
        u.put(p + "/blockedBy", disabled && admin != null ? admin.getUid() : null);
        u.put(p + "/blockedAt", disabled ? ServerValue.TIMESTAMP : null);
        if (disabled) {
            String noteId = db().child(Constants.NODE_NOTIFICATIONS).child(user.getUid()).push().getKey();
            Map<String, Object> note = new HashMap<>();
            note.put("title", context.getString(R.string.aud_notify_disabled_title));
            note.put("message", context.getString(R.string.aud_notify_disabled_msg, reason));
            note.put("type", "ACCOUNT");
            note.put("isRead", false);
            note.put("createdAt", ServerValue.TIMESTAMP);
            u.put(Constants.NODE_NOTIFICATIONS + "/" + user.getUid() + "/" + noteId, note);
        }
        db().updateChildren(u)
                .addOnSuccessListener(x -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /**
     * Money the customer actually paid (simulated):
     *  - completed bookings: full amount (prepaid, or cash collected at exit)
     *  - confirmed / parked bookings paid online: full amount (unpaid cash isn't counted)
     *  - cancelled online-paid bookings: amount minus the refund
     */
    public static double totalPaid(@NonNull List<com.parkease.app.models.Booking> bookings) {
        double total = 0;
        for (com.parkease.app.models.Booking b : bookings) {
            boolean online = b.getPaymentId() != null && !b.isCashPayment();
            String s = String.valueOf(b.getStatus());
            if (Constants.BOOKING_COMPLETED.equals(s)) total += b.getAmount();
            else if ((b.isConfirmed() || b.isActive()) && online) total += b.getAmount();
            else if (b.isCancelled() && online) total += Math.max(0, b.getAmount() - b.getRefundAmount());
        }
        return total;
    }

    /** Search by name / email / phone and filter Active / Disabled. */
    @NonNull
    public static List<User> filter(@NonNull List<User> all, @NonNull String filter, @Nullable String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String digits = q.replaceAll("[^0-9]", "");
        List<User> out = new ArrayList<>();
        for (User u : all) {
            if (FILTER_ACTIVE.equals(filter) && u.isBlocked()) continue;
            if (FILTER_DISABLED.equals(filter) && !u.isBlocked()) continue;
            if (q.isEmpty() || has(u.getFullName(), q) || has(u.getEmail(), q)
                    || (!digits.isEmpty() && u.getPhone() != null && u.getPhone().contains(digits))) {
                out.add(u);
            }
        }
        return out;
    }

    private static boolean has(@Nullable String text, @NonNull String q) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(q);
    }

    private DatabaseReference db() {
        return FirebaseDatabase.getInstance().getReference();
    }
}
