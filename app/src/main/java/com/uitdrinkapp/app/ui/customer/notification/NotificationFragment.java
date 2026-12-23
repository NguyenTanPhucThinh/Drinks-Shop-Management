package com.uitdrinkapp.app.ui.customer.notification;

import com.uitdrinkapp.app.ui.common.Skeleton;
import com.uitdrinkapp.app.ui.common.SwipeToDelete;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentNotificationBinding;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Thông báo của người mua (đơn hàng và voucher), nhóm theo ngày. */
public class NotificationFragment extends Fragment {
    private FragmentNotificationBinding binding;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentNotificationBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        OrderSystemNotifications.prepare(requireActivity());
        binding.btnNotifBack.setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());
        binding.rvNotif.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.tvNotifReadAll.setOnClickListener(v -> {
            RepositoryProvider.get(requireContext()).notifications()
                    .markAllAsRead(Notification.RecipientType.BUYER, currentUserId());
            load();
        });
        binding.tvNotifClearRead.setOnClickListener(v -> {
            int count = RepositoryProvider.get(requireContext()).notifications()
                    .deleteRead(Notification.RecipientType.BUYER, currentUserId());
            Toast.makeText(requireContext(), count == 0 ? getString(R.string.notif_none_read)
                    : getString(R.string.notif_cleared, count), Toast.LENGTH_SHORT).show();
            load();
        });
        SwipeToDelete.attach(binding.rvNotif,
                position -> ((NotificationRowAdapter) binding.rvNotif.getAdapter()).idAt(position),
                id -> {
                    RepositoryProvider.get(requireContext()).notifications().delete(id);
                    Toast.makeText(requireContext(), R.string.notif_deleted, Toast.LENGTH_SHORT).show();
                    load();
                });
        load();
        // New notices from another device show at once.
        RepositoryProvider.get(requireContext()).notifications().changes()
                .observe(getViewLifecycleOwner(), changed -> load());
    }

    private String currentUserId() {
        User user = RepositoryProvider.get(requireContext()).auth().getCurrentUser();
        return user == null ? "" : user.id;
    }

    private void load() {
        RepositoryProvider repos = RepositoryProvider.get(requireContext());
        List<NotificationRowAdapter.Row> rows = new ArrayList<>();
        SimpleDateFormat dayFormat = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        String lastDay = null;
        Map<String, Notification> byId = new HashMap<>();
        // The repository returns newest first, which keeps each day's rows together.
        for (Notification n : repos.notifications()
                .getNotifications(Notification.RecipientType.BUYER, currentUserId())) {
            String day = dayFormat.format(new Date(n.createdAt));
            if (!day.equals(lastDay)) {
                rows.add(NotificationRowAdapter.Row.dateHeader(day));
                lastDay = day;
            }
            byId.put(n.notificationId, n);
            rows.add(new NotificationRowAdapter.Row(n.notificationId, n.title, n.body, n.createdAt, !n.isRead));
        }

        binding.rvNotif.setAdapter(new NotificationRowAdapter(rows, row -> {
            repos.notifications().markAsRead(row.id);
            load();
            open(byId.get(row.id));
        }));
        boolean loading = !repos.notifications().isLoaded();
        Skeleton.show(binding.skeletonNotif.getRoot(), loading);
        binding.tvNotifEmpty.setVisibility(rows.isEmpty() && !loading ? View.VISIBLE : View.GONE);
    }

    private void open(Notification notification) {
        if (notification == null) return;
        NavController nav = NavHostFragment.findNavController(this);
        if (nav.getCurrentDestination() == null
                || nav.getCurrentDestination().getId() != R.id.notificationFragment) return;
        if (notification.referenceType == Notification.ReferenceType.VOUCHER) {
            nav.navigate(R.id.vouchersFragment);
            return;
        }
        if (notification.referenceType != Notification.ReferenceType.ORDER) return;
        Order order = RepositoryProvider.get(requireContext()).orders()
                .getMyOrder(notification.referenceId);
        if (order == null) {
            Toast.makeText(requireContext(), R.string.thien_seller_orders_not_found,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // An ended order has nothing left to track, so show what was ordered instead.
        boolean ended = order.status == OrderStatus.CANCELLED || order.status == OrderStatus.REJECTED;
        Bundle args = new Bundle();
        args.putString("order_id", order.orderId);
        // Order screens live in a nested graph: enter it, then replace its cart start screen.
        nav.navigate(R.id.thien_flow);
        nav.navigate(ended ? R.id.thien_order_detail : R.id.thien_tracking, args,
                new NavOptions.Builder().setPopUpTo(R.id.thien_cart, true).build());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
