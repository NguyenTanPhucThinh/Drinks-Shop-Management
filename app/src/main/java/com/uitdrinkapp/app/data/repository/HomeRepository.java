package com.uitdrinkapp.app.data.repository;
import java.util.List;

public interface HomeRepository {
    List<String> getFeaturedProductIds();
    List<String> getRecommendedProductIds();
}
