package com.uitdrinkapp.app.data.repository;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import com.uitdrinkapp.app.utils.Background;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Order notices from the Notification table (written by the Edge Functions), kept in memory and reloaded by
 * resync() whenever Realtime reports a change. Voucher notices are still worked out on the device from the
 * catalog, and review notices stay there until phase 3d: those go to the device store and are merged in.
 */
final class SupabaseNotifications implements NotificationRepository {
    private final SupabaseClient client;
    private final Supplier<User> currentUser;
    private final NotificationRepository device;
    /** Told about each unread notice that arrived after the first load, to show it in the status bar. */
    private final Consumer<Notification> onArrived;
    private final MutableLiveData<Boolean> changes = new MutableLiveData<>(true);
    private List<Notification> server = Collections.emptyList();
    /** Ids already seen; null until the first load, so opening the app does not repeat old notices. */
    private Set<String> seen;

    SupabaseNotifications(SupabaseClient client, Supplier<User> currentUser, NotificationRepository device,
                          Consumer<Notification> onArrived) {
        this.client = client;
        this.currentUser = currentUser;
        this.device = device;
        this.onArrived = onArrived;
    }

    /** Reloads the signed-in profile's notices. Blocks. */
    void resync() {
        User user = currentUser.get();
        if (user == null) return;
        // The same login's other profile may see more rows; keep only the signed-in profile's.
        JSONArray rows;
        try {
            rows = (JSONArray) client.rest("GET", "/rest/v1/Notification?select=*&recipientId=eq."
                    + user.id + "&order=createdAt.desc&limit=200", null);
        } catch (RuntimeException e) {
            if (!loaded) { loaded = true; changes.postValue(true); } // offline: show what is on the device
            throw e;
        }
        List<Notification> loaded = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) loaded.add(Notification.fromJson(rows.optJSONObject(i)));
        List<Notification> arrived = new ArrayList<>();
        synchronized (this) {
            if (seen != null) for (Notification n : loaded) if (!n.isRead && !seen.contains(n.notificationId)) arrived.add(n);
            seen = new HashSet<>();
            for (Notification n : loaded) seen.add(n.notificationId);
            server = Collections.unmodifiableList(loaded);
        }
        this.loaded = true;
        changes.postValue(true);
        for (Notification n : arrived) onArrived.accept(n);
    }

    synchronized void clear() {
        server = Collections.emptyList();
        seen = null;
        loaded = false;
        changes.postValue(true);
    }

    @Override public LiveData<Boolean> changes() { return changes; }

    /** False until the first load from the server ends (even if it failed); screens show a skeleton meanwhile. */
    @Override public boolean isLoaded() { return loaded; }
    private volatile boolean loaded;


    @Override public void add(Notification notification) { device.add(notification); }

    @Override public List<Notification> getNotifications(Notification.RecipientType recipientType, String recipientId) {
        List<Notification> result = new ArrayList<>(onDevice(recipientType, recipientId));
        for (Notification n : serverFor(recipientType, recipientId)) result.add(n);
        result.sort(Comparator.comparingLong((Notification n) -> n.createdAt).reversed());
        return Collections.unmodifiableList(result);
    }

    @Override public int getUnreadCount(Notification.RecipientType recipientType, String recipientId) {
        int count = 0;
        for (Notification n : onDevice(recipientType, recipientId)) if (!n.isRead) count++;
        for (Notification n : serverFor(recipientType, recipientId)) if (!n.isRead) count++;
        return count;
    }

    /** Order notices saved on the device before orders moved to Supabase are left out: the server has the real ones. */
    private List<Notification> onDevice(Notification.RecipientType recipientType, String recipientId) {
        List<Notification> result = new ArrayList<>();
        for (Notification n : device.getNotifications(recipientType, recipientId))
            if (n.category != Notification.Category.ORDER) result.add(n);
        return result;
    }

    private synchronized List<Notification> serverFor(Notification.RecipientType recipientType, String recipientId) {
        List<Notification> result = new ArrayList<>();
        for (Notification n : server)
            if (n.recipientType == recipientType && n.recipientId.equals(recipientId)) result.add(n);
        return result;
    }

    // shortcut: read marks show at once and are sent in the background; when that fails (no network) the
    // notice shows as unread again after the next reload. Retry them if that turns out to annoy people.
    @Override public void markAsRead(String notificationId) {
        if (!markLocally(n -> n.notificationId.equals(notificationId))) {
            device.markAsRead(notificationId);
            return;
        }
        send("notificationId=eq." + notificationId);
    }

    @Override public void markAllAsRead(Notification.RecipientType recipientType, String recipientId) {
        device.markAllAsRead(recipientType, recipientId);
        if (markLocally(n -> n.recipientType == recipientType && n.recipientId.equals(recipientId)))
            send("recipientId=eq." + recipientId + "&isRead=eq.false");
    }

    /** True when some unread server notice matched. */
    private boolean markLocally(java.util.function.Predicate<Notification> which) {
        boolean changed = false;
        synchronized (this) {
            List<Notification> next = new ArrayList<>();
            for (Notification n : server) {
                boolean mark = !n.isRead && which.test(n);
                changed |= mark;
                next.add(mark ? n.asRead() : n);
            }
            server = Collections.unmodifiableList(next);
        }
        if (changed) changes.postValue(true);
        return changed;
    }

    private void send(String filter) {
        Background.run(() -> client.rest("PATCH", "/rest/v1/Notification?" + filter,
                new JSONObject(Collections.singletonMap("isRead", true))), (ignored, error) -> { });
    }

    // shortcut: deletes show at once and are sent in the background; when that fails (no network) the
    // notice comes back after the next reload, like read marks above.
    @Override public void delete(String notificationId) {
        if (removeLocally(n -> n.notificationId.equals(notificationId)).isEmpty()) {
            device.delete(notificationId);
            return;
        }
        sendDelete(Collections.singletonList(notificationId));
    }

    @Override public int deleteRead(Notification.RecipientType recipientType, String recipientId) {
        int count = device.deleteRead(recipientType, recipientId);
        // By id, not isRead=eq.true: a read mark may still be on its way to the server.
        List<String> ids = removeLocally(n -> n.isRead && n.recipientType == recipientType
                && n.recipientId.equals(recipientId));
        if (!ids.isEmpty()) sendDelete(ids);
        return count + ids.size();
    }

    /** Drops the matching server notices from memory and returns their ids. */
    private List<String> removeLocally(java.util.function.Predicate<Notification> which) {
        List<String> removed = new ArrayList<>();
        synchronized (this) {
            List<Notification> next = new ArrayList<>();
            for (Notification n : server) {
                if (which.test(n)) removed.add(n.notificationId);
                else next.add(n);
            }
            server = Collections.unmodifiableList(next);
        }
        if (!removed.isEmpty()) changes.postValue(true);
        return removed;
    }

    private void sendDelete(List<String> ids) {
        Background.run(() -> client.rest("DELETE", "/rest/v1/Notification?notificationId=in.("
                + String.join(",", ids) + ")", null), (ignored, error) -> { });
    }
}
