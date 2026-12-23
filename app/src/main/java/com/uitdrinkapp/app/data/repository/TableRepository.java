package com.uitdrinkapp.app.data.repository;

import androidx.lifecycle.LiveData;
import com.uitdrinkapp.app.data.model.DiningTable;
import java.util.List;

public interface TableRepository {
    /** The shop's tables in number order. */
    List<DiningTable> getTables(String shopId);
    /** @return null when there is no such table */
    DiningTable findById(String id);
    /** @return null when the shop has no such table */
    DiningTable findByNumber(String shopId, String number);
    /**
     * Adds the table, or replaces the one with the same id.
     * @return the saved table, with its id
     * @throws IllegalArgumentException when the number is blank or used by another table of the shop
     */
    DiningTable save(DiningTable table);
    /** Fires on the main thread when an observer starts and after every save. */
    LiveData<Boolean> changes();
    /** False while the first load from the server is still running. */
    default boolean isLoaded() { return true; }
}
