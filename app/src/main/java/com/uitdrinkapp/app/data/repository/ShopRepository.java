package com.uitdrinkapp.app.data.repository;
import com.uitdrinkapp.app.data.model.*;

public interface ShopRepository {
    Shop findByCode(String code);
    Shop findById(String id);
    /** An account owns at most one shop; null when it owns none. */
    Shop findByOwner(String ownerId);
    String getDemoCode();
    String getDemoTable();
    void updateShopInfo(String shopId, String name, String address, String hours, String phone, String email);
}
