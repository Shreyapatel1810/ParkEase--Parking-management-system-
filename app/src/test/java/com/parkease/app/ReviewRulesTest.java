package com.parkease.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.parkease.app.models.Booking;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.repository.ReviewRepository;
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

    @Test
    public void ratingCountersMoveByExactlyOneReview() {
        // New place (no reviews yet)
        ReviewRepository.RatingUpdate first = ReviewRepository.nextRating(null, 0, 4);
        assertEquals(1, first.count);
        assertEquals(4, first.sum, 0.001);
        // 3 reviews totalling 12 stars + a 5-star review → 4 reviews, 17 stars
        ReviewRepository.RatingUpdate next = ReviewRepository.nextRating(12.0, 3, 5);
        assertEquals(4, next.count);
        assertEquals(17, next.sum, 0.001);
        // Old sample data (reviews but no ratingSum) → counters left alone
        assertNull(ReviewRepository.nextRating(null, 3, 5));
    }

    @Test
    public void cardsShowTheLiveAverage() {
        ParkingLocation place = new ParkingLocation();
        place.setAvgRating(4.0);
        place.setReviewCount(3);
        assertEquals(4.0, place.getDisplayRating(), 0.001);   // old data: stored average
        place.setRatingSum(17.0);
        place.setReviewCount(4);
        assertEquals(4.3, place.getDisplayRating(), 0.001);   // 17 ÷ 4 = 4.25 → 4.3
    }

    private static String repeat(char value, int count) {
        StringBuilder text = new StringBuilder(count);
        for (int i = 0; i < count; i++) text.append(value);
        return text.toString();
    }
}
