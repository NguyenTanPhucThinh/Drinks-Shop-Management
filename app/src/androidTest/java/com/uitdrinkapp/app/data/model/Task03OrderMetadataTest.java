package com.uitdrinkapp.app.data.model;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.ui.customer.order.OrderUiFormat;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class Task03OrderMetadataTest {
    private CartLine line(Temperature t) {
        return new CartLine("p1", "Tea", 30000L, CartLine.Size.M, CartLine.Level.P50,
                CartLine.Level.P50, Collections.emptyList(), 2, 42000L, t);
    }

    @Test public void cartSnapshotAndMerge() throws Exception {
        CartLine a = line(Temperature.ICED);
        CartLine b = CartLine.fromJson(a.toJson());
        assertTrue(a.sameConfiguration(b));
        assertTrue(a.sameConfiguration(a.copy()));
        assertFalse(a.sameConfiguration(line(Temperature.HOT)));
        assertEquals(84000L, b.totalPrice());
        JSONObject old = a.toJson();
        old.remove("temperature");
        CartLine legacy = CartLine.fromJson(old);
        assertNull(legacy.temperature);
        assertEquals(84000L, legacy.totalPrice());
    }

    @Test public void orderJsonAndCopyKeepMetadata() throws Exception {
        OrderItem item = new OrderItem("l", "p", "Tea", 30000L, "M", 50, 0,
                Collections.emptyList(), 2, 42000L, Temperature.HOT);
        Order order = new Order("T1", 1L, "5", Collections.singletonList(item),
                84000L, 4000L, "", OrderStatus.PENDING, "Buyer", PaymentMethod.CASH,
                true, "0900000000", "Less sweet", "", "", FulfillmentMethod.TAKEAWAY, PaymentStatus.UNPAID);
        Order restored = Order.fromJson(order.withCustomerId("buyer-1").withShopId("abc").toJson()).withCustomerName("Buyer 2")
                .withCreatedAt(2L).withDemo(false);
        assertEquals("buyer-1", restored.customerId);
        assertEquals("abc", restored.shopId);
        assertEquals("0900000000", restored.customerPhone);
        assertEquals("Less sweet", restored.note);
        assertEquals(Temperature.HOT, restored.items.get(0).temperature);
        assertEquals(FulfillmentMethod.TAKEAWAY, restored.fulfillmentMethod);
        assertEquals(42000L, restored.items.get(0).unitPrice());
        assertEquals(80000L, restored.totalAmount());
        JSONObject legacy = order.toJson();
        legacy.remove("customerPhone"); legacy.remove("note");
        JSONObject legacyItem = legacy.getJSONArray("items").getJSONObject(0);
        legacyItem.remove("temperature"); legacy.remove("fulfillmentMethod");
        Order old = Order.fromJson(legacy);
        assertEquals("", old.customerPhone); assertEquals("", old.note);
        assertNull(old.items.get(0).temperature); assertNull(old.fulfillmentMethod);
        assertEquals(80000L, old.totalAmount());
    }

    @Test public void oldOrdersKeepTheMethodOfEachItem() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        OrderItem item = new OrderItem("l", "p", "Tea", 30000L, "M", 50, 50,
                Collections.emptyList(), 1, 30000L, Temperature.ICED);
        JSONObject stored = new Order("T3", 1L, "5", Arrays.asList(item, item), 60000L, 0L, "",
                OrderStatus.COMPLETED).toJson();
        assertEquals(context.getString(R.string.task03_buyer_unknown),
                OrderUiFormat.fulfillment(context, Order.fromJson(stored)));
        stored.getJSONArray("items").getJSONObject(0).put("fulfillmentMethod", "AT_COUNTER");
        assertEquals(context.getString(R.string.gd07_partial_unknown),
                OrderUiFormat.fulfillment(context, Order.fromJson(stored)));
        stored.getJSONArray("items").getJSONObject(1).put("fulfillmentMethod", "TAKEAWAY");
        // Saving any order rewrites them all, so the old values must survive being written again.
        Order old = Order.fromJson(Order.fromJson(stored).toJson());
        assertNull(old.fulfillmentMethod);
        assertEquals(context.getString(R.string.gd07_mixed), OrderUiFormat.fulfillment(context, old));
    }

    @Test public void ordersStoredAsDeliveringReadAsPreparing() throws Exception {
        JSONObject stored = new Order("T2", 1L, "5", Collections.emptyList(), 0L, 0L, "",
                OrderStatus.PENDING, "Buyer", PaymentMethod.CASH, true, "", "").toJson();
        stored.put("status", "DELIVERING");
        assertEquals(OrderStatus.PREPARING, Order.fromJson(stored).status);
    }
}
