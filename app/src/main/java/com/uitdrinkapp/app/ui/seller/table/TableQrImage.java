package com.uitdrinkapp.app.ui.seller.table;

import android.graphics.Bitmap;
import android.graphics.Color;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.uitdrinkapp.app.domain.ShopQrCode;

/** Draws the QR code customers scan to sit at a table; it carries the shop code and the table number. */
public final class TableQrImage {
    private static final int SIZE = 720;

    private TableQrImage() { }

    public static Bitmap create(String shopCode, String tableNumber) {
        BitMatrix modules;
        try {
            modules = new QRCodeWriter().encode(ShopQrCode.format(shopCode, tableNumber),
                    BarcodeFormat.QR_CODE, SIZE, SIZE);
        } catch (WriterException exception) {
            throw new IllegalStateException(exception); // Only for text too long for a QR code.
        }
        int[] pixels = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                pixels[y * SIZE + x] = modules.get(x, y) ? Color.BLACK : Color.WHITE;
        return Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888);
    }
}
