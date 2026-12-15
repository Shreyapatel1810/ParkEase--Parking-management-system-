package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.database.FirebaseDatabase;
import com.parkease.app.R;
import com.parkease.app.models.PricingPolicy;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;

/**
 * STEP 17 – Reads / saves the pricing rules at  appConfig/pricing.
 * Everyone logged in may read them (to show prices); only admins may change them (rules).
 */
public class PricingRepository {

    private final Context context;

    public PricingRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** Loads the rules; if they aren't set (or can't be read) the defaults are used. */
    public void load(@NonNull DataCallback<PricingPolicy> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onSuccess(new PricingPolicy());
            return;
        }
        FirebaseDatabase.getInstance().getReference(Constants.NODE_APP_CONFIG).child("pricing").get()
                .addOnSuccessListener(s -> {
                    PricingPolicy p = s.getValue(PricingPolicy.class);
                    callback.onSuccess(p != null ? p : new PricingPolicy());
                })
                .addOnFailureListener(e -> callback.onSuccess(new PricingPolicy()));
    }

    /** Admin only (enforced by the database rules). */
    public void save(@NonNull PricingPolicy policy, @NonNull DataCallback<Void> callback) {
        if (!NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return;
        }
        FirebaseDatabase.getInstance().getReference(Constants.NODE_APP_CONFIG).child("pricing").setValue(policy)
                .addOnSuccessListener(x -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }
}
