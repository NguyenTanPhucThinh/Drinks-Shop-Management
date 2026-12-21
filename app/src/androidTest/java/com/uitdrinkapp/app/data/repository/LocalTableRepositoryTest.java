package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.DiningTable;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class LocalTableRepositoryTest {
    private Context context;
    private String testPrefs;
    private LocalTableRepository tables;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testPrefs = "table_test_" + UUID.randomUUID();
        tables = new LocalTableRepository(context, testPrefs);
    }
    @After public void tearDown() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
    }
    private DiningTable add(String shopId, String number) {
        return tables.save(new DiningTable("", shopId, number, "Trong nhà", DiningTable.Status.AVAILABLE));
    }

    @Test public void startsEmptyAndListsOnlyTheShopsTablesInNumberOrder() {
        assertTrue(tables.getTables("abc").isEmpty());
        add("abc", "10");
        add("abc", "02");
        add("other-shop", "01");
        assertEquals(2, tables.getTables("abc").size());
        assertEquals("02", tables.getTables("abc").get(0).number);
        assertEquals("10", tables.getTables("abc").get(1).number);
    }
    @Test public void numberIsUniqueWithinAShop() {
        DiningTable first = add("abc", "01");
        DiningTable second = add("abc", "02");
        assertThrows(IllegalArgumentException.class, () -> add("abc", "1"));
        assertThrows(IllegalArgumentException.class, () -> add("abc", " "));
        assertThrows(IllegalArgumentException.class, () -> tables.save(second.withDetails("01", "")));
        tables.save(first.withDetails("01", "Sân ngoài")); // Keeping its own number is fine.
        add("other-shop", "01");
        assertEquals(2, tables.getTables("abc").size());
    }
    @Test public void changesSurviveARestart() {
        DiningTable table = add("abc", "05");
        tables.save(table.withDetails("06", "Sân ngoài").withStatus(DiningTable.Status.PAUSED));
        DiningTable read = new LocalTableRepository(context, testPrefs).findById(table.id);
        assertEquals("06", read.number);
        assertEquals("Sân ngoài", read.area);
        assertEquals(DiningTable.Status.PAUSED, read.status);
    }
}
