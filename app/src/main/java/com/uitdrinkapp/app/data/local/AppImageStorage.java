package com.uitdrinkapp.app.data.local;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Locale;
import java.util.UUID;

/** Copies user-picked images into app-private internal storage for durable restarts. */
public final class AppImageStorage {
    public static final String FOLDER_BANNERS = "banners";
    public static final String FOLDER_PAYMENT_QR = "payment_qr";
    public static final String FOLDER_REVIEWS = "reviews";
    public static final String FOLDER_PROFILE = "profile";
    private static final int BUFFER_SIZE = 8192;

    private AppImageStorage() { }

    public static String copyToInternalStorage(Context context, Uri sourceUri,
                                               String folderName, String filePrefix) throws IOException {
        if (context == null || sourceUri == null) {
            throw new IOException("Missing context or image URI");
        }
        Context appContext = context.getApplicationContext();
        File directory = new File(appContext.getFilesDir(), folderName);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Cannot create image folder: " + folderName);
        }
        String extension = resolveExtension(appContext.getContentResolver().getType(sourceUri));
        String safePrefix = (filePrefix == null || filePrefix.trim().isEmpty()) ? "img" : filePrefix.trim();
        // Several images picked at once are copied within the same millisecond.
        File destination = new File(directory, safePrefix + "_" + System.currentTimeMillis() + "_"
                + UUID.randomUUID().toString().substring(0, 8) + extension);

        try (InputStream input = appContext.getContentResolver().openInputStream(sourceUri);
             FileOutputStream output = new FileOutputStream(destination)) {
            if (input == null) {
                throw new IOException("Cannot open image stream");
            }
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            long total = 0L;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                total += read;
            }
            output.flush();
            if (total == 0L) {
                //noinspection ResultOfMethodCallIgnored
                destination.delete();
                throw new IOException("Selected image is empty");
            }
        } catch (IOException ex) {
            //noinspection ResultOfMethodCallIgnored
            destination.delete();
            throw ex;
        }
        return Uri.fromFile(destination).toString();
    }

    public static boolean isLocalImageAvailable(String imageKeyOrUri) {
        if (imageKeyOrUri == null) {
            return false;
        }
        String trimmed = imageKeyOrUri.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        if (trimmed.startsWith("file://")) {
            File file = resolveFile(trimmed);
            return file != null && file.exists() && file.isFile() && file.length() > 0L;
        }
        return true;
    }

    public static void deleteInternalFileIfManaged(Context context, String uriString) {
        if (context == null || uriString == null || !uriString.startsWith("file://")) {
            return;
        }
        File target = resolveFile(uriString);
        if (target == null || !target.exists()) {
            return;
        }
        try {
            String filesRoot = context.getApplicationContext().getFilesDir().getCanonicalPath();
            String targetPath = target.getCanonicalPath();
            if (targetPath.startsWith(filesRoot + File.separator)) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
        } catch (IOException ignored) {
            // Best-effort cleanup only.
        }
    }

    public static String displayFileName(String imageKeyOrUri) {
        if (imageKeyOrUri == null) {
            return "";
        }
        String clean = imageKeyOrUri.trim();
        if (clean.isEmpty()) {
            return "";
        }
        int queryIdx = clean.indexOf('?');
        if (queryIdx >= 0) {
            clean = clean.substring(0, queryIdx);
        }
        int fragmentIdx = clean.indexOf('#');
        if (fragmentIdx >= 0) {
            clean = clean.substring(0, fragmentIdx);
        }
        int slashIdx = clean.lastIndexOf('/');
        String name = slashIdx >= 0 && slashIdx + 1 < clean.length()
                ? clean.substring(slashIdx + 1) : clean;
        return name;
    }

    private static File resolveFile(String fileUri) {
        try {
            return new File(URI.create(fileUri));
        } catch (IllegalArgumentException ignored) {
            String path = fileUri.substring("file://".length());
            return path.isEmpty() ? null : new File(path);
        }
    }

    private static String resolveExtension(String mimeType) {
        if (mimeType == null) {
            return ".jpg";
        }
        String normalized = mimeType.toLowerCase(Locale.ROOT);
        if (normalized.contains("png")) {
            return ".png";
        }
        if (normalized.contains("webp")) {
            return ".webp";
        }
        return ".jpg";
    }
}
