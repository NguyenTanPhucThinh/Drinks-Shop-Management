package com.uitdrinkapp.app.ui.seller.orders;

import com.uitdrinkapp.app.ui.common.Skeleton;
import com.uitdrinkapp.app.utils.Background;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.button.MaterialButton;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.repository.OrderRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.domain.OrderTransitions;
import com.uitdrinkapp.app.databinding.FragmentSellerOrdersBinding;
import com.uitdrinkapp.app.ui.customer.order.OrderUiFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Seller order list/actions, with navigation into the shared read-only order detail screen. */
public final class OrderManagementFragment extends Fragment {
    private static final String STATE_FILTER = "thien_seller_filter";

    private FragmentSellerOrdersBinding binding;
    private OrderRepository orders;
    private SellerOrderAdapter adapter;
    private SellerOrderUiPolicy.Filter filter = SellerOrderUiPolicy.Filter.ALL;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentSellerOrdersBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        if (state != null) {
            try { filter = SellerOrderUiPolicy.Filter.valueOf(
                    state.getString(STATE_FILTER, SellerOrderUiPolicy.Filter.ALL.name())); }
            catch (IllegalArgumentException ignored) { filter = SellerOrderUiPolicy.Filter.ALL; }
        }
        orders = RepositoryProvider.get(requireContext()).orders();
        OrderSystemNotifications.prepare(requireActivity());
        adapter = new SellerOrderAdapter(this::confirmTransition,
                id -> PaymentConfirmDialog.show(requireContext(), id, this::refresh), this::openDetail);
        binding.rvThienSellerOrders.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvThienSellerOrders.setAdapter(adapter);
        binding.btnThienSellerOrdersBack.setOnClickListener(clicked ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed());
        binding.btnThienSellerFilterAll.setOnClickListener(clicked -> select(SellerOrderUiPolicy.Filter.ALL));
        binding.btnThienSellerFilterNew.setOnClickListener(clicked -> select(SellerOrderUiPolicy.Filter.NEW));
        binding.btnThienSellerFilterPreparing.setOnClickListener(clicked -> select(SellerOrderUiPolicy.Filter.PREPARING));
        refresh();
        // New orders and orders cancelled by the buyer show at once, from another device.
        orders.changes().observe(getViewLifecycleOwner(), changed -> refresh());
    }

    private void select(SellerOrderUiPolicy.Filter next) {
        filter = next;
        refresh();
    }

    @Override public void onResume() {
        super.onResume();
        if (binding != null && orders != null && adapter != null) refresh();
    }

    private void refresh() {
        List<Order> all = new ArrayList<>(orders.getShopOrders(RepositoryProvider.get(requireContext()).sellerShopId()));
        // Repository contract returns snapshots. Sort the copies, not the persistence data.
        Collections.sort(all, Comparator.comparingLong((Order item) -> item.createdAt)
                .reversed().thenComparing(item -> item.orderId));
        int newCount = 0;
        int preparingCount = 0;
        List<Order> visible = new ArrayList<>();
        for (Order item : all) {
            if (SellerOrderUiPolicy.matches(item.status, SellerOrderUiPolicy.Filter.NEW)) newCount++;
            if (SellerOrderUiPolicy.matches(item.status, SellerOrderUiPolicy.Filter.PREPARING)) preparingCount++;
            if (SellerOrderUiPolicy.matches(item.status, filter)) visible.add(item);
        }
        binding.btnThienSellerFilterAll.setText(getString(R.string.gd07_seller_filter_all, newCount + preparingCount));
        binding.btnThienSellerFilterNew.setText(getString(R.string.gd07_seller_filter_new, newCount));
        binding.btnThienSellerFilterPreparing.setText(getString(
                R.string.gd07_seller_filter_preparing, preparingCount));
        paintFilter(binding.btnThienSellerFilterAll, filter == SellerOrderUiPolicy.Filter.ALL);
        paintFilter(binding.btnThienSellerFilterNew, filter == SellerOrderUiPolicy.Filter.NEW);
        paintFilter(binding.btnThienSellerFilterPreparing, filter == SellerOrderUiPolicy.Filter.PREPARING);
        adapter.submit(visible);
        boolean loading = !orders.isLoaded();
        Skeleton.show(binding.skeletonSellerOrders.getRoot(), loading);
        binding.tvThienSellerOrdersEmpty.setVisibility(visible.isEmpty() && !loading ? View.VISIBLE : View.GONE);
    }

    private void paintFilter(MaterialButton button, boolean selected) {
        int bg = ContextCompat.getColor(requireContext(), selected
                ? R.color.thien_seller_orders_accent : R.color.thien_seller_orders_card);
        int fg = ContextCompat.getColor(requireContext(), selected
                ? R.color.thien_seller_orders_on_accent : R.color.thien_seller_orders_text);
        button.setBackgroundTintList(ColorStateList.valueOf(bg));
        button.setTextColor(fg);
        button.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(requireContext(),
                selected ? R.color.thien_seller_orders_accent : R.color.thien_seller_orders_border)));
    }

    private void confirmTransition(String id, OrderStatus target) {
        String shopId = RepositoryProvider.get(requireContext()).sellerShopId();
        Order fresh = orders.getShopOrder(shopId, id);
        if (fresh == null || !OrderTransitions.canSellerTransition(fresh, target)) {
            Toast.makeText(requireContext(), R.string.thien_seller_orders_invalid, Toast.LENGTH_SHORT).show();
            refresh();
            return;
        }
        if (fresh.status == OrderStatus.PENDING && target == OrderStatus.PREPARING
                && fresh.paymentStatus == PaymentStatus.UNPAID && OrderTransitions.mayHavePaid(fresh)) {
            askPaymentAndAccept(fresh);
            return;
        }
        int label = target == OrderStatus.CANCELLED
                ? (fresh.status == OrderStatus.PENDING ? R.string.thien_seller_orders_reject
                        : R.string.thien_seller_orders_cancel)
                : labelForTarget(fresh.status, target);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.thien_seller_orders_confirm_title)
                .setMessage(getString(R.string.thien_seller_orders_confirm_body,
                        fresh.orderId, getString(label)))
                .setNegativeButton(R.string.thien_seller_orders_close, null)
                .setPositiveButton(R.string.thien_seller_orders_confirm_yes, (dialog, which) -> transition(id, target, false)).show();
    }

    /** A wallet or transfer order may be paid already, so accepting it asks about the money too. */
    private void askPaymentAndAccept(Order order) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.thien_seller_orders_accept)
                .setMessage(getString(R.string.payment_accept_body, order.orderId,
                        OrderUiFormat.paymentMethod(requireContext(), order.paymentMethod),
                        OrderUiFormat.money(order.totalAmount())))
                .setPositiveButton(R.string.payment_accept_paid,
                        (dialog, which) -> transition(order.orderId, OrderStatus.PREPARING, true))
                .setNegativeButton(R.string.payment_accept_later,
                        (dialog, which) -> transition(order.orderId, OrderStatus.PREPARING, false))
                .setNeutralButton(R.string.thien_seller_orders_close, null)
                .show();
    }

    private void transition(String id, OrderStatus target, boolean moneyReceived) {
        String shopId = RepositoryProvider.get(requireContext()).sellerShopId();
        // Re-read and enforce transition again when confirmation is pressed.
        Order now = orders.getShopOrder(shopId, id);
        if (now == null || !OrderTransitions.canSellerTransition(now, target)) {
            Toast.makeText(requireContext(), R.string.thien_seller_orders_invalid, Toast.LENGTH_SHORT).show();
            refresh();
            return;
        }
        Background.run(() -> (!moneyReceived || orders.updatePaymentStatus(shopId, id, PaymentStatus.PAID))
                && orders.updateStatus(shopId, id, target), (changed, error) -> {
            if (binding == null) return;
            if (error != null) {
                Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                refresh();
                return;
            }
            if (changed) OrderSystemNotifications.sellerStatusChanged(requireContext(), id, target);
            Toast.makeText(requireContext(), changed
                    ? R.string.thien_seller_orders_updated : R.string.thien_seller_orders_invalid,
                    Toast.LENGTH_SHORT).show();
            refresh();
            if (changed && target == OrderStatus.CANCELLED
                    && now.paymentStatus == PaymentStatus.PAID) remindRefund(now);
        });
    }

    /** A cancelled order leaves this list, so the reminder leads to the screen that can mark the refund. */
    private void remindRefund(Order order) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.payment_refund_title)
                .setMessage(getString(R.string.payment_refund_body, order.orderId,
                        OrderUiFormat.money(order.totalAmount())))
                .setNegativeButton(R.string.thien_seller_orders_close, null)
                .setPositiveButton(R.string.thien_seller_orders_quick,
                        (dialog, which) -> openDetail(order.orderId))
                .show();
    }

    private int labelForTarget(OrderStatus current, OrderStatus next) {
        switch (next) {
            case PREPARING: return current == OrderStatus.PENDING
                    ? R.string.thien_seller_orders_accept : R.string.thien_seller_orders_start_preparing;
            case READY: return R.string.thien_seller_orders_mark_ready;
            case COMPLETED: return R.string.thien_seller_orders_finish;
            default: return R.string.thien_seller_orders_confirm_yes;
        }
    }

    /** Navigate from Seller Orders to the shared read-only detail; never cache a stale order. */
    private void openDetail(String id) {
        if (orders.getShopOrder(RepositoryProvider.get(requireContext()).sellerShopId(), id) == null) {
            Toast.makeText(requireContext(), R.string.thien_seller_orders_not_found,
                    Toast.LENGTH_SHORT).show();
            refresh();
            return;
        }
        NavController controller = NavHostFragment.findNavController(this);
        if (controller.getCurrentDestination() == null
                || controller.getCurrentDestination().getId() != R.id.sellerOrdersFragment) return;
        Bundle args = new Bundle();
        args.putString("order_id", id);
        controller.navigate(R.id.action_sellerOrders_to_detail, args);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        state.putString(STATE_FILTER, filter.name());
        super.onSaveInstanceState(state);
    }

    @Override public void onDestroyView() {
        binding.rvThienSellerOrders.setAdapter(null);
        adapter = null;
        binding = null;
        super.onDestroyView();
    }
}
