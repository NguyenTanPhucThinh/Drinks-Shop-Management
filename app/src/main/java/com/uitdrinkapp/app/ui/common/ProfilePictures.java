package com.uitdrinkapp.app.ui.common;

import android.content.Context;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.utils.Background;

import java.io.IOException;
import java.util.function.Supplier;

/** Shop logo and profile picture: picked from the device, saved, shown round over the default icon. */
public final class ProfilePictures {
    private ProfilePictures() {}

    /** Saves the copied picture (may use the network); returns the saved address, or null when nothing was saved. */
    public interface Save { String save(Context app, String copiedImage) throws Exception; }

    /** Shows the picture cropped round; hidden when there is none, so the default icon below stays. */
    public static void show(ImageView photo, String url) {
        if (url == null || url.isEmpty()) {
            Glide.with(photo).clear(photo);
            photo.setVisibility(View.GONE);
            return;
        }
        photo.setVisibility(View.VISIBLE);
        Glide.with(photo).load(Uri.parse(url)).circleCrop().into(photo);
    }

    /**
     * Registers the picker; call it in a field initializer. The views are looked up when the picture
     * comes back and may be null once the screen is gone.
     */
    public static ActivityResultLauncher<String> picker(Fragment fragment, Supplier<TextView> trigger,
                                                        Supplier<ImageView> photo, Save save) {
        return fragment.registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri == null || fragment.getContext() == null) return;
            Context app = fragment.requireContext().getApplicationContext();
            String copied;
            try {
                copied = AppImageStorage.copyToInternalStorage(app, uri, AppImageStorage.FOLDER_PROFILE, "profile");
            } catch (IOException e) {
                Toast.makeText(app, R.string.profile_picture_unreadable, Toast.LENGTH_SHORT).show();
                return;
            }
            TextView button = trigger.get();
            if (button != null) Buttons.busy(button, true);
            Background.run(() -> save.save(app, copied), (url, error) -> {
                if (url == null) AppImageStorage.deleteInternalFileIfManaged(app, copied);
                TextView after = trigger.get();
                if (after != null) Buttons.busy(after, false);
                ImageView view = photo.get();
                if (url != null && view != null) show(view, url);
                Toast.makeText(app, error != null ? Background.messageOf(error)
                        : url != null ? app.getString(R.string.profile_picture_saved)
                        : app.getString(R.string.profile_picture_failed), Toast.LENGTH_SHORT).show();
            });
        });
    }
}
