package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.mock.MockData;
import com.uitdrinkapp.app.data.model.Category;
import com.uitdrinkapp.app.data.model.Product;
import com.uitdrinkapp.app.data.model.Topping;
import com.uitdrinkapp.app.data.model.Size;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Uses its own store, never the catalog on the device. */
@RunWith(AndroidJUnit4.class)
public class LocalProductRepositoryTest {
    private Context context;
    private String testPrefs;
    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testPrefs = "product_test_" + UUID.randomUUID();
    }
    @After public void tearDown() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
    }
    private LocalProductRepository demoShop() {
        return new LocalProductRepository(context, testPrefs, MockData.CATEGORIES);
    }
    @Test public void eachShopHasItsOwnMenu() {
        LocalProductRepository products = new LocalProductRepository(context, testPrefs, Arrays.asList(
                new Category("a_tea", "Trà", "shop-a"), new Category("b_tea", "Trà", "shop-b")));
        products.saveProduct(new Product("a1", "Trà A", 30_000L, "", "", "a_tea"));
        products.saveProduct(new Product("b1", "Trà B", 30_000L, "", "", "b_tea"));
        assertEquals(1, products.getProducts("shop-a").size());
        assertEquals("a1", products.getProducts("shop-a").get(0).getId());
        assertEquals("b1", products.getAllProducts("shop-b").get(0).getId());
        assertEquals("b_tea", products.getCategories("shop-b").get(0).getId());
        assertEquals("shop-b", products.getShopId(products.getProductById("b1")));
        // Deleting in one shop rewrites the whole list; the other shop keeps its drinks.
        assertTrue(products.deleteProduct("a1"));
        assertTrue(products.getProducts("shop-a").isEmpty());
        assertEquals(1, products.getProducts("shop-b").size());
    }
    @Test public void demoMenuAndDrinksSavedWithTheOldCategoryBelongToTheDemoShop() {
        LocalProductRepository products = demoShop();
        assertEquals(MockData.PRODUCTS.size(), products.getAllProducts("abc").size());
        products.saveProduct(new Product("old", "Trà sữa cũ", 30_000L, "", "", "tea"));
        assertEquals(MockData.PRODUCTS.size() + 1, products.getAllProducts("abc").size());
        assertTrue(products.getProducts("other-shop").isEmpty());
    }
    @Test public void categoriesBelongToOneShopAndCannotBeDeletedWhileUsed() {
        LocalProductRepository products = demoShop();
        products.saveCategory(new Category("b_tea", " Trà sữa ", "shop-b")); // Same name as in the demo shop.
        assertEquals("Trà sữa", demoShop().getCategories("shop-b").get(0).getName());
        assertEquals(MockData.CATEGORIES.size(), products.getCategories("abc").size());
        assertThrows(IllegalArgumentException.class,
                () -> products.saveCategory(new Category("b_tea_2", "TRÀ SỮA", "shop-b")));
        assertThrows(IllegalArgumentException.class,
                () -> products.saveCategory(new Category("b_blank", "  ", "shop-b")));
        products.saveProduct(new Product("b1", "Trà B", 30_000L, "", "", "b_tea",
                null, null, null, false)); // A hidden drink still needs its category.
        products.saveCategory(new Category("b_tea", "Trà", "shop-b"));
        assertEquals(1, products.getCategories("shop-b").size());
        assertEquals("Trà", products.getCategory("b_tea").getName());
        assertFalse(products.deleteCategory("b_tea"));
        assertTrue(products.deleteProduct("b1"));
        assertTrue(products.deleteCategory("b_tea"));
        assertTrue(products.getCategories("shop-b").isEmpty());
        assertEquals(MockData.PRODUCTS.size(), products.getAllProducts("abc").size());
    }
    @Test public void drinkSavedAsSoldOutIsNowHiddenUntilTheSellerShowsIt() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().putString("products",
                "[{\"id\":\"old\",\"name\":\"Trà cũ\",\"price\":30000,\"categoryId\":\"milk_tea\","
                        + "\"available\":false,\"visible\":true}]").commit();
        LocalProductRepository products = demoShop();
        assertNull(products.getProductById("old"));
        assertFalse(products.getProductForSeller("old").isVisible());
        products.saveProduct(new Product("old", "Trà cũ", 30_000L, "", "", "milk_tea"));
        assertNotNull(demoShop().getProductById("old"));
    }
    @Test public void toppingsBelongToOneShop() {
        // Saved before toppings carried their shop.
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().putString("toppings",
                "[{\"id\":\"old\",\"name\":\"Thạch\",\"price\":5000}]").commit();
        LocalProductRepository products = demoShop();
        products.saveTopping(new Topping("b_top", "Trân châu", 6_000L, true, "shop-b"));
        assertEquals("old", products.getToppings("abc").get(0).getId());
        assertEquals(1, products.getToppings("abc").size());
        assertEquals("b_top", products.getAllToppings("shop-b").get(0).getId());
        assertThrows(IllegalArgumentException.class,
                () -> products.saveTopping(new Topping("no_shop", "Thạch", 5_000L)));
    }
    @Test public void sellerChangesSurviveNewRepositoryInstance() {
        LocalProductRepository first = demoShop();
        Map<Size, Long> prices = new EnumMap<>(Size.class);
        prices.put(Size.S, 39_000L); prices.put(Size.M, 45_000L); prices.put(Size.L, 50_000L);
        Product item = new Product("new_tea", "New Tea", 39_000L, "", "", "tea",
                prices, null, null, false);
        first.saveProduct(item);
        LocalProductRepository second = demoShop();
        assertNotNull(second.getProductForSeller("new_tea"));
        assertNull(second.getProductById("new_tea")); // hidden from Buyer
        assertEquals(45_000L, second.getProductForSeller("new_tea").getPriceFor(Size.M));
        assertTrue(second.deleteProduct("new_tea"));
        assertNull(demoShop().getProductForSeller("new_tea"));
    }
}
