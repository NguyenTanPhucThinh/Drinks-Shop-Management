package com.uitdrinkapp.app;

import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.FakeShopRepository;
import com.uitdrinkapp.app.data.repository.PreferencesShopSessionRepository;
import org.junit.Before;
import org.junit.After;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import androidx.navigation.fragment.NavHostFragment;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class HomeJoinFlowTest {
    private Context context;
    @Before public void resetSession() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertNotNull("Demo Buyer login required", RepositoryProvider.get(context).auth()
                .login("demo@uit.edu.vn", "123456", User.Role.BUYER));
        context.getSharedPreferences("shop_session", Context.MODE_PRIVATE).edit().clear().commit();
        TestTables.setStatus(context, "05", DiningTable.Status.AVAILABLE);
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                context.getPackageName(), android.Manifest.permission.CAMERA);
    }
    @After public void cleanTestSession() {
        RepositoryProvider.get(context).auth().logout();
        context.getSharedPreferences("shop_session", Context.MODE_PRIVATE).edit().clear().commit();
    }
    @Test public void manualEntryPersistsAndBackDoesNotChangeSelection() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.ll_home_shop_content)).check(matches(not(isDisplayed())));
            onView(withId(R.id.btn_invite_scan)).perform(click());
            onView(withId(R.id.et_table_number)).perform(scrollTo(), replaceText("05"), closeSoftKeyboard());
            onView(withId(R.id.et_shop_code)).perform(scrollTo(), replaceText("SAI-MA"), closeSoftKeyboard());
            scenario.recreate();
            onView(withId(R.id.et_shop_code)).check(matches(withText("SAI-MA")));
            onView(withId(R.id.et_table_number)).check(matches(withText("05")));
            onView(withId(R.id.btn_join)).perform(scrollTo(), click());
            onView(withId(R.id.til_shop_code)).check(matches(hasDescendant(withText(R.string.join_shop_unknown))));
            onView(withId(R.id.et_shop_code)).perform(scrollTo(), replaceText("ts-0123"), closeSoftKeyboard());
            onView(withId(R.id.btn_join)).perform(scrollTo(), click());
            onView(withId(R.id.tv_shop_status)).check(matches(withText(context.getString(R.string.home_joined_table, "05"))));
            onView(withId(R.id.btn_scan_qr)).perform(click());
            onView(withId(R.id.et_table_number)).perform(scrollTo(), replaceText("99"), closeSoftKeyboard());
            pressBack();
            onView(withId(R.id.tv_shop_status)).check(matches(withText(context.getString(R.string.home_joined_table, "05"))));
        }
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.tv_shop_status)).check(matches(withText(context.getString(R.string.home_joined_table, "05"))));
        }
        ShopSession persisted = new PreferencesShopSessionRepository(context, new FakeShopRepository(),
                RepositoryProvider.get(context).tables()).getSession();
        assertNotNull(persisted);
        assertEquals("05", persisted.getTableNumber());
    }
    @Test public void cameraScreenAndMenuNavigation() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.btn_invite_scan)).perform(click());
            onView(withId(R.id.preview_camera)).check(matches(isDisplayed()));
            pressBack();
            onView(withId(R.id.btn_invite_scan)).check(matches(isDisplayed()));
            onView(withId(R.id.btn_nav_menu)).perform(click());
            scenario.onActivity(activity -> {
                NavHostFragment host = (NavHostFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.nav_host_fragment);
                assertNotNull(host);
                assertEquals(R.id.menuFragment, host.getNavController().getCurrentDestination().getId());
            });
            onView(withId(R.id.ll_menu_content)).check(matches(not(isDisplayed())));
            onView(withId(R.id.btn_invite_scan)).check(matches(isDisplayed()));
            pressBack();
            onView(withId(R.id.btn_invite_scan)).check(matches(isDisplayed()));
        }
    }
    @Test public void captureScreens() throws Exception {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.btn_invite_scan)).check(matches(isDisplayed()));
            capture("home");
            onView(withId(R.id.btn_invite_scan)).perform(click());
            onView(withId(R.id.preview_camera)).check(matches(isDisplayed()));
            java.util.concurrent.CountDownLatch streaming = new java.util.concurrent.CountDownLatch(1);
            ignored.onActivity(activity -> {
                androidx.camera.view.PreviewView preview = activity.findViewById(R.id.preview_camera);
                preview.getPreviewStreamState().observe(activity, value -> {
                    if (value == androidx.camera.view.PreviewView.StreamState.STREAMING) streaming.countDown();
                });
            });
            assertTrue(streaming.await(20, java.util.concurrent.TimeUnit.SECONDS));
            capture("join");
        }
    }
    private void capture(String name) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        android.graphics.Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        java.io.File directory = new java.io.File(context.getExternalFilesDir(null), "screenshots");
        if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Cannot create screenshots directory");
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(new java.io.File(directory, name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
        }
        bitmap.recycle();
    }
    @Test public void logoutForgetsTheShopAndTableForTheNextAccount() {
        RepositoryProvider repositories = RepositoryProvider.get(context);
        TestTables.sitAt(context, "05");
        assertNotNull(repositories.sessions().getSession());
        repositories.auth().logout();
        assertNotNull(repositories.auth().login("demo@uit.edu.vn", "123456", User.Role.BUYER));
        assertNull(repositories.sessions().getSession());
    }
    @Test public void clearingTheTableSendsTheCustomerHomeAtOnce() {
        TestTables.sitAt(context, "05");
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.btn_nav_menu)).perform(click());
            onView(withId(R.id.ll_menu_content)).check(matches(isDisplayed()));
            TestTables.setStatus(context, "05", DiningTable.Status.AVAILABLE);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            onView(withText(R.string.table_session_ended_message)).check(matches(isDisplayed()));
            onView(withText(android.R.string.ok)).perform(click());
            onView(withId(R.id.btn_nav_home)).check(matches(isSelected()));
            onView(withId(R.id.btn_invite_scan)).check(matches(isDisplayed()));
        }
        // Somebody else sitting down does not bring the ended session back.
        TestTables.setStatus(context, "05", DiningTable.Status.OCCUPIED);
        assertNull(RepositoryProvider.get(context).sessions().getSession());
    }
    @Test public void removedShopReturnsToNotJoined() {
        context.getSharedPreferences("shop_session", Context.MODE_PRIVATE).edit().putString("shop_id", "removed").commit();
        assertNull(new PreferencesShopSessionRepository(context, new FakeShopRepository(),
                RepositoryProvider.get(context).tables()).getSession());
    }
}
