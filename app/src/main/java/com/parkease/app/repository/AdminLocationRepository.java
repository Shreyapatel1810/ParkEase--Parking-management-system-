package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.parkease.app.R;
import com.parkease.app.models.Booking;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STEP 16 – Admin: parking locations and their slots.
 * Every write here is allowed only for role "admin" by the Firebase rules.
 */
public class AdminLocationRepository {

    private final Context context;

    public AdminLocationRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    // ================================================================== locations

    /** Every location (active and inactive), A→Z, updated live. */
    @NonNull
    public Subscription observeAll(@NonNull DataCallback<List<ParkingLocation>> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return Subscription.EMPTY;
        }
        return Subscription.listen(db().child(Constants.NODE_LOCATIONS), new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<ParkingLocation> list = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    ParkingLocation l = child.getValue(ParkingLocation.class);
                    if (l != null) {
                        l.setId(child.getKey());
                        list.add(l);
                    }
                }
                list.sort((a, b) -> String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName())));
                callback.onSuccess(list);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
            }
        });
    }

    /**
     * Adds (existing == null) or updates a location.
     * @param fields name, address, city, latitude, longitude, carRatePerHour, bikeRatePerHour,
     *               openTime, closeTime, amenities, imageUrl, active (and code for a new one)
     * @param callback gets the location ID
     */
    public void save(@Nullable ParkingLocation existing, @NonNull Map<String, Object> fields,
                     @NonNull DataCallback<String> callback) {
        if (!ready(callback)) return;
        if (existing != null) {
            Map<String, Object> u = new HashMap<>();
            for (Map.Entry<String, Object> e : fields.entrySet()) {
                if (!"code".equals(e.getKey())) {   // the code never changes (slot IDs use it)
                    u.put(Constants.NODE_LOCATIONS + "/" + existing.getId() + "/" + e.getKey(), e.getValue());
                }
            }
            db().updateChildren(u)
                    .addOnSuccessListener(x -> callback.onSuccess(existing.getId()))
                    .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
            return;
        }

        // New: the code must be unique
        String code = String.valueOf(fields.get("code"));
        db().child(Constants.NODE_LOCATIONS).orderByChild("code").equalTo(code).limitToFirst(1).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.hasChildren()) {
                        callback.onError(context.getString(R.string.ale_err_code_taken));
                        return;
                    }
                    String id = "LOC_" + code;
                    Map<String, Object> m = new HashMap<>(fields);
                    m.put("totalSlots", 0);
                    m.put("availableSlots", 0);
                    m.put("avgRating", 0);
                    m.put("reviewCount", 0);
                    m.put("ratingSum", 0);
                    m.put("createdAt", ServerValue.TIMESTAMP);
                    db().child(Constants.NODE_LOCATIONS).child(id).setValue(m)
                            .addOnSuccessListener(x -> callback.onSuccess(id))
                            .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /**
     * Deletes a location with its slots, schedules and reviews – but ONLY if no upcoming or
     * active booking uses it (checked first). Past bookings are kept for history.
     */
    public void delete(@NonNull ParkingLocation location, @NonNull DataCallback<Void> callback) {
        if (!ready(callback)) return;
        countLiveBookings(location.getId(), null, new DataCallback<Integer>() {
            @Override
            public void onSuccess(Integer live) {
                if (live > 0) {
                    callback.onError(context.getString(R.string.ale_delete_blocked, live));
                    return;
                }
                Map<String, Object> u = new HashMap<>();
                u.put(Constants.NODE_LOCATIONS + "/" + location.getId(), null);
                u.put(Constants.NODE_SLOTS + "/" + location.getId(), null);
                u.put(Constants.NODE_SLOT_SCHEDULE + "/" + location.getId(), null);
                u.put(Constants.NODE_REVIEWS + "/" + location.getId(), null);
                db().updateChildren(u)
                        .addOnSuccessListener(x -> callback.onSuccess(null))
                        .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    /**
     * Number of bookings that are still "live" (hold waiting for payment, confirmed or parked,
     * and not ended) at a location – or for one slot when slotId is given.
     */
    public void countLiveBookings(@NonNull String locationId, @Nullable String slotId,
                                  @NonNull DataCallback<Integer> callback) {
        db().child(Constants.NODE_BOOKINGS).orderByChild("locationId").equalTo(locationId).get()
                .addOnSuccessListener(snapshot -> {
                    long now = System.currentTimeMillis();
                    int count = 0;
                    for (DataSnapshot child : snapshot.getChildren()) {
                        Booking b = child.getValue(Booking.class);
                        if (b == null || (slotId != null && !slotId.equals(b.getSlotId()))) continue;
                        if (isLive(b, now)) count++;
                    }
                    callback.onSuccess(count);
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /** A booking that still needs its slot: active hold, confirmed (not ended) or parked. */
    @VisibleForTesting
    static boolean isLive(@NonNull Booking b, long now) {
        return b.isActive() || (b.isConfirmed() && b.getEndTime() > now) || b.isHoldActive(now);
    }

    // ================================================================== slots

    /**
     * Adds {@code count} slots to one floor + zone, numbered after the highest existing number,
     * e.g. SGH01-1-B-021 … with labels "B-21" …
     */
    public void addSlots(@NonNull ParkingLocation location, @NonNull String floor, @NonNull String zone,
                         @NonNull String vehicleType, int count, double price,
                         @NonNull List<ParkingSlot> existing, @NonNull DataCallback<Integer> callback) {
        if (!ready(callback)) return;
        List<String> existingIds = new ArrayList<>();
        for (ParkingSlot s : existing) existingIds.add(s.getId());
        int start = nextNumber(location.getCode(), floor, zone, existingIds);
        if (start + count - 1 > 999) {
            callback.onError(context.getString(R.string.as_err_zone_full, zone, floor));
            return;
        }
        Map<String, Object> u = new HashMap<>();
        for (int n = start; n < start + count; n++) {
            Map<String, Object> slot = new HashMap<>();
            slot.put("slotNumber", slotLabel(zone, n));
            slot.put("floor", floor);
            slot.put("zone", zone);
            slot.put("vehicleType", vehicleType);
            slot.put("status", Constants.SLOT_AVAILABLE);
            slot.put("pricePerHour", price);
            u.put(Constants.NODE_SLOTS + "/" + location.getId() + "/" + slotId(location.getCode(), floor, zone, n), slot);
        }
        int total = existing.size() + count;
        int available = countAvailable(existing) + count;
        u.put(Constants.NODE_LOCATIONS + "/" + location.getId() + "/totalSlots", total);
        u.put(Constants.NODE_LOCATIONS + "/" + location.getId() + "/availableSlots", available);
        db().updateChildren(u)
                .addOnSuccessListener(x -> callback.onSuccess(count))
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /** Saves a slot's label, type, price and maintenance status (and the location counters). */
    public void updateSlot(@NonNull ParkingLocation location, @NonNull ParkingSlot slot, @NonNull String label,
                           @NonNull String vehicleType, double price, boolean maintenance,
                           @NonNull List<ParkingSlot> all, @NonNull DataCallback<Void> callback) {
        if (!ready(callback)) return;
        if (maintenance && Constants.SLOT_OCCUPIED.equals(slot.getStatus())) {
            callback.onError(context.getString(R.string.as_err_occupied));
            return;
        }
        String newStatus = maintenance ? Constants.SLOT_MAINTENANCE
                : slot.isMaintenance() ? Constants.SLOT_AVAILABLE : slot.getStatus();
        String p = Constants.NODE_SLOTS + "/" + location.getId() + "/" + slot.getId();
        Map<String, Object> u = new HashMap<>();
        u.put(p + "/slotNumber", label);
        u.put(p + "/vehicleType", vehicleType);
        u.put(p + "/pricePerHour", price);
        u.put(p + "/status", newStatus);

        int available = 0;
        for (ParkingSlot s : all) {
            String st = s.getId().equals(slot.getId()) ? newStatus : s.getStatus();
            if (Constants.SLOT_AVAILABLE.equals(st)) available++;
        }
        u.put(Constants.NODE_LOCATIONS + "/" + location.getId() + "/availableSlots", available);
        db().updateChildren(u)
                .addOnSuccessListener(x -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /** Deletes a slot – only when no upcoming / active booking uses it. */
    public void deleteSlot(@NonNull ParkingLocation location, @NonNull ParkingSlot slot,
                           @NonNull List<ParkingSlot> all, @NonNull DataCallback<Void> callback) {
        if (!ready(callback)) return;
        countLiveBookings(location.getId(), slot.getId(), new DataCallback<Integer>() {
            @Override
            public void onSuccess(Integer live) {
                if (live > 0) {
                    callback.onError(context.getString(R.string.as_busy_blocked, slot.getSlotNumber(), live));
                    return;
                }
                List<ParkingSlot> rest = new ArrayList<>(all);
                rest.removeIf(s -> s.getId().equals(slot.getId()));
                Map<String, Object> u = new HashMap<>();
                u.put(Constants.NODE_SLOTS + "/" + location.getId() + "/" + slot.getId(), null);
                u.put(Constants.NODE_LOCATIONS + "/" + location.getId() + "/totalSlots", rest.size());
                u.put(Constants.NODE_LOCATIONS + "/" + location.getId() + "/availableSlots", countAvailable(rest));
                db().updateChildren(u)
                        .addOnSuccessListener(x -> callback.onSuccess(null))
                        .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    // ================================================================== pure helpers (unit-tested)

    private static final Pattern CODE = Pattern.compile("^[A-Z0-9]{3,8}$");

    /** @return 0 if the location code is valid, else the error message. */
    @StringRes
    public static int validateCode(@Nullable String code) {
        return code != null && CODE.matcher(code).matches() ? 0 : R.string.ale_err_code;
    }

    /** "SGH01", "1", "B", 21 → "SGH01-1-B-021" */
    @NonNull
    public static String slotId(@NonNull String code, @NonNull String floor, @NonNull String zone, int number) {
        return String.format(Locale.US, "%s-%s-%s-%03d", code, floor, zone, number);
    }

    /** "B", 7 → "B-07";  "B", 123 → "B-123" */
    @NonNull
    public static String slotLabel(@NonNull String zone, int number) {
        return String.format(Locale.US, "%s-%02d", zone, number);
    }

    /** The first free number in a floor + zone (1 if the zone is new). */
    public static int nextNumber(@NonNull String code, @NonNull String floor, @NonNull String zone,
                                 @NonNull List<String> existingIds) {
        Pattern p = Pattern.compile("^" + Pattern.quote(code + "-" + floor + "-" + zone + "-") + "(\\d{3})$");
        int max = 0;
        for (String id : existingIds) {
            Matcher m = p.matcher(id);
            if (m.matches()) max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return max + 1;
    }

    public static int countAvailable(@NonNull List<ParkingSlot> slots) {
        int n = 0;
        for (ParkingSlot s : slots) if (Constants.SLOT_AVAILABLE.equals(s.getStatus())) n++;
        return n;
    }

    // ================================================================== helpers

    private boolean ready(@NonNull DataCallback<?> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return false;
        }
        if (!NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return false;
        }
        return true;
    }

    private DatabaseReference db() {
        return FirebaseDatabase.getInstance().getReference();
    }
}
