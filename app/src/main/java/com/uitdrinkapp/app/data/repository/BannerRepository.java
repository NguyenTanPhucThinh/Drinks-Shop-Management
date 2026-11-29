package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.Banner;
import java.util.List;

/** Manages seller-configured promotional banners and buyer-visible active banners. */
public interface BannerRepository {
    List<Banner> getAllBanners(String shopId);
    List<Banner> getActiveBanners(String shopId);
    Banner getBannerById(String id);
    Banner saveBanner(Banner banner);
    boolean setActive(String id, boolean active);
    boolean deleteBanner(String id);
}
