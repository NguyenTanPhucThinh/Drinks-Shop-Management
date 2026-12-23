package com.uitdrinkapp.app.ui.seller.table;

import com.uitdrinkapp.app.ui.common.Skeleton;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.SavedStateHandle;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerTablesBinding;
import com.uitdrinkapp.app.databinding.ItemSellerTableBinding;
import com.uitdrinkapp.app.utils.Background;
import java.util.List;

/** The shop's tables and their status. */
public final class SellerTablesFragment extends Fragment {
    /** Left by the form on the screen it returns to. */
    static final String RESULT_MESSAGE = "table_message";
    static final String RESULT_CREATED_ID = "table_created_id";

    private FragmentSellerTablesBinding binding;
    /** The table just created, drawn on top. */
    @Nullable private String createdId;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentSellerTablesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        binding.btnTablesBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        View.OnClickListener create = v ->
                NavHostFragment.findNavController(this).navigate(R.id.sellerTableFormFragment);
        binding.btnTableAdd.setOnClickListener(create);
        binding.btnTableAddFirst.setOnClickListener(create);

        SavedStateHandle result = NavHostFragment.findNavController(this)
                .getCurrentBackStackEntry().getSavedStateHandle();
        showMessage(binding.tvTablesMessage, result.remove(RESULT_MESSAGE));
        createdId = result.remove(RESULT_CREATED_ID);
        // Redraws whenever a table changes, also on another device (a customer sitting down).
        RepositoryProvider.get(requireContext()).tables().changes().observe(getViewLifecycleOwner(),
                changed -> showTables());
        Background.run(() -> { RepositoryProvider.get(requireContext()).refreshTables(); return null; },
                (ignored, error) -> {
                    if (binding != null && error != null)
                        showMessage(binding.tvTablesMessage, Background.messageOf(error));
                });
    }

    private void showTables() {
        binding.llTables.removeAllViews();
        List<DiningTable> tables = RepositoryProvider.get(requireContext()).tables()
                .getTables(RepositoryProvider.get(requireContext()).sellerShopId());
        binding.tvTablesCount.setText(getString(R.string.table_count, tables.size()));
        boolean loading = !RepositoryProvider.get(requireContext()).tables().isLoaded();
        Skeleton.show(binding.skeletonTables.getRoot(), loading);
        binding.btnTableAdd.setVisibility(tables.isEmpty() ? View.GONE : View.VISIBLE);
        binding.llTablesEmpty.setVisibility(tables.isEmpty() && !loading ? View.VISIBLE : View.GONE);
        for (DiningTable table : tables) {
            ItemSellerTableBinding row = ItemSellerTableBinding.inflate(getLayoutInflater(), binding.llTables, false);
            row.tvTableName.setText(getString(R.string.table_name, table.number));
            showArea(row.tvTableArea, table);
            showStatus(row.tvTableStatus, table.status);
            row.getRoot().setOnClickListener(v -> {
                Bundle args = new Bundle();
                args.putString(SellerTableDetailFragment.ARG_TABLE_ID, table.id);
                NavHostFragment.findNavController(this).navigate(R.id.sellerTableDetailFragment, args);
            });
            if (table.id.equals(createdId)) {
                row.getRoot().setBackgroundResource(R.drawable.bg_seller_table_created);
                binding.llTables.addView(row.getRoot(), 0); // On top, so the seller sees it at once.
            } else {
                binding.llTables.addView(row.getRoot());
            }
        }
    }

    static void showMessage(TextView view, @Nullable String message) {
        view.setText(message);
        view.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    static void showArea(TextView view, DiningTable table) {
        view.setText(table.area);
        view.setVisibility(table.area.isEmpty() ? View.GONE : View.VISIBLE);
    }

    static void showStatus(TextView view, DiningTable.Status status) {
        int text = R.string.table_status_available;
        int color = R.color.thien_status_success_text;
        int background = R.drawable.bg_thien_status_success;
        if (status == DiningTable.Status.OCCUPIED) {
            text = R.string.table_status_occupied;
            color = R.color.thien_status_wait_text;
            background = R.drawable.bg_thien_warning_pill;
        } else if (status == DiningTable.Status.PAUSED) {
            text = R.string.table_status_paused;
            color = R.color.seller_text_primary;
            background = R.drawable.bg_seller_table_paused;
        }
        view.setText(text);
        view.setTextColor(view.getContext().getColor(color));
        view.setBackgroundResource(background);
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
