package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.ui.seller.orders.SellerOrderUiPolicy;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OrderPaymentTest {
    private static Order order(PaymentMethod method, OrderStatus status, PaymentStatus payment) {
        return new Order("DH1", 1L, "05", Collections.emptyList(), 50_000L, 0L, "", status, "An",
                method, false, "", "", "buyer", "abc", null, payment);
    }

    @Test public void onlyAnOrderWithAKnownMethodStartsUnpaid() {
        for (PaymentMethod method : PaymentMethod.values())
            assertEquals(method == PaymentMethod.UNSPECIFIED ? PaymentStatus.UNKNOWN : PaymentStatus.UNPAID,
                    OrderTransitions.initialPayment(method));
        assertEquals(PaymentStatus.UNKNOWN, OrderTransitions.initialPayment(null));
    }

    @Test public void everyMethodCanBePreparedButNotCompletedUnpaid() {
        for (PaymentMethod method : new PaymentMethod[] {
                PaymentMethod.CASH, PaymentMethod.EWALLET, PaymentMethod.TRANSFER}) {
            Order waiting = order(method, OrderStatus.PENDING, PaymentStatus.UNPAID);
            assertEquals(OrderStatus.PREPARING, SellerOrderUiPolicy.primaryNext(waiting));
            assertEquals(PaymentStatus.PAID, OrderTransitions.nextPayment(waiting));

            Order preparing = order(method, OrderStatus.PREPARING, PaymentStatus.UNPAID);
            assertFalse(OrderTransitions.canSellerTransition(preparing, OrderStatus.COMPLETED));
            assertTrue(OrderTransitions.canSellerTransition(preparing, OrderStatus.CANCELLED));
            assertNull(SellerOrderUiPolicy.primaryNext(preparing));
            assertEquals(PaymentStatus.PAID, OrderTransitions.nextPayment(preparing));

            preparing.paymentStatus = PaymentStatus.PAID;
            assertEquals(OrderStatus.COMPLETED, SellerOrderUiPolicy.primaryNext(preparing));
            assertNull(OrderTransitions.nextPayment(preparing));
        }
    }

    @Test public void oldOrdersMoveAsBeforeAndNeverAskForPayment() {
        for (OrderStatus status : OrderStatus.values()) {
            Order old = order(PaymentMethod.EWALLET, status, null);
            assertEquals(PaymentStatus.UNKNOWN, old.paymentStatus);
            assertEquals(SellerOrderUiPolicy.primaryNext(status), SellerOrderUiPolicy.primaryNext(old));
            assertNull(OrderTransitions.nextPayment(old));
        }
    }

    @Test public void onlyACancelledOrderIsRefunded() {
        for (OrderStatus status : OrderStatus.values())
            assertEquals(OrderTransitions.isCancelled(status) ? PaymentStatus.REFUNDED : null,
                    OrderTransitions.nextPayment(order(PaymentMethod.CASH, status, PaymentStatus.PAID)));
        assertNull(OrderTransitions.nextPayment(
                order(PaymentMethod.CASH, OrderStatus.CANCELLED, PaymentStatus.REFUNDED)));
    }

    @Test public void onlyTransferredMoneyCanBeRecordedAfterACancellation() {
        assertEquals(PaymentStatus.PAID, OrderTransitions.nextPayment(
                order(PaymentMethod.EWALLET, OrderStatus.CANCELLED, PaymentStatus.UNPAID)));
        assertEquals(PaymentStatus.PAID, OrderTransitions.nextPayment(
                order(PaymentMethod.TRANSFER, OrderStatus.CANCELLED, PaymentStatus.UNPAID)));
        assertNull(OrderTransitions.nextPayment(
                order(PaymentMethod.CASH, OrderStatus.CANCELLED, PaymentStatus.UNPAID)));
    }
}
