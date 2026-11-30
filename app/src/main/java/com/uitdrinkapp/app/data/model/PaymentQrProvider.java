package com.uitdrinkapp.app.data.model;

/** Supported e-wallet providers for shop payment QR configuration. */
public enum PaymentQrProvider {
    MOMO,
    ZALOPAY;

    public static PaymentQrProvider fromStorage(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
