package com.uitdrinkapp.app.ui.customer.order;

import com.uitdrinkapp.app.ui.common.Skeleton;
import com.uitdrinkapp.app.ui.common.Buttons;
import com.uitdrinkapp.app.utils.Background;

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
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;
import com.uitdrinkapp.app.databinding.FragmentThienOrderTrackingBinding;
import com.uitdrinkapp.app.data.repository.BuyerOrderRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.domain.OrderTransitions;

/** Buyer order tracking: read order status and allow only legitimate buyer actions. */
public final class OrderTrackingFragment extends Fragment {
    private FragmentThienOrderTrackingBinding binding;
    private BuyerOrderRepository repo;
    private String orderId;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
                                                    @Nullable ViewGroup container,
                                                    @Nullable Bundle savedInstanceState) {
        binding = FragmentThienOrderTrackingBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = RepositoryProvider.get(requireContext()).orders();
        BuyerNavBars.setVisible(requireActivity(), false);
        orderId = getArguments() == null ? null : getArguments().getString("order_id");
        binding.btnThienTrackingBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.btnThienOpenHistory.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_thien_tracking_to_history));
        binding.btnThienCancelOrder.setOnClickListener(v -> ViewDialogs.show(this, new AlertDialog.Builder(requireContext())
                .setTitle(R.string.thien_cancel_confirm_title)
                .setMessage(cancelMessage())
                .setNegativeButton(R.string.thien_close, null)
                .setPositiveButton(R.string.thien_cancel_order, (dialog, which) -> {
                    Buttons.busy(binding.btnThienCancelOrder, true);
                    Background.run(() -> repo.cancelOrder(orderId), (cancelled, error) -> {
                        if (binding == null) return;
                        Buttons.busy(binding.btnThienCancelOrder, false);
                        if (error != null) {
                            Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                        } else if (!cancelled) {
                            Toast.makeText(requireContext(), R.string.thien_cannot_cancel, Toast.LENGTH_SHORT).show();
                        } else {
                            OrderSystemNotifications.buyerCancelled(requireContext(), orderId);
                        }
                        render();
                    });
                }).create()));
        binding.btnThienTrackingDetail.setOnClickListener(v -> openOrderDetails());
        binding.btnThienTrackingReview.setOnClickListener(v -> {
            Bundle args = new Bundle(); args.putString("order_id", orderId);
            NavHostFragment.findNavController(this).navigate(R.id.action_thien_tracking_to_review, args);
        });
        // Redraws when the shop moves the order on, from another device.
        repo.changes().observe(getViewLifecycleOwner(), changed -> render());
    }
    @Override public void onResume() {
        super.onResume(); BuyerNavBars.setVisible(requireActivity(), false);
        if (repo != null && binding != null) render();
    }
    private void render() {
        Order order = orderId == null ? null : repo.getMyOrder(orderId);
        boolean found = order != null;
        binding.thienTrackingContent.setVisibility(found ? View.VISIBLE : View.GONE);
        boolean loading = !found && !repo.isLoaded();
        Skeleton.show(binding.skeletonTracking.getRoot(), loading);
        binding.tvThienTrackingNotFound.setVisibility(found || loading ? View.GONE : View.VISIBLE);
        if (!found) return;
        binding.tvThienTrackingId.setText(getString(R.string.thien_order_label, order.orderId));
        binding.tvThienTrackingTime.setText(OrderUiFormat.date(order.createdAt));
        binding.tvThienTrackingShop.setText(OrderUiFormat.withTable(requireContext(), order.tableNumber,
                OrderUiFormat.shopName(requireContext(), order.shopId), false));
        binding.tvThienTrackingStatus.setText(OrderUiFormat.status(requireContext(), order.status));
        int bg, fg;
        switch (order.status) {
            case PENDING: bg = R.drawable.bg_thien_warning_pill; fg = R.color.thien_status_wait_text; break;
            case REJECTED:
            case CANCELLED: bg = R.drawable.bg_thien_status_cancel; fg = R.color.thien_status_cancel_text; break;
            default: bg = R.drawable.bg_thien_status_success; fg = R.color.thien_status_success_text; break;
        }
        binding.tvThienTrackingStatus.setBackgroundResource(bg);
        binding.tvThienTrackingStatus.setTextColor(requireContext().getColor(fg));
        binding.tvThienTrackingTotal.setText(OrderUiFormat.money(order.totalAmount()));
        binding.tvThienTrackingPayment.setText(OrderUiFormat.payment(requireContext(), order));
        boolean waiting=order.status==OrderStatus.PENDING;
        boolean finished=order.status==OrderStatus.COMPLETED;
        boolean cancelled=order.status==OrderStatus.CANCELLED || order.status==OrderStatus.REJECTED;
        binding.tvThienStepReceived.setText(cancelled ? "●  Đơn đã hủy" :
                (waiting ? "○  Đang chờ xử lý" : "✓  Đã nhận đơn"));
        binding.tvThienStepPreparing.setText(finished || order.status == OrderStatus.READY
                ? "✓  Đã pha chế xong" : (waiting || cancelled ? "○  Đang pha chế" : "●  Đang pha chế"));
        binding.tvThienStepDone.setText(finished ? "✓  Hoàn thành" : "○  Hoàn thành");
        binding.tvThienStepDone.setTextColor(requireContext().getColor(finished?R.color.primary:R.color.text_secondary));
        // Only steps the order has reached are lit; the layout's colours are for the preparing state.
        boolean preparing = !waiting && !cancelled;
        binding.tvThienStepReceived.setTextColor(requireContext().getColor(
                cancelled ? R.color.thien_status_cancel_text : R.color.primary));
        binding.tvThienStepReceivedNote.setText(cancelled ? "     Đơn hàng đã bị hủy"
                : waiting ? "     Chờ quán xác nhận đơn hàng" : getString(R.string.thien_figma_043));
        binding.tvThienStepLine1.setTextColor(requireContext().getColor(preparing ? R.color.primary : R.color.thien_muted));
        binding.tvThienStepPreparing.setTextColor(requireContext().getColor(
                preparing ? R.color.primary : R.color.text_secondary));
        binding.tvThienStepLine2.setTextColor(requireContext().getColor(finished ? R.color.primary : R.color.thien_muted));
        binding.thienTrackingItems.removeAllViews();
        for (OrderItem item : order.items) {
            TextView label = new TextView(requireContext());
            label.setText(getString(R.string.thien_checkout_item_line,
                    item.quantity, item.productName, item.size, OrderUiFormat.money(item.totalPrice())));
            label.setTextColor(getResources().getColor(R.color.text_primary, requireContext().getTheme()));
            label.setPadding(0, getResources().getDimensionPixelSize(R.dimen.spacing_8),
                    0, getResources().getDimensionPixelSize(R.dimen.spacing_8));
            binding.thienTrackingItems.addView(label);
        }
        binding.btnThienCancelOrder.setVisibility(order.status == OrderStatus.PENDING ? View.VISIBLE : View.GONE);

        binding.btnThienTrackingDetail.setVisibility(View.VISIBLE);
        binding.btnThienOpenHistory.setVisibility(View.GONE);
        binding.btnThienTrackingReview.setVisibility(finished ? View.VISIBLE : View.GONE);
        binding.btnThienTrackingReview.setText(repo.hasReview(order.orderId)
                ? R.string.thien_review_view : R.string.thien_review_action);
    }
    private String cancelMessage() {
        Order order = orderId == null ? null : repo.getMyOrder(orderId);
        String message = getString(R.string.thien_cancel_confirm_body);
        return order != null && OrderTransitions.mayHavePaid(order)
                ? message + "\n\n" + getString(R.string.payment_buyer_cancel_hint) : message;
    }
    private void openOrderDetails() {
        if (orderId == null || repo.getMyOrder(orderId) == null) return;
        androidx.navigation.NavController nav = NavHostFragment.findNavController(this);
        androidx.navigation.NavBackStackEntry previous = nav.getPreviousBackStackEntry();
        if (previous != null && previous.getDestination().getId() == R.id.thien_order_detail
                && previous.getArguments() != null
                && orderId.equals(previous.getArguments().getString("order_id"))) {
            nav.popBackStack();
            return;
        }
        Bundle args = new Bundle();
        args.putString("order_id", orderId);
        nav.navigate(R.id.action_thien_tracking_to_detail, args);
    }
    @Override public void onDestroyView() { super.onDestroyView(); binding = null; }
}
