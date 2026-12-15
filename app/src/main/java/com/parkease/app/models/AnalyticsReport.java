package com.parkease.app.models;

import androidx.annotation.NonNull;

import com.parkease.app.utils.Constants;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Date-filtered admin analytics computed from the current Firebase records.
 * The period revenue values are clipped to the selected date range.
 */
public class AnalyticsReport {

    public final LocalDate startDate;
    public final LocalDate endDate;
    public double dailyRevenue;
    public double weeklyRevenue;
    public double monthlyRevenue;
    public int totalBookings;
    public int completedBookings;
    public int cancelledBookings;
    public int occupancyPercent;
    public final List<LocationCount> popularLocations = new ArrayList<>();
    public final Map<String, Integer> vehicleTypes = new TreeMap<>();
    public final List<DailyRevenue> dailyRevenues = new ArrayList<>();

    private AnalyticsReport(@NonNull LocalDate startDate, @NonNull LocalDate endDate) {
        this.startDate = startDate;
        this.endDate = endDate;
    }

    @NonNull
    public static AnalyticsReport compute(@NonNull List<Booking> bookings,
                                          @NonNull List<Payment> payments,
                                          @NonNull List<ParkingLocation> locations,
                                          @NonNull List<DashboardStats.SlotRef> slots,
                                          @NonNull LocalDate startDate,
                                          @NonNull LocalDate endDate,
                                          long now,
                                          @NonNull ZoneId zone) {
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("Start date must not be after end date");
        }

        AnalyticsReport report = new AnalyticsReport(startDate, endDate);
        LocalDate weekStart = max(startDate, endDate.minusDays(6));
        LocalDate monthStart = max(startDate, endDate.withDayOfMonth(1));
        report.dailyRevenue = DashboardStats.revenueOn(payments, endDate, zone);
        report.weeklyRevenue = revenueBetween(payments, weekStart, endDate, zone);
        report.monthlyRevenue = revenueBetween(payments, monthStart, endDate, zone);

        Map<String, Integer> locationCounts = new HashMap<>();
        for (Booking booking : bookings) {
            if (!isReportable(booking, now)) continue;

            LocalDate created = dateOf(booking.getCreatedAt(), zone);
            if (created != null && inRange(created, startDate, endDate)) {
                report.totalBookings++;
                if (Constants.BOOKING_COMPLETED.equals(booking.getStatus())) report.completedBookings++;
                if (booking.isCancelled()) report.cancelledBookings++;
                String location = nonEmpty(booking.getLocationName())
                        ? booking.getLocationName().trim()
                        : nonEmpty(booking.getLocationId()) ? booking.getLocationId() : "Unknown";
                locationCounts.put(location, locationCounts.containsKey(location)
                        ? locationCounts.get(location) + 1 : 1);
                String vehicle = nonEmpty(booking.getVehicleType())
                        ? booking.getVehicleType().trim().toUpperCase(Locale.ROOT) : "OTHER";
                Integer previous = report.vehicleTypes.get(vehicle);
                report.vehicleTypes.put(vehicle, previous == null ? 1 : previous + 1);
            }
        }

        for (Map.Entry<String, Integer> item : locationCounts.entrySet()) {
            report.popularLocations.add(new LocationCount(item.getKey(), item.getValue()));
        }
        report.popularLocations.sort(Comparator.comparingInt((LocationCount item) -> item.bookings)
                .reversed().thenComparing(item -> item.name, String.CASE_INSENSITIVE_ORDER));
        if (report.popularLocations.size() > 5) {
            report.popularLocations.subList(5, report.popularLocations.size()).clear();
        }

        DashboardStats dashboard = DashboardStats.compute(new ArrayList<>(), locations, slots,
                bookings, payments, now, zone);
        report.occupancyPercent = dashboard.occupancyPercent;

        LocalDate chartStart = max(startDate, endDate.minusDays(30));
        for (LocalDate day = chartStart; !day.isAfter(endDate); day = day.plusDays(1)) {
            report.dailyRevenues.add(new DailyRevenue(day,
                    DashboardStats.revenueOn(payments, day, zone)));
        }
        return report;
    }

    private static double revenueBetween(@NonNull Collection<Payment> payments,
                                         @NonNull LocalDate start,
                                         @NonNull LocalDate end,
                                         @NonNull ZoneId zone) {
        double result = 0;
        for (Payment payment : payments) {
            if (payment.isSuccessful() || payment.isRefunded()) {
                boolean cash = Constants.PAYMENT_CASH.equals(payment.getMethod());
                LocalDate paidDate = dateOf(cash ? payment.getCollectedAt() : payment.getCreatedAt(), zone);
                if (paidDate != null && inRange(paidDate, start, end)) result += payment.getAmount();
            }
            if (payment.isRefunded()) {
                LocalDate refundedDate = dateOf(payment.getRefundedAt(), zone);
                if (refundedDate != null && inRange(refundedDate, start, end)) {
                    result -= payment.getRefundAmount();
                }
            }
        }
        return result;
    }

    private static boolean isReportable(@NonNull Booking booking, long now) {
        if (booking.getPaymentId() != null || booking.getConfirmedAt() > 0) return true;
        String status = booking.getStatus();
        return Constants.BOOKING_CONFIRMED.equals(status)
                || Constants.BOOKING_ACTIVE.equals(status)
                || Constants.BOOKING_COMPLETED.equals(status)
                || Constants.BOOKING_CANCELLED.equals(status)
                || (booking.isPending() && booking.getHoldUntil() > now);
    }

    private static boolean inRange(@NonNull LocalDate date, @NonNull LocalDate start,
                                   @NonNull LocalDate end) {
        return !date.isBefore(start) && !date.isAfter(end);
    }

    private static LocalDate dateOf(long millis, @NonNull ZoneId zone) {
        return millis > 0 ? Instant.ofEpochMilli(millis).atZone(zone).toLocalDate() : null;
    }

    private static boolean nonEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static LocalDate max(@NonNull LocalDate first, @NonNull LocalDate second) {
        return first.isAfter(second) ? first : second;
    }

    public static class LocationCount {
        public final String name;
        public final int bookings;

        public LocationCount(@NonNull String name, int bookings) {
            this.name = name;
            this.bookings = bookings;
        }
    }

    public static class DailyRevenue {
        public final LocalDate date;
        public final double revenue;

        public DailyRevenue(@NonNull LocalDate date, double revenue) {
            this.date = date;
            this.revenue = revenue;
        }
    }
}
