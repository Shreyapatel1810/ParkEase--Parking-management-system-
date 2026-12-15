package com.parkease.app;

import static org.junit.Assert.assertEquals;

import com.parkease.app.models.AnalyticsReport;
import com.parkease.app.models.Booking;
import com.parkease.app.models.DashboardStats;
import com.parkease.app.models.ParkingSlot;
import com.parkease.app.models.Payment;
import com.parkease.app.utils.Constants;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;

/** Step 19 – report aggregation uses filtered bookings and actual payment records. */
public class AnalyticsReportTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final long NOW = ZonedDateTime.of(2026, 11, 24, 15, 0, 0, 0, ZONE)
            .toInstant().toEpochMilli();

    @Test
    public void aggregatesRevenueBookingsLocationsVehiclesAndOccupancyForSelectedRange() {
        Booking completed = booking("Mall", Constants.BOOKING_COMPLETED, Constants.VEHICLE_CAR,
                day(2026, 11, 24));
        Booking cancelled = booking("Mall", Constants.BOOKING_CANCELLED, Constants.VEHICLE_BIKE,
                day(2026, 11, 23));
        Booking outsideRange = booking("Station", Constants.BOOKING_COMPLETED, Constants.VEHICLE_SUV,
                day(2026, 10, 31));
        Payment paid = payment(Constants.PAYMENT_UPI, Constants.PAYMENT_SUCCESS,
                day(2026, 11, 24), 100);
        Payment refunded = payment(Constants.PAYMENT_UPI, Constants.PAYMENT_REFUNDED,
                day(2026, 11, 22), 40);
        refunded.setRefundAmount(10);
        refunded.setRefundedAt(day(2026, 11, 24));
        ParkingSlot occupied = new ParkingSlot();
        occupied.setId("S1");
        occupied.setStatus(Constants.SLOT_OCCUPIED);

        AnalyticsReport report = AnalyticsReport.compute(
                Arrays.asList(completed, cancelled, outsideRange),
                Arrays.asList(paid, refunded),
                Collections.emptyList(),
                Collections.singletonList(new DashboardStats.SlotRef("L1", occupied)),
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 24),
                NOW, ZONE);

        assertEquals(90, report.dailyRevenue, 0.001);
        assertEquals(130, report.weeklyRevenue, 0.001);
        assertEquals(130, report.monthlyRevenue, 0.001);
        assertEquals(2, report.totalBookings);
        assertEquals(1, report.completedBookings);
        assertEquals(1, report.cancelledBookings);
        assertEquals(100, report.occupancyPercent);
        assertEquals(2, report.popularLocations.get(0).bookings);
        assertEquals(Integer.valueOf(1), report.vehicleTypes.get(Constants.VEHICLE_CAR));
        assertEquals(Integer.valueOf(1), report.vehicleTypes.get(Constants.VEHICLE_BIKE));
    }

    @Test
    public void rejectsReversedDateRange() {
        try {
            AnalyticsReport.compute(Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList(),
                    LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 1), NOW, ZONE);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Reversed date range must be rejected");
    }

    private static Booking booking(String location, String status, String vehicle, long createdAt) {
        Booking booking = new Booking();
        booking.setStatus(status);
        booking.setLocationName(location);
        booking.setLocationId(location);
        booking.setVehicleType(vehicle);
        booking.setCreatedAt(createdAt);
        booking.setExitTime(createdAt);
        booking.setEndTime(createdAt);
        booking.setCancelledAt(status.equals(Constants.BOOKING_CANCELLED) ? createdAt : 0);
        booking.setPaymentId("TXN");
        return booking;
    }

    private static Payment payment(String method, String status, long createdAt, double amount) {
        Payment payment = new Payment();
        payment.setMethod(method);
        payment.setStatus(status);
        payment.setCreatedAt(createdAt);
        payment.setAmount(amount);
        return payment;
    }

    private static long day(int year, int month, int day) {
        return ZonedDateTime.of(year, month, day, 12, 0, 0, 0, ZONE).toInstant().toEpochMilli();
    }
}
