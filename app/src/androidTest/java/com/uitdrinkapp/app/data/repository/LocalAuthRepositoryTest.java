package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.User;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Buyer and seller accounts are separate, even with the same email. Uses an isolated store. */
@RunWith(AndroidJUnit4.class)
public final class LocalAuthRepositoryTest {
    private static final String SELLER_EMAIL = "seller@uit.edu.vn";
    private Context context;
    private String testPrefs;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testPrefs = "auth_test_" + UUID.randomUUID();
    }

    @After public void tearDown() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
    }

    private LocalAuthRepository repository() { return new LocalAuthRepository(context, testPrefs, () -> { }); }

    @Test public void aSellerNeedsASeparateBuyerAccountAndMayReuseTheEmail() {
        LocalAuthRepository auth = repository();
        assertNull(auth.login(SELLER_EMAIL, "123456", User.Role.BUYER));
        assertFalse("A refused login must not sign anyone in", auth.isLoggedIn());

        assertTrue(auth.register("Chủ quán đi mua", SELLER_EMAIL, "0900000001", "another-pass", User.Role.BUYER));
        User buyer = auth.getCurrentUser();
        assertEquals(User.Role.BUYER, buyer.role);
        auth.updateProfile("Tên mới", "0900000002");

        User seller = auth.login(SELLER_EMAIL, "123456", User.Role.SELLER);
        assertEquals(User.Role.SELLER, seller.role);
        assertNotEquals(buyer.id, seller.id);
        assertNotEquals("Tên mới", seller.fullName);
        assertNull("Each account keeps its own password",
                auth.login(SELLER_EMAIL, "another-pass", User.Role.SELLER));
        assertEquals(buyer.id, auth.login(SELLER_EMAIL, "another-pass", User.Role.BUYER).id);
    }

    @Test public void anEmailHasOneAccountPerRole() {
        LocalAuthRepository auth = repository();
        assertFalse(auth.register("Khác", "SELLER@uit.edu.vn", "", "123456", User.Role.SELLER));
        assertFalse(auth.register("Khác", "demo@uit.edu.vn", "", "123456", User.Role.BUYER));
        assertFalse(auth.isLoggedIn());
    }

    @Test public void missingEmailOrPasswordIsRefusedWithoutCrashing() {
        LocalAuthRepository auth = repository();
        assertNull(auth.login(null, "123456", User.Role.BUYER));
        assertNull(auth.login(SELLER_EMAIL, null, User.Role.SELLER));
        assertFalse(auth.register("Tên", null, "", "123456", User.Role.BUYER));
        assertFalse(auth.register("Tên", "new@uit.edu.vn", "", null, User.Role.BUYER));
        assertTrue(auth.register(null, "new@uit.edu.vn", null, "123456", User.Role.BUYER));
    }

    @Test public void aSessionSavedByEmailStaysSignedIn() {
        repository();
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit()
                .putString("current_email", SELLER_EMAIL).commit();
        assertEquals("seller-demo", repository().getCurrentUser().id);
    }
}
