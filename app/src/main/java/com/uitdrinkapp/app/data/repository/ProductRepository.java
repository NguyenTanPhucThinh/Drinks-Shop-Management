package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.Category;
import com.uitdrinkapp.app.data.model.Product;
import com.uitdrinkapp.app.data.model.Topping;
import java.util.List;

/** Shared catalog contract. Default CRUD methods protect existing read-only fakes. */
public interface ProductRepository {
    /** The shop's visible products. */
    List<Product> getProducts(String shopId);
    /** Buyer-facing lookup; hidden products are not directly purchasable. */
    Product getProductById(String id);
    List<Category> getCategories(String shopId);
    /** Null when there is no such category. */
    Category getCategory(String id);
    /** The shop selling the product, which is the shop of its category; null when the category is unknown. */
    default String getShopId(Product product) {
        Category category = getCategory(product.getCategoryId());
        return category == null ? null : category.getShopId();
    }
    /** Throws IllegalArgumentException when the name is blank or the shop already uses it. */
    void saveCategory(Category category);
    /** False when the category is gone or still has products, hidden ones included. */
    boolean deleteCategory(String id);
    /** The shop's toppings in stock, for buyers. */
    List<Topping> getToppings(String shopId);

    /** When the product was added (Unix ms); 0 when unknown, as for products made before this was stored. */
    default long getCreatedAt(String productId) { return 0L; }
    /** Average stars of the reviewed orders holding the product; null when none was reviewed. */
    default Double getRating(String productId) { return null; }

    /** Seller-facing queries include hidden products and out-of-stock toppings. */
    default List<Product> getAllProducts(String shopId) { return getProducts(shopId); }
    default List<Topping> getAllToppings(String shopId) { return getToppings(shopId); }
    default Product getProductForSeller(String id) { return getProductById(id); }
    default void saveProduct(Product product) {
        throw new UnsupportedOperationException("Read-only product repository");
    }
    default boolean deleteProduct(String id) {
        throw new UnsupportedOperationException("Read-only product repository");
    }
    default void saveTopping(Topping topping) {
        throw new UnsupportedOperationException("Read-only topping repository");
    }
    default boolean deleteTopping(String id) {
        throw new UnsupportedOperationException("Read-only topping repository");
    }
}
