package com.parkease.app.ui.admin;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.FirebaseDatabase;
import com.parkease.app.R;
import com.parkease.app.models.User;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;

/**
 * STEP 15 – Checks admin access using TRUSTED role data.
 *
 * The role saved on the phone (SharedPreferences / SQLite) is NOT used, because anyone with a
 * rooted phone could edit it. Instead the user's record is read from the Firebase server:
 *  - the phone must be online (so the answer comes from the server, not the offline cache)
 *  - users/{uid}/role must be "admin" and the account must not be disabled
 * The role itself can only be set in the Firebase console – the security rules stop the app
 * from ever writing "admin". And every admin read/write is checked again by those rules.
 */
public final class AdminAccess {

    public interface Callback {
        void onGranted(@NonNull User admin);

        /** @param message why access was refused (not admin, offline, logged out…) */
        void onDenied(@NonNull String message, boolean canRetry);
    }

    private AdminAccess() { }

    public static void verify(@NonNull Context context, @NonNull Callback callback) {
        Context app = context.getApplicationContext();
        FirebaseUser fbUser = FirebaseAuth.getInstance().getCurrentUser();
        if (fbUser == null || !FirebaseHelper.isConfigured(app)) {
            callback.onDenied(app.getString(R.string.err_session_expired), false);
            return;
        }
        if (!NetworkUtils.isOnline(app)) {
            callback.onDenied(app.getString(R.string.admin_verify_offline), true);
            return;
        }
        FirebaseDatabase.getInstance().getReference(Constants.NODE_USERS).child(fbUser.getUid()).get()
                .addOnSuccessListener(snapshot -> {
                    User user = parse(snapshot, fbUser.getUid());
                    if (user != null && user.isAdmin() && !user.isBlocked()) {
                        callback.onGranted(user);
                    } else {
                        callback.onDenied(app.getString(R.string.admin_not_authorised), false);
                    }
                })
                .addOnFailureListener(e -> callback.onDenied(FirebaseErrorMapper.fromDatabase(app, e), true));
    }

    private static User parse(@NonNull DataSnapshot snapshot, @NonNull String uid) {
        User user = snapshot.getValue(User.class);
        if (user != null && user.getUid() == null) user.setUid(uid);
        return user;
    }
}
