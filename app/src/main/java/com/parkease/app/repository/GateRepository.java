package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.parkease.app.R;
import com.parkease.app.models.AdminActivity;
import com.parkease.app.models.Booking;
import com.parkease.app.models.Payment;
import com.parkease.app.notifications.BookingReminderScheduler;
import com.parkease.app.models.PricingPolicy;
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
 * STEP 13 – Gate operations for authorised staff (role "admin"): find a booking and record
 * vehicle ENTRY and EXIT.
 *
 * Each operation is ONE atomic multi-path update:
 * <pre>
 * ENTRY: bookings/{id}  status CONFIRMED → ACTIVE, entryTime, entryBy
 *        slots/{loc}/{slot}/status = OCCUPIED
 *        entryExitLogs/{logId} = { bookingId, type: ENTRY, at, by, … }
 * EXIT:  bookings/{id}  status ACTIVE → COMPLETED, exitTime, exitBy
 *        slots/{loc}/{slot}/status = AVAILABLE
 *        payments/{txn} PENDING → SUCCESS (cash collected)
 *        entryExitLogs/{logId} = { bookingId, type: EXIT, … }
 * </pre>
 * Duplicate scans can't record twice: the database rules only allow entryTime / exitTime to
 * be written ONCE and only with the right status change, so if two staff phones scan the
 * same ticket at the same moment, the second update is rejected by the server.
 */
public class GateRepository {

    private final Context context;

    public GateRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** Manual fallback: find a booking by its printed code (e.g. PE-7K3D9Q). */
    public void findByCode(@NonNull String code, @NonNull DataCallback<Booking> callback) {
        if (!ready(callback)) return;
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!normalized.startsWith("PE-") && normalized.length() == 6) normalized = "PE-" + normalized;
        db().child(Constants.NODE_BOOKINGS).orderByChild("bookingCode").equalTo(normalized).limitToFirst(1).get()
                .addOnSuccessListener(snapshot -> {
                    for (DataSnapshot child : snapshot.getChildren()) {
                        Booking b = child.getValue(Booking.class);
                        if (b != null) {
                            b.setId(child.getKey());
                            callback.onSuccess(b);
                            return;
                        }
                    }
                    callback.onError(context.getString(R.string.gate_err_code_not_found));
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /** Records that the vehicle has entered. */
    public void recordEntry(@NonNull Booking booking, @NonNull DataCallback<Void> callback) {
        if (!ready(callback)) return;
        String uid = staffUid();
        String b = Constants.NODE_BOOKINGS + "/" + booking.getId();
        Map<String, Object> u = new HashMap<>();
        u.put(b + "/status", Constants.BOOKING_ACTIVE);
        u.put(b + "/entryTime", ServerValue.TIMESTAMP);
        u.put(b + "/entryBy", uid);
        u.put(slotStatusPath(booking), Constants.SLOT_OCCUPIED);
        u.put(newLogPath(), log(booking, Constants.GATE_ENTRY, uid, false));
        apply(u, R.string.gate_err_entry_duplicate, callback);
    }

    /**
     * Records that the vehicle has left (Step 17: with the final bill), in ONE atomic update:
     * <pre>
     * bookings/{id}: ACTIVE → COMPLETED, exitTime, exitBy, actualMinutes, overdueMinutes,
     *                overdueCharge, finalCharge, extraCharge, extraPaymentId
     * slots/{loc}/{slot}/status = AVAILABLE           (slot released)
     * slotSchedule … blocks after the exit = deleted  (unused booked time can be booked again)
     * payments/{txn}  cash PENDING → SUCCESS          (cash collected)
     * payments/{new}  extra overdue charge (SUCCESS, simulated, cash at the gate)
     * entryExitLogs/{id} EXIT with duration and charges
     * notifications/{customer} receipt
     * </pre>
     * @param settlement the bill from PricingPolicy.settle (worked out at the moment of exit)
     */
    public void recordExit(@NonNull Booking booking, @Nullable Payment payment,
                           @NonNull PricingPolicy.Settlement settlement, @NonNull DataCallback<Void> callback) {
        if (!ready(callback)) return;
        String uid = staffUid();
        long now = System.currentTimeMillis();
        String b = Constants.NODE_BOOKINGS + "/" + booking.getId();
        boolean collectCash = payment != null && payment.isPending()
                && Constants.PAYMENT_CASH.equals(payment.getMethod());

        Map<String, Object> u = new HashMap<>();
        u.put(b + "/status", Constants.BOOKING_COMPLETED);
        u.put(b + "/exitTime", ServerValue.TIMESTAMP);
        u.put(b + "/exitBy", uid);
        u.put(b + "/actualMinutes", settlement.actualMinutes);
        u.put(b + "/overdueMinutes", settlement.overdueMinutes);
        u.put(b + "/overdueCharge", settlement.overdueCharge);
        u.put(b + "/finalCharge", settlement.finalCharge);
        u.put(b + "/extraCharge", settlement.extraDue);

        // Release the slot now, and the rest of the booked time if leaving early
        u.put(slotStatusPath(booking), Constants.SLOT_AVAILABLE);
        for (String path : futureBlockPaths(booking, now)) u.put(path, null);

        if (collectCash) {
            String p = Constants.NODE_PAYMENTS + "/" + payment.getTransactionId();
            u.put(p + "/status", Constants.PAYMENT_SUCCESS);
            u.put(p + "/collectedBy", uid);
            u.put(p + "/collectedAt", ServerValue.TIMESTAMP);
        }
        if (settlement.extraDue > 0) {
            String txn = PaymentRepository.newTransactionId();
            Map<String, Object> extra = new HashMap<>();
            extra.put("transactionId", txn);
            extra.put("bookingId", booking.getId());
            extra.put("bookingCode", booking.getBookingCode());
            extra.put("userId", booking.getUserId());
            extra.put("locationName", booking.getLocationName());
            extra.put("slotNumber", booking.getSlotNumber());
            extra.put("durationMinutes", settlement.chargedOverdueMinutes);
            extra.put("amount", settlement.extraDue);
            extra.put("method", Constants.PAYMENT_CASH);
            extra.put("status", Constants.PAYMENT_SUCCESS);
            extra.put("purpose", Payment.PURPOSE_OVERSTAY);
            extra.put("simulated", true);
            extra.put("createdAt", ServerValue.TIMESTAMP);
            extra.put("collectedAt", ServerValue.TIMESTAMP);
            extra.put("collectedBy", uid);
            u.put(Constants.NODE_PAYMENTS + "/" + txn, extra);
            u.put(b + "/extraPaymentId", txn);
        }

        Map<String, Object> log = log(booking, Constants.GATE_EXIT, uid, false);
        log.put("actualMinutes", settlement.actualMinutes);
        log.put("overdueMinutes", settlement.overdueMinutes);
        log.put("finalCharge", settlement.finalCharge);
        log.put("extraCharge", settlement.extraDue);
        double collected = (collectCash ? booking.getAmount() : 0) + settlement.extraDue;
        if (collected > 0) log.put("cashCollected", collected);
        u.put(newLogPath(), log);

        // Receipt for the customer
        NotificationRepository.addToUpdate(db(), u, booking.getUserId(), booking.getId(),
                context.getString(R.string.notify_booking_completed_title),
                // Mentions the time parked and, if they stayed too long, the extra charge
                context.getString(settlement.isOverdue() ? R.string.gate_notify_exit_overdue : R.string.gate_notify_exit_msg,
                        booking.getLocationName(), FormatUtils.minutes(context, settlement.actualMinutes),
                        FormatUtils.money(settlement.finalCharge), FormatUtils.money(settlement.extraDue)),
                Constants.NOTIFICATION_BOOKING_COMPLETION);
        if (collectCash) {
            NotificationRepository.addToUpdate(db(), u, booking.getUserId(), booking.getId(),
                    context.getString(R.string.notify_payment_confirmed_title),
                    context.getString(R.string.notify_payment_confirmed_message,
                            booking.getBookingCode(), booking.getLocationName()),
                    Constants.NOTIFICATION_PAYMENT_CONFIRMATION);
        }

        apply(u, R.string.gate_err_exit_duplicate, new DataCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
                BookingReminderScheduler.cancel(context, booking.getId());
                callback.onSuccess(null);
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    /** Schedule blocks of the booking that start at or after {@code now} (not used any more). */
    @NonNull
    static List<String> futureBlockPaths(@NonNull Booking b, long now) {
        List<String> all = BookingRepository.blockPaths(b);
        List<String> future = new ArrayList<>();
        long blockMs = Constants.BLOCK_MINUTES * 60_000L;
        for (int i = 0; i < all.size(); i++) {
            if (b.getStartTime() + i * blockMs >= now) future.add(all.get(i));
        }
        return future;
    }

    // ================================================================== parking log (Step 17)

    /** The latest {@code limit} entries / exits from entryExitLogs, newest first, live. */
    @NonNull
    public Subscription observeLogs(int limit, @NonNull DataCallback<List<AdminActivity>> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return Subscription.EMPTY;
        }
        return Subscription.listen(db().child(Constants.NODE_ENTRY_EXIT_LOGS).orderByChild("at").limitToLast(limit),
                new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<AdminActivity> list = new ArrayList<>();
                        for (DataSnapshot c : snapshot.getChildren()) {
                            AdminActivity a = toActivity(c);
                            if (a != null) list.add(a);
                        }
                        list.sort((x, y) -> Long.compare(y.time, x.time));
                        callback.onSuccess(list);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
                    }
                });
    }

    @Nullable
    private AdminActivity toActivity(@NonNull DataSnapshot c) {
        String type = c.child("type").getValue(String.class);
        Long at = c.child("at").getValue(Long.class);
        if (type == null || at == null) return null;
        String plate = String.valueOf(c.child("vehicleNumber").getValue(String.class));
        String code = String.valueOf(c.child("bookingCode").getValue(String.class));
        String slot = String.valueOf(c.child("slotId").getValue(String.class));
        String bookingId = c.child("bookingId").getValue(String.class);
        if (Constants.GATE_ENTRY.equals(type)) {
            return new AdminActivity(AdminActivity.Type.ENTRY, context.getString(R.string.gate_log_entry, plate),
                    context.getString(R.string.gate_log_entry_detail, code, slot), at, bookingId, null);
        }
        Long minutes = c.child("actualMinutes").getValue(Long.class);
        Double total = c.child("finalCharge").getValue(Double.class);
        Double extra = c.child("extraCharge").getValue(Double.class);
        String parked = FormatUtils.minutes(context, minutes == null ? 0 : minutes);
        String detail = extra != null && extra > 0
                ? context.getString(R.string.gate_log_exit_extra, code, parked, FormatUtils.money(total == null ? 0 : total), FormatUtils.money(extra))
                : context.getString(R.string.gate_log_exit_detail, code, parked, FormatUtils.money(total == null ? 0 : total));
        return new AdminActivity(AdminActivity.Type.EXIT, context.getString(R.string.gate_log_exit, plate), detail, at, bookingId, null);
    }

    // ================================================================== helpers

    private void apply(@NonNull Map<String, Object> updates, int duplicateMessage,
                       @NonNull DataCallback<Void> callback) {
        db().updateChildren(updates)
                .addOnSuccessListener(x -> callback.onSuccess(null))
                .addOnFailureListener(e -> {
                    boolean denied = e.getMessage() != null
                            && e.getMessage().toLowerCase(Locale.ROOT).contains("permission");
                    callback.onError(denied ? context.getString(duplicateMessage)
                            : FirebaseErrorMapper.fromDatabase(context, e));
                });
    }

    @NonNull
    private static Map<String, Object> log(@NonNull Booking b, @NonNull String type, @NonNull String uid,
                                           boolean cashCollected) {
        Map<String, Object> log = new HashMap<>();
        log.put("bookingId", b.getId());
        log.put("bookingCode", b.getBookingCode());
        log.put("type", type);
        log.put("at", ServerValue.TIMESTAMP);
        log.put("by", uid);
        log.put("vehicleNumber", b.getVehicleNumber());
        log.put("locationId", b.getLocationId());
        log.put("slotId", b.getSlotId());
        if (cashCollected) log.put("cashCollected", b.getAmount());
        return log;
    }

    @NonNull
    private static String slotStatusPath(@NonNull Booking b) {
        return Constants.NODE_SLOTS + "/" + b.getLocationId() + "/" + b.getSlotId() + "/status";
    }

    @NonNull
    private String newLogPath() {
        String key = db().child(Constants.NODE_ENTRY_EXIT_LOGS).push().getKey();
        return Constants.NODE_ENTRY_EXIT_LOGS + "/" + key;
    }

    @NonNull
    private static String staffUid() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u == null ? "" : u.getUid();
    }

    private boolean ready(@NonNull DataCallback<?> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return false;
        }
        if (!NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return false;
        }
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            callback.onError(context.getString(R.string.err_session_expired));
            return false;
        }
        return true;
    }

    private DatabaseReference db() {
        return FirebaseDatabase.getInstance().getReference();
    }
}
