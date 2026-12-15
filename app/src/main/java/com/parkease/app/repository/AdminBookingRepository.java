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
import com.parkease.app.models.Booking;
import com.parkease.app.models.Payment;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.FormatUtils;
import com.parkease.app.utils.NetworkUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * STEP 16 – Admin: every customer's bookings, search / filter, and authorised cancellation.
 * The rules allow reading all bookings and cancelling for role "admin" only.
 */
public class AdminBookingRepository {

    public static final String FILTER_ALL = "ALL";

    /** Refund choices when an admin cancels. */
    public enum Refund { FULL, POLICY, NONE }

    private final Context context;

    public AdminBookingRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** All bookings, newest first, updated live. */
    @NonNull
    public Subscription observeAll(@NonNull DataCallback<List<Booking>> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return Subscription.EMPTY;
        }
        return Subscription.listen(db().child(Constants.NODE_BOOKINGS), new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<Booking> list = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    Booking b = child.getValue(Booking.class);
                    if (b != null) {
                        b.setId(child.getKey());
                        list.add(b);
                    }
                }
                list.sort((a, b) -> Long.compare(b.getStartTime(), a.getStartTime()));
                callback.onSuccess(list);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
            }
        });
    }

    /** One customer's bookings (newest first) – for the customer details screen. */
    public void loadForUser(@NonNull String uid, @NonNull DataCallback<List<Booking>> callback) {
        db().child(Constants.NODE_BOOKINGS).orderByChild("userId").equalTo(uid).get()
                .addOnSuccessListener(snapshot -> {
                    List<Booking> list = new ArrayList<>();
                    for (DataSnapshot child : snapshot.getChildren()) {
                        Booking b = child.getValue(Booking.class);
                        if (b != null) {
                            b.setId(child.getKey());
                            list.add(b);
                        }
                    }
                    list.sort((a, b) -> Long.compare(b.getStartTime(), a.getStartTime()));
                    callback.onSuccess(list);
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /** Only holds waiting for payment and confirmed (not parked) bookings can be cancelled. */
    public static boolean canAdminCancel(@NonNull Booking b) {
        return b.isPending() || b.isConfirmed();
    }

    /** Refund for a choice: cash bookings were never paid, so they never get a refund. */
    public static double refundAmount(@NonNull Booking b, @NonNull Refund choice, double policyRefund) {
        if (b.isCashPayment() || b.getPaymentId() == null) return 0;
        switch (choice) {
            case FULL: return b.getAmount();
            case POLICY: return Math.max(0, Math.min(b.getAmount(), policyRefund));
            default: return 0;
        }
    }

    /**
     * Cancels a booking as the admin, in ONE atomic update:
     * booking → CANCELLED (with reason, refund, who), slot time freed, payment → REFUNDED
     * (or FAILED for unpaid cash), and a notification to the customer.
     */
    public void cancel(@NonNull Booking b, @Nullable Payment payment, @NonNull String reason,
                       double refund, @NonNull DataCallback<Double> callback) {
        if (!FirebaseHelper.isConfigured(context) || !NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return;
        }
        if (!canAdminCancel(b)) {
            callback.onError(context.getString(R.string.abd_err_cannot_cancel));
            return;
        }
        FirebaseUser admin = FirebaseAuth.getInstance().getCurrentUser();
        String adminUid = admin == null ? "" : admin.getUid();

        String bp = Constants.NODE_BOOKINGS + "/" + b.getId();
        Map<String, Object> u = new HashMap<>();
        u.put(bp + "/status", Constants.BOOKING_CANCELLED);
        u.put(bp + "/cancelledAt", ServerValue.TIMESTAMP);
        u.put(bp + "/refundAmount", refund);
        u.put(bp + "/cancelledBy", adminUid);
        u.put(bp + "/cancelReason", reason);
        for (String path : BookingRepository.blockPaths(b)) u.put(path, null);   // free the slot time

        if (payment != null && payment.getTransactionId() != null) {
            String pp = Constants.NODE_PAYMENTS + "/" + payment.getTransactionId();
            if (payment.isSuccessful()) {
                u.put(pp + "/status", Constants.PAYMENT_REFUNDED);
                u.put(pp + "/refundAmount", refund);
                u.put(pp + "/refundedAt", ServerValue.TIMESTAMP);
            } else if (payment.isPending()) {
                u.put(pp + "/status", Constants.PAYMENT_FAILED);
                u.put(pp + "/failureReason", context.getString(R.string.pay_fail_reason_cancelled));
            }
        }

        // Tell the customer
        String noteId = db().child(Constants.NODE_NOTIFICATIONS).child(b.getUserId()).push().getKey();
        Map<String, Object> note = new HashMap<>();
        note.put("title", context.getString(R.string.abd_notify_title));
        note.put("message", context.getString(R.string.abd_notify_msg, b.getBookingCode(),
                b.getLocationName(), reason, FormatUtils.money(refund)));
        note.put("type", "BOOKING");
        note.put("isRead", false);
        note.put("createdAt", ServerValue.TIMESTAMP);
        u.put(Constants.NODE_NOTIFICATIONS + "/" + b.getUserId() + "/" + noteId, note);

        db().updateChildren(u)
                .addOnSuccessListener(x -> callback.onSuccess(refund))
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    // ================================================================== search & filter

    /**
     * @param status FILTER_ALL or a booking status
     * @param query  matches booking code / ID, customer name, vehicle number, place and slot
     */
    @NonNull
    public static List<Booking> filter(@NonNull List<Booking> all, @NonNull String status, @Nullable String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String compact = q.replaceAll("[^a-z0-9]", "");
        List<Booking> out = new ArrayList<>();
        for (Booking b : all) {
            if (!FILTER_ALL.equals(status) && !status.equals(b.getStatus())) continue;
            if (q.isEmpty() || has(b.getBookingCode(), q) || has(b.getId(), q) || has(b.getUserName(), q)
                    || has(b.getLocationName(), q) || has(b.getSlotNumber(), q)
                    || (!compact.isEmpty() && has(squash(b.getVehicleNumber()), compact))
                    || (!compact.isEmpty() && has(squash(b.getBookingCode()), compact))) {
                out.add(b);
            }
        }
        return out;
    }

    private static boolean has(@Nullable String text, @NonNull String q) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(q);
    }

    @Nullable
    private static String squash(@Nullable String s) {
        return s == null ? null : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private DatabaseReference db() {
        return FirebaseDatabase.getInstance().getReference();
    }
}
