package com.uitdrinkapp.app.data.model;

import java.util.Locale;

/** A table of a shop. Its number is unique within the shop and printed in its QR code. */
public final class DiningTable {
    public enum Status { AVAILABLE, OCCUPIED, PAUSED }

    public final String id;
    public final String shopId;
    public final String number;
    public final String area;
    public final Status status;

    /** @param id empty for a table that has not been saved yet */
    public DiningTable(String id, String shopId, String number, String area, Status status) {
        this.id = id;
        this.shopId = shopId;
        this.number = number.trim();
        this.area = area.trim();
        this.status = status;
    }

    public DiningTable withDetails(String newNumber, String newArea) {
        return new DiningTable(id, shopId, newNumber, newArea, status);
    }

    public DiningTable withStatus(Status newStatus) {
        return new DiningTable(id, shopId, number, area, newStatus);
    }

    public boolean hasNumber(String other) { return key(number).equals(key(other)); }

    /** Numbers people read as the same table share a key: "1" and "01", "a2" and "A2". */
    public static String key(String number) {
        return number.trim().toUpperCase(Locale.ROOT).replaceFirst("^0+(?=\\d)", "");
    }
}
