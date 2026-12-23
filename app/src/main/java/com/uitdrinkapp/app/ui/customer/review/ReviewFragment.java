package com.uitdrinkapp.app.ui.customer.review;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.chip.Chip;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.utils.Background;
import com.uitdrinkapp.app.ui.common.ReviewPhotos;
import com.uitdrinkapp.app.databinding.FragmentThienReviewBinding;
import com.uitdrinkapp.app.ui.customer.order.BuyerNavBars;
import com.uitdrinkapp.app.data.repository.BuyerOrderRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.User;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Màn 11: đánh giá 0..5 sao vàng, đa chọn tag, 0 hoặc nhiều ảnh món và xem lại đánh giá đã lưu. */
public final class ReviewFragment extends Fragment {
    private static final String KEY_PHOTOS = "review_photos";
    private FragmentThienReviewBinding binding;
    private BuyerOrderRepository repo;
    private String orderId;
    private Review savedReview;
    /** Photos copied into app storage for the review being written; kept across rotation. */
    private ArrayList<String> photos = new ArrayList<>();
    private boolean submitted;
    private final ActivityResultLauncher<String> photoPicker = registerForActivityResult(
            new ActivityResultContracts.GetMultipleContents(), this::addPhotos);

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state != null) {
            ArrayList<String> kept = state.getStringArrayList(KEY_PHOTOS);
            if (kept != null) photos = kept;
        }
    }
    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putStringArrayList(KEY_PHOTOS, photos);
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
                                                   @Nullable ViewGroup container,
                                                   @Nullable Bundle state) {
        binding = FragmentThienReviewBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        repo = RepositoryProvider.get(requireContext()).orders();
        orderId = getArguments() == null ? null : getArguments().getString("order_id");
        Order order = orderId == null ? null : repo.getMyOrder(orderId);
        savedReview = order == null ? null : repo.getReview(orderId);
        boolean eligible = order != null && order.status == OrderStatus.COMPLETED;
        binding.thienReviewContent.setVisibility(eligible ? View.VISIBLE : View.GONE);
        binding.tvThienReviewUnavailable.setVisibility(eligible ? View.GONE : View.VISIBLE);
        if (order != null) {
            binding.tvThienReviewOrder.setText(getString(R.string.thien_order_label, order.orderId)
                    + " · " + com.uitdrinkapp.app.ui.customer.order.OrderUiFormat.date(order.createdAt));
            List<String> names = new ArrayList<>();
            for (OrderItem item : order.items) names.add(item.productName);
            binding.tvThienReviewProduct.setText(TextUtils.join(", ", names));
        }
        // Đúng phiếu xác nhận: bắt đầu 0 sao, không chọn sẵn nhận xét.
        binding.ratingThienStars.setRating(0f);
        for (int i = 0; i < binding.thienReviewTagGroup.getChildCount(); i++) {
            View child = binding.thienReviewTagGroup.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                chip.setChecked(false);
                styleTag(chip);
                chip.setOnCheckedChangeListener((button, checked) -> styleTag(chip));
            }
        }
        binding.btnThienReviewBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.btnThienReviewImage.setOnClickListener(v -> photoPicker.launch("image/*"));
        if (savedReview != null) renderSavedReview(savedReview);
        else {
            renderPhotos();
            binding.btnThienSendReview.setOnClickListener(v -> submit());
        }
    }
    @Override public void onResume() {
        super.onResume(); BuyerNavBars.setVisible(requireActivity(), false);
    }
    private void renderSavedReview(Review review) {
        binding.ratingThienStars.setRating(review.rating);
        binding.ratingThienStars.setIsIndicator(true);
        binding.etThienReviewNote.setText(review.comment);
        binding.etThienReviewNote.setEnabled(false);
        for (int i = 0; i < binding.thienReviewTagGroup.getChildCount(); i++) {
            View child = binding.thienReviewTagGroup.getChildAt(i);
            if (!(child instanceof Chip)) continue;
            Chip chip = (Chip) child;
            chip.setChecked(review.tags.contains(chip.getText().toString()));
            styleTag(chip);
            chip.setEnabled(false);
        }
        binding.btnThienReviewImage.setVisibility(View.GONE);
        ReviewPhotos.show(binding.hsvThienReviewImages, binding.llThienReviewImages, review.imageUris, null);
        binding.btnThienSendReview.setText(R.string.thien_review_already_sent);
        Buttons.busy(binding.btnThienSendReview, true);
    }
    private void addPhotos(List<Uri> picked) {
        if (picked == null || getContext() == null) return;
        for (Uri uri : picked) {
            try {
                photos.add(AppImageStorage.copyToInternalStorage(requireContext(), uri,
                        AppImageStorage.FOLDER_REVIEWS, "review"));
            } catch (IOException e) {
                Toast.makeText(requireContext(), R.string.thien_review_photo_failed, Toast.LENGTH_SHORT).show();
            }
        }
        renderPhotos();
    }
    private void removePhoto(String uri) {
        photos.remove(uri);
        AppImageStorage.deleteInternalFileIfManaged(requireContext(), uri);
        renderPhotos();
    }
    private void renderPhotos() {
        if (binding == null) return;
        ReviewPhotos.show(binding.hsvThienReviewImages, binding.llThienReviewImages, photos, this::removePhoto);
    }
    private void styleTag(Chip chip) {
        int color = requireContext().getColor(chip.isChecked() ? R.color.primary : R.color.thien_white);
        int text = requireContext().getColor(chip.isChecked() ? R.color.on_primary : R.color.text_primary);
        chip.setChipBackgroundColor(ColorStateList.valueOf(color));
        chip.setTextColor(text);
    }
    private void submit() {
        int stars = (int) binding.ratingThienStars.getRating();
        if (stars < 1) {
            Toast.makeText(requireContext(), R.string.thien_review_stars_required, Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < binding.thienReviewTagGroup.getChildCount(); i++) {
            View child = binding.thienReviewTagGroup.getChildAt(i);
            if (child instanceof Chip && ((Chip) child).isChecked())
                tags.add(((Chip) child).getText().toString());
        }
        String note = binding.etThienReviewNote.getText() == null ? "" :
                binding.etThienReviewNote.getText().toString().trim();
        User buyer = RepositoryProvider.get(requireContext()).auth().getCurrentUser();
        Review review = new Review(orderId, buyer == null ? "" : buyer.fullName, stars, tags, note,
                new ArrayList<>(photos));
        binding.btnThienSendReview.setEnabled(false); // photos upload first, so this can take a while
        Background.run(() -> { repo.submitReview(review); return null; }, (ignored, error) -> {
            if (binding == null) return;
            Buttons.busy(binding.btnThienSendReview, false);
            if (error instanceof IllegalStateException || error instanceof IllegalArgumentException) {
                // On device data the reason is always the same; the server says what was wrong.
                String reason = error.getMessage();
                if (reason == null || reason.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.thien_review_unavailable, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(), reason, Toast.LENGTH_LONG).show();
                }
                return;
            }
            if (error != null) {
                Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                return;
            }
            submitted = true;
            Toast.makeText(requireContext(), R.string.thien_review_saved, Toast.LENGTH_SHORT).show();
            NavHostFragment.findNavController(this).navigate(R.id.action_thien_review_to_history);
        });
    }
    @Override public void onDestroyView() { super.onDestroyView(); binding = null; }
    @Override public void onDestroy() {
        // A review left without sending must not leave its copied photos behind.
        boolean rotating = getActivity() != null && getActivity().isChangingConfigurations();
        if (!submitted && !rotating) {
            for (String uri : photos) AppImageStorage.deleteInternalFileIfManaged(requireContext(), uri);
        }
        super.onDestroy();
    }
}
