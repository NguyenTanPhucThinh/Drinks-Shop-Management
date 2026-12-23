package com.uitdrinkapp.app.data.repository;

import androidx.lifecycle.LiveData;

import com.uitdrinkapp.app.data.model.Notification;
import java.util.List;

public interface NotificationRepository {
    /** Stores a new notification; one with an id already stored is ignored. */
    void add(Notification notification);
    List<Notification> getNotifications(Notification.RecipientType recipientType, String recipientId);
    void markAsRead(String notificationId);
    void markAllAsRead(Notification.RecipientType recipientType, String recipientId);
    /** Deletes one notice for good. */
    void delete(String notificationId);
    /** Deletes the profile's read notices for good and returns how many went; unread ones stay. */
    int deleteRead(Notification.RecipientType recipientType, String recipientId);
    int getUnreadCount(Notification.RecipientType recipientType, String recipientId);

    /** Fires on the main thread when notices arrive from another device. Notices on the device never do. */
    default LiveData<Boolean> changes() { return OrderRepository.NO_CHANGES; }
    /** False while the first load from the server is still running. */
    default boolean isLoaded() { return true; }
}
