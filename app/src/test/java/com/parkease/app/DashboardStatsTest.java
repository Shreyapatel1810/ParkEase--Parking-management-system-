package com.parkease.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.parkease.app.models.AdminActivity;
import com.parkease.app.models.Booking;
import com.parkease.app.models.DashboardStats;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.models.Payment;
import com.parkease.app.models.User;
import com.parkease.app.utils.Constants;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Step 15 – admin dashboard statistics. */
public class DashboardStatsTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final long MIN = 60_000L;
    private static final long DAY = 24 * 60 * MIN;
    /** A fixed "now": 24 Nov 2026, 3:00 PM IST. */
    private static final long NOW = ZonedDateTime.of(2026, 11, 24, 15, 0, 0, 0, ZONE).toInstant().toEpochMilli();

    private static DashboardStats.SlotRef slot(String loc, String id, String status) {
        ParkingSlot s = new ParkingSlot();
        s.setId(id);
        s.setStatus(status);
        return new DashboardStats.SlotRef(loc, s);
    }

    private static Booking booking(String id, String status, String loc, String slot, long start, long end) {
        Booking b = new Booking();
        b.setId(id);
        b.setStatus(status);
        b.setLocationId(loc);
        b.setSlotId(slot);
        b.setStartTime(start);
        b.setEndTime(end);
        b.setAmount(100);
        b.setCreatedAt(start - 60 * MIN);
        return b;
    }

    private static Payment payment(String method, String status, long createdAt, double amount) {
        Payment p = new Payment();
        p.setMethod(method);
        p.setStatus(status);
        p.setCreatedAt(createdAt);
        p.setAmount(amount);
        return p;
    }

    private static final List<User> NO_USERS = Collections.emptyList();
    private static final List<ParkingLocation> NO_LOCATIONS = Collections.emptyList();
    private static final List<Payment> NO_PAYMENTS = Collections.emptyList();

    @Test
    public void slotCountsAndOccupancy() {
        List<DashboardStats.SlotRef> slots = Arrays.asList(
                slot("L1", "S1", Constants.SLOT_AVAILABLE),
                slot("L1", "S2", Constants.SLOT_AVAILABLE),     // held by a running booking → reserved
                slot("L1", "S3", Constants.SLOT_OCCUPIED),
                slot("L1", "S4", Constants.SLOT_MAINTENANCE),
                slot("L2", "S1", Constants.SLOT_AVAILABLE),     // same slot id, other location → free
                slot("L2", "S2", Constants.SLOT_AVAILABLE));    // booking starts in 3 h → still free
        Booking running = booking("B1", Constants.BOOKING_CONFIRMED, "L1", "S2", NOW - 10 * MIN, NOW + 50 * MIN);
        Booking later = booking("B2", Constants.BOOKING_CONFIRMED, "L2", "S2", NOW + 180 * MIN, NOW + 240 * MIN);

        DashboardStats s = DashboardStats.compute(NO_USERS, NO_LOCATIONS, slots,
                Arrays.asList(running, later), NO_PAYMENTS, NOW, ZONE);
        assertEquals(6, s.totalSlots);
        assertEquals(1, s.maintenanceSlots);
        assertEquals(1, s.occupiedSlots);
        assertEquals(1, s.reservedSlots);
        assertEquals(3, s.availableSlots);
        assertEquals(40, s.occupancyPercent);           // (1 + 1) / (6 − 1) = 40 %
    }

    @Test
    public void noSlotsMeansZeroOccupancy() {
        DashboardStats s = DashboardStats.compute(NO_USERS, NO_LOCATIONS, new ArrayList<>(),
                new ArrayList<>(), NO_PAYMENTS, NOW, ZONE);
        assertEquals(0, s.occupancyPercent);
        assertTrue(s.recentBookings.isEmpty());
        assertTrue(s.activities.isEmpty());
    }

    @Test
    public void bookingCountsIgnoreAbandonedHolds() {
        Booking paid = booking("B1", Constants.BOOKING_CONFIRMED, "L1", "S1", NOW + 60 * MIN, NOW + 120 * MIN);
        paid.setPaymentId("T1");
        paid.setConfirmedAt(NOW - 30 * MIN);
        paid.setCreatedAt(NOW - 31 * MIN);
        Booking abandoned = booking("B2", Constants.BOOKING_EXPIRED, "L1", "S2", NOW, NOW + 60 * MIN);
        Booking liveHold = booking("B3", Constants.BOOKING_PENDING_PAYMENT, "L1", "S3", NOW + 60 * MIN, NOW + 90 * MIN);
        liveHold.setHoldUntil(NOW + 5 * MIN);
        liveHold.setCreatedAt(NOW - 2 * MIN);
        Booking oldOne = booking("B4", Constants.BOOKING_COMPLETED, "L1", "S1", NOW - 3 * DAY, NOW - 3 * DAY + 60 * MIN);
        oldOne.setPaymentId("T4");
        oldOne.setConfirmedAt(NOW - 3 * DAY - 120 * MIN);

        DashboardStats s = DashboardStats.compute(NO_USERS, NO_LOCATIONS, new ArrayList<>(),
                Arrays.asList(paid, abandoned, liveHold, oldOne), NO_PAYMENTS, NOW, ZONE);
        assertEquals(3, s.totalBookings);
        assertEquals(2, s.todayBookings);                                  // paid + live hold
        assertArrayEquals(new int[]{0, 0, 0, 1, 0, 0, 1}, s.bookingsPerDay);
        assertEquals("B3", s.recentBookings.get(0).getId());              // newest first
    }

    @Test
    public void todaysRevenueIsPaidInMinusRefunds() {
        long today = NOW - 60 * MIN;
        long yesterday = NOW - DAY;
        Payment upi = payment(Constants.PAYMENT_UPI, Constants.PAYMENT_SUCCESS, today, 100);
        Payment failed = payment(Constants.PAYMENT_CARD, Constants.PAYMENT_FAILED, today, 80);
        Payment cashPending = payment(Constants.PAYMENT_CASH, Constants.PAYMENT_PENDING, today, 60);
        Payment cashCollected = payment(Constants.PAYMENT_CASH, Constants.PAYMENT_SUCCESS, yesterday, 50);
        cashCollected.setCollectedAt(today);                   // booked yesterday, paid at the gate today
        Payment refundedToday = payment(Constants.PAYMENT_CARD, Constants.PAYMENT_REFUNDED, yesterday, 120);
        refundedToday.setRefundAmount(120);
        refundedToday.setRefundedAt(today);
        Payment paidAndPartlyRefundedToday = payment(Constants.PAYMENT_UPI, Constants.PAYMENT_REFUNDED, today, 200);
        paidAndPartlyRefundedToday.setRefundAmount(100);
        paidAndPartlyRefundedToday.setRefundedAt(today);

        double revenue = DashboardStats.revenueOn(Arrays.asList(upi, failed, cashPending, cashCollected,
                refundedToday, paidAndPartlyRefundedToday), LocalDate.of(2026, 11, 24), ZONE);
        // 100 + 50 + 200 − 120 − 100 = 130
        assertEquals(130, revenue, 0.001);
    }

    @Test
    public void customerAndLocationCounts() {
        User a = new User("u1", "Shreya Patel", "s@example.com", "9876543210", Constants.ROLE_CUSTOMER);
        User b = new User("u2", "Dev Shah", "d@example.com", "9123456780", Constants.ROLE_CUSTOMER);
        b.setBlocked(true);
        ParkingLocation on = new ParkingLocation();
        ParkingLocation off = new ParkingLocation();
        off.setActive(false);
        DashboardStats s = DashboardStats.compute(Arrays.asList(a, b), Arrays.asList(on, off),
                new ArrayList<>(), new ArrayList<>(), NO_PAYMENTS, NOW, ZONE);
        assertEquals(2, s.customers);
        assertEquals(1, s.disabledCustomers);
        assertEquals(2, s.locations);
        assertEquals(1, s.activeLocations);
    }

    @Test
    public void activityFeedNewestFirst() {
        Booking b = booking("B1", Constants.BOOKING_COMPLETED, "L1", "S1", NOW - 120 * MIN, NOW - 60 * MIN);
        b.setUserName("Shreya");
        b.setBookingCode("PE-AAAAAA");
        b.setVehicleNumber("GJ01AB1234");
        b.setConfirmedAt(NOW - 200 * MIN);
        b.setEntryTime(NOW - 115 * MIN);
        b.setExitTime(NOW - 55 * MIN);
        User u = new User("u1", "Dev Shah", "d@example.com", "9123456780", Constants.ROLE_CUSTOMER);
        u.setCreatedAt(NOW - 10 * MIN);

        DashboardStats s = DashboardStats.compute(Collections.singletonList(u), NO_LOCATIONS, new ArrayList<>(),
                Collections.singletonList(b), NO_PAYMENTS, NOW, ZONE);
        assertEquals(4, s.activities.size());
        assertEquals(AdminActivity.Type.NEW_CUSTOMER, s.activities.get(0).type);
        assertEquals(AdminActivity.Type.EXIT, s.activities.get(1).type);
        assertEquals(AdminActivity.Type.ENTRY, s.activities.get(2).type);
        assertEquals(AdminActivity.Type.BOOKED, s.activities.get(3).type);
        assertEquals("B1", s.activities.get(1).bookingId);
    }
}
