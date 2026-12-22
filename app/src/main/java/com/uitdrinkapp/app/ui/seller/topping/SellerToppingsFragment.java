package com.uitdrinkapp.app.ui.seller.topping;

import com.uitdrinkapp.app.utils.Background;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Topping;
import com.uitdrinkapp.app.data.repository.ProductRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerToppingsBinding;
import com.uitdrinkapp.app.databinding.ItemSellerToppingBinding;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/** The shop's toppings, each with a switch telling whether it is in stock. */
public final class SellerToppingsFragment extends Fragment {
    private FragmentSellerToppingsBinding binding;
    private ProductRepository products;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentSellerToppingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        products = RepositoryProvider.get(requireContext()).products();
        binding.btnToppingsBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.btnToppingAdd.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.sellerToppingFormFragment));
        showToppings();
    }

    private void showToppings() {
        binding.llToppings.removeAllViews();
        List<Topping> toppings = products.getAllToppings(RepositoryProvider.get(requireContext()).sellerShopId());
        binding.tvToppingsCount.setText(getString(R.string.topping_count, toppings.size()));
        binding.llToppingsEmpty.setVisibility(toppings.isEmpty() ? View.VISIBLE : View.GONE);
        for (Topping topping : toppings) addRow(topping);
    }

    private void addRow(Topping topping) {
        ItemSellerToppingBinding row = ItemSellerToppingBinding.inflate(getLayoutInflater(), binding.llToppings, false);
        row.tvToppingName.setText(topping.getName());
        row.tvToppingPrice.setText(getString(R.string.topping_price, formatPrice(topping.getPrice())));
        showStatus(row, topping.isAvailable());
        row.swToppingAvailable.setChecked(topping.isAvailable());
        row.swToppingAvailable.setContentDescription(
                getString(R.string.topping_switch_description, topping.getName()));
        row.swToppingAvailable.setOnCheckedChangeListener((button, checked) -> {
            Topping changed = new Topping(topping.getId(), topping.getName(), topping.getPrice(),
                    checked, topping.getShopId());
            button.setEnabled(false);
            Background.run(() -> { products.saveTopping(changed); return null; }, (ignored, error) -> {
                if (binding == null) return;
                button.setEnabled(true);
                if (error == null) {
                    showStatus(row, checked);
                    return;
                }
                Toast.makeText(requireContext(), Background.messageOf(error), Toast.LENGTH_SHORT).show();
                showToppings(); // puts the switch back as it is saved
            });
        });
        row.btnToppingEdit.setContentDescription(
                getString(R.string.topping_edit_description, topping.getName()));
        row.btnToppingEdit.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString(SellerToppingFormFragment.ARG_TOPPING_ID, topping.getId());
            NavHostFragment.findNavController(this).navigate(R.id.sellerToppingFormFragment, args);
        });
        binding.llToppings.addView(row.getRoot());
    }

    private void showStatus(ItemSellerToppingBinding row, boolean available) {
        row.tvToppingStatus.setText(available ? R.string.topping_in_stock : R.string.topping_sold_out);
        row.tvToppingStatus.setTextColor(requireContext().getColor(
                available ? R.color.thien_status_success_text : R.color.seller_danger));
    }

    static String formatPrice(long price) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(price);
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
