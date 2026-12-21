package com.uitdrinkapp.app.data.repository;
import com.uitdrinkapp.app.data.model.*;

public interface ShopSessionRepository {
    /** @return null when no table was joined, or the seller has cleared it since */
    ShopSession getSession();
    void saveSession(ShopSession session);
    void clearSession();
    /** Forgets a session whose table is no longer being served. @return true when there was one */
    boolean endIfTableCleared();
}
