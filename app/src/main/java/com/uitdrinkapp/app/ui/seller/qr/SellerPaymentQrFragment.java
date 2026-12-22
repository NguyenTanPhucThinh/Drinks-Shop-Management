package com.uitdrinkapp.app.ui.seller.qr;

import com.uitdrinkapp.app.utils.Background;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.bumptech.glide.Glide;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.data.model.ShopPaymentQR;
import com.uitdrinkapp.app.data.repository.PaymentQrRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerPaymentQrBinding;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Seller screen to upload, preview, save, and delete MoMo / ZaloPay QR codes. */
public final class SellerPaymentQrFragment extends Fragment {
    private static final String STATE_MOMO_DRAFT = "khang_qr_momo_draft";
    private static final String STATE_ZALO_DRAFT = "khang_qr_zalo_draft";
    private static final String STATE_PICKING_PROVIDER = "khang_qr_picking_provider";

    private FragmentSellerPaymentQrBinding binding;
    private PaymentQrRepository paymentQrRepository;
    private String pendingMomoDraftUri;
    private String pendingZaloDraftUri;
    private PaymentQrProvider pickingProvider;

    private final ActivityResultLauncher<String> qrPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri == null || pickingProvider == null || getContext() == null) {
                    return;
                }
                PaymentQrProvider target = pickingProvider;
                String prefix = target == PaymentQrProvider.MOMO ? "qr_momo" : "qr_zalopay";
                try {
                    String copied = AppImageStorage.copyToInternalStorage(
                            requireContext(), uri, AppImageStorage.FOLDER_PAYMENT_QR, prefix);
                    setDraftUri(target, copied);
                    renderProvider(target);
                } catch (IOException ex) {
                    Toast.makeText(requireContext(), R.string.khang_qr_copy_error,
                            Toast.LENGTH_SHORT).show();
                }
            }
    );

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSellerPaymentQrBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        paymentQrRepository = RepositoryProvider.get(requireContext()).paymentQrs();
        if (savedInstanceState != null) {
            pendingMomoDraftUri = savedInstanceState.getString(STATE_MOMO_DRAFT);
            pendingZaloDraftUri = savedInstanceState.getString(STATE_ZALO_DRAFT);
            pickingProvider = PaymentQrProvider.fromStorage(
                    savedInstanceState.getString(STATE_PICKING_PROVIDER));
        }

        binding.btnSellerQrBack.setOnClickListener(
                v -> NavHostFragment.findNavController(this).popBackStack());

        binding.btnMomoPickQr.setOnClickListener(v -> launchPicker(PaymentQrProvider.MOMO));
        binding.btnMomoSaveQr.setOnClickListener(v -> saveProvider(PaymentQrProvider.MOMO));
        binding.btnMomoDeleteQr.setOnClickListener(v -> confirmDelete(PaymentQrProvider.MOMO));

        binding.btnZalopayPickQr.setOnClickListener(v -> launchPicker(PaymentQrProvider.ZALOPAY));
        binding.btnZalopaySaveQr.setOnClickListener(v -> saveProvider(PaymentQrProvider.ZALOPAY));
        binding.btnZalopayDeleteQr.setOnClickListener(v -> confirmDelete(PaymentQrProvider.ZALOPAY));

        renderProvider(PaymentQrProvider.MOMO);
        renderProvider(PaymentQrProvider.ZALOPAY);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            renderProvider(PaymentQrProvider.MOMO);
            renderProvider(PaymentQrProvider.ZALOPAY);
        }
    }

    private void launchPicker(PaymentQrProvider provider) {
        pickingProvider = provider;
        qrPickerLauncher.launch("image/*");
    }

    private void saveProvider(PaymentQrProvider provider) {
        String shopId = RepositoryProvider.get(requireContext()).sellerShopId();
        String draftUri = getDraftUri(provider);
        ShopPaymentQR existing = paymentQrRepository.getPaymentQr(shopId, provider);
        String imageToSave = draftUri != null ? draftUri
                : (existing != null ? existing.getImageUrl() : null);

        if (imageToSave == null || !AppImageStorage.isLocalImageAvailable(imageToSave)) {
            Toast.makeText(requireContext(), R.string.khang_qr_need_image,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        ShopPaymentQR qr = new ShopPaymentQR(shopId, provider, imageToSave, System.currentTimeMillis());
        Background.run(() -> paymentQrRepository.savePaymentQr(qr), (saved, error) -> {
            if (binding == null) return;
            if (error != null) {
                Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                return;
            }
            clearDraftReference(provider);
            renderProvider(provider);
            Toast.makeText(requireContext(),
                    provider == PaymentQrProvider.MOMO
                            ? R.string.khang_qr_saved_momo : R.string.khang_qr_saved_zalopay,
                    Toast.LENGTH_SHORT).show();
        });
    }

    private void confirmDelete(PaymentQrProvider provider) {
        String providerTitle = getString(provider == PaymentQrProvider.MOMO
                ? R.string.khang_qr_momo_title : R.string.khang_qr_zalopay_title);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.khang_qr_delete_confirm_title)
                .setMessage(getString(R.string.khang_qr_delete_confirm_message, providerTitle))
                .setNegativeButton(R.string.khang_banner_form_cancel, null)
                .setPositiveButton(R.string.khang_qr_delete, (dialog, which) -> {
                    discardDraftFile(provider);
                    String shopId = RepositoryProvider.get(requireContext()).sellerShopId();
                    Background.run(() -> paymentQrRepository.deletePaymentQr(shopId, provider), (deleted, error) -> {
                        if (binding == null) return;
                        renderProvider(provider);
                        Toast.makeText(requireContext(), error != null ? Background.messageOf(error)
                                        : getString(R.string.khang_qr_deleted, providerTitle),
                                Toast.LENGTH_SHORT).show();
                    });
                })
                .show();
    }

    private void renderProvider(PaymentQrProvider provider) {
        if (binding == null) {
            return;
        }
        boolean isMomo = provider == PaymentQrProvider.MOMO;
        TextView statusView = isMomo ? binding.tvMomoQrStatus : binding.tvZalopayQrStatus;
        TextView updatedView = isMomo ? binding.tvMomoQrUpdated : binding.tvZalopayQrUpdated;
        ImageView previewView = isMomo ? binding.ivMomoQrPreview : binding.ivZalopayQrPreview;
        ImageView placeholderView = isMomo ? binding.ivMomoQrPlaceholder : binding.ivZalopayQrPlaceholder;
        TextView pickButton = isMomo ? binding.btnMomoPickQr : binding.btnZalopayPickQr;
        TextView deleteButton = isMomo ? binding.btnMomoDeleteQr : binding.btnZalopayDeleteQr;

        ShopPaymentQR saved = paymentQrRepository.getPaymentQr(RepositoryProvider.get(requireContext()).sellerShopId(), provider);
        String draftUri = getDraftUri(provider);
        String displayUri = draftUri != null ? draftUri : (saved != null ? saved.getImageUrl() : null);
        boolean hasSaved = saved != null && AppImageStorage.isLocalImageAvailable(saved.getImageUrl());
        boolean hasDisplay = displayUri != null && AppImageStorage.isLocalImageAvailable(displayUri);

        if (draftUri != null && hasDisplay) {
            statusView.setText(R.string.khang_qr_status_pending_save);
            statusView.setTextColor(ContextCompat.getColor(requireContext(), R.color.seller_nav_active));
        } else if (hasSaved) {
            statusView.setText(R.string.khang_qr_status_configured);
            statusView.setTextColor(ContextCompat.getColor(requireContext(), R.color.home_green));
        } else {
            statusView.setText(R.string.khang_qr_status_empty);
            statusView.setTextColor(ContextCompat.getColor(requireContext(), R.color.seller_text_secondary));
        }

        if (hasSaved && saved.getUpdatedAt() > 0L) {
            updatedView.setVisibility(View.VISIBLE);
            updatedView.setText(getString(R.string.khang_qr_updated_at,
                    formatTimestamp(saved.getUpdatedAt())));
        } else {
            updatedView.setVisibility(View.GONE);
        }

        if (hasDisplay) {
            placeholderView.setVisibility(View.GONE);
            previewView.setVisibility(View.VISIBLE);
            Glide.with(this)
                    .load(Uri.parse(displayUri))
                    .fitCenter()
                    .into(previewView);
            pickButton.setText(R.string.khang_qr_change);
        } else {
            Glide.with(this).clear(previewView);
            previewView.setVisibility(View.GONE);
            placeholderView.setVisibility(View.VISIBLE);
            pickButton.setText(R.string.khang_qr_pick);
        }

        deleteButton.setVisibility(hasSaved ? View.VISIBLE : View.GONE);
    }

    private String getDraftUri(PaymentQrProvider provider) {
        return provider == PaymentQrProvider.MOMO ? pendingMomoDraftUri : pendingZaloDraftUri;
    }

    private void setDraftUri(PaymentQrProvider provider, String newUri) {
        discardDraftFile(provider);
        if (provider == PaymentQrProvider.MOMO) {
            pendingMomoDraftUri = newUri;
        } else {
            pendingZaloDraftUri = newUri;
        }
    }

    private void clearDraftReference(PaymentQrProvider provider) {
        if (provider == PaymentQrProvider.MOMO) {
            pendingMomoDraftUri = null;
        } else {
            pendingZaloDraftUri = null;
        }
    }

    private void discardDraftFile(PaymentQrProvider provider) {
        String draft = getDraftUri(provider);
        if (draft != null && getContext() != null) {
            AppImageStorage.deleteInternalFileIfManaged(requireContext(), draft);
            clearDraftReference(provider);
        }
    }

    private static String formatTimestamp(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy HH:mm",
                Locale.forLanguageTag("vi-VN"));
        format.setTimeZone(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        return format.format(new Date(millis));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_MOMO_DRAFT, pendingMomoDraftUri);
        outState.putString(STATE_ZALO_DRAFT, pendingZaloDraftUri);
        if (pickingProvider != null) {
            outState.putString(STATE_PICKING_PROVIDER, pickingProvider.name());
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
