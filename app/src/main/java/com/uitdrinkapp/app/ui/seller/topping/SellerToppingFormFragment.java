package com.uitdrinkapp.app.ui.seller.topping;

import com.uitdrinkapp.app.ui.common.Buttons;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import com.uitdrinkapp.app.utils.Background;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Topping;
import com.uitdrinkapp.app.data.repository.ProductRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerToppingFormBinding;
import com.uitdrinkapp.app.ui.seller.product.ProductEditorFormPolicy;
import java.util.UUID;

/** Creates a topping, or edits the one given by {@link #ARG_TOPPING_ID}. */
public final class SellerToppingFormFragment extends Fragment {
    static final String ARG_TOPPING_ID = "topping_id";
    private FragmentSellerToppingFormBinding binding;
    private ProductRepository products;
    private String shopId;
    /** null when creating. */
    private Topping editing;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentSellerToppingFormBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        products = RepositoryProvider.get(requireContext()).products();
        shopId = RepositoryProvider.get(requireContext()).sellerShopId();
        String id = requireArguments().getString(ARG_TOPPING_ID);
        for (Topping item : products.getAllToppings(shopId)) if (item.getId().equals(id)) editing = item;
        if (editing != null) {
            binding.tvToppingFormTitle.setText(R.string.topping_edit_title);
            binding.tvToppingFormSubtitle.setText(R.string.topping_edit_subtitle);
            binding.btnToppingFormSave.setText(R.string.topping_edit_save);
            if (state == null) {
                binding.etToppingName.setText(editing.getName());
                binding.etToppingPrice.setText(SellerToppingsFragment.formatPrice(editing.getPrice()));
            }
        }
        View.OnClickListener leave = v -> NavHostFragment.findNavController(this).popBackStack();
        binding.btnToppingFormBack.setOnClickListener(leave);
        binding.btnToppingFormCancel.setOnClickListener(leave);
        binding.btnToppingFormSave.setOnClickListener(v -> save());
    }

    private void save() {
        String name = binding.etToppingName.getText().toString().trim();
        long price = ProductEditorFormPolicy.parseGroupedAmount(binding.etToppingPrice.getText().toString());
        showError(binding.etToppingName, binding.tvToppingNameError,
                name.isEmpty() ? R.string.topping_name_error : 0);
        showError(binding.etToppingPrice, binding.tvToppingPriceError,
                price < 0L ? R.string.topping_price_error : 0);
        if (name.isEmpty() || price < 0L) return;
        Buttons.busy(binding.btnToppingFormSave, true); // A second tap would leave the next screen too.
        Topping topping = editing == null
                ? new Topping("seller_top_" + UUID.randomUUID(), name, price, true, shopId)
                : new Topping(editing.getId(), name, price, editing.isAvailable(), shopId);
        Background.run(() -> { products.saveTopping(topping); return null; }, (ignored, error) -> {
            if (binding == null) return;
            if (error != null) {
                Buttons.busy(binding.btnToppingFormSave, false);
                Toast.makeText(requireContext(), error instanceof SupabaseClient.Failure
                        ? Background.messageOf(error) : getString(R.string.topping_save_failed),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            NavHostFragment.findNavController(this).popBackStack();
        });
    }

    /** 0 clears the error. */
    private static void showError(EditText field, TextView message, int error) {
        if (error != 0) message.setText(error);
        message.setVisibility(error == 0 ? View.GONE : View.VISIBLE);
        field.setBackgroundResource(error == 0 ? R.drawable.bg_seller_input : R.drawable.bg_seller_input_error);
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
