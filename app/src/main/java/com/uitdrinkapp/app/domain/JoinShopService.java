package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.repository.ShopRepository;
import com.uitdrinkapp.app.data.repository.ShopSessionRepository;
import com.uitdrinkapp.app.data.repository.TableRepository;
import java.util.Locale;

public final class JoinShopService {
    public enum Result { JOINED, SHOP_NOT_FOUND, TABLE_NOT_FOUND, TABLE_PAUSED }

    private final ShopRepository shops;
    private final TableRepository tables;
    private final ShopSessionRepository sessions;
    public JoinShopService(ShopRepository shops, TableRepository tables, ShopSessionRepository sessions) {
        this.shops = shops; this.tables = tables; this.sessions = sessions;
    }
    /** Seats the customer and marks the table occupied. Any result but JOINED leaves the current session alone. */
    public Result join(String codeInput, String tableInput) {
        String code = codeInput == null ? "" : codeInput.trim().toUpperCase(Locale.ROOT);
        Shop shop = shops.findByCode(code);
        if (shop == null) return Result.SHOP_NOT_FOUND;
        DiningTable table = tables.findByNumber(shop.getId(), tableInput == null ? "" : tableInput);
        if (table == null) return Result.TABLE_NOT_FOUND;
        if (table.status == DiningTable.Status.PAUSED) return Result.TABLE_PAUSED;
        tables.save(table.withStatus(DiningTable.Status.OCCUPIED));
        sessions.saveSession(new ShopSession(shop.getId(), table.number));
        return Result.JOINED;
    }
}
