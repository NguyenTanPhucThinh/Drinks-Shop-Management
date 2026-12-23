package com.uitdrinkapp.app.ui.customer.order;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.model.FulfillmentMethod;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.utils.Background;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.ShopPaymentQR;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.BuyerOrderRepository;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentThienCheckoutBinding;
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;

/** Màn 08. Voucher chỉ là danh mục mock tạm thời, sẽ kết nối picker của Duyên. */
public final class CheckoutFragment extends Fragment {
    private FragmentThienCheckoutBinding binding;
    private BuyerOrderRepository repo;
    private RepositoryProvider repositories;
    private String voucher = "";

    // Read once, so a voucher picked here survives a trip to the table scanner.
    @Override public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        voucher = getArguments()==null?"":getArguments().getString("voucher_code","");
    }
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
                                                    @Nullable ViewGroup container,
                                                    @Nullable Bundle savedInstanceState) {
        binding = FragmentThienCheckoutBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = RepositoryProvider.get(requireContext()).orders();
        repositories = RepositoryProvider.get(requireContext());
        OrderSystemNotifications.prepare(requireActivity());
        BuyerNavBars.setVisible(requireActivity(), false);
        getChildFragmentManager().setFragmentResultListener(
                PaymentQrDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, result) -> submitOrder(PaymentMethod.EWALLET,
                        result.getLong(PaymentQrDialogFragment.ARG_TOTAL_AMOUNT)));
        binding.btnThienCheckoutBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.btnThienClearOrder.setOnClickListener(v -> ViewDialogs.show(this, new AlertDialog.Builder(requireContext())
                .setTitle(R.string.thien_clear_draft_title)
                .setMessage(R.string.thien_clear_draft_message)
                .setNegativeButton(R.string.thien_close, null)
                .setPositiveButton(R.string.thien_clear_draft, (dialog, which) -> {
                    repo.clearCart();
                    NavHostFragment.findNavController(this).popBackStack();
                }).create()));
        binding.btnThienChooseVoucher.setOnClickListener(v -> chooseVoucher());
        binding.btnThienPlaceOrder.setOnClickListener(v -> handlePlaceOrderClick());
        render();
    }
    private void handlePlaceOrderClick() {
        // All checked before the payment QR opens, so nobody pays for an order that is then refused.
        if (!repositories.auth().isLoggedIn()) {
            Toast.makeText(requireContext(), R.string.thien_login_required, Toast.LENGTH_SHORT).show();
            return;
        }
        if (repo.getCart().isEmpty()) {
            Toast.makeText(requireContext(), R.string.thien_cart_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!TableGate.passes(this)) return;
        if (binding.rbThienCash.isChecked()) {
            submitOrder(PaymentMethod.CASH, null);
            return;
        }
        long total;
        try {
            total = repo.checkOrder(voucher);
        } catch (IllegalStateException ex) {
            showRefusal(ex);
            return;
        }
        PaymentQrProvider provider = binding.rbKhangZalopay.isChecked()
                ? PaymentQrProvider.ZALOPAY : PaymentQrProvider.MOMO;
        String shopId = repositories.sessions().getSession().getShopId();
        ShopPaymentQR qr = repositories.paymentQrs().getPaymentQr(shopId, provider);
        String providerName = getString(provider == PaymentQrProvider.ZALOPAY
                ? R.string.khang_checkout_wallet_zalopay : R.string.khang_checkout_wallet_momo);
        if (qr == null || !AppImageStorage.isLocalImageAvailable(qr.getImageUrl())) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.khang_checkout_qr_missing_title)
                    .setMessage(getString(R.string.khang_checkout_qr_missing_message, providerName))
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        if (getChildFragmentManager().findFragmentByTag(PaymentQrDialogFragment.TAG) != null) {
            return;
        }
        Shop shop = repositories.shops().findById(shopId);
        String shopName = shop == null ? "" : shop.getName();
        PaymentQrDialogFragment.create(provider, qr.getImageUrl(), total, shopName)
                .show(getChildFragmentManager(), PaymentQrDialogFragment.TAG);
    }
    /** A dialog, not a toast: the buyer may have to contact the shop about money already sent. */
    private void showRefusal(IllegalStateException refusal) {
        render(); // Prices and the voucher may have changed since the screen was drawn.
        ViewDialogs.show(this, new AlertDialog.Builder(requireContext())
                .setTitle(R.string.thien_order_refused_title)
                .setMessage(refusal.getMessage())
                .setPositiveButton(R.string.thien_close, null)
                .create());
    }
    /** {@code shownTotal} is the amount on the payment QR, null when none was shown. */
    private void submitOrder(PaymentMethod paymentMethod, @Nullable Long shownTotal) {
        if (binding == null) {
            return;
        }
        User buyer = repositories.auth().getCurrentUser();
        String customerName = buyer == null || buyer.fullName == null ? "" : buyer.fullName.trim();
        String customerPhone = buyer == null || buyer.phone == null ? "" : buyer.phone.trim();
        String note = binding.etTask03OrderNote.getText() == null ? ""
                : binding.etTask03OrderNote.getText().toString().trim();
        FulfillmentMethod fulfillment = binding.rbCheckoutTakeaway.isChecked()
                ? FulfillmentMethod.TAKEAWAY : FulfillmentMethod.AT_COUNTER;
        // The wallet whose QR was shown: the choice cannot change while the QR is open.
        PaymentQrProvider provider = paymentMethod != PaymentMethod.EWALLET ? null
                : binding.rbKhangZalopay.isChecked() ? PaymentQrProvider.ZALOPAY : PaymentQrProvider.MOMO;
        String chosenVoucher = voucher;
        Buttons.busy(binding.btnThienPlaceOrder, true); // a second tap would place the order twice
        Background.run(() -> repo.placeOrderWithDetails(chosenVoucher, customerName, paymentMethod, fulfillment,
                customerPhone, note, shownTotal, provider), (newOrder, error) -> {
            if (binding == null) return;
            Buttons.busy(binding.btnThienPlaceOrder, false);
            if (error != null) {
                // Without the network the order may or may not have reached the shop.
                showRefusal(error instanceof IllegalStateException ? (IllegalStateException) error
                        : new IllegalStateException(Background.messageOf(error)
                                + (shownTotal == null ? "" : " Nếu bạn đã chuyển tiền, vui lòng liên hệ quán.")));
                return;
            }
            OrderSystemNotifications.orderCreated(requireContext(), newOrder.orderId);
            Bundle args = new Bundle(); args.putString("order_id", newOrder.orderId);
            NavHostFragment.findNavController(this).navigate(R.id.action_thien_checkout_to_tracking, args);
        });
    }
    @Override public void onResume() { super.onResume(); BuyerNavBars.setVisible(requireActivity(), false); }
    private void chooseVoucher() {
        VoucherChooser.show(this, voucher, code -> { voucher = code; render(); });
    }
    private void render() {
        binding.thienCheckoutItems.removeAllViews();
        int drinks = 0;
        for (CartLine item : repo.getCart()) {
            drinks += item.quantity;
            TextView label = new TextView(requireContext());
            label.setText(getString(R.string.thien_checkout_item_line,
                    item.quantity, item.productName, item.size.name(), OrderUiFormat.money(item.totalPrice())));
            label.setTextColor(getResources().getColor(R.color.text_primary, requireContext().getTheme()));
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    getResources().getDimension(R.dimen.text_14));
            label.setPadding(0, getResources().getDimensionPixelSize(R.dimen.spacing_8), 0,
                    getResources().getDimensionPixelSize(R.dimen.spacing_8));
            binding.thienCheckoutItems.addView(label);
        }
        long subtotal = repo.getSubtotal();
        long discount = repo.calculateDiscount(voucher, subtotal);
        ShopSession session = repositories.sessions().getSession();
        binding.tvThienCheckoutShop.setText(OrderUiFormat.shopName(requireContext()));
        binding.tvThienCheckoutSummary.setText(OrderUiFormat.withTable(requireContext(),
                session == null ? "" : session.getTableNumber(),
                getString(R.string.thien_drink_count, drinks), true));
        binding.tvThienCheckoutSubtotal.setText(OrderUiFormat.money(subtotal));
        binding.tvThienCheckoutDiscount.setText(OrderUiFormat.money(discount));
        binding.tvThienCheckoutTotal.setText(OrderUiFormat.money(Math.max(0L, subtotal - discount)));
        binding.tvThienSelectedVoucher.setText(voucher.isEmpty()
                ? getString(R.string.thien_no_voucher)
                : voucher + (discount == 0 ? getString(R.string.thien_voucher_not_eligible) : ""));
        binding.btnThienPlaceOrder.setEnabled(!repo.getCart().isEmpty());
    }
    @Override public void onDestroyView() { super.onDestroyView(); binding = null; }
}
