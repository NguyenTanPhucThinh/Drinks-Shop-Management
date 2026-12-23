package com.uitdrinkapp.app.ui.seller.banner;

import com.uitdrinkapp.app.ui.common.Buttons;
import com.uitdrinkapp.app.utils.Background;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.bumptech.glide.Glide;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.model.Banner;
import com.uitdrinkapp.app.domain.BannerPolicy;
import com.uitdrinkapp.app.data.repository.BannerRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerBannerBinding;
import com.uitdrinkapp.app.ui.common.LocalImages;
import java.io.IOException;
import java.util.List;

/** Seller screen for adding, editing, deleting, and toggling home promotional banners. */
public final class SellerBannerFragment extends Fragment {
    private static final String STATE_EDITING_ID = "khang_banner_editing_id";
    private static final String STATE_IMAGE_KEY = "khang_banner_image_key";
    private static final String STATE_FORM_ACTIVE = "khang_banner_form_active";
    private static final String STATE_PENDING_PICKED_URI = "khang_banner_pending_uri";
    private static final String[] SAMPLE_IMAGE_KEYS = {
            "home_banner_tea",
            "home_banner_peach",
            "home_milk_tea",
            "home_matcha",
            "home_peach_tea",
            "home_salt_coffee"
    };

    private FragmentSellerBannerBinding binding;
    private BannerRepository bannerRepository;
    private SellerBannerAdapter adapter;
    private String editingBannerId;
    private String selectedImageKey = SAMPLE_IMAGE_KEYS[0];
    private boolean formActive = true;
    private String pendingPickedFileUri;

    private final ActivityResultLauncher<String> imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri == null || getContext() == null) {
                    return;
                }
                try {
                    String copied = AppImageStorage.copyToInternalStorage(
                            requireContext(), uri, AppImageStorage.FOLDER_BANNERS, "banner");
                    discardPendingPickedFile();
                    pendingPickedFileUri = copied;
                    selectedImageKey = copied;
                    renderFormImageAndToggle();
                } catch (IOException ex) {
                    Toast.makeText(requireContext(), R.string.khang_banner_error_image_copy,
                            Toast.LENGTH_SHORT).show();
                }
            }
    );

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSellerBannerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        bannerRepository = RepositoryProvider.get(requireContext()).banners();

        if (savedInstanceState != null) {
            editingBannerId = savedInstanceState.getString(STATE_EDITING_ID);
            selectedImageKey = savedInstanceState.getString(STATE_IMAGE_KEY, SAMPLE_IMAGE_KEYS[0]);
            formActive = savedInstanceState.getBoolean(STATE_FORM_ACTIVE, true);
            pendingPickedFileUri = savedInstanceState.getString(STATE_PENDING_PICKED_URI);
        }

        adapter = new SellerBannerAdapter(new SellerBannerAdapter.Listener() {
            @Override
            public void onEdit(Banner banner) {
                populateFormForEdit(banner);
            }

            @Override
            public void onDelete(Banner banner) {
                confirmDelete(banner);
            }

            @Override
            public void onToggleActive(Banner banner) {
                toggleBanner(banner);
            }
        });
        binding.rvSellerBanners.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvSellerBanners.setAdapter(adapter);

        binding.btnSellerBannerBack.setOnClickListener(
                v -> NavHostFragment.findNavController(this).popBackStack());
        binding.btnBannerFormCancel.setOnClickListener(v -> resetForm(false));
        binding.btnBannerPickImage.setOnClickListener(v -> showImageSourceDialog());
        binding.btnBannerActiveToggle.setOnClickListener(v -> {
            formActive = !formActive;
            renderFormImageAndToggle();
        });
        binding.btnBannerSave.setOnClickListener(v -> saveBanner());
        binding.btnBannerAddNew.setOnClickListener(v -> resetForm(true));

        renderFormImageAndToggle();
        refreshList();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            refreshList();
        }
    }

    private void refreshList() {
        List<Banner> banners = bannerRepository.getAllBanners(RepositoryProvider.get(requireContext()).sellerShopId());
        adapter.submitList(banners);
        binding.tvSellerBannerEmpty.setVisibility(banners.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void populateFormForEdit(Banner banner) {
        if (!banner.getImageKey().equals(pendingPickedFileUri)) {
            discardPendingPickedFile();
        }
        editingBannerId = banner.getId();
        selectedImageKey = banner.getImageKey().isEmpty() ? SAMPLE_IMAGE_KEYS[0] : banner.getImageKey();
        formActive = banner.isActive();
        binding.etBannerTitle.setText(banner.getTitle());
        binding.etBannerTitle.setError(null);
        binding.etBannerSubtitle.setText(banner.getSubtitle());
        renderFormImageAndToggle();
        scrollToForm(false);
    }

    private void resetForm(boolean focusTitle) {
        discardPendingPickedFile();
        editingBannerId = null;
        selectedImageKey = SAMPLE_IMAGE_KEYS[0];
        formActive = true;
        binding.etBannerTitle.setText("");
        binding.etBannerTitle.setError(null);
        binding.etBannerSubtitle.setText("");
        renderFormImageAndToggle();
        if (focusTitle) {
            scrollToForm(true);
        }
    }

    private void scrollToForm(boolean focusTitle) {
        binding.svSellerBanner.post(() -> {
            if (binding == null) {
                return;
            }
            binding.svSellerBanner.smoothScrollTo(0, binding.llBannerFormCard.getTop());
            if (focusTitle) {
                binding.etBannerTitle.requestFocus();
            }
        });
    }

    private void renderFormImageAndToggle() {
        if (binding == null) {
            return;
        }
        LocalImages.load(Glide.with(this), selectedImageKey)
                .centerCrop()
                .into(binding.ivBannerFormPreview);
        binding.tvBannerImageName.setText(AppImageStorage.displayFileName(selectedImageKey));

        binding.btnBannerActiveToggle.setText(
                formActive ? R.string.khang_banner_toggle_on : R.string.khang_banner_toggle_off);
        binding.btnBannerActiveToggle.setBackgroundResource(
                formActive ? R.drawable.bg_khang_toggle_active : R.drawable.bg_khang_toggle_inactive);
        binding.btnBannerActiveToggle.setTextColor(ContextCompat.getColor(requireContext(),
                formActive ? R.color.white : R.color.seller_text_secondary));
    }

    private void showImageSourceDialog() {
        String[] options = {
                getString(R.string.khang_banner_pick_device),
                getString(R.string.khang_banner_pick_sample)
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.khang_banner_choose_image_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        imagePickerLauncher.launch("image/*");
                    } else {
                        showSampleImageDialog();
                    }
                })
                .show();
    }

    private void showSampleImageDialog() {
        String[] names = getResources().getStringArray(R.array.khang_banner_sample_names);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.khang_banner_pick_sample)
                .setItems(names, (dialog, which) -> {
                    if (which >= 0 && which < SAMPLE_IMAGE_KEYS.length) {
                        discardPendingPickedFile();
                        selectedImageKey = SAMPLE_IMAGE_KEYS[which];
                        renderFormImageAndToggle();
                    }
                })
                .show();
    }

    private void saveBanner() {
        String title = binding.etBannerTitle.getText() == null
                ? "" : binding.etBannerTitle.getText().toString().trim();
        if (!BannerPolicy.isTitleValid(title)) {
            binding.etBannerTitle.setError(getString(R.string.khang_banner_error_title_required));
            binding.etBannerTitle.requestFocus();
            return;
        }
        String subtitle = binding.etBannerSubtitle.getText() == null
                ? "" : binding.etBannerSubtitle.getText().toString().trim();
        String shopId = RepositoryProvider.get(requireContext()).sellerShopId();

        int sortOrder;
        if (editingBannerId != null) {
            Banner existing = bannerRepository.getBannerById(editingBannerId);
            sortOrder = existing != null ? existing.getSortOrder()
                    : BannerPolicy.nextSortOrder(bannerRepository.getAllBanners(shopId));
        } else {
            sortOrder = BannerPolicy.nextSortOrder(bannerRepository.getAllBanners(shopId));
        }

        Banner toSave = new Banner(
                editingBannerId == null ? "" : editingBannerId,
                shopId,
                selectedImageKey,
                title,
                subtitle,
                formActive,
                sortOrder);
        Buttons.busy(binding.btnBannerSave, true);
        Background.run(() -> bannerRepository.saveBanner(toSave), (saved, error) -> {
            if (binding == null) return;
            Buttons.busy(binding.btnBannerSave, false);
            if (error != null) {
                Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                return;
            }
            pendingPickedFileUri = null;
            resetForm(false);
            refreshList();
            Toast.makeText(requireContext(), R.string.khang_banner_saved, Toast.LENGTH_SHORT).show();
        });
    }

    private void toggleBanner(Banner banner) {
        boolean nextState = !banner.isActive();
        Background.run(() -> bannerRepository.setActive(banner.getId(), nextState), (changed, error) -> {
            if (binding == null) return;
            if (error != null) {
                Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                return;
            }
            if (!Boolean.TRUE.equals(changed)) return;
            if (banner.getId().equals(editingBannerId)) {
                formActive = nextState;
                renderFormImageAndToggle();
            }
            refreshList();
            Toast.makeText(requireContext(),
                    nextState ? R.string.khang_banner_toggle_saved_on : R.string.khang_banner_toggle_saved_off,
                    Toast.LENGTH_SHORT).show();
        });
    }

    private void confirmDelete(Banner banner) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.khang_banner_delete_title)
                .setMessage(getString(R.string.khang_banner_delete_message, banner.getTitle()))
                .setNegativeButton(R.string.khang_banner_form_cancel, null)
                .setPositiveButton(R.string.khang_banner_action_delete, (dialog, which) ->
                        Background.run(() -> bannerRepository.deleteBanner(banner.getId()), (deleted, error) -> {
                            if (binding == null) return;
                            if (error != null) {
                                Toast.makeText(requireContext(), Background.messageOf(error),
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (!Boolean.TRUE.equals(deleted)) return;
                            if (banner.getId().equals(editingBannerId)) {
                                resetForm(false);
                            }
                            refreshList();
                            Toast.makeText(requireContext(), R.string.khang_banner_deleted,
                                    Toast.LENGTH_SHORT).show();
                        }))
                .show();
    }

    private void discardPendingPickedFile() {
        if (pendingPickedFileUri != null && getContext() != null) {
            AppImageStorage.deleteInternalFileIfManaged(requireContext(), pendingPickedFileUri);
            pendingPickedFileUri = null;
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_EDITING_ID, editingBannerId);
        outState.putString(STATE_IMAGE_KEY, selectedImageKey);
        outState.putBoolean(STATE_FORM_ACTIVE, formActive);
        outState.putString(STATE_PENDING_PICKED_URI, pendingPickedFileUri);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        binding.rvSellerBanners.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }
}
