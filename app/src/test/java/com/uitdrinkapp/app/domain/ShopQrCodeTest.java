package com.uitdrinkapp.app.domain;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShopQrCodeTest {
    @Test public void plainShopCodeKeepsTableOptional() {
        ShopQrCode code = ShopQrCode.parse(" ts-0123 ");
        assertEquals("TS-0123", code.getShopCode());
        assertNull(code.getTableNumber());
    }
    @Test public void shopLinkCarriesTableAndDecodesValues() {
        ShopQrCode code = ShopQrCode.parse("trasua://join?code=ts%2D0123&table=05");
        assertEquals("TS-0123", code.getShopCode());
        assertEquals("05", code.getTableNumber());
    }
    @Test public void tableCodeIsReadBackAsWritten() {
        assertEquals("trasua://join?code=TS-0123&table=05", ShopQrCode.format("TS-0123", "05"));
        ShopQrCode code = ShopQrCode.parse(ShopQrCode.format("TS-0123", "Lầu 2 & A+1"));
        assertEquals("TS-0123", code.getShopCode());
        assertEquals("Lầu 2 & A+1", code.getTableNumber());
    }
    @Test public void unrelatedAndMalformedLinksAreNotFollowed() {
        assertNull(ShopQrCode.parse("https://example.com"));
        assertNull(ShopQrCode.parse("trasua://join?table=05"));
        assertNull(ShopQrCode.parse("trasua://join?code=%GG"));
        assertNull(ShopQrCode.parse(null));
    }
}
