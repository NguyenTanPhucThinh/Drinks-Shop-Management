package com.uitdrinkapp.app.domain;

import static org.junit.Assert.assertEquals;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class OrderRevenueTest {
    private static Order completed(PaymentStatus payment) {
        return new Order("DH1", 1L, "05", Collections.emptyList(), 10_000L, 0L, "",
                OrderStatus.COMPLETED, "An", PaymentMethod.CASH, "", "", "buyer", "abc", null, payment);
    }

    @Test public void onlyPaidOrUnknownCompletedOrdersCountAsRevenue() {
        OrderStatistics stats = OrderStatistics.fromOrders(Arrays.asList(completed(PaymentStatus.PAID),
                completed(PaymentStatus.UNKNOWN), completed(PaymentStatus.UNPAID),
                completed(PaymentStatus.REFUNDED)), 1L);
        assertEquals(20_000L, stats.completedRevenue);
        assertEquals(4, stats.completedCount);
    }
}
