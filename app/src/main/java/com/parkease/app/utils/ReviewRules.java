package com.parkease.app.utils;

import androidx.annotation.NonNull;

import com.parkease.app.models.Booking;

/** Small, Firebase-independent rules for submitting a parking review. */
public final class ReviewRules {

    public static final int MAX_COMMENT_LENGTH = 500;

    private ReviewRules() { }

    public static boolean canReview(@NonNull Booking booking, @NonNull String uid) {
        return Constants.BOOKING_COMPLETED.equals(booking.getStatus())
                && booking.getId() != null && !booking.getId().trim().isEmpty()
                && booking.getLocationId() != null && !booking.getLocationId().trim().isEmpty()
                && uid.equals(booking.getUserId());
    }

    public static boolean isValidInput(int rating, @NonNull String comment) {
        return rating >= 1 && rating <= 5 && comment.length() <= MAX_COMMENT_LENGTH;
    }
}
