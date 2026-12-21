package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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

    private static SellerVoucher sale(String value, String start, String end, boolean active) {
        return new SellerVoucher("v", "abc", "SALE", "Giảm tiền", value, "50000", "", start, end, "", active, false);
    }
    private static void refused(String expected, SellerVoucher voucher, long subtotal) {
        String reason = VoucherPolicy.refusalReason(Arrays.asList(voucher), " sale ", subtotal);
        assertTrue(reason, reason.contains(expected));
    }

    @Test public void refusalNamesTheReason() {
        refused("hết hạn", sale("10000", "", "01/01/2020", true), 60_000L);
        refused("tắt", sale("10000", "", "", false), 60_000L);
        refused("chưa tới ngày", sale("10000", "31/12/2099", "", true), 60_000L);
        refused("đơn từ 50.000đ", sale("10000", "", "", true), 49_999L);
        refused("không giảm được", sale("0", "", "", true), 60_000L);
        assertTrue(VoucherPolicy.refusalReason(Collections.emptyList(), "SALE", 60_000L).contains("không có"));
    }

    @Test public void noRefusalWhenVoucherAppliesOrNoneIsChosen() {
        SellerVoucher running = sale("10000", "", "", true);
        assertNull(VoucherPolicy.refusalReason(Arrays.asList(running), "sale", 50_000L));
        for (String none : new String[] {null, "", " "})
            assertNull(VoucherPolicy.refusalReason(Arrays.asList(running), none, 10_000L));
        // An older duplicate that has ended does not hide the running one.
        assertNull(VoucherPolicy.refusalReason(
                Arrays.asList(sale("10000", "", "01/01/2020", true), running), "SALE", 50_000L));
    }

    @Test public void percentDiscountRoundsDown() {
        SellerVoucher percent = new SellerVoucher("v", "abc", "P", "Giảm %", "15",
                "", "", "", "", "", true, false);
        // 15% of 33,333 is 4,999.95.
        assertEquals(4_999L, VoucherPolicy.calculateDiscount(Arrays.asList(percent), "p", 33_333L));
    }
}
