package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.repository.OrderRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class SellerReportServiceTest {
    private static OrderItem item(String id, String name) {
        return new OrderItem("line-" + id, id, name, 30_000L, "S", 50, 50, Collections.emptyList(), 1);
    }

    private static Order order(String id, OrderItem... items) {
        return new Order(id, System.currentTimeMillis() - 1_000L, "05", Arrays.asList(items),
                30_000L, 0L, "", OrderStatus.COMPLETED);
    }

    @Test public void everyDrinkOfAReviewedOrderGetsItsStarsOncePerOrder() {
        List<Order> all = Arrays.asList(
                order("A", item("tea", "Trà"), item("coffee", "Cà phê"), item("tea", "Trà")),
                order("B", item("coffee", "Cà phê")),
                order("C", item("tea", "Trà")));
        Map<String, Review> reviews = new HashMap<>();
        reviews.put("A", new Review("A", "An", 5, null, "", null));
        reviews.put("B", new Review("B", "Bình", 3, null, "", null));
        OrderRepository repository = new OrderRepository() {
            @Override public List<Order> getShopOrders(String shopId) { return all; }
            @Override public Order getShopOrder(String shopId, String orderId) { return null; }
            @Override public boolean updateStatus(String shopId, String orderId, OrderStatus next) { return false; }
            @Override public boolean updatePaymentStatus(String shopId, String orderId, PaymentStatus next) { return false; }
            @Override public boolean hasReview(String orderId) { return reviews.containsKey(orderId); }
            @Override public Review getReview(String orderId) { return reviews.get(orderId); }
        };

        List<SellerReportService.ProductRating> rated =
                new SellerReportService(repository, "abc").getReport(2).rated;

        assertEquals(2, rated.size());
        assertEquals("tea", rated.get(0).productId);
        assertEquals(1, rated.get(0).count); // Order C has no review; tea twice in A counts once.
        assertEquals(5f, rated.get(0).average(), 0f);
        assertEquals("coffee", rated.get(1).productId);
        assertEquals(2, rated.get(1).count);
        assertEquals(4f, rated.get(1).average(), 0f);
    }
}
