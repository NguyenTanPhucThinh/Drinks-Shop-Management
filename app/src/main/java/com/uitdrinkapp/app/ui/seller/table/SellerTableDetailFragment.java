package com.uitdrinkapp.app.ui.seller.table;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentSellerTableDetailBinding;
import com.uitdrinkapp.app.domain.OrderTransitions;
import com.uitdrinkapp.app.ui.seller.main.SellerMainActivity;
import com.uitdrinkapp.app.utils.Background;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.function.Predicate;

/** One table: its QR code to print or send, and its status. */
public final class SellerTableDetailFragment extends Fragment {
    public static final String ARG_TABLE_ID = "table_id";

    private FragmentSellerTableDetailBinding binding;
    private RepositoryProvider repositories;
    private DiningTable table;
    private Bitmap qr;
    private final ActivityResultLauncher<String> saveLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("image/png"), this::saveQr);

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentSellerTableDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        repositories = RepositoryProvider.get(requireContext());
        table = repositories.tables().findById(requireArguments().getString(ARG_TABLE_ID));
        if (table == null) { // the app was reopened on this screen before the tables were loaded again
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }
        String shopCode = repositories.shops().findById(table.shopId).getCode();
        qr = TableQrImage.create(shopCode, table.number);

        binding.tvTableDetailName.setText(getString(R.string.table_name, table.number));
        SellerTablesFragment.showArea(binding.tvTableDetailArea, table);
        binding.ivTableQr.setImageBitmap(qr);
        binding.ivTableQr.setContentDescription(getString(R.string.table_qr_description, table.number));
        binding.tvTableQrCodes.setText(getString(R.string.table_qr_codes, shopCode, table.number));
        binding.btnTableDetailBack.setOnClickListener(
                v -> NavHostFragment.findNavController(this).popBackStack());
        binding.btnTableQrSave.setOnClickListener(v -> saveLauncher.launch(fileName()));
        binding.btnTableQrShare.setOnClickListener(v -> shareQr());
        binding.btnTableEdit.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString(ARG_TABLE_ID, table.id);
            NavHostFragment.findNavController(this).navigate(R.id.sellerTableFormFragment, args);
        });
        showStatus(NavHostFragment.findNavController(this).getCurrentBackStackEntry()
                .getSavedStateHandle().remove(SellerTablesFragment.RESULT_MESSAGE));
        // A customer sitting down on another device shows here at once.
        repositories.tables().changes().observe(getViewLifecycleOwner(), changed -> {
            DiningTable current = repositories.tables().findById(table.id);
            if (current != null && current.status != table.status) {
                table = current;
                showStatus(null);
            }
        });
    }

    private void showStatus(@Nullable String message) {
        SellerTablesFragment.showMessage(binding.tvTableDetailMessage, message);
        SellerTablesFragment.showStatus(binding.tvTableDetailStatus, table.status);
        boolean occupied = table.status == DiningTable.Status.OCCUPIED;
        binding.tvTableClearHint.setVisibility(occupied ? View.VISIBLE : View.GONE);
        binding.btnTableEdit.setEnabled(!occupied);
        binding.btnTableEdit.setAlpha(occupied ? 0.5f : 1f);
        switch (table.status) {
            case OCCUPIED:
                bindStatusAction(R.string.table_action_clear, R.drawable.ic_table_done,
                        DiningTable.Status.AVAILABLE, R.string.table_cleared);
                break;
            case PAUSED:
                bindStatusAction(R.string.table_action_resume, R.drawable.ic_table_resume,
                        DiningTable.Status.AVAILABLE, R.string.table_resumed);
                break;
            default:
                bindStatusAction(R.string.table_action_pause, R.drawable.ic_table_pause,
                        DiningTable.Status.PAUSED, R.string.table_paused);
        }
    }

    private void bindStatusAction(int label, int icon, DiningTable.Status next, int doneMessage) {
        binding.tvTableStatusAction.setText(label);
        binding.ivTableStatusAction.setImageResource(icon);
        binding.btnTableStatus.setOnClickListener(v -> {
            if (table.status == DiningTable.Status.OCCUPIED) clearTable(false);
            else changeStatus(next, doneMessage);
        });
    }

    /** Waiting orders must be accepted or cancelled first; ones being made only need a confirmation. */
    private void clearTable(boolean confirmed) {
        int waiting = countOrders(OrderTransitions::isWaiting);
        if (waiting > 0) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.table_clear_blocked_title)
                    .setMessage(getString(R.string.table_clear_blocked_message, table.number, waiting))
                    .setNegativeButton(R.string.table_clear_warning_back, null)
                    .setPositiveButton(R.string.table_clear_blocked_orders, (dialog, which) ->
                            ((SellerMainActivity) requireActivity()).openTab(R.id.sellerOrdersFragment))
                    .show();
            return;
        }
        int unfinished = countOrders(OrderTransitions::isUnfinished);
        if (unfinished > 0 && !confirmed) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.table_clear_warning_title)
                    .setMessage(getString(R.string.table_clear_warning_message, table.number, unfinished))
                    .setNegativeButton(R.string.table_clear_warning_back, null)
                    // Checks again: an order may have come in while this was open.
                    .setPositiveButton(R.string.table_clear_warning_confirm, (dialog, which) -> clearTable(true))
                    .show();
            return;
        }
        changeStatus(DiningTable.Status.AVAILABLE, R.string.table_cleared);
    }

    private void changeStatus(DiningTable.Status next, int doneMessage) {
        binding.btnTableStatus.setEnabled(false);
        DiningTable changed = table.withStatus(next);
        Background.run(() -> repositories.tables().save(changed), (saved, error) -> {
            if (binding == null) return;
            binding.btnTableStatus.setEnabled(true);
            if (error != null) {
                showStatus(Background.messageOf(error));
                return;
            }
            table = saved != null ? saved : changed;
            showStatus(getString(doneMessage, table.number));
        });
    }

    private int countOrders(Predicate<OrderStatus> wanted) {
        int count = 0;
        for (Order order : repositories.orders().getShopOrders(table.shopId))
            if (table.hasNumber(order.tableNumber) && wanted.test(order.status)) count++;
        return count;
    }

    private String fileName() {
        return "ban-" + table.number.replaceAll("[^\\p{L}\\p{N}]+", "_") + ".png";
    }

    private void saveQr(@Nullable Uri destination) {
        if (destination == null) return; // The seller closed the file picker.
        try (OutputStream output = requireContext().getContentResolver().openOutputStream(destination)) {
            writeQr(output);
            Toast.makeText(requireContext(), R.string.table_qr_saved, Toast.LENGTH_SHORT).show();
        } catch (IOException exception) {
            Toast.makeText(requireContext(), R.string.table_qr_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void shareQr() {
        File file = new File(new File(requireContext().getCacheDir(), "table_qr"), fileName());
        file.getParentFile().mkdirs();
        try (OutputStream output = new FileOutputStream(file)) {
            writeQr(output);
        } catch (IOException exception) {
            Toast.makeText(requireContext(), R.string.table_qr_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(requireContext(),
                requireContext().getPackageName() + ".files", file);
        Intent send = new Intent(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("", uri)); // Lets the share sheet itself show the picture.
        startActivity(Intent.createChooser(send, getString(R.string.table_qr_share)));
    }

    private void writeQr(@Nullable OutputStream output) throws IOException {
        if (output == null || !qr.compress(Bitmap.CompressFormat.PNG, 100, output))
            throw new IOException("Cannot write the QR image");
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
