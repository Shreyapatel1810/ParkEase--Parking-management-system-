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
import java.util.Map;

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

        Map<String, Object> values = new HashMap<>();
        values.put("bookingId", booking.getId());
        values.put("reviewerId", user.getUid());
        values.put("userName", cleanedName);
        values.put("rating", rating);
        values.put("comment", cleanedComment);
        values.put("createdAt", System.currentTimeMillis());
        save(booking, values, rating, 1, callback);
    }

    /**
     * Saves the review AND the location's rating counters (reviewCount + 1, ratingSum + stars)
     * in one atomic update, so the Home / Explore cards show the new average straight away.
     * The rules allow a customer to change those counters only by exactly this review, and
     * only once per completed booking (a second review of the same booking is rejected).
     */
    private void save(@NonNull Booking booking, @NonNull Map<String, Object> review, int rating,
                      int attempt, @NonNull DataCallback<Void> callback) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        String locationId = booking.getLocationId();
        String reviewPath = Constants.NODE_REVIEWS + "/" + locationId + "/" + booking.getId();
        root.child(Constants.NODE_LOCATIONS).child(locationId).get()
                .addOnSuccessListener(location -> {
                    Map<String, Object> u = new HashMap<>();
                    u.put(reviewPath, review);
                    Long count = location.child("reviewCount").getValue(Long.class);
                    Double sum = location.child("ratingSum").getValue(Double.class);
                    RatingUpdate next = nextRating(sum, count == null ? 0 : count.intValue(), rating);
                    if (next != null) {
                        String l = Constants.NODE_LOCATIONS + "/" + locationId;
                        u.put(l + "/reviewCount", next.count);
                        u.put(l + "/ratingSum", next.sum);
                        u.put(l + "/lastReviewId", booking.getId());
                    }
                    root.updateChildren(u)
                            .addOnSuccessListener(x -> callback.onSuccess(null))
                            .addOnFailureListener(e -> onSaveFailed(booking, review, rating, attempt, reviewPath, e, callback));
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, e)));
    }

    /** Rejected: already reviewed? Otherwise another review changed the counters → try once more. */
    private void onSaveFailed(@NonNull Booking booking, @NonNull Map<String, Object> review, int rating, int attempt,
                              @NonNull String reviewPath, @NonNull Exception error, @NonNull DataCallback<Void> callback) {
        FirebaseDatabase.getInstance().getReference(reviewPath).get()
                .addOnSuccessListener(existing -> {
                    if (existing.exists()) {
                        callback.onError(context.getString(R.string.review_err_duplicate));
                    } else if (attempt < 2) {
                        save(booking, review, rating, attempt + 1, callback);
                    } else {
                        callback.onError(FirebaseErrorMapper.fromDatabase(context, error));
                    }
                })
                .addOnFailureListener(e -> callback.onError(FirebaseErrorMapper.fromDatabase(context, error)));
    }

    /** New counters after one more review. */
    public static final class RatingUpdate {
        public final int count;
        public final double sum;

        RatingUpdate(int count, double sum) {
            this.count = count;
            this.sum = sum;
        }
    }

    /**
     * @return the new reviewCount / ratingSum, or null for old sample data that has reviews but
     *         no ratingSum yet (re-run "Add sample data" to add it) – then only the review is saved.
     */
    @Nullable
    public static RatingUpdate nextRating(@Nullable Double ratingSum, int reviewCount, int rating) {
        if (ratingSum == null && reviewCount > 0) return null;
        return new RatingUpdate(reviewCount + 1, (ratingSum == null ? 0 : ratingSum) + rating);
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
