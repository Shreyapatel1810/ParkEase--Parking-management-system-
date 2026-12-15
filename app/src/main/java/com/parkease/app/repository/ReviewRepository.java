package com.parkease.app.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;
import com.google.firebase.database.ValueEventListener;
import com.parkease.app.R;
import com.parkease.app.models.Booking;
import com.parkease.app.models.Review;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FirebaseErrorMapper;
import com.parkease.app.utils.FirebaseHelper;
import com.parkease.app.utils.NetworkUtils;
import com.parkease.app.utils.ReviewRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Reviews of one parking place: reviews/{locationId}/{bookingId}.
 * Firebase uses each completed booking ID as the key to enforce one review per visit.
 */
public class ReviewRepository {

    private final Context context;

    public ReviewRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** All reviews, newest first, so the displayed average uses the complete review set. */
    @NonNull
    public Subscription observeReviews(@NonNull String locationId, @NonNull DataCallback<List<Review>> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return Subscription.EMPTY;
        }
        return Subscription.listen(
                FirebaseDatabase.getInstance().getReference(Constants.NODE_REVIEWS).child(locationId)
                        .orderByChild("createdAt"),
                new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<Review> list = new ArrayList<>();
                        for (DataSnapshot child : snapshot.getChildren()) {
                            Review r = child.getValue(Review.class);
                            if (r != null) {
                                if (r.getBookingId() == null) {
                                    r.setBookingId(child.getKey());
                                    if (r.getReviewerId() == null) r.setReviewerId(child.getKey());
                                }
                                list.add(r);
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

    /** Creates one review for an eligible completed booking. A booking ID is the Firebase key. */
    public void submitReview(@NonNull Booking booking, @NonNull String userName, int rating,
                             @Nullable String comment, @NonNull DataCallback<Void> callback) {
        if (!FirebaseHelper.isConfigured(context)) {
            callback.onError(context.getString(R.string.err_firebase_not_configured));
            return;
        }
        if (!NetworkUtils.isOnline(context)) {
            callback.onError(context.getString(R.string.err_no_internet));
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.onError(context.getString(R.string.err_session_expired));
            return;
        }
        String cleanedComment = comment == null ? "" : comment.trim();
        String cleanedName = userName.trim();
        if (!ReviewRules.canReview(booking, user.getUid())
                || !ReviewRules.isValidInput(rating, cleanedComment)
                || cleanedName.isEmpty() || cleanedName.length() > 60) {
            callback.onError(context.getString(R.string.review_err_invalid));
            return;
        }

        Review review = new Review();
        review.setBookingId(booking.getId());
        review.setReviewerId(user.getUid());
        review.setUserName(cleanedName);
        review.setRating(rating);
        review.setComment(cleanedComment);
        review.setCreatedAt(System.currentTimeMillis());

        DatabaseReference ref = FirebaseDatabase.getInstance().getReference(Constants.NODE_REVIEWS)
                .child(booking.getLocationId()).child(booking.getId());
        ref.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                if (currentData.getValue() != null) return Transaction.abort();
                HashMap<String, Object> values = new HashMap<>();
                values.put("bookingId", review.getBookingId());
                values.put("reviewerId", review.getReviewerId());
                values.put("userName", review.getUserName());
                values.put("rating", review.getRating());
                values.put("comment", review.getComment());
                values.put("createdAt", review.getCreatedAt());
                currentData.setValue(values);
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed,
                                   @Nullable DataSnapshot currentData) {
                if (error != null) {
                    callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
                } else if (!committed) {
                    callback.onError(context.getString(R.string.review_err_duplicate));
                } else {
                    callback.onSuccess(null);
                }
            }
        });
    }

    /** Counts reviews per star (index 1..5) for the rating bars. */
    @NonNull
    public static int[] starCounts(@NonNull List<Review> reviews) {
        int[] counts = new int[6];
        for (Review r : reviews) {
            int stars = Math.max(1, Math.min(5, r.getRating()));
            counts[stars]++;
        }
        return counts;
    }
}
