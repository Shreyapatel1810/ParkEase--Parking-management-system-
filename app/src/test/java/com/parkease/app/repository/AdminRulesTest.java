package com.parkease.app.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.parkease.app.R;
import com.parkease.app.models.Booking;
import com.parkease.app.models.User;
import com.parkease.app.utils.Constants;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Step 16 – admin module logic (slot numbering, live-booking checks, search, refunds). */
public class AdminRulesTest {

    private static final long MIN = 60_000L;

    // ================================================================== locations & slots

    @Test
    public void locationCodeRules() {
        assertEquals(0, AdminLocationRepository.validateCode("SGH01"));
        assertEquals(0, AdminLocationRepository.validateCode("ABC"));
        assertEquals(R.string.ale_err_code, AdminLocationRepository.validateCode("ab1"));       // lower case
        assertEquals(R.string.ale_err_code, AdminLocationRepository.validateCode("AB"));        // too short
        assertEquals(R.string.ale_err_code, AdminLocationRepository.validateCode("SG-H01"));    // symbol
        assertEquals(R.string.ale_err_code, AdminLocationRepository.validateCode(null));
    }

    @Test
    public void slotIdsAndLabels() {
        assertEquals("SGH01-1-B-021", AdminLocationRepository.slotId("SGH01", "1", "B", 21));
        assertEquals("B-07", AdminLocationRepository.slotLabel("B", 7));
        assertEquals("B-123", AdminLocationRepository.slotLabel("B", 123));
    }

    @Test
    public void newSlotsContinueAfterTheHighestNumber() {
        List<String> ids = Arrays.asList("SGH01-G-A-001", "SGH01-G-A-002", "SGH01-G-A-010",
                "SGH01-G-B-005", "SGH01-1-A-030", "OTHER-G-A-099");
        assertEquals(11, AdminLocationRepository.nextNumber("SGH01", "G", "A", ids));  // after 010 (gaps not reused)
        assertEquals(6, AdminLocationRepository.nextNumber("SGH01", "G", "B", ids));
        assertEquals(31, AdminLocationRepository.nextNumber("SGH01", "1", "A", ids));
        assertEquals(1, AdminLocationRepository.nextNumber("SGH01", "2", "C", ids));   // new zone
    }

    private static Booking booking(String status, long start, long end, long holdUntil) {
        Booking b = new Booking();
        b.setStatus(status);
        b.setStartTime(start);
        b.setEndTime(end);
        b.setHoldUntil(holdUntil);
        b.setAmount(100);
        return b;
    }

    @Test
    public void liveBookingsBlockDeletion() {
        long now = System.currentTimeMillis();
        assertTrue(AdminLocationRepository.isLive(booking(Constants.BOOKING_CONFIRMED, now + 60 * MIN, now + 120 * MIN, 0), now));
        assertTrue(AdminLocationRepository.isLive(booking(Constants.BOOKING_ACTIVE, now - 60 * MIN, now - MIN, 0), now));       // parked, even if overstayed
        assertTrue(AdminLocationRepository.isLive(booking(Constants.BOOKING_PENDING_PAYMENT, now, now + 60 * MIN, now + 5 * MIN), now));
        assertFalse(AdminLocationRepository.isLive(booking(Constants.BOOKING_PENDING_PAYMENT, now, now + 60 * MIN, now - MIN), now));
        assertFalse(AdminLocationRepository.isLive(booking(Constants.BOOKING_CONFIRMED, now - 120 * MIN, now - MIN, 0), now)); // ended no-show
        assertFalse(AdminLocationRepository.isLive(booking(Constants.BOOKING_COMPLETED, now - 120 * MIN, now - 60 * MIN, 0), now));
        assertFalse(AdminLocationRepository.isLive(booking(Constants.BOOKING_CANCELLED, now + 60 * MIN, now + 120 * MIN, 0), now));
    }

    // ================================================================== bookings

    @Test
    public void adminCancellationRules() {
        long now = System.currentTimeMillis();
        assertTrue(AdminBookingRepository.canAdminCancel(booking(Constants.BOOKING_CONFIRMED, now - 10 * MIN, now + 50 * MIN, 0)));
        assertTrue(AdminBookingRepository.canAdminCancel(booking(Constants.BOOKING_PENDING_PAYMENT, now, now + 60 * MIN, now + 5 * MIN)));
        assertFalse(AdminBookingRepository.canAdminCancel(booking(Constants.BOOKING_ACTIVE, now, now + 60 * MIN, 0)));   // record exit instead
        assertFalse(AdminBookingRepository.canAdminCancel(booking(Constants.BOOKING_COMPLETED, now, now + 60 * MIN, 0)));
    }

    @Test
    public void refundChoices() {
        Booking online = booking(Constants.BOOKING_CONFIRMED, 0, 0, 0);
        online.setPaymentId("TXN1");
        online.setPaymentMethod(Constants.PAYMENT_UPI);
        assertEquals(100, AdminBookingRepository.refundAmount(online, AdminBookingRepository.Refund.FULL, 50), 0.001);
        assertEquals(50, AdminBookingRepository.refundAmount(online, AdminBookingRepository.Refund.POLICY, 50), 0.001);
        assertEquals(0, AdminBookingRepository.refundAmount(online, AdminBookingRepository.Refund.NONE, 50), 0.001);

        Booking cash = booking(Constants.BOOKING_CONFIRMED, 0, 0, 0);
        cash.setPaymentId("TXN2");
        cash.setPaymentMethod(Constants.PAYMENT_CASH);
        assertEquals(0, AdminBookingRepository.refundAmount(cash, AdminBookingRepository.Refund.FULL, 50), 0.001);
        Booking unpaidHold = booking(Constants.BOOKING_PENDING_PAYMENT, 0, 0, 0);
        assertEquals(0, AdminBookingRepository.refundAmount(unpaidHold, AdminBookingRepository.Refund.FULL, 50), 0.001);
    }

    @Test
    public void bookingSearchAndStatusFilter() {
        Booking a = booking(Constants.BOOKING_CONFIRMED, 0, 0, 0);
        a.setBookingCode("PE-7K3D9Q");
        a.setUserName("Shreya Patel");
        a.setVehicleNumber("GJ01AB1234");
        a.setLocationName("SG Highway Central Parking");
        Booking b = booking(Constants.BOOKING_CANCELLED, 0, 0, 0);
        b.setBookingCode("PE-ZZZZ22");
        b.setUserName("Devanshi Shah");
        b.setVehicleNumber("MH12DE1433");
        b.setLocationName("Riverfront Parking");
        List<Booking> all = Arrays.asList(a, b);
        String any = AdminBookingRepository.FILTER_ALL;

        assertEquals(2, AdminBookingRepository.filter(all, any, null).size());
        assertEquals(Collections.singletonList(a), AdminBookingRepository.filter(all, any, "shreya"));
        assertEquals(Collections.singletonList(b), AdminBookingRepository.filter(all, any, "mh 12 de"));
        assertEquals(Collections.singletonList(a), AdminBookingRepository.filter(all, any, "7k3d"));
        assertEquals(Collections.singletonList(b), AdminBookingRepository.filter(all, Constants.BOOKING_CANCELLED, ""));
        assertTrue(AdminBookingRepository.filter(all, Constants.BOOKING_CANCELLED, "shreya").isEmpty());
    }

    // ================================================================== users

    private static User user(String name, String email, String phone, boolean blocked) {
        User u = new User("uid_" + name, name, email, phone, Constants.ROLE_CUSTOMER);
        u.setBlocked(blocked);
        return u;
    }

    @Test
    public void customerSearchAndFilter() {
        User a = user("Shreya Patel", "shreya@example.com", "9876543210", false);
        User b = user("Devanshi Shah", "dev@example.com", "9123456780", true);
        List<User> all = Arrays.asList(a, b);

        assertEquals(2, AdminUserRepository.filter(all, AdminUserRepository.FILTER_ALL, "").size());
        assertEquals(Collections.singletonList(a), AdminUserRepository.filter(all, AdminUserRepository.FILTER_ACTIVE, ""));
        assertEquals(Collections.singletonList(b), AdminUserRepository.filter(all, AdminUserRepository.FILTER_DISABLED, ""));
        assertEquals(Collections.singletonList(a), AdminUserRepository.filter(all, AdminUserRepository.FILTER_ALL, "SHREYA"));
        assertEquals(Collections.singletonList(b), AdminUserRepository.filter(all, AdminUserRepository.FILTER_ALL, "dev@"));
        assertEquals(Collections.singletonList(b), AdminUserRepository.filter(all, AdminUserRepository.FILTER_ALL, "91234"));
    }

    @Test
    public void totalPaidCountsOnlyRealMoney() {
        Booking completed = booking(Constants.BOOKING_COMPLETED, 0, 0, 0);            // 100
        Booking upcomingUpi = booking(Constants.BOOKING_CONFIRMED, 0, 0, 0);           // 100
        upcomingUpi.setPaymentId("T1");
        upcomingUpi.setPaymentMethod(Constants.PAYMENT_UPI);
        Booking upcomingCash = booking(Constants.BOOKING_CONFIRMED, 0, 0, 0);          // 0 (not paid yet)
        upcomingCash.setPaymentId("T2");
        upcomingCash.setPaymentMethod(Constants.PAYMENT_CASH);
        Booking cancelledPartial = booking(Constants.BOOKING_CANCELLED, 0, 0, 0);      // 100 - 50
        cancelledPartial.setPaymentId("T3");
        cancelledPartial.setPaymentMethod(Constants.PAYMENT_CARD);
        cancelledPartial.setRefundAmount(50);
        Booking expiredHold = booking(Constants.BOOKING_EXPIRED, 0, 0, 0);             // 0
        assertEquals(250, AdminUserRepository.totalPaid(Arrays.asList(
                completed, upcomingUpi, upcomingCash, cancelledPartial, expiredHold)), 0.001);
    }
}
