package com.parkease.app.models;

import androidx.annotation.NonNull;

import com.parkease.app.utils.Constants;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * STEP 15 – The admin dashboard numbers, worked out from the raw Firebase data.
 * Pure Java (no Android / Firebase calls), so every rule here is unit-tested.
 *
 * Definitions:
 *  - Occupied:  slots whose status is OCCUPIED (a vehicle was let in at the gate)
 *  - Reserved:  slots marked RESERVED, plus slots held by a booking that is running now or
 *               starts within 30 minutes (confirmed, or a hold waiting for payment)
 *  - Available: the rest, excluding slots under maintenance
 *  - Occupancy: (occupied + reserved) ÷ (total − maintenance)
 *  - Bookings:  every booking except abandoned holds (never paid, then expired)
 *  - Today's revenue: money received today − refunds paid today (simulated payments;
 *    cash counts on the day it was collected at the exit gate)
 */
public class DashboardStats {

    public static final int RESERVED_SOON_MINUTES = 30;
    public static final int CHART_DAYS = 7;
    public static final int RECENT_BOOKINGS = 5;
    public static final int RECENT_ACTIVITIES = 10;

    public int customers;
    public int disabledCustomers;
    public int locations;
    public int activeLocations;
    public int totalSlots;
    public int availableSlots;
    public int occupiedSlots;
    public int reservedSlots;
    public int maintenanceSlots;
    public int totalBookings;
    public int todayBookings;
    public double todayRevenue;
    public int occupancyPercent;
    /** Confirmed bookings made on each of the last 7 days (index 6 = today). */
    public int[] bookingsPerDay = new int[CHART_DAYS];
    public List<Booking> recentBookings = new ArrayList<>();
    public List<AdminActivity> activities = new ArrayList<>();

    /** One slot with the location it belongs to (slots are stored per location). */
    public static class SlotRef {
        public final String locationId;
        public final ParkingSlot slot;

        public SlotRef(@NonNull String locationId, @NonNull ParkingSlot slot) {
            this.locationId = locationId;
            this.slot = slot;
        }
    }

    @NonNull
    public static DashboardStats compute(@NonNull List<User> customers, @NonNull List<ParkingLocation> locations,
                                         @NonNull List<SlotRef> slots, @NonNull List<Booking> bookings,
                                         @NonNull List<Payment> payments, long now, @NonNull ZoneId zone) {
        DashboardStats s = new DashboardStats();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();

        // ---- customers & locations
        s.customers = customers.size();
        for (User u : customers) if (u.isBlocked()) s.disabledCustomers++;
        s.locations = locations.size();
        for (ParkingLocation l : locations) if (l.isActive()) s.activeLocations++;

        // ---- slots: which are held by a booking right now (or very soon)?
        Set<String> heldNow = new HashSet<>();
        long soon = now + RESERVED_SOON_MINUTES * 60_000L;
        for (Booking b : bookings) {
            boolean live = b.isConfirmed() || b.isHoldActive(now);
            if (live && b.getStartTime() <= soon && b.getEndTime() > now) {
                heldNow.add(b.getLocationId() + "/" + b.getSlotId());
            }
        }
        s.totalSlots = slots.size();
        for (SlotRef ref : slots) {
            String status = String.valueOf(ref.slot.getStatus());
            if (Constants.SLOT_MAINTENANCE.equals(status)) s.maintenanceSlots++;
            else if (Constants.SLOT_OCCUPIED.equals(status)) s.occupiedSlots++;
            else if (Constants.SLOT_RESERVED.equals(status) || heldNow.contains(ref.locationId + "/" + ref.slot.getId())) s.reservedSlots++;
            else s.availableSlots++;
        }
        int usable = s.totalSlots - s.maintenanceSlots;
        s.occupancyPercent = usable <= 0 ? 0
                : (int) Math.round((s.occupiedSlots + s.reservedSlots) * 100.0 / usable);

        // ---- bookings
        List<Booking> real = new ArrayList<>();
        for (Booking b : bookings) if (!isAbandonedHold(b, now)) real.add(b);
        s.totalBookings = real.size();
        for (Booking b : real) {
            LocalDate created = day(b.getCreatedAt(), zone);
            if (b.getCreatedAt() > 0 && created.equals(today)) s.todayBookings++;
            if (b.getConfirmedAt() > 0) {
                long daysAgo = today.toEpochDay() - day(b.getConfirmedAt(), zone).toEpochDay();
                if (daysAgo >= 0 && daysAgo < CHART_DAYS) s.bookingsPerDay[(int) (CHART_DAYS - 1 - daysAgo)]++;
            }
        }
        real.sort((a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
        s.recentBookings = new ArrayList<>(real.subList(0, Math.min(RECENT_BOOKINGS, real.size())));

        // ---- revenue
        s.todayRevenue = revenueOn(payments, today, zone);

        // ---- activity feed
        s.activities = activities(real, customers);
        return s;
    }

    /** A hold that was never paid and has run out (or was marked expired) – not a real booking. */
    static boolean isAbandonedHold(@NonNull Booking b, long now) {
        if (b.getPaymentId() != null || b.getConfirmedAt() > 0) return false;
        return Constants.BOOKING_EXPIRED.equals(b.getStatus()) || (b.isPending() && !b.isHoldActive(now));
    }

    /**
     * Money received on {@code date} minus refunds paid on {@code date}.
     * Received = successful (or later refunded) online payments made that day, plus cash
     * collected at the exit gate that day.
     */
    public static double revenueOn(@NonNull Collection<Payment> payments, @NonNull LocalDate date, @NonNull ZoneId zone) {
        double total = 0;
        for (Payment p : payments) {
            boolean wasPaid = p.isSuccessful() || p.isRefunded();
            if (wasPaid) {
                boolean cash = Constants.PAYMENT_CASH.equals(p.getMethod());
                long paidAt = cash ? p.getCollectedAt() : p.getCreatedAt();
                if (paidAt > 0 && day(paidAt, zone).equals(date)) total += p.getAmount();
            }
            if (p.isRefunded() && p.getRefundedAt() > 0 && day(p.getRefundedAt(), zone).equals(date)) {
                total -= p.getRefundAmount();
            }
        }
        return total;
    }

    /** Latest events from bookings (booked, cancelled, entry, exit) and new customers. */
    @NonNull
    static List<AdminActivity> activities(@NonNull List<Booking> bookings, @NonNull List<User> customers) {
        List<AdminActivity> list = new ArrayList<>();
        for (Booking b : bookings) {
            String who = b.getUserName() == null || b.getUserName().isEmpty() ? "Customer" : b.getUserName();
            String place = (b.getLocationName() == null ? "" : b.getLocationName())
                    + (b.getSlotNumber() == null ? "" : " · Slot " + b.getSlotNumber());
            String code = b.getBookingCode() == null ? "" : b.getBookingCode();
            if (b.getConfirmedAt() > 0) {
                list.add(new AdminActivity(AdminActivity.Type.BOOKED, who + " booked " + code, place,
                        b.getConfirmedAt(), b.getId(), b.getUserId()));
            }
            if (b.getEntryTime() > 0) {
                list.add(new AdminActivity(AdminActivity.Type.ENTRY, plate(b) + " entered", place,
                        b.getEntryTime(), b.getId(), b.getUserId()));
            }
            if (b.getExitTime() > 0) {
                list.add(new AdminActivity(AdminActivity.Type.EXIT, plate(b) + " left", place,
                        b.getExitTime(), b.getId(), b.getUserId()));
            }
            if (b.isCancelled() && b.getCancelledAt() > 0) {
                String by = b.getCancelledBy() != null ? " by admin" : " by " + who;
                list.add(new AdminActivity(AdminActivity.Type.CANCELLED, code + " cancelled" + by, place,
                        b.getCancelledAt(), b.getId(), b.getUserId()));
            }
        }
        for (User u : customers) {
            if (u.getCreatedAt() > 0) {
                list.add(new AdminActivity(AdminActivity.Type.NEW_CUSTOMER, "New customer: " + u.getFullName(),
                        u.getEmail() == null ? "" : u.getEmail(), u.getCreatedAt(), null, u.getUid()));
            }
        }
        list.sort((a, b) -> Long.compare(b.time, a.time));
        return new ArrayList<>(list.subList(0, Math.min(RECENT_ACTIVITIES, list.size())));
    }

    @NonNull
    private static String plate(@NonNull Booking b) {
        return b.getVehicleNumber() == null ? "Vehicle" : b.getVehicleNumber();
    }

    @NonNull
    private static LocalDate day(long millis, @NonNull ZoneId zone) {
        return Instant.ofEpochMilli(millis).atZone(zone).toLocalDate();
    }
}
