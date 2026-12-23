package com.uitdrinkapp.app.ui.seller.notification;

import com.uitdrinkapp.app.ui.common.Skeleton;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.OrderRepository;
import com.uitdrinkapp.app.ui.common.SwipeToDelete;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerNotificationBinding;

import java.util.ArrayList;
import java.util.List;

public final class SellerNotificationFragment extends Fragment {
    private FragmentSellerNotificationBinding binding;
    private RepositoryProvider repositories;
    private OrderRepository orders;
    private SellerNotificationAdapter adapter;
    private String sellerId;
    private int activeFilter = 0; // 0: All, 1: Orders, 2: System

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentSellerNotificationBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        OrderSystemNotifications.prepare(requireActivity());
        repositories = RepositoryProvider.get(requireContext());
        orders = RepositoryProvider.get(requireContext()).orders();
        User user = repositories.auth().getCurrentUser();
        sellerId = user == null ? "" : user.id;

        adapter = new SellerNotificationAdapter(new ArrayList<>(), this::openNotification);
        binding.rvSellerNotifications.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvSellerNotifications.setAdapter(adapter);

        binding.btnSellerNotifBack.setOnClickListener(v -> requireActivity().onBackPressed());
        binding.tvSellerNotifReadAll.setOnClickListener(v -> {
            repositories.notifications().markAllAsRead(Notification.RecipientType.SELLER, sellerId);
            refreshNotifications();
        });

        binding.tvSellerNotifClearRead.setOnClickListener(v -> {
            int count = repositories.notifications().deleteRead(Notification.RecipientType.SELLER, sellerId);
            Toast.makeText(requireContext(), count == 0 ? getString(R.string.notif_none_read)
                    : getString(R.string.notif_cleared, count), Toast.LENGTH_SHORT).show();
            refreshNotifications();
        });
        SwipeToDelete.attach(binding.rvSellerNotifications, position -> adapter.idAt(position), id -> {
            repositories.notifications().delete(id);
            Toast.makeText(requireContext(), R.string.notif_deleted, Toast.LENGTH_SHORT).show();
            refreshNotifications();
        });

        binding.chipFilterAll.setOnClickListener(v -> selectFilter(0));
        binding.chipFilterOrders.setOnClickListener(v -> selectFilter(1));
        binding.chipFilterSystem.setOnClickListener(v -> selectFilter(2));

        refreshNotifications();
        // New notices from another device show at once.
        repositories.notifications().changes().observe(getViewLifecycleOwner(), changed -> refreshNotifications());
    }

    private void selectFilter(int filterIndex) {
        activeFilter = filterIndex;
        updateChipStyles();
        adapter.filter(filterIndex);
    }

    private void updateChipStyles() {
        int activeBg = R.drawable.bg_seller_primary_button;
        int inactiveBg = R.drawable.bg_seller_surface_card;
        int activeText = Color.WHITE;
        int inactiveText = getResources().getColor(R.color.seller_text_secondary);

        setChipState(binding.chipFilterAll, activeFilter == 0, activeBg, inactiveBg, activeText, inactiveText);
        setChipState(binding.chipFilterOrders, activeFilter == 1, activeBg, inactiveBg, activeText, inactiveText);
        setChipState(binding.chipFilterSystem, activeFilter == 2, activeBg, inactiveBg, activeText, inactiveText);
    }

    private void setChipState(TextView chip, boolean active, int activeBg, int inactiveBg, int activeText, int inactiveText) {
        chip.setBackgroundResource(active ? activeBg : inactiveBg);
        chip.setTextColor(active ? activeText : inactiveText);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && adapter != null && repositories != null) refreshNotifications();
    }

    private void refreshNotifications() {
        List<SellerNotificationAdapter.Row> rows = new ArrayList<>();
        for (Notification notification : repositories.notifications().getNotifications(
                Notification.RecipientType.SELLER, sellerId)) {
            rows.add(new SellerNotificationAdapter.Row(
                    notification.notificationId,
                    notification.title,
                    notification.body,
                    notification.createdAt,
                    !notification.isRead,
                    notification.category,
                    notification.type
            ));
        }
        adapter.replace(rows);
        adapter.filter(activeFilter);
        boolean empty = rows.isEmpty();
        boolean loading = !RepositoryProvider.get(requireContext()).notifications().isLoaded();
        Skeleton.show(binding.skeletonSellerNotifications.getRoot(), loading);
        binding.tvSellerNotificationsEmpty.setVisibility(empty && !loading ? View.VISIBLE : View.GONE);
        binding.rvSellerNotifications.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void openNotification(SellerNotificationAdapter.Row row) {
        Notification notification = null;
        for (Notification item : repositories.notifications().getNotifications(
                Notification.RecipientType.SELLER, sellerId)) {
            if (item.notificationId.equals(row.id)) {
                notification = item;
                break;
            }
        }
        if (notification == null) return;
        repositories.notifications().markAsRead(notification.notificationId);
        refreshNotifications();
        if (notification.referenceType == Notification.ReferenceType.VOUCHER) {
            NavController voucherNav = NavHostFragment.findNavController(this);
            if (voucherNav.getCurrentDestination() != null
                    && voucherNav.getCurrentDestination().getId() == R.id.sellerNotificationFragment) {
                voucherNav.navigate(R.id.sellerVouchersFragment);
            }
            return;
        }
        if (notification.referenceType != Notification.ReferenceType.ORDER
                || notification.referenceId.trim().isEmpty()) return;
        if (orders.getShopOrder(repositories.sellerShopId(), notification.referenceId) == null) {
            Toast.makeText(requireContext(), R.string.thien_seller_orders_not_found,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        NavController nav = NavHostFragment.findNavController(this);
        if (nav.getCurrentDestination() == null
                || nav.getCurrentDestination().getId() != R.id.sellerNotificationFragment) return;
        Bundle args = new Bundle();
        args.putString("order_id", notification.referenceId);
        nav.navigate(R.id.action_sellerNotification_to_orderDetail, args);
    }

    @Override
    public void onDestroyView() {
        if (binding != null) binding.rvSellerNotifications.setAdapter(null);
        adapter = null;
        binding = null;
        super.onDestroyView();
    }
}
