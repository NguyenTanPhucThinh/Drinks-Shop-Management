package com.uitdrinkapp.app.data.repository;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentStatus;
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
    /** Seller screens only. Same refusals as updateStatus; never changes the order status. */
    boolean updatePaymentStatus(String shopId, String orderId, PaymentStatus nextStatus);
    boolean hasReview(String orderId);
    Review getReview(String orderId);

    /** Fires on the main thread when orders change, also on another device. Orders on the device never do. */
    default LiveData<Boolean> changes() { return NO_CHANGES; }

    /** False while the first load from the server is still running; data on the device is always loaded. */
    default boolean isLoaded() { return true; }

    LiveData<Boolean> NO_CHANGES = new MutableLiveData<>(true);

    default OrderStatistics getStatistics(String shopId) {
        return OrderStatistics.fromOrders(getShopOrders(shopId), System.currentTimeMillis());
    }
}
