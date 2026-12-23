package com.uitdrinkapp.app.data.model;

public final class Shop {
    private final String id;
    private final String ownerId;
    private final String code;
    private final String name;
    private final String address;
    private final String hours;
    private final String description;
    private final String phone;
    private final String email;
    /** Address of the uploaded logo; empty when the shop has none. */
    private final String logoUrl;

    public Shop(String id, String ownerId, String code, String name, String address, String hours) {
        this(id, ownerId, code, name, address, hours, "Trà sữa & cà phê", "", "");
    }

    public Shop(String id, String ownerId, String code, String name, String address, String hours,
                String description, String phone, String email) {
        this(id, ownerId, code, name, address, hours, description, phone, email, "");
    }

    public Shop(String id, String ownerId, String code, String name, String address, String hours,
                String description, String phone, String email, String logoUrl) {
        this.id = id;
        this.ownerId = ownerId;
        this.code = code;
        this.name = name;
        this.address = address;
        this.hours = hours;
        this.description = description;
        this.phone = phone;
        this.email = email;
        this.logoUrl = logoUrl == null ? "" : logoUrl;
    }

    public String getId() { return id; }
    /** The seller account this shop belongs to. */
    public String getOwnerId() { return ownerId; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public String getHours() { return hours; }
    public String getDescription() { return description; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getLogoUrl() { return logoUrl; }
}
