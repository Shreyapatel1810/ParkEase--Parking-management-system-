package com.parkease.app.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.parkease.app.models.Booking;
import com.parkease.app.models.TimeWindow;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Step 17 – releasing the unused booked time when a vehicle leaves early. */
public class GateRulesTest {

    private static Booking booking(TimeWindow w) {
        Booking b = new Booking();
        b.setId("BK1");
        b.setLocationId("LOC1");
        b.setSlotId("S1");
        b.setStartTime(w.startMillis());
        b.setEndTime(w.endMillis());
        return b;
    }

    @Test
    public void leavingEarlyFreesTheRemainingBlocks() {
        TimeWindow w = new TimeWindow(LocalDate.now().plusDays(1), LocalTime.of(10, 0), 120); // 4 blocks
        Booking b = booking(w);
        long exitAt1045 = w.startMillis() + 45 * 60_000L;
        List<String> freed = GateRepository.futureBlockPaths(b, exitAt1045);
        assertEquals(2, freed.size());                                    // 11:00 and 11:30
        assertTrue(freed.get(0).endsWith("/LOC1/" + w.dateKey() + "/S1/1100"));
        assertTrue(freed.get(1).endsWith("/S1/1130"));
    }

    @Test
    public void leavingAfterTheEndFreesNothingExtra() {
        TimeWindow w = new TimeWindow(LocalDate.now().plusDays(1), LocalTime.of(10, 0), 120);
        assertTrue(GateRepository.futureBlockPaths(booking(w), w.endMillis() + 60_000L).isEmpty());
    }
}
