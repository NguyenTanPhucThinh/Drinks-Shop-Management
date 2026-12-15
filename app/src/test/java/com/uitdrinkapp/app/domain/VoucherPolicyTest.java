package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class VoucherPolicyTest {
    @Test public void codeThatNoVoucherDefinesGivesNoDiscount() {
        for (String code : new String[] {"GIAM10", "GIAM15K", "WELCOME10"}) {
            assertEquals(code, 0L,
                    VoucherPolicy.calculateDiscount(Collections.emptyList(), code, 100_000L));
        }
    }

    @Test public void sellerVoucherStillApplies() {
        SellerVoucher voucher = new SellerVoucher("v", "abc", "SALE", "Giảm tiền", "10000",
                "50000", "", "", "", "", true, false);
        assertEquals(10_000L,
                VoucherPolicy.calculateDiscount(Arrays.asList(voucher), "sale", 60_000L));
        assertEquals(0L,
                VoucherPolicy.calculateDiscount(Arrays.asList(voucher), "sale", 40_000L));
    }
}
