package com.uitdrinkapp.app.data.model;

/** A menu section of one shop. A product belongs to the shop of its category. */
public final class Category {
    private final String id;
    private final String name;
    private final String shopId;

    public Category(String id, String name, String shopId) {
        this.id = id;
        this.name = name;
        this.shopId = shopId;
    }
    public String getId() { return id; }
    public String getName() { return name; }
    public String getShopId() { return shopId; }
}
