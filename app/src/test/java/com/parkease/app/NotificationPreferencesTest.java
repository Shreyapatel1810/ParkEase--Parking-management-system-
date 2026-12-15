package com.parkease.app;

import static org.junit.Assert.assertEquals;

import com.parkease.app.models.AppNotification;
import com.parkease.app.utils.NotificationPreferences;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Notification inbox visibility follows the locally selected categories. */
public class NotificationPreferencesTest {

    @Test
    public void filterKeepsEnabledCategoriesAndUnknownTypes() {
        AppNotification booking = notification("BOOKING");
        AppNotification account = notification("ACCOUNT");
        AppNotification other = notification("SYSTEM");

        List<AppNotification> visible = NotificationPreferences.filter(
                Arrays.asList(booking, account, other), false, true);

        assertEquals(2, visible.size());
        assertEquals(account, visible.get(0));
        assertEquals(other, visible.get(1));
    }

    private static AppNotification notification(String type) {
        AppNotification notification = new AppNotification();
        notification.setType(type);
        return notification;
    }
}
