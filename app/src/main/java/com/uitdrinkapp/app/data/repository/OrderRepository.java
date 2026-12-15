package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.domain.OrderStatistics;
import java.util.List;

/** Shared local order contract for Buyer/Seller. Not a backend/authorization boundary. */
public interface OrderRepository {
    /** Every order the shop received, whoever placed it. Seller screens only. */
    List<Order> getShopOrders(String shopId);
    /** Null when the shop has no such order, even if another shop does. Seller screens only. */
    Order getShopOrder(String shopId, String orderId);
    /** Refused for an order of another shop; transition validity is checked by repository. */
    boolean updateStatus(String shopId, String orderId, OrderStatus nextStatus);
    boolean hasReview(String orderId);
    Review getReview(String orderId);

    default OrderStatistics getStatistics(String shopId) {
        return OrderStatistics.fromOrders(getShopOrders(shopId), System.currentTimeMillis());
    }
}
