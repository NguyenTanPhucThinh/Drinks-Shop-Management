package com.uitdrinkapp.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.ui.seller.main.SellerMainActivity;
import java.util.Collections;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class SellerTableFlowTest {
    private Context context;
    private SharedPreferences store;
    private String tablesOnDevice;
    private SharedPreferences orderStore;
    private String ordersOnDevice;

    @Before public void startWithoutTables() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertNotNull("Demo Seller login required", RepositoryProvider.get(context).auth()
                .login("seller@uit.edu.vn", "123456", User.Role.SELLER));
        store = context.getSharedPreferences("dining_table_store_v1", Context.MODE_PRIVATE);
        tablesOnDevice = store.getString("tables", null);
        store.edit().clear().commit();
        orderStore = context.getSharedPreferences("thien_demo_order_store_v1", Context.MODE_PRIVATE);
        ordersOnDevice = orderStore.getString("orders", null);
        orderStore.edit().remove("orders").commit();
    }
    @After public void restoreTables() {
        store.edit().putString("tables", tablesOnDevice).commit();
        orderStore.edit().putString("orders", ordersOnDevice).commit();
        RepositoryProvider.get(context).auth().logout();
    }

    @Test public void occupiedTableCannotBeEditedUntilItIsCleared() {
        TestTables.setStatus(context, "05", DiningTable.Status.OCCUPIED);
        try (ActivityScenario<SellerMainActivity> ignored = ActivityScenario.launch(SellerMainActivity.class)) {
            onView(withId(R.id.ll_seller_nav_other_features)).perform(click());
            onView(withId(R.id.card_seller_tables)).perform(scrollTo(), click());
            onView(withText(context.getString(R.string.table_name, "05"))).perform(scrollTo(), click());
            onView(withId(R.id.btn_table_edit)).check(matches(not(isEnabled())));
            onView(withId(R.id.btn_table_status)).perform(scrollTo(), click());
            onView(withId(R.id.tv_table_detail_status)).check(matches(withText(R.string.table_status_available)));
            onView(withId(R.id.btn_table_edit)).perform(scrollTo(), click());

            // A customer sits down while the form is open.
            TestTables.setStatus(context, "05", DiningTable.Status.OCCUPIED);
            onView(withId(R.id.et_seller_table_number)).perform(scrollTo(), replaceText("06"), closeSoftKeyboard());
            onView(withId(R.id.btn_table_form_save)).perform(scrollTo(), click());
            onView(withId(R.id.tv_table_number_error)).check(matches(withText(R.string.table_in_use)));
        }
        DiningTable table = RepositoryProvider.get(context).tables().findByNumber("abc", "05");
        assertNotNull(table);
        assertEquals(DiningTable.Status.OCCUPIED, table.status);
    }

    @Test public void waitingOrdersBlockClearingAndOnesBeingMadeAskFirst() throws Exception {
        TestTables.setStatus(context, "05", DiningTable.Status.OCCUPIED);
        // Only the first counts: the others are finished, at another table or at another shop.
        orderStore.edit().putString("orders", new JSONArray()
                .put(order("DH1", "05", OrderStatus.PENDING).toJson())
                .put(order("DH2", "05", OrderStatus.COMPLETED).toJson())
                .put(order("DH3", "06", OrderStatus.PENDING).toJson())
                .put(order("DH4", "05", OrderStatus.PENDING).withShopId("other-shop").toJson()).toString()).commit();
        try (ActivityScenario<SellerMainActivity> ignored = ActivityScenario.launch(SellerMainActivity.class)) {
            onView(withId(R.id.ll_seller_nav_other_features)).perform(click());
            onView(withId(R.id.card_seller_tables)).perform(scrollTo(), click());
            onView(withText(context.getString(R.string.table_name, "05"))).perform(scrollTo(), click());
            onView(withId(R.id.btn_table_status)).perform(scrollTo(), click());
            String blocked = context.getString(R.string.table_clear_blocked_message, "05", 1);
            onView(withText(blocked)).check(matches(isDisplayed()));
            onView(withText(R.string.table_clear_warning_back)).perform(click());
            onView(withId(R.id.tv_table_detail_status)).check(matches(withText(R.string.table_status_occupied)));

            // Accepted: now it only asks, unless another order comes in meanwhile.
            String waiting = orderStore.getString("orders", null);
            assertTrue(RepositoryProvider.get(context).orders()
                    .updateStatus("abc", "DH1", OrderStatus.PREPARING));
            String accepted = orderStore.getString("orders", null);
            onView(withId(R.id.btn_table_status)).perform(scrollTo(), click());
            orderStore.edit().putString("orders", waiting).commit();
            onView(withText(R.string.table_clear_warning_confirm)).perform(click());
            onView(withText(blocked)).check(matches(isDisplayed()));
            onView(withText(R.string.table_clear_warning_back)).perform(click());
            orderStore.edit().putString("orders", accepted).commit();

            onView(withId(R.id.btn_table_status)).perform(scrollTo(), click());
            onView(withText(context.getString(R.string.table_clear_warning_message, "05", 1)))
                    .check(matches(isDisplayed()));
            onView(withText(R.string.table_clear_warning_back)).perform(click());
            onView(withId(R.id.tv_table_detail_status)).check(matches(withText(R.string.table_status_occupied)));
            onView(withId(R.id.btn_table_status)).perform(scrollTo(), click());
            onView(withText(R.string.table_clear_warning_confirm)).perform(click());
            onView(withId(R.id.tv_table_detail_status)).check(matches(withText(R.string.table_status_available)));
        }
        assertEquals(OrderStatus.PREPARING,
                RepositoryProvider.get(context).orders().getShopOrder("abc", "DH1").status);
    }
    private static Order order(String id, String table, OrderStatus status) {
        return new Order(id, 1L, table, Collections.emptyList(), 0, 0, "", status);
    }

    @Test public void createPauseAndRenameATable() {
        try (ActivityScenario<SellerMainActivity> ignored = ActivityScenario.launch(SellerMainActivity.class)) {
            onView(withId(R.id.ll_seller_nav_other_features)).perform(click());
            onView(withId(R.id.card_seller_tables)).perform(scrollTo(), click());
            onView(withId(R.id.btn_table_add_first)).perform(scrollTo(), click());
            onView(withId(R.id.btn_table_form_save)).perform(scrollTo(), click());
            onView(withId(R.id.tv_table_number_error)).check(matches(withText(R.string.vy_error_required)));
            onView(withId(R.id.et_seller_table_number)).perform(scrollTo(), replaceText("05"), closeSoftKeyboard());
            onView(withId(R.id.btn_table_form_save)).perform(scrollTo(), click());
            onView(withId(R.id.tv_tables_message)).check(matches(withText(context.getString(R.string.table_created, "05"))));

            onView(withId(R.id.btn_table_add)).perform(click());
            onView(withId(R.id.et_seller_table_number)).perform(scrollTo(), replaceText("5"), closeSoftKeyboard());
            onView(withId(R.id.tv_table_number_error)).check(matches(withText(context.getString(R.string.table_number_used, "5"))));
            onView(withId(R.id.btn_table_form_save)).check(matches(not(isEnabled())));
            onView(withId(R.id.btn_table_form_cancel)).perform(scrollTo(), click());

            onView(withText(context.getString(R.string.table_name, "05"))).perform(scrollTo(), click());
            onView(withId(R.id.tv_table_qr_codes)).check(matches(withText(context.getString(R.string.table_qr_codes, "TS-0123", "05"))));
            onView(withId(R.id.btn_table_status)).perform(scrollTo(), click());
            onView(withId(R.id.tv_table_detail_status)).check(matches(withText(R.string.table_status_paused)));
            onView(withId(R.id.btn_table_edit)).perform(scrollTo(), click());
            onView(withId(R.id.et_seller_table_number)).perform(scrollTo(), replaceText("06"), closeSoftKeyboard());
            onView(withId(R.id.btn_table_form_save)).perform(scrollTo(), click());
            onView(withId(R.id.tv_table_detail_message)).check(matches(withText(context.getString(R.string.table_number_changed, "06"))));
            onView(withId(R.id.tv_table_detail_status)).check(matches(withText(R.string.table_status_paused)));
        }
    }
}
