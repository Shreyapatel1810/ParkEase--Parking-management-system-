package com.parkease.app.models;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.Exclude;
import com.google.firebase.database.IgnoreExtraProperties;
import com.parkease.app.utils.Constants;

/**
 * STEP 17 – Parking pricing rules, stored in Firebase at  appConfig/pricing  so the admin
 * can change them without updating the app.
 *
 * Hourly rates by vehicle type:
 *   CAR  = the location's car rate      (set per location by the admin)
 *   BIKE = the location's bike rate     (set per location by the admin)
 *   SUV  = car rate + suvSurchargePercent
 *
 * Final charge at exit ({@link #settle}):
 *   1. The booked time is charged at the booked price (already paid, or cash due).
 *   2. Leaving after the booked end time:
 *        - within graceMinutes → no extra charge
 *        - after that → overdue time is rounded UP to the billing increment
 *          (e.g. 30 min) and charged at hourly rate × overdueMultiplier
 *   3. If the maximum daily charge is enabled, the total is capped at
 *      maxDaily(vehicle) × number of started 24-hour days (never below what was prepaid).
 *   4. Leaving early is not refunded (the slot was reserved for the customer).
 */
@IgnoreExtraProperties
public class PricingPolicy {

    public static final int[] INCREMENT_CHOICES = {15, 30, 60};

    private int billingIncrementMinutes = 30;
    private int graceMinutes = 10;
    private double overdueMultiplier = 1.5;
    private int suvSurchargePercent = 25;
    private boolean maxDailyEnabled = true;
    private double maxDailyCar = 500;
    private double maxDailySuv = 650;
    private double maxDailyBike = 200;

    /** Required by Firebase. */
    public PricingPolicy() { }

    // ------------------------------------------------------------------ getters / setters (saved)

    public int getBillingIncrementMinutes() { return billingIncrementMinutes; }
    public void setBillingIncrementMinutes(int v) { billingIncrementMinutes = v; }

    public int getGraceMinutes() { return graceMinutes; }
    public void setGraceMinutes(int v) { graceMinutes = v; }

    public double getOverdueMultiplier() { return overdueMultiplier; }
    public void setOverdueMultiplier(double v) { overdueMultiplier = v; }

    public int getSuvSurchargePercent() { return suvSurchargePercent; }
    public void setSuvSurchargePercent(int v) { suvSurchargePercent = v; }

    public boolean isMaxDailyEnabled() { return maxDailyEnabled; }
    public void setMaxDailyEnabled(boolean v) { maxDailyEnabled = v; }

    public double getMaxDailyCar() { return maxDailyCar; }
    public void setMaxDailyCar(double v) { maxDailyCar = v; }

    public double getMaxDailySuv() { return maxDailySuv; }
    public void setMaxDailySuv(double v) { maxDailySuv = v; }

    public double getMaxDailyBike() { return maxDailyBike; }
    public void setMaxDailyBike(double v) { maxDailyBike = v; }

    // ------------------------------------------------------------------ rates

    /** Hourly rate for a vehicle in a slot priced {@code slotRate} per hour. */
    @Exclude
    public double hourlyRate(double slotRate, @Nullable String vehicleType) {
        if (Constants.VEHICLE_SUV.equals(vehicleType)) {
            return round(slotRate * (100 + Math.max(0, suvSurchargePercent)) / 100.0);
        }
        return slotRate;
    }

    /** Price of a booking: hourly rate × booked hours. */
    @Exclude
    public double bookingAmount(double slotRate, @Nullable String vehicleType, int minutes) {
        return round(hourlyRate(slotRate, vehicleType) * minutes / 60.0);
    }

    @Exclude
    public double maxDaily(@Nullable String vehicleType) {
        if (Constants.VEHICLE_BIKE.equals(vehicleType)) return maxDailyBike;
        if (Constants.VEHICLE_SUV.equals(vehicleType)) return maxDailySuv;
        return maxDailyCar;
    }

    /** Safe increment (15 / 30 / 60). */
    @Exclude
    public int increment() {
        for (int c : INCREMENT_CHOICES) if (c == billingIncrementMinutes) return c;
        return 30;
    }

    // ------------------------------------------------------------------ settlement at exit

    /** The bill when a vehicle leaves. */
    public static final class Settlement {
        public long actualMinutes;        // entry → exit
        public long overdueMinutes;       // after the booked end time (before grace)
        public long chargedOverdueMinutes;// after grace, rounded up to the increment
        public double hourlyRate;         // the rate the customer booked at
        public double bookedCharge;       // the booking price
        public double overdueCharge;      // extra for staying longer
        public boolean capApplied;        // the maximum daily charge lowered the bill
        public double finalCharge;        // total for the whole visit
        public double extraDue;           // finalCharge − bookedCharge (to collect at exit)
        public double cashDue;            // booked price still unpaid (cash at parking)

        /** Everything the staff collects at the exit gate. */
        public double totalToCollect() {
            return round(extraDue + cashDue);
        }

        public boolean isOverdue() {
            return chargedOverdueMinutes > 0;
        }
    }

    /**
     * Works out the final bill.
     * @param exitTime    when the vehicle leaves
     * @param bookedUnpaid true when the booking is "cash at parking" and not paid yet
     */
    @NonNull
    public Settlement settle(@NonNull Booking b, long exitTime, boolean bookedUnpaid) {
        Settlement s = new Settlement();
        long entry = b.getEntryTime() > 0 ? b.getEntryTime() : b.getStartTime();
        s.actualMinutes = Math.max(0, (exitTime - entry) / 60_000L);

        int bookedMinutes = b.getDurationMinutes();
        s.bookedCharge = b.getAmount();
        s.hourlyRate = bookedMinutes > 0 ? round(b.getAmount() * 60.0 / bookedMinutes) : 0;

        s.overdueMinutes = Math.max(0, (exitTime - b.getEndTime()) / 60_000L);
        if (s.overdueMinutes > Math.max(0, graceMinutes)) {
            // Grace is a "free window": once exceeded, the whole overdue time is billed
            int inc = increment();
            s.chargedOverdueMinutes = ((s.overdueMinutes + inc - 1) / inc) * inc;
        }
        s.overdueCharge = round(s.hourlyRate * Math.max(1.0, overdueMultiplier) * s.chargedOverdueMinutes / 60.0);

        double subtotal = s.bookedCharge + s.overdueCharge;
        s.finalCharge = subtotal;
        if (maxDailyEnabled && maxDaily(b.getVehicleType()) > 0) {
            long billedMinutes = bookedMinutes + s.chargedOverdueMinutes;
            long days = Math.max(1, (billedMinutes + 1439) / 1440);
            double cap = maxDaily(b.getVehicleType()) * days;
            if (subtotal > cap) {
                s.finalCharge = Math.max(s.bookedCharge, cap);   // never refund the prepaid booking here
                s.capApplied = s.finalCharge < subtotal;
            }
        }
        s.finalCharge = round(s.finalCharge);
        s.extraDue = round(Math.max(0, s.finalCharge - s.bookedCharge));
        s.cashDue = bookedUnpaid ? s.bookedCharge : 0;
        return s;
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
