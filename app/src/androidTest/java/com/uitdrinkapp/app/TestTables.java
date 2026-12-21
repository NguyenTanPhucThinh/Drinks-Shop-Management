package com.uitdrinkapp.app;

import android.content.Context;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.domain.JoinShopService;
import static org.junit.Assert.assertEquals;

public final class TestTables {
    private TestTables() { }

    /** Seats the signed-in customer at this table of the demo shop, creating the table when needed. */
    public static void sitAt(Context context, String number) {
        sitAt(context, RepositoryProvider.get(context).shops().getDemoCode(), number);
    }
    public static void sitAt(Context context, String shopCode, String number) {
        RepositoryProvider repositories = RepositoryProvider.get(context);
        setStatus(context, shopCode, number, DiningTable.Status.AVAILABLE);
        assertEquals(JoinShopService.Result.JOINED, new JoinShopService(repositories.shops(),
                repositories.tables(), repositories.sessions())
                .join(shopCode, number));
    }
    public static DiningTable setStatus(Context context, String number, DiningTable.Status status) {
        return setStatus(context, RepositoryProvider.get(context).shops().getDemoCode(), number, status);
    }
    private static DiningTable setStatus(Context context, String shopCode, String number,
            DiningTable.Status status) {
        RepositoryProvider repositories = RepositoryProvider.get(context);
        String shopId = repositories.shops().findByCode(shopCode).getId();
        DiningTable table = repositories.tables().findByNumber(shopId, number);
        return repositories.tables().save(table == null
                ? new DiningTable("", shopId, number, "", status) : table.withStatus(status));
    }
}
