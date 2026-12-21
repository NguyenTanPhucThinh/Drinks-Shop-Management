package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.junit.Test;
import static org.junit.Assert.*;

public final class NotificationEventsTest {
    private static final long DAY = 86_400_000L;
    private final long now = System.currentTimeMillis();

    private Order order() {
        return new Order("DH1", now, "05", Collections.emptyList(), 50_000L, 0L, "",
                OrderStatus.PENDING);
    }

    private SellerVoucher voucher(String id, String start, String expiry, boolean active) {
        return new SellerVoucher(id, "abc", id.toUpperCase(Locale.ROOT), "Giảm tiền", "5000", "", "",
                start, expiry, "", active, false);
    }

    private String date(long offsetDays) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                .format(new Date(now + offsetDays * DAY));
    }

    @Test public void sellerOrderEventsPointAtTheOrder() {
        Notification placed = NotificationEvents.orderPlaced(order(), "seller", now);
        Notification cancelled = NotificationEvents.orderCancelledByBuyer(order(), "seller", now);
        for (Notification n : Arrays.asList(placed, cancelled)) {
            assertEquals(Notification.RecipientType.SELLER, n.recipientType);
            assertEquals(Notification.Category.ORDER, n.category);
            assertEquals(Notification.ReferenceType.ORDER, n.referenceType);
            assertEquals("DH1", n.referenceId);
            assertFalse(n.isRead);
        }
        assertNotEquals(placed.notificationId, cancelled.notificationId);
        assertTrue(placed.body.contains("Bàn 05"));
    }

    @Test public void cancellingAPaidOrderTellsTheSellerHowMuchToReturn() {
        Order paid = order();
        assertFalse(NotificationEvents.orderCancelledByBuyer(paid, "seller", now).body.contains("hoàn"));
        paid.paymentStatus = PaymentStatus.PAID;
        assertTrue(NotificationEvents.orderCancelledByBuyer(paid, "seller", now).body.contains("50.000đ"));
    }

    @Test public void reviewGoesToSellerSystemTabAndOpensTheOrder() {
        Review review = new Review("DH1", "An", 4, Collections.emptyList(), "Ngon",
                Collections.emptyList());
        Notification n = NotificationEvents.reviewReceived(review, "seller");
        assertEquals(Notification.Category.SYSTEM, n.category);
        assertEquals(Notification.Type.REVIEW_RECEIVED, n.type);
        assertEquals(Notification.ReferenceType.ORDER, n.referenceType);
        assertTrue(n.title.contains("4 sao"));
        assertEquals("Ngon", n.body);
    }

    @Test public void everyStatusExceptPendingTellsTheBuyer() {
        for (OrderStatus status : OrderStatus.values()) {
            Notification n = NotificationEvents.orderStatusChanged("DH1", status, "buyer", now);
            if (status == OrderStatus.PENDING) {
                assertNull(n);
                continue;
            }
            assertEquals(status.name(), Notification.RecipientType.BUYER, n.recipientType);
            assertEquals("buyer", n.recipientId);
            assertTrue(status.name(), n.title.contains("DH1"));
        }
    }

    @Test public void buyerHearsOnlyAboutUsableVouchers() {
        List<SellerVoucher> all = Arrays.asList(
                voucher("open", "", "", true),
                voucher("off", "", "", false),
                voucher("old", "", date(-2), true),
                voucher("future", date(2), "", true));
        List<Notification> result = NotificationEvents.vouchers(all,
                Notification.RecipientType.BUYER, "buyer", now);
        assertEquals(1, result.size());
        assertEquals("open", result.get(0).referenceId);
        assertEquals(Notification.ReferenceType.VOUCHER, result.get(0).referenceType);
    }

    @Test public void sellerHearsOnlyAboutVouchersEndingWithinThreeDays() {
        List<SellerVoucher> all = Arrays.asList(
                voucher("today", "", date(0), true),
                voucher("soon", "", date(2), true),
                voucher("later", "", date(10), true),
                voucher("endless", "", "", true),
                voucher("ended", "", date(-1), true),
                voucher("off", "", date(1), false));
        List<Notification> result = NotificationEvents.vouchers(all,
                Notification.RecipientType.SELLER, "seller", now);
        assertEquals(2, result.size());
        assertEquals("today", result.get(0).referenceId);
        assertEquals("soon", result.get(1).referenceId);
        assertEquals(Notification.Type.VOUCHER_EXPIRING, result.get(0).type);
    }
}
