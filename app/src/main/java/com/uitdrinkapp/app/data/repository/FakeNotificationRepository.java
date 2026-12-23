package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.domain.NotificationEvents;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;

public final class FakeNotificationRepository implements NotificationRepository {
    private final List<Notification> notifications = new ArrayList<>();

    private static final String KEY = "notifications";
    /** Deleted ids, so voucher notices worked out again on the next read stay gone. */
    private static final String KEY_DELETED = "notifications_deleted";
    private final java.util.Set<String> deleted = new java.util.HashSet<>();
    /** Null keeps everything in memory (JVM tests). */
    private final SharedPreferences prefs;
    private final BiFunction<Notification.RecipientType, String, List<SellerVoucher>> vouchers;

    public FakeNotificationRepository() {
        this((recipientType, recipientId) -> Collections.emptyList());
    }

    FakeNotificationRepository(
            BiFunction<Notification.RecipientType, String, List<SellerVoucher>> vouchers) {
        this.prefs = null;
        this.vouchers = vouchers;
    }

    FakeNotificationRepository(Context context, String prefsName,
            BiFunction<Notification.RecipientType, String, List<SellerVoucher>> vouchers) {
        this.prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        this.vouchers = vouchers;
        try {
            JSONArray saved = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject value = saved.optJSONObject(i);
                if (value != null) notifications.add(Notification.fromJson(value));
            }
        } catch (JSONException ignored) { /* Unreadable store: start empty. */ }
        deleted.addAll(prefs.getStringSet(KEY_DELETED, Collections.emptySet()));
    }

    // shortcut: the list is never pruned; fine for a local demo, page it once it lives in Firebase.
    private void save() {
        if (prefs == null) return;
        JSONArray all = new JSONArray();
        for (Notification item : notifications) {
            try { all.put(item.toJson()); } catch (JSONException ignored) { }
        }
        prefs.edit().putString(KEY, all.toString())
                .putStringSet(KEY_DELETED, new java.util.HashSet<>(deleted)).apply();
    }

    @Override public synchronized void add(Notification notification) {
        if (deleted.contains(notification.notificationId)) return;
        for (Notification item : notifications) {
            if (item.notificationId.equals(notification.notificationId)) return;
        }
        notifications.add(notification);
        save();
    }

    /** Nothing runs in the background, so voucher notices are created when the bell is read. */
    private void addVoucherNotices(Notification.RecipientType recipientType, String recipientId) {
        if (recipientId == null || recipientId.isEmpty()) return;
        for (Notification notice : NotificationEvents.vouchers(
                vouchers.apply(recipientType, recipientId), recipientType, recipientId, System.currentTimeMillis())) {
            add(notice);
        }
    }

    @Override public synchronized List<Notification> getNotifications(
            Notification.RecipientType recipientType, String recipientId) {
        addVoucherNotices(recipientType, recipientId);
        List<Notification> result = new ArrayList<>();
        for (Notification notification : notifications) {
            if (notification.recipientType == recipientType
                    && notification.recipientId.equals(recipientId == null ? "" : recipientId)) {
                result.add(notification);
            }
        }
        result.sort(Comparator.comparingLong((Notification value) -> value.createdAt).reversed());
        return Collections.unmodifiableList(result);
    }

    @Override public synchronized void markAsRead(String notificationId) {
        for (int i = 0; i < notifications.size(); i++) {
            Notification item = notifications.get(i);
            if (item.notificationId.equals(notificationId)) {
                notifications.set(i, item.asRead());
                save();
                return;
            }
        }
    }

    @Override public synchronized void markAllAsRead(
            Notification.RecipientType recipientType, String recipientId) {
        for (int i = 0; i < notifications.size(); i++) {
            Notification item = notifications.get(i);
            if (item.recipientType == recipientType
                    && item.recipientId.equals(recipientId == null ? "" : recipientId)) {
                notifications.set(i, item.asRead());
            }
        }
        save();
    }

    @Override public synchronized int getUnreadCount(
            Notification.RecipientType recipientType, String recipientId) {
        addVoucherNotices(recipientType, recipientId);
        int count = 0;
        for (Notification item : notifications) {
            if (item.recipientType == recipientType && !item.isRead
                    && item.recipientId.equals(recipientId == null ? "" : recipientId)) count++;
        }
        return count;
    }

    @Override public synchronized void delete(String notificationId) {
        notifications.removeIf(item -> item.notificationId.equals(notificationId));
        deleted.add(notificationId);
        save();
    }

    @Override public synchronized int deleteRead(
            Notification.RecipientType recipientType, String recipientId) {
        String who = recipientId == null ? "" : recipientId;
        int before = notifications.size();
        notifications.removeIf(item -> {
            boolean gone = item.isRead && item.recipientType == recipientType && item.recipientId.equals(who);
            if (gone) deleted.add(item.notificationId);
            return gone;
        });
        save();
        return before - notifications.size();
    }
}
