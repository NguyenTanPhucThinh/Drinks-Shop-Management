package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class FakeNotificationRepositoryTest {
    private static final Notification.RecipientType BUYER = Notification.RecipientType.BUYER;
    private final FakeNotificationRepository repository = new FakeNotificationRepository();

    private void add(String id, Notification.RecipientType type, String recipientId) {
        repository.add(new Notification(id, type, recipientId, Notification.Category.ORDER,
                Notification.Type.GENERAL, id, "", 1L, false, Notification.ReferenceType.NONE, "", null));
    }

    @Test public void startsEmpty() {
        assertEquals(0, repository.getNotifications(BUYER, "buyer-demo").size());
    }

    @Test public void sameEventIsStoredOnceAndStaysRead() {
        add("a", BUYER, "me");
        repository.markAsRead("a");
        add("a", BUYER, "me");
        assertEquals(1, repository.getNotifications(BUYER, "me").size());
        assertEquals(0, repository.getUnreadCount(BUYER, "me"));
    }

    @Test public void usableVouchersAppearOncePerBuyer() {
        FakeNotificationRepository withVoucher = new FakeNotificationRepository((type, id) ->
                Collections.singletonList(new SellerVoucher("v1", "abc", "NEW", "Giảm tiền", "5000",
                        "", "", "", "", "", true, false)));
        assertEquals(1, withVoucher.getUnreadCount(BUYER, "me"));
        withVoucher.markAllAsRead(BUYER, "me");
        assertEquals(1, withVoucher.getNotifications(BUYER, "me").size());
        assertEquals(0, withVoucher.getUnreadCount(BUYER, "me"));
        assertEquals(1, withVoucher.getUnreadCount(BUYER, "other"));
        assertEquals(0, withVoucher.getNotifications(BUYER, "").size());
    }

    @Test public void readingAffectsOnlyTheChosenRecipient() {
        add("a", BUYER, "me");
        add("b", BUYER, "me");
        add("c", BUYER, "other");
        add("d", Notification.RecipientType.SELLER, "me");

        repository.markAsRead("a");
        assertEquals(1, repository.getUnreadCount(BUYER, "me"));

        repository.markAllAsRead(BUYER, "me");
        assertEquals(0, repository.getUnreadCount(BUYER, "me"));
        assertEquals(1, repository.getUnreadCount(BUYER, "other"));
        assertEquals(1, repository.getUnreadCount(Notification.RecipientType.SELLER, "me"));
    }

    @Test public void clearReadKeepsUnreadAndOtherRecipients() {
        add("a", BUYER, "me");
        add("b", BUYER, "me");
        add("c", BUYER, "other");
        repository.markAsRead("a");
        repository.markAsRead("c");
        assertEquals(1, repository.deleteRead(BUYER, "me"));
        assertEquals(1, repository.getNotifications(BUYER, "me").size());
        assertEquals(1, repository.getNotifications(BUYER, "other").size());
        repository.delete("b");
        assertEquals(0, repository.getNotifications(BUYER, "me").size());
    }

    @Test public void deletedVoucherNoticeDoesNotComeBack() {
        FakeNotificationRepository withVoucher = new FakeNotificationRepository((type, id) ->
                Collections.singletonList(new SellerVoucher("v1", "abc", "NEW", "Giảm tiền", "5000",
                        "", "", "", "", "", true, false)));
        String id = withVoucher.getNotifications(BUYER, "me").get(0).notificationId;
        withVoucher.delete(id);
        assertEquals(0, withVoucher.getNotifications(BUYER, "me").size());
        assertEquals(0, withVoucher.getUnreadCount(BUYER, "me"));
    }
}
