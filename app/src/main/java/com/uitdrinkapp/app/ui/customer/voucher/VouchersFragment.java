package com.uitdrinkapp.app.ui.customer.voucher;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.Voucher;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentVouchersBinding;
import java.util.Collections;
import java.util.List;

public final class VouchersFragment extends Fragment {
    private FragmentVouchersBinding binding;
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentVouchersBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        binding.btnVoucherBack.setOnClickListener(clicked -> navigateToHome());
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        navigateToHome();
                    }
                });
        binding.rvVouchers.setLayoutManager(new LinearLayoutManager(requireContext()));
        RepositoryProvider repositories = RepositoryProvider.get(requireContext());
        ShopSession session = repositories.sessions().getSession();
        List<Voucher> vouchers = session == null ? Collections.emptyList()
                : repositories.vouchers().getVouchers(session.getShopId());
        if (session == null) binding.tvVoucherEmpty.setText(R.string.voucher_scan_first);
        binding.rvVouchers.setAdapter(new VoucherAdapter(vouchers));
        binding.tvVoucherEmpty.setVisibility(vouchers.isEmpty() ? View.VISIBLE : View.GONE);
    }
    private void navigateToHome() {
        NavController nav = NavHostFragment.findNavController(this);
        if (!nav.popBackStack(R.id.homeFragment, false)) {
            nav.navigate(R.id.homeFragment);
        }
    }
    @Override public void onDestroyView() {
        binding.rvVouchers.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }
}
