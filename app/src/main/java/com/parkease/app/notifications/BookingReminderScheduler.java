package com.parkease.app.notifications;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.parkease.app.models.Booking;
import com.parkease.app.utils.Constants;

import java.util.concurrent.TimeUnit;

/** Schedules persistent start and end-of-booking reminders for confirmed bookings. */
public final class BookingReminderScheduler {

    static final String KEY_BOOKING_ID = "booking_id";
    /** Tag on every reminder, so all of them can be cancelled at logout. */
    private static final String TAG_ALL = "booking_reminder";
    static final String KEY_UID = "uid";
    static final String KEY_TYPE = "notification_type";
    private static final long UPCOMING_MINUTES = 60;
    private static final long DURATION_MINUTES = 15;

    private BookingReminderScheduler() { }

    public static void schedule(@NonNull Context context, @NonNull Booking booking) {
        if (booking.getId() == null || booking.getUserId() == null
                || booking.getEndTime() <= System.currentTimeMillis()) return;
        if (!Constants.BOOKING_CONFIRMED.equals(booking.getStatus())
                && !Constants.BOOKING_ACTIVE.equals(booking.getStatus())) return;

        long now = System.currentTimeMillis();
        if (Constants.BOOKING_CONFIRMED.equals(booking.getStatus())
                && booking.getStartTime() > now) {
            long startReminderAt = Math.max(now, booking.getStartTime()
                    - TimeUnit.MINUTES.toMillis(UPCOMING_MINUTES));
            enqueue(context, booking, Constants.NOTIFICATION_UPCOMING_REMINDER, startReminderAt - now);
        }
        long durationReminderAt = Math.max(now, booking.getEndTime()
                - TimeUnit.MINUTES.toMillis(DURATION_MINUTES));
        if (durationReminderAt < booking.getEndTime()) {
            enqueue(context, booking, Constants.NOTIFICATION_DURATION_REMINDER, durationReminderAt - now);
        }
    }

    public static void cancel(@NonNull Context context, @NonNull String bookingId) {
        WorkManager manager = WorkManager.getInstance(context);
        manager.cancelUniqueWork(workName(bookingId, Constants.NOTIFICATION_UPCOMING_REMINDER));
        manager.cancelUniqueWork(workName(bookingId, Constants.NOTIFICATION_DURATION_REMINDER));
    }

    /** Logout: the next person using this phone must not get the previous user's reminders. */
    public static void cancelAll(@NonNull Context context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG_ALL);
    }

    private static void enqueue(@NonNull Context context, @NonNull Booking booking,
                                @NonNull String type, long delayMillis) {
        Data input = new Data.Builder()
                .putString(KEY_BOOKING_ID, booking.getId())
                .putString(KEY_UID, booking.getUserId())
                .putString(KEY_TYPE, type)
                .build();
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(BookingReminderWorker.class)
                .setInputData(input)
                .setConstraints(constraints)
                .setInitialDelay(Math.max(0, delayMillis), TimeUnit.MILLISECONDS)
                .addTag(TAG_ALL)
                .build();
        WorkManager.getInstance(context).enqueueUniqueWork(workName(booking.getId(), type),
                ExistingWorkPolicy.KEEP, request);
    }

    @NonNull
    private static String workName(@NonNull String bookingId, @NonNull String type) {
        return "booking_reminder_" + bookingId + "_" + type;
    }
}
