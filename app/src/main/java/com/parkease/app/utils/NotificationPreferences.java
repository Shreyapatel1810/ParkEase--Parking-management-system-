package com.parkease.app.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.parkease.app.models.AppNotification;
import com.parkease.app.utils.Constants;

import java.util.ArrayList;
import java.util.List;

/** Local preferences for which notification categories appear in the user's inbox. */
public final class NotificationPreferences {

    private static final String PREFS = "parkease_notification_settings";
    private static final String KEY_BOOKING_UPDATES = "show_booking_updates";
    private static final String KEY_ACCOUNT_UPDATES = "show_account_updates";

    private NotificationPreferences() { }

    public static boolean isBookingUpdatesEnabled(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_BOOKING_UPDATES, true);
    }

    public static boolean isAccountUpdatesEnabled(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_ACCOUNT_UPDATES, true);
    }

    public static void setBookingUpdatesEnabled(@NonNull Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_BOOKING_UPDATES, enabled).apply();
    }

    public static void setAccountUpdatesEnabled(@NonNull Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ACCOUNT_UPDATES, enabled).apply();
    }

    @NonNull
    public static List<AppNotification> filter(@NonNull List<AppNotification> notifications,
                                               boolean bookingUpdates, boolean accountUpdates) {
        List<AppNotification> filtered = new ArrayList<>();
        for (AppNotification notification : notifications) {
            String type = notification.getType();
            if (isBookingUpdate(type) && !bookingUpdates) continue;
            if ("ACCOUNT".equals(type) && !accountUpdates) continue;
            filtered.add(notification);
        }
        return filtered;
    }

    private static boolean isBookingUpdate(String type) {
        return Constants.NOTIFICATION_BOOKING_CONFIRMATION.equals(type)
                || Constants.NOTIFICATION_PAYMENT_CONFIRMATION.equals(type)
                || Constants.NOTIFICATION_BOOKING_CANCELLATION.equals(type)
                || Constants.NOTIFICATION_BOOKING_COMPLETION.equals(type)
                || Constants.NOTIFICATION_UPCOMING_REMINDER.equals(type)
                || Constants.NOTIFICATION_DURATION_REMINDER.equals(type)
                || "BOOKING".equals(type);
    }

    private static SharedPreferences prefs(Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        String uid = user == null ? "anonymous" : user.getUid();
        return context.getApplicationContext().getSharedPreferences(
                PREFS + "_" + uid, Context.MODE_PRIVATE);
    }
}
