package com.uitdrinkapp.app.data.repository;
import com.uitdrinkapp.app.data.model.*;

public interface ShopRepository {
    Shop findByCode(String code);
    Shop findById(String id);
    /** An account owns at most one shop; null when it owns none. */
    Shop findByOwner(String ownerId);
    /** Opens an empty shop with its own code; an owner who already has one gets that one. */
    Shop createShop(String ownerId, String name);
    String getDemoCode();
    String getDemoTable();
    void updateShopInfo(String shopId, String name, String address, String hours, String phone, String email);
    /** Replaces the logo with a picture copied into the app (file://); the shop as saved. May use the network. */
    Shop updateLogo(String shopId, String image);
}
