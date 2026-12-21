package com.uitdrinkapp.app.domain;

import androidx.lifecycle.LiveData;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.repository.FakeShopRepository;
import com.uitdrinkapp.app.data.repository.ShopSessionRepository;
import com.uitdrinkapp.app.data.repository.TableRepository;
import com.uitdrinkapp.app.domain.JoinShopService.Result;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class JoinShopServiceTest {
    private static final class MemorySessions implements ShopSessionRepository {
        ShopSession value;
        public ShopSession getSession() { return value; }
        public void saveSession(ShopSession session) { value = session; }
        public void clearSession() { value = null; }
        public boolean endIfTableCleared() { return false; }
    }
    private static final class MemoryTables implements TableRepository {
        final List<DiningTable> all = new ArrayList<>(Arrays.asList(
                new DiningTable("t5", "abc", "05", "", DiningTable.Status.AVAILABLE),
                new DiningTable("t6", "abc", "06", "", DiningTable.Status.PAUSED),
                new DiningTable("t7", "other-shop", "07", "", DiningTable.Status.AVAILABLE)));
        public List<DiningTable> getTables(String shopId) { return all; }
        public DiningTable findById(String id) {
            for (DiningTable table : all) if (table.id.equals(id)) return table;
            return null;
        }
        public DiningTable findByNumber(String shopId, String number) {
            for (DiningTable table : all) if (table.shopId.equals(shopId) && table.hasNumber(number)) return table;
            return null;
        }
        public DiningTable save(DiningTable table) {
            all.removeIf(old -> old.id.equals(table.id));
            all.add(table);
            return table;
        }
        public LiveData<Boolean> changes() { return null; }
    }
    private final MemorySessions sessions = new MemorySessions();
    private final MemoryTables tables = new MemoryTables();
    private final JoinShopService service = new JoinShopService(new FakeShopRepository(), tables, sessions);

    @Test public void joiningStoresTheTableAndMarksItOccupied() {
        assertEquals(Result.JOINED, service.join(" ts-0123 ", " 05 "));
        assertEquals("abc", sessions.getSession().getShopId());
        assertEquals("05", sessions.getSession().getTableNumber());
        assertEquals(DiningTable.Status.OCCUPIED, tables.findById("t5").status);
        // Friends can sit at the same table.
        assertEquals(Result.JOINED, service.join("TS-0123", "05"));
    }
    @Test public void tableTypedWithoutLeadingZeroIsTheSameTable() {
        assertEquals(Result.JOINED, service.join("TS-0123", "5"));
        assertEquals("05", sessions.getSession().getTableNumber());
    }
    @Test public void refusalsKeepTheCurrentTable() {
        assertEquals(Result.SHOP_NOT_FOUND, service.join("any-code", "05"));
        assertNull(sessions.getSession());
        assertEquals(Result.JOINED, service.join("TS-0123", "05"));
        assertEquals(Result.SHOP_NOT_FOUND, service.join(null, "05"));
        assertEquals(Result.TABLE_NOT_FOUND, service.join("TS-0123", "99"));
        assertEquals(Result.TABLE_NOT_FOUND, service.join("TS-0123", null));
        assertEquals("Another shop's table", Result.TABLE_NOT_FOUND, service.join("TS-0123", "07"));
        assertEquals(Result.TABLE_PAUSED, service.join("TS-0123", "06"));
        assertEquals(DiningTable.Status.PAUSED, tables.findById("t6").status);
        assertEquals("05", sessions.getSession().getTableNumber());
    }
}
