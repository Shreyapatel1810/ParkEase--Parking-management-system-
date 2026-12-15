package com.parkease.app.models;

import com.google.firebase.database.Exclude;
import com.google.firebase.database.IgnoreExtraProperties;
import com.parkease.app.utils.Constants;

/**
 * A parking reservation, stored in Firebase at  bookings/{bookingId}.
 *
 * <pre>
 * bookings/{id}: { bookingCode, userId, userName, locationId, locationName, slotId,
 *                  slotNumber, vehicleNumber, vehicleType, startTime, endTime,
 *                  status, amount, createdAt }
 * </pre>
 * status: PENDING_PAYMENT → CONFIRMED → ACTIVE (car parked) → COMPLETED
 *         (or CANCELLED / EXPIRED). Times are milliseconds since 1970.
 */
@IgnoreExtraProperties
public class Booking {

    @Exclude
    private String id;

    private String bookingCode;    // short human-readable code, e.g. "PE-7K3D9Q"
    private String userId;
    private String userName;
    private String locationId;
    private String locationName;
    private String slotId;         // e.g. "PMC01-G-A-012"
    private String slotNumber;     // e.g. "A-12"
    private String vehicleNumber;
    private String vehicleType;    // CAR / BIKE
    private long startTime;
    private long endTime;
    private String status;
    private double amount;
    private long holdUntil;        // PENDING_PAYMENT only: slot is held until this time
    private String vehicleId;      // which of the customer's vehicles (Step 10)
    private long confirmedAt;
    private long cancelledAt;
    private double refundAmount;
    private long createdAt;
    private String paymentId;      // Step 12: transaction ID of the payment that confirmed it
    private String paymentMethod;  // UPI / CARD / CASH
    private String ticketToken;    // Step 13: secret random part of the QR ticket (128-bit)
    private long entryTime;        // set by staff when the vehicle enters (0 = not yet)
    private long exitTime;         // set by staff when the vehicle leaves
    private String entryBy;        // staff uid
    private String exitBy;
    private String cancelledBy;    // Step 16: admin uid when ParkEase cancelled it (null = the customer)
    private String cancelReason;
    // Step 17: the final bill, saved when the vehicle leaves
    private long actualMinutes;    // entry → exit
    private long overdueMinutes;   // after the booked end time
    private double overdueCharge;
    private double finalCharge;    // total for the visit (booked price + overdue, capped)
    private double extraCharge;    // collected at the exit gate on top of the booked price
    private String extraPaymentId; // the simulated payment for that extra charge

    /** Required by Firebase. */
    public Booking() { }

    @Exclude public String getId() { return id; }
    @Exclude public void setId(String id) { this.id = id; }

    public String getBookingCode() { return bookingCode; }
    public void setBookingCode(String bookingCode) { this.bookingCode = bookingCode; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }

    public String getLocationId() { return locationId; }
    public void setLocationId(String locationId) { this.locationId = locationId; }

    public String getLocationName() { return locationName; }
    public void setLocationName(String locationName) { this.locationName = locationName; }

    public String getSlotId() { return slotId; }
    public void setSlotId(String slotId) { this.slotId = slotId; }

    public String getSlotNumber() { return slotNumber; }
    public void setSlotNumber(String slotNumber) { this.slotNumber = slotNumber; }

    public String getVehicleNumber() { return vehicleNumber; }
    public void setVehicleNumber(String vehicleNumber) { this.vehicleNumber = vehicleNumber; }

    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }

    public long getStartTime() { return startTime; }
    public void setStartTime(long startTime) { this.startTime = startTime; }

    public long getEndTime() { return endTime; }
    public void setEndTime(long endTime) { this.endTime = endTime; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    public long getHoldUntil() { return holdUntil; }
    public void setHoldUntil(long holdUntil) { this.holdUntil = holdUntil; }

    public String getVehicleId() { return vehicleId; }
    public void setVehicleId(String vehicleId) { this.vehicleId = vehicleId; }

    public long getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(long confirmedAt) { this.confirmedAt = confirmedAt; }

    public long getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(long cancelledAt) { this.cancelledAt = cancelledAt; }

    public double getRefundAmount() { return refundAmount; }
    public void setRefundAmount(double refundAmount) { this.refundAmount = refundAmount; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getTicketToken() { return ticketToken; }
    public void setTicketToken(String ticketToken) { this.ticketToken = ticketToken; }

    public long getEntryTime() { return entryTime; }
    public void setEntryTime(long entryTime) { this.entryTime = entryTime; }

    public long getExitTime() { return exitTime; }
    public void setExitTime(long exitTime) { this.exitTime = exitTime; }

    public String getEntryBy() { return entryBy; }
    public void setEntryBy(String entryBy) { this.entryBy = entryBy; }

    public String getExitBy() { return exitBy; }
    public void setExitBy(String exitBy) { this.exitBy = exitBy; }

    public String getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(String cancelledBy) { this.cancelledBy = cancelledBy; }

    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }

    public long getActualMinutes() { return actualMinutes; }
    public void setActualMinutes(long v) { actualMinutes = v; }

    public long getOverdueMinutes() { return overdueMinutes; }
    public void setOverdueMinutes(long v) { overdueMinutes = v; }

    public double getOverdueCharge() { return overdueCharge; }
    public void setOverdueCharge(double v) { overdueCharge = v; }

    public double getFinalCharge() { return finalCharge; }
    public void setFinalCharge(double v) { finalCharge = v; }

    public double getExtraCharge() { return extraCharge; }
    public void setExtraCharge(double v) { extraCharge = v; }

    public String getExtraPaymentId() { return extraPaymentId; }
    public void setExtraPaymentId(String v) { extraPaymentId = v; }

    /** Confirmed or parked – the QR ticket can be used at the gate. */
    @Exclude
    public boolean hasUsableTicket() {
        return ticketToken != null && (isConfirmed() || isActive());
    }

    /** Pay-at-the-gate booking (nothing was charged in the app). */
    @Exclude
    public boolean isCashPayment() {
        return Constants.PAYMENT_CASH.equals(paymentMethod);
    }

    // ------------------------------------------------------------------ helpers (not saved)

    /** Confirmed, parked, or a still-valid hold waiting for confirmation – and not finished yet. */
    @Exclude
    public boolean isUpcoming(long now) {
        boolean liveStatus = Constants.BOOKING_CONFIRMED.equals(status)
                || Constants.BOOKING_ACTIVE.equals(status)
                || isHoldActive(now);
        return liveStatus && endTime > now;
    }

    /** PENDING_PAYMENT and the 10-minute hold hasn't run out. */
    @Exclude
    public boolean isHoldActive(long now) {
        return Constants.BOOKING_PENDING_PAYMENT.equals(status) && holdUntil > now;
    }

    @Exclude
    public boolean isPending() {
        return Constants.BOOKING_PENDING_PAYMENT.equals(status);
    }

    @Exclude
    public boolean isConfirmed() {
        return Constants.BOOKING_CONFIRMED.equals(status);
    }

    /**
     * Should this booking now be marked EXPIRED?
     *  - an unconfirmed hold whose time ran out, or
     *  - a confirmed booking whose vehicle never entered before the booking ended (no-show).
     *    (Late arrivals can still enter until the end time – Step 13.)
     */
    @Exclude
    public boolean shouldExpire(long now) {
        if (isPending()) return holdUntil <= now;
        return isConfirmed() && endTime <= now;
    }

    /** Duration in minutes. */
    @Exclude
    public int getDurationMinutes() {
        return (int) ((endTime - startTime) / 60_000L);
    }

    @Exclude
    public boolean isCancelled() {
        return Constants.BOOKING_CANCELLED.equals(status);
    }

    /** Car is in the slot right now. */
    @Exclude
    public boolean isActive() {
        return Constants.BOOKING_ACTIVE.equals(status);
    }
}
