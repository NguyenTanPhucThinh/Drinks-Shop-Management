package com.uitdrinkapp.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.Topping;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.ProductRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.ui.seller.main.SellerMainActivity;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class SellerToppingFlowTest {
    private Context context;
    private SharedPreferences store;
    private String toppingsOnDevice;
    private ProductRepository products;

    @Before public void startWithoutToppings() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertNotNull("Demo Seller login required", RepositoryProvider.get(context).auth()
                .login("seller@uit.edu.vn", "123456", User.Role.SELLER));
        products = RepositoryProvider.get(context).products();
        store = context.getSharedPreferences("seller_product_catalog_v1", Context.MODE_PRIVATE);
        toppingsOnDevice = store.getString("toppings", null);
        store.edit().putString("toppings", "[]").commit();
    }
    @After public void restoreToppings() {
        store.edit().putString("toppings", toppingsOnDevice).commit();
        RepositoryProvider.get(context).auth().logout();
    }

    @Test public void sellerCreatesSwitchesOffAndEditsATopping() {
        try (ActivityScenario<SellerMainActivity> scenario = ActivityScenario.launch(SellerMainActivity.class)) {
            onView(withId(R.id.ll_seller_nav_other_features)).perform(click());
            onView(withId(R.id.card_seller_toppings)).perform(scrollTo(), click());
            onView(withText(R.string.topping_empty_title)).check(matches(isDisplayed()));
            onView(withId(R.id.btn_topping_add)).perform(click());

            onView(withId(R.id.btn_topping_form_save)).perform(scrollTo(), click());
            onView(withId(R.id.tv_topping_name_error)).check(matches(withText(R.string.topping_name_error)));
            onView(withId(R.id.tv_topping_price_error)).check(matches(withText(R.string.topping_price_error)));
            onView(withId(R.id.et_topping_name)).perform(scrollTo(), replaceText("Thạch dừa"));
            onView(withId(R.id.et_topping_price)).perform(scrollTo(), replaceText("5.000"), closeSoftKeyboard());
            onView(withId(R.id.btn_topping_form_save)).perform(scrollTo(), click());

            onView(withId(R.id.ll_seller_nav_other_features)).check(matches(isSelected()));
            onView(withId(R.id.tv_topping_status)).check(matches(withText(R.string.topping_in_stock)));
            onView(withId(R.id.sw_topping_available)).perform(scrollTo(), click());
            onView(withId(R.id.tv_topping_status)).check(matches(withText(R.string.topping_sold_out)));
            assertTrue(products.getToppings("abc").isEmpty());

            // A second row in stock: recreating the screen must not copy one switch onto the other.
            products.saveTopping(new Topping("pudding", "Pudding", 7_000L, true, "abc"));
            scenario.recreate();
            scenario.recreate();
            assertFalse(products.getAllToppings("abc").get(0).isAvailable());
            assertTrue(products.getAllToppings("abc").get(1).isAvailable());

            onView(withContentDescription(context.getString(R.string.topping_edit_description, "Thạch dừa")))
                    .perform(scrollTo(), click());
            onView(withId(R.id.et_topping_price)).check(matches(withText("5.000")));
            onView(withId(R.id.et_topping_price)).perform(scrollTo(), replaceText("6000"), closeSoftKeyboard());
            onView(withId(R.id.btn_topping_form_save)).perform(scrollTo(), click());
        }
        Topping saved = products.getAllToppings("abc").get(0);
        assertEquals("Thạch dừa", saved.getName());
        assertEquals(6_000L, saved.getPrice());
        assertFalse("Editing keeps the topping switched off", saved.isAvailable());
    }
}
