package com.uitdrinkapp.app.ui.common;

import android.content.Context;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import androidx.annotation.Nullable;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.uitdrinkapp.app.R;
import java.util.List;
import java.util.function.Consumer;

/** Review photos as a row of thumbnails, for the buyer writing a review and the seller reading it. */
public final class ReviewPhotos {
    private ReviewPhotos() { }

    /**
     * Fills {@code row} and shows {@code container} only when there are photos. Tapping a photo opens it
     * large; {@code onRemove} adds a remove button there, for a review that has not been sent yet.
     */
    public static void show(View container, LinearLayout row, List<String> uris,
                            @Nullable Consumer<String> onRemove) {
        row.removeAllViews();
        container.setVisibility(uris.isEmpty() ? View.GONE : View.VISIBLE);
        Context context = row.getContext();
        int size = context.getResources().getDimensionPixelSize(R.dimen.thien_review_photo_size);
        int gap = context.getResources().getDimensionPixelSize(R.dimen.spacing_8);
        for (String uri : uris) {
            ImageView photo = new ImageView(context);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            params.setMarginEnd(gap);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setContentDescription(context.getString(R.string.thien_review_photo));
            Glide.with(photo).load(Uri.parse(uri)).into(photo);
            photo.setOnClickListener(v -> open(context, uri, onRemove));
            row.addView(photo, params);
        }
    }

    private static void open(Context context, String uri, @Nullable Consumer<String> onRemove) {
        ImageView large = new ImageView(context);
        large.setAdjustViewBounds(true);
        large.setContentDescription(context.getString(R.string.thien_review_photo));
        // The dialog lays the view out 0 px tall until it has a picture, so Glide would wait for a size forever.
        int side = context.getResources().getDisplayMetrics().widthPixels;
        Glide.with(large).load(Uri.parse(uri)).override(side).into(large);
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context)
                .setView(large)
                .setPositiveButton(R.string.thien_review_photo_close, null);
        if (onRemove != null) {
            dialog.setNegativeButton(R.string.thien_review_photo_remove, (d, which) -> onRemove.accept(uri));
        }
        dialog.show();
    }
}
