package com.parkease.app.notifications;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.messaging.FirebaseMessaging;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseHelper;

/** Registers this signed-in device for trusted-server FCM sends. */
public final class FcmTokenManager {

    private static final String TAG = "FcmTokenManager";

    private FcmTokenManager() { }

    public static void sync(@NonNull Context context) {
        if (!FirebaseHelper.isConfigured(context)) return;
        if (FirebaseAuth.getInstance().getCurrentUser() == null) return;
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> save(context, token))
                .addOnFailureListener(error -> Log.w(TAG, "Could not retrieve this device's FCM token", error));
    }

    /**
     * Logout: deletes this phone's FCM token, so pushes meant for the old account can't reach
     * the next user. A fresh token is created and saved at the next login.
     */
    public static void clear(@NonNull Context context) {
        if (!FirebaseHelper.isConfigured(context)) return;
        FirebaseMessaging.getInstance().deleteToken()
                .addOnFailureListener(error -> Log.w(TAG, "Could not delete this device's FCM token", error));
    }

    public static void save(@NonNull Context context, @NonNull String token) {
        if (!FirebaseHelper.isConfigured(context)) return;
        String uid = FirebaseAuth.getInstance().getCurrentUser() == null
                ? null : FirebaseAuth.getInstance().getCurrentUser().getUid();
        if (uid == null) return;
        FirebaseDatabase.getInstance().getReference(Constants.NODE_USERS)
                .child(uid).child("fcmTokens").child(token).setValue(true)
                .addOnFailureListener(error -> Log.w(TAG, "Could not save this device's FCM token", error));
    }
}
