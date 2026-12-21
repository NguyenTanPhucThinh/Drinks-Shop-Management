package com.uitdrinkapp.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import androidx.camera.view.PreviewView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.FakeShopRepository;
import com.uitdrinkapp.app.data.repository.PreferencesShopSessionRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.repository.TableRepository;
import com.uitdrinkapp.app.domain.JoinShopService;
import com.uitdrinkapp.app.domain.ShopQrCode;
import com.uitdrinkapp.app.ui.customer.storeentry.QrImageReader;
import com.uitdrinkapp.app.ui.seller.table.TableQrImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CameraQrTest {
    @Test public void cameraPreviewStreamsAndRestartsAfterRecreation() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        // Start with an explicit Buyer session regardless of previous tests.
        User buyer = RepositoryProvider.get(context).auth().login("demo@uit.edu.vn", "123456", User.Role.BUYER);
        assertNotNull("Demo Buyer login must succeed", buyer);
        assertEquals(User.Role.BUYER, buyer.role);
        RepositoryProvider.get(context).sessions().clearSession();
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                context.getPackageName(), android.Manifest.permission.CAMERA);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.btn_invite_scan)).check(matches(isDisplayed())).perform(click());
            assertStreaming(scenario);
            scenario.recreate();
            assertStreaming(scenario);
        }
    }
    private void assertStreaming(ActivityScenario<MainActivity> scenario) throws Exception {
        CountDownLatch streaming = new CountDownLatch(1);
        scenario.onActivity(activity -> {
            PreviewView preview = activity.findViewById(R.id.preview_camera);
            assertNotNull("Camera preview must exist on the join screen", preview);
            preview.getPreviewStreamState().observe(activity, state -> {
                if (state == PreviewView.StreamState.STREAMING) streaming.countDown();
            });
        });
        assertTrue("Camera must deliver a live preview", streaming.await(20, TimeUnit.SECONDS));
    }
    @Test public void realQrDecoderProducesShopAndTableSession() throws Exception {
        Bitmap bitmap;
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("shop_qr.png")) {
            bitmap = BitmapFactory.decodeStream(input);
        }
        assertJoinsTable05(bitmap);
    }
    @Test public void qrMadeForATableIsReadBackByTheScanner() throws Exception {
        assertJoinsTable05(TableQrImage.create("TS-0123", "05"));
    }
    @Test public void pickedPictureIsReadAndPictureWithoutQrIsNot() throws Exception {
        assertEquals("trasua://join?code=TS-0123&table=05", readPicture(TableQrImage.create("TS-0123", "05")));
        assertNull(readPicture(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)));
    }
    private String readPicture(Bitmap bitmap) throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File file = File.createTempFile("picked_qr", ".png", context.getCacheDir());
        try (FileOutputStream output = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> text = new AtomicReference<>();
        QrImageReader.read(context, Uri.fromFile(file), value -> { text.set(value); done.countDown(); });
        assertTrue("Reading the picture must finish", done.await(20, TimeUnit.SECONDS));
        assertTrue(file.delete());
        return text.get();
    }
    private void assertJoinsTable05(Bitmap bitmap) throws Exception {
        BarcodeScanner scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build());
        try {
            List<Barcode> codes = Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)), 20, TimeUnit.SECONDS);
            assertFalse(codes.isEmpty());
            ShopQrCode qr = ShopQrCode.parse(codes.get(0).getRawValue());
            assertNotNull(qr);
            Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            FakeShopRepository shops = new FakeShopRepository();
            TableRepository tables = RepositoryProvider.get(context).tables();
            PreferencesShopSessionRepository sessions = new PreferencesShopSessionRepository(context, shops, tables);
            DiningTable table = tables.findByNumber("abc", "05");
            tables.save(table == null ? new DiningTable("", "abc", "05", "", DiningTable.Status.AVAILABLE)
                    : table.withStatus(DiningTable.Status.AVAILABLE));
            assertEquals(JoinShopService.Result.JOINED, new JoinShopService(shops, tables, sessions)
                    .join(qr.getShopCode(), qr.getTableNumber()));
            assertEquals("abc", sessions.getSession().getShopId());
            assertEquals("05", sessions.getSession().getTableNumber());
        } finally { scanner.close(); bitmap.recycle(); }
    }
}
