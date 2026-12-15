package com.parkease.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.parkease.app.models.Booking;
import com.parkease.app.models.Payment;
import com.parkease.app.models.PricingPolicy;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.TicketVerifier;

import org.junit.Test;

/**
 * Step 17 – exit billing rules. Default policy: 30-min increments, 10-min grace,
 * overdue × 1.5, SUV +25 %, daily cap car ₹500 / SUV ₹650 / bike ₹200.
 */
public class PricingPolicyTest {

    private static final long MIN = 60_000L;
    private static final long START = 1_800_000_000_000L;        // any fixed time

    /** A car booked 10:00–12:00 for ₹100 (₹50/h), entered at the start. */
    private static Booking carBooking() {
        Booking b = new Booking();
        b.setId("BK1");
        b.setVehicleType(Constants.VEHICLE_CAR);
        b.setStartTime(START);
        b.setEndTime(START + 120 * MIN);
        b.setEntryTime(START);
        b.setAmount(100);
        b.setStatus(Constants.BOOKING_ACTIVE);
        return b;
    }

    private static long afterEnd(long minutes) {
        return START + 120 * MIN + minutes * MIN;
    }

    // ================================================================== rates by vehicle type

    @Test
    public void suvPaysSurcharge() {
        PricingPolicy p = new PricingPolicy();
        assertEquals(50, p.hourlyRate(50, Constants.VEHICLE_CAR), 0.001);
        assertEquals(20, p.hourlyRate(20, Constants.VEHICLE_BIKE), 0.001);
        assertEquals(62.5, p.hourlyRate(50, Constants.VEHICLE_SUV), 0.001);       // +25 %
        assertEquals(125, p.bookingAmount(50, Constants.VEHICLE_SUV, 120), 0.001);
        assertEquals(25, p.bookingAmount(50, Constants.VEHICLE_CAR, 30), 0.001);
    }

    // ================================================================== exit scenarios

    @Test
    public void leaveOnTimeOrEarlyPaysBookedPrice() {
        PricingPolicy p = new PricingPolicy();
        PricingPolicy.Settlement onTime = p.settle(carBooking(), afterEnd(0), false);
        assertEquals(120, onTime.actualMinutes);
        assertEquals(100, onTime.finalCharge, 0.001);
        assertEquals(0, onTime.extraDue, 0.001);
        assertFalse(onTime.isOverdue());

        PricingPolicy.Settlement early = p.settle(carBooking(), START + 50 * MIN, false);
        assertEquals(50, early.actualMinutes);
        assertEquals(100, early.finalCharge, 0.001);        // no refund for leaving early
    }

    @Test
    public void withinGracePeriodIsFree() {
        PricingPolicy.Settlement s = new PricingPolicy().settle(carBooking(), afterEnd(10), false);
        assertEquals(10, s.overdueMinutes);
        assertEquals(0, s.chargedOverdueMinutes);
        assertEquals(0, s.extraDue, 0.001);
    }

    @Test
    public void overdueIsRoundedUpToIncrementAndChargedAtMultiplier() {
        PricingPolicy p = new PricingPolicy();
        // 11 min late → past grace → billed 30 min × ₹50/h × 1.5 = ₹37.50
        PricingPolicy.Settlement s = p.settle(carBooking(), afterEnd(11), false);
        assertEquals(30, s.chargedOverdueMinutes);
        assertEquals(37.5, s.overdueCharge, 0.001);
        assertEquals(137.5, s.finalCharge, 0.001);
        assertEquals(37.5, s.extraDue, 0.001);
        assertTrue(s.isOverdue());

        // 45 min late → billed 60 min → ₹75
        assertEquals(75, p.settle(carBooking(), afterEnd(45), false).overdueCharge, 0.001);

        // 60-minute increments: 45 min late → billed 60 min too; 61 min → 120 min
        p.setBillingIncrementMinutes(60);
        assertEquals(60, p.settle(carBooking(), afterEnd(45), false).chargedOverdueMinutes);
        assertEquals(120, p.settle(carBooking(), afterEnd(61), false).chargedOverdueMinutes);
    }

    @Test
    public void noGraceWhenSetToZero() {
        PricingPolicy p = new PricingPolicy();
        p.setGraceMinutes(0);
        assertEquals(30, p.settle(carBooking(), afterEnd(1), false).chargedOverdueMinutes);
    }

    @Test
    public void dailyCapLimitsTheTotal() {
        PricingPolicy p = new PricingPolicy();
        // 10 h late: 600 min × ₹50 × 1.5 = ₹750 overdue → subtotal ₹850 → capped at ₹500 (1 day)
        PricingPolicy.Settlement s = p.settle(carBooking(), afterEnd(600), false);
        assertTrue(s.capApplied);
        assertEquals(500, s.finalCharge, 0.001);
        assertEquals(400, s.extraDue, 0.001);

        // Over a day: 30 h late → 2 started days → cap ₹1000
        PricingPolicy.Settlement twoDays = p.settle(carBooking(), afterEnd(30 * 60), false);
        assertEquals(1000, twoDays.finalCharge, 0.001);

        // Cap switched off → full price
        p.setMaxDailyEnabled(false);
        assertEquals(850, p.settle(carBooking(), afterEnd(600), false).finalCharge, 0.001);
    }

    @Test
    public void capNeverRefundsThePrepaidBooking() {
        PricingPolicy p = new PricingPolicy();
        p.setMaxDailyCar(80);                               // lower than the ₹100 already paid
        PricingPolicy.Settlement s = p.settle(carBooking(), afterEnd(0), false);
        assertEquals(100, s.finalCharge, 0.001);
        assertEquals(0, s.extraDue, 0.001);
    }

    @Test
    public void bikesUseTheirOwnCap() {
        Booking bike = carBooking();
        bike.setVehicleType(Constants.VEHICLE_BIKE);
        bike.setAmount(40);                                  // ₹20/h × 2 h
        PricingPolicy.Settlement s = new PricingPolicy().settle(bike, afterEnd(24 * 60 - 120), false);
        assertEquals(200, s.finalCharge, 0.001);             // bike cap ₹200 per day
    }

    @Test
    public void cashBookingCollectsBookedPricePlusExtra() {
        PricingPolicy.Settlement s = new PricingPolicy().settle(carBooking(), afterEnd(45), true);
        assertEquals(100, s.cashDue, 0.001);
        assertEquals(75, s.extraDue, 0.001);
        assertEquals(175, s.totalToCollect(), 0.001);
    }

    @Test
    public void earlyEntryCountsActualTimeButNoExtraCharge() {
        Booking b = carBooking();
        b.setEntryTime(START - 20 * MIN);                    // came 20 min early (allowed: 30)
        PricingPolicy.Settlement s = new PricingPolicy().settle(b, afterEnd(0), false);
        assertEquals(140, s.actualMinutes);
        assertEquals(100, s.finalCharge, 0.001);
    }

    // ================================================================== entry: slot still occupied

    @Test
    public void cannotEnterWhileSlotOccupiedByAnotherVehicle() {
        long now = START + 5 * MIN;
        Booking b = carBooking();
        b.setStatus(Constants.BOOKING_CONFIRMED);
        b.setEntryTime(0);
        b.setTicketToken("0123456789abcdef0123456789abcdef");
        b.setPaymentId("TXN1");
        Payment paid = new Payment();
        paid.setTransactionId("TXN1");
        paid.setBookingId("BK1");
        paid.setMethod(Constants.PAYMENT_UPI);
        paid.setStatus(Constants.PAYMENT_SUCCESS);

        assertEquals(TicketVerifier.Verdict.SLOT_OCCUPIED, TicketVerifier.verify(b, paid,
                b.getTicketToken(), false, Constants.SLOT_OCCUPIED, now).verdict);
        assertEquals(TicketVerifier.Verdict.READY_FOR_ENTRY, TicketVerifier.verify(b, paid,
                b.getTicketToken(), false, Constants.SLOT_AVAILABLE, now).verdict);
    }
}
