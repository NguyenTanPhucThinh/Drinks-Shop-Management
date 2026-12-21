package com.uitdrinkapp.app.ui.customer.order;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import com.bumptech.glide.Glide;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.databinding.DialogPaymentQrBinding;

/** Displays the shop's MoMo or ZaloPay QR code at Checkout before placing the order. */
public final class PaymentQrDialogFragment extends DialogFragment {
    public static final String TAG = "khang_payment_qr_dialog";
    public static final String REQUEST_KEY = "khang_payment_qr_confirmed";
    private static final String ARG_PROVIDER = "provider";
    private static final String ARG_IMAGE_URL = "image_url";
    /** Also in the result: the amount the buyer was asked to transfer. */
    static final String ARG_TOTAL_AMOUNT = "total_amount";
    private static final String ARG_SHOP_NAME = "shop_name";

    private DialogPaymentQrBinding binding;

    public static PaymentQrDialogFragment create(@NonNull PaymentQrProvider provider,
                                                 @NonNull String imageUrl,
                                                 long totalAmount,
                                                 @Nullable String shopName) {
        PaymentQrDialogFragment dialog = new PaymentQrDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PROVIDER, provider.name());
        args.putString(ARG_IMAGE_URL, imageUrl);
        args.putLong(ARG_TOTAL_AMOUNT, Math.max(0L, totalAmount));
        args.putString(ARG_SHOP_NAME, shopName == null ? "" : shopName);
        dialog.setArguments(args);
        return dialog;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_TITLE, 0);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = DialogPaymentQrBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Bundle args = getArguments();
        PaymentQrProvider provider = args == null ? PaymentQrProvider.MOMO
                : PaymentQrProvider.fromStorage(args.getString(ARG_PROVIDER));
        if (provider == null) {
            provider = PaymentQrProvider.MOMO;
        }
        String imageUrl = args == null ? "" : args.getString(ARG_IMAGE_URL, "");
        long totalAmount = args == null ? 0L : args.getLong(ARG_TOTAL_AMOUNT, 0L);
        String shopName = args == null ? "" : args.getString(ARG_SHOP_NAME, "");

        String providerName = getString(provider == PaymentQrProvider.ZALOPAY
                ? R.string.khang_checkout_wallet_zalopay : R.string.khang_checkout_wallet_momo);

        binding.tvQrDialogTitle.setText(getString(R.string.khang_checkout_qr_title, providerName));
        if (shopName.trim().isEmpty()) {
            binding.tvQrDialogShop.setVisibility(View.GONE);
        } else {
            binding.tvQrDialogShop.setVisibility(View.VISIBLE);
            binding.tvQrDialogShop.setText(shopName);
        }
        binding.tvQrDialogAmount.setText(getString(R.string.khang_checkout_qr_amount,
                OrderUiFormat.money(totalAmount)));
        binding.tvQrDialogHint.setText(getString(R.string.khang_checkout_qr_hint, providerName));

        if (!imageUrl.trim().isEmpty()) {
            Glide.with(this)
                    .load(Uri.parse(imageUrl))
                    .fitCenter()
                    .into(binding.ivQrDialogImage);
        }

        binding.btnQrDialogCancel.setOnClickListener(v -> dismiss());
        binding.btnQrDialogConfirm.setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putLong(ARG_TOTAL_AMOUNT, totalAmount);
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
            dismiss();
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() == null || getDialog().getWindow() == null) {
            return;
        }
        Window window = getDialog().getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        int width = Math.round(getResources().getDisplayMetrics().widthPixels * 0.9f);
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
