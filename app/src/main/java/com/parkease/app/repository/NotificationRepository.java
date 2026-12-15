package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.parkease.app.R;
import com.parkease.app.models.AppNotification;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** My notifications:  notifications/{uid}/{notifId}. Newest first, updated live. */
public class NotificationRepository {

    private final Context context;

    public NotificationRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    @NonNull
    public Subscription observeMyNotifications(@NonNull DataCallback<List<AppNotification>> callback) {
        DatabaseReference ref = myNotifications();
        if (ref == null) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return Subscription.EMPTY;
        }
        return Subscription.listen(ref, new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<AppNotification> list = new ArrayList<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    AppNotification n = child.getValue(AppNotification.class);
                    if (n != null) {
                        n.setId(child.getKey());
                        list.add(n);
                    }
                }
                list.sort((a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                callback.onSuccess(list);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
            }
        });
    }

    /** Marks one notification as read (only the "isRead" field may be changed by the user). */
    public void markRead(@NonNull String notificationId) {
        DatabaseReference ref = myNotifications();
        if (ref != null) ref.child(notificationId).child("isRead").setValue(true);
    }

    public static int countUnread(@NonNull List<AppNotification> list) {
        int count = 0;
        for (AppNotification n : list) if (!n.isRead()) count++;
        return count;
    }

    /** Adds a booking event notification to an existing atomic database update. */
    @NonNull
    public static String addToUpdate(@NonNull DatabaseReference root,
                                     @NonNull Map<String, Object> updates,
                                     @NonNull String uid, @NonNull String bookingId,
                                     @NonNull String title, @NonNull String message,
                                     @NonNull String type) {
        String id = root.child(Constants.NODE_NOTIFICATIONS).child(uid).push().getKey();
        if (id == null) throw new IllegalStateException("Firebase did not create a notification ID");
        updates.put(Constants.NODE_NOTIFICATIONS + "/" + uid + "/" + id,
                createRecord(bookingId, title, message, type));
        return id;
    }

    @NonNull
    public static Map<String, Object> createRecord(@NonNull String bookingId,
                                                    @NonNull String title,
                                                    @NonNull String message,
                                                    @NonNull String type) {
        Map<String, Object> record = new HashMap<>();
        record.put("title", title);
        record.put("message", message);
        record.put("type", type);
        record.put("bookingId", bookingId);
        record.put("isRead", false);
        record.put("createdAt", ServerValue.TIMESTAMP);
        return record;
    }

    private DatabaseReference myNotifications() {
        if (!FirebaseHelper.isConfigured(context)) return null;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return null;
        return FirebaseDatabase.getInstance().getReference(Constants.NODE_NOTIFICATIONS).child(user.getUid());
    }
}
