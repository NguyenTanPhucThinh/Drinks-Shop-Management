package com.uitdrinkapp.app.ui.customer.storeentry;

import android.content.Context;
import android.net.Uri;
import androidx.core.content.ContextCompat;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Reads the QR code in a picture the customer picked. */
public final class QrImageReader {
    private QrImageReader() { }

    /** Calls back on the main thread with the code's text, or null when no QR code could be read. */
    public static void read(Context context, Uri picture, Consumer<String> onResult) {
        Context app = context.getApplicationContext();
        Executor main = ContextCompat.getMainExecutor(app);
        // Off the main thread: the picture can be large, or come from a cloud album.
        ExecutorService worker = Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            String text = readNow(app, picture);
            main.execute(() -> onResult.accept(text));
        });
        worker.shutdown();
    }

    private static String readNow(Context context, Uri picture) {
        try (BarcodeScanner scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())) {
            for (Barcode code : Tasks.await(scanner.process(InputImage.fromFilePath(context, picture)))) {
                String raw = code.getRawValue();
                if (raw != null && !raw.trim().isEmpty()) return raw;
            }
        } catch (IOException | ExecutionException | RuntimeException unreadable) {
            return null;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        return null;
    }
}
