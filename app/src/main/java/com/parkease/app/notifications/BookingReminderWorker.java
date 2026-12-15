package com.parkease.app.notifications;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.parkease.app.R;
import com.parkease.app.models.Booking;
import com.parkease.app.repository.NotificationRepository;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseHelper;

import java.util.concurrent.ExecutionException;

/** Revalidates a booking before writing its reminder to the inbox and Android notification shade. */
public class BookingReminderWorker extends Worker {

    private static final String TAG = "BookingReminderWorker";

    public BookingReminderWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
        String bookingId = getInputData().getString(BookingReminderScheduler.KEY_BOOKING_ID);
        String uid = getInputData().getString(BookingReminderScheduler.KEY_UID);
        String type = getInputData().getString(BookingReminderScheduler.KEY_TYPE);
        if (bookingId == null || uid == null || type == null) return Result.failure();
        if (!FirebaseHelper.isConfigured(getApplicationContext())) return Result.retry();
        if (FirebaseAuth.getInstance().getCurrentUser() == null
                || !uid.equals(FirebaseAuth.getInstance().getCurrentUser().getUid())) return Result.success();

        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        try {
            DataSnapshot snapshot = Tasks.await(root.child(Constants.NODE_BOOKINGS).child(bookingId).get());
            Booking booking = snapshot.getValue(Booking.class);
            if (booking == null || !uid.equals(booking.getUserId()) || !shouldNotify(booking, type)) {
                return Result.success();
            }

            String notificationId = "reminder_" + bookingId + "_" + type;
            DatabaseReference inboxRecord = root.child(Constants.NODE_NOTIFICATIONS)
                    .child(uid).child(notificationId);
            if (!Tasks.await(inboxRecord.get()).exists()) {
                String title;
                String message;
                if (Constants.NOTIFICATION_UPCOMING_REMINDER.equals(type)) {
                    title = getApplicationContext().getString(R.string.notify_upcoming_title);
                    message = getApplicationContext().getString(R.string.notify_upcoming_message,
                            booking.getLocationName(), booking.getSlotNumber());
                } else {
                    title = getApplicationContext().getString(R.string.notify_duration_title);
                    message = getApplicationContext().getString(R.string.notify_duration_message,
                            booking.getLocationName());
                }
                Tasks.await(inboxRecord.setValue(NotificationRepository.createRecord(
                        bookingId, title, message, type)));
                ParkEaseNotificationPresenter.show(getApplicationContext(), notificationId.hashCode(),
                        title, message);
            }
            return Result.success();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "Booking reminder was interrupted", error);
            return Result.retry();
        } catch (ExecutionException error) {
            Log.e(TAG, "Could not load or save a booking reminder", error);
            return Result.retry();
        }
    }

    private static boolean shouldNotify(@NonNull Booking booking, @NonNull String type) {
        long now = System.currentTimeMillis();
        if (Constants.NOTIFICATION_UPCOMING_REMINDER.equals(type)) {
            return Constants.BOOKING_CONFIRMED.equals(booking.getStatus()) && booking.getStartTime() > now;
        }
        return Constants.NOTIFICATION_DURATION_REMINDER.equals(type)
                && (Constants.BOOKING_CONFIRMED.equals(booking.getStatus())
                || Constants.BOOKING_ACTIVE.equals(booking.getStatus()))
                && booking.getEndTime() > now;
    }
}
