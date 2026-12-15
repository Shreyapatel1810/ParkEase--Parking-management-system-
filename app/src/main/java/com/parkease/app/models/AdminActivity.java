package com.parkease.app.models;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * STEP 15 – One line in the admin dashboard's "Recent activity" feed (not stored in Firebase –
 * it is worked out from bookings and users by {@link DashboardStats}).
 */
public class AdminActivity {

    public enum Type { BOOKED, CANCELLED, ENTRY, EXIT, NEW_CUSTOMER }

    @NonNull public final Type type;
    @NonNull public final String title;
    @NonNull public final String detail;
    public final long time;
    /** The booking to open when tapped, or null. */
    @Nullable public final String bookingId;
    /** The customer to open when tapped, or null. */
    @Nullable public final String userId;

    public AdminActivity(@NonNull Type type, @NonNull String title, @NonNull String detail, long time,
                         @Nullable String bookingId, @Nullable String userId) {
        this.type = type;
        this.title = title;
        this.detail = detail;
        this.time = time;
        this.bookingId = bookingId;
        this.userId = userId;
    }
}
