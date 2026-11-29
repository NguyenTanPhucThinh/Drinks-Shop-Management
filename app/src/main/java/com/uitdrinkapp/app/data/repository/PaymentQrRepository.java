package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.data.model.ShopPaymentQR;
import java.util.List;

/** Stores and retrieves per-wallet QR codes configured by each shop. */
public interface PaymentQrRepository {
    ShopPaymentQR getPaymentQr(String shopId, PaymentQrProvider provider);
    List<ShopPaymentQR> getAllForShop(String shopId);
    ShopPaymentQR savePaymentQr(ShopPaymentQR qr);
    boolean deletePaymentQr(String shopId, PaymentQrProvider provider);
}
