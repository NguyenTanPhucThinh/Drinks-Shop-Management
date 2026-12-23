package com.uitdrinkapp.app.ui.seller.table;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.SavedStateHandle;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.repository.TableRepository;
import com.uitdrinkapp.app.databinding.FragmentSellerTableFormBinding;
import com.uitdrinkapp.app.utils.Background;

/** Creates a table, or edits the one given by {@link SellerTableDetailFragment#ARG_TABLE_ID}. */
public final class SellerTableFormFragment extends Fragment {
    private FragmentSellerTableFormBinding binding;
    private TableRepository tables;
    /** null when creating. */
    private DiningTable editing;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentSellerTableFormBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        tables = RepositoryProvider.get(requireContext()).tables();
        editing = tables.findById(requireArguments().getString(SellerTableDetailFragment.ARG_TABLE_ID));
        if (editing != null) {
            binding.tvTableFormTitle.setText(R.string.table_edit_title);
            binding.tvTableFormSubtitle.setText(getString(R.string.table_edit_subtitle, editing.number));
            binding.tvTableNewStatus.setVisibility(View.GONE);
            binding.btnTableFormSave.setText(R.string.table_edit_save);
            if (state == null) {
                binding.etSellerTableNumber.setText(editing.number);
                binding.etSellerTableArea.setText(editing.area);
            }
        }
        binding.etSellerTableNumber.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                showNumberError(isNumberUsed() ? getString(R.string.table_number_used, number()) : null);
            }
        });
        View.OnClickListener leave = v -> NavHostFragment.findNavController(this).popBackStack();
        binding.btnTableFormBack.setOnClickListener(leave);
        binding.btnTableFormCancel.setOnClickListener(leave);
        binding.btnTableFormSave.setOnClickListener(v -> save());
    }

    private String number() { return binding.etSellerTableNumber.getText().toString().trim(); }

    private boolean isNumberUsed() {
        DiningTable other = tables.findByNumber(RepositoryProvider.get(requireContext()).sellerShopId(), number());
        return other != null && (editing == null || !other.id.equals(editing.id));
    }

    private void showNumberError(@Nullable String error) {
        binding.tvTableNumberError.setText(error);
        binding.tvTableNumberError.setVisibility(error == null ? View.GONE : View.VISIBLE);
        binding.etSellerTableNumber.setBackgroundResource(
                error == null ? R.drawable.bg_seller_input : R.drawable.bg_seller_input_error);
        binding.btnTableFormSave.setEnabled(error == null);
        binding.btnTableFormSave.setAlpha(error == null ? 1f : 0.5f);
    }

    private void save() {
        if (number().isEmpty()) {
            showNumberError(getString(R.string.vy_error_required));
            return;
        }
        // A customer may have sat down since this form was opened.
        if (editing != null && tables.findById(editing.id).status == DiningTable.Status.OCCUPIED) {
            showNumberError(getString(R.string.table_in_use));
            return;
        }
        Buttons.busy(binding.btnTableFormSave, true); // A second tap would leave the next screen too.
        String area = binding.etSellerTableArea.getText().toString();
        DiningTable table = editing != null ? editing.withDetails(number(), area)
                : new DiningTable("", RepositoryProvider.get(requireContext()).sellerShopId(), number(), area, DiningTable.Status.AVAILABLE);
        Background.run(() -> tables.save(table), (saved, error) -> {
            if (binding == null) return;
            if (error != null) {
                Buttons.busy(binding.btnTableFormSave, false);
                showNumberError(Background.messageOf(error));
                return;
            }
            leave(saved);
        });
    }

    private void leave(DiningTable saved) {
        int message = editing == null ? R.string.table_created
                : editing.number.equals(saved.number) ? R.string.table_updated : R.string.table_number_changed;
        NavController nav = NavHostFragment.findNavController(this);
        SavedStateHandle result = nav.getPreviousBackStackEntry().getSavedStateHandle();
        result.set(SellerTablesFragment.RESULT_MESSAGE, getString(message, saved.number));
        if (editing == null) result.set(SellerTablesFragment.RESULT_CREATED_ID, saved.id);
        nav.popBackStack();
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
