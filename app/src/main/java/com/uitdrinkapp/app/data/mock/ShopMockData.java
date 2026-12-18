package com.uitdrinkapp.app.data.mock;

import com.uitdrinkapp.app.data.model.Shop;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The shops built into the app; sellers who register open their own. */
public final class ShopMockData {
    private ShopMockData() { }
    public static final String DEMO_SHOP_CODE = "TS-0123";
    public static final String DEMO_TABLE = "05";
    public static final Shop SHOP = new Shop("abc", "seller-demo", DEMO_SHOP_CODE, "Quán Trà Sữa ABC",
            "12 Võ Văn Ngân, Thủ Đức, TP.HCM", "07:00 - 22:00");
    /** Starts without categories, drinks or tables; its owner creates them. */
    public static final Shop SECOND_SHOP = new Shop("xyz", "seller-demo-2", "TS-0456", "Quán Trà Sữa XYZ",
            "Khu phố 6, Linh Trung, Thủ Đức, TP.HCM", "07:00 - 22:00");
    public static final List<Shop> SHOPS = Collections.unmodifiableList(Arrays.asList(SHOP, SECOND_SHOP));
}
