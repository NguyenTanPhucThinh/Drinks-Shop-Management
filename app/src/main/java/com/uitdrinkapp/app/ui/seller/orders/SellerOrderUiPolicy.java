package com.uitdrinkapp.app.ui.seller.orders;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.domain.OrderTransitions;

/** Filter/action policy for Seller screen 15, independent of Android widgets. */
public final class SellerOrderUiPolicy {
    public enum Filter { ALL, NEW, PREPARING }

    private SellerOrderUiPolicy() { }

    public static boolean matches(OrderStatus status, Filter filter) {
        boolean isNew = status == OrderStatus.PENDING;
        boolean preparing = status == OrderStatus.PREPARING || status == OrderStatus.ACCEPTED
                || status == OrderStatus.READY;
        if (filter == null || filter == Filter.ALL) return isNew || preparing;
        return filter == Filter.NEW ? isNew : preparing;
    }

    /** Next step of the seller flow; ACCEPTED/READY are only met on older orders. */
    public static OrderStatus primaryNext(OrderStatus current) {
        if (current == null) return null;
        OrderStatus next;
        switch (current) {
            case PENDING:
            case ACCEPTED: next = OrderStatus.PREPARING; break;
            case PREPARING:
            case READY: next = OrderStatus.COMPLETED; break;
            default: return null;
        }
        return OrderTransitions.canSellerTransition(current, next) ? next : null;
    }

    /** Null as well when the order cannot take that step yet because it is unpaid. */
    public static OrderStatus primaryNext(Order order) {
        OrderStatus next = primaryNext(order.status);
        return next != null && OrderTransitions.canSellerTransition(order, next) ? next : null;
    }

    /** Seller rejection is stored as CANCELLED per team four-state decision. */
    public static OrderStatus secondaryNext(OrderStatus current) {
        if (current == OrderStatus.PENDING || current == OrderStatus.PREPARING) {
            return OrderTransitions.canSellerTransition(current, OrderStatus.CANCELLED)
                    ? OrderStatus.CANCELLED : null;
        }
        return null;
    }
}
