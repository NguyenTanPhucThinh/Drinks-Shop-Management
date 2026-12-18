package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

    @Test public void voucherBeforeItsStartDayGivesNoDiscount() {
        SellerVoucher later = new SellerVoucher("v", "abc", "SOON", "Giảm tiền", "10000",
                "", "", "31/12/2099", "", "", true, false);
        assertFalse(VoucherPolicy.hasStarted("31/12/2099"));
        assertTrue(VoucherPolicy.hasStarted("01/01/2020"));
        assertTrue(VoucherPolicy.hasStarted(""));
        assertEquals(0L, VoucherPolicy.calculateDiscount(Arrays.asList(later), "soon", 60_000L));
    }

    @Test public void percentDiscountRoundsDown() {
        SellerVoucher percent = new SellerVoucher("v", "abc", "P", "Giảm %", "15",
                "", "", "", "", "", true, false);
        // 15% of 33,333 is 4,999.95.
        assertEquals(4_999L, VoucherPolicy.calculateDiscount(Arrays.asList(percent), "p", 33_333L));
    }
}
