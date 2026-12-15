package com.parkease.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.parkease.app.models.Booking;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.ReviewRules;

import org.junit.Test;

public class ReviewRulesTest {

    @Test
    public void onlyOwnerCanReviewCompletedBooking() {
        Booking booking = new Booking();
        booking.setId("booking-1");
        booking.setLocationId("location-1");
        booking.setUserId("customer-1");
        booking.setStatus(Constants.BOOKING_COMPLETED);

        assertTrue(ReviewRules.canReview(booking, "customer-1"));
        assertFalse(ReviewRules.canReview(booking, "customer-2"));

        booking.setStatus(Constants.BOOKING_CONFIRMED);
        assertFalse(ReviewRules.canReview(booking, "customer-1"));
    }

    @Test
    public void ratingAndCommentBoundsAreChecked() {
        assertTrue(ReviewRules.isValidInput(1, ""));
        assertTrue(ReviewRules.isValidInput(5, "Good parking"));
        assertFalse(ReviewRules.isValidInput(0, ""));
        assertFalse(ReviewRules.isValidInput(6, ""));
        assertFalse(ReviewRules.isValidInput(5, repeat('x', ReviewRules.MAX_COMMENT_LENGTH + 1)));
    }

    private static String repeat(char value, int count) {
        StringBuilder text = new StringBuilder(count);
        for (int i = 0; i < count; i++) text.append(value);
        return text.toString();
    }
}
