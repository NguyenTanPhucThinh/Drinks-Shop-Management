package com.uitdrinkapp.app.ui.customer.order;

import android.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;

/** Ordering needs a table. */
public final class TableGate {
    private TableGate() { }

    /** When no table has been joined, offers the scanner and returns false. */
    public static boolean passes(Fragment fragment) {
        ShopSession session = RepositoryProvider.get(fragment.requireContext()).sessions().getSession();
        if (session != null && !session.getTableNumber().trim().isEmpty()) return true;
        new AlertDialog.Builder(fragment.requireContext())
                .setTitle(R.string.thien_table_required_title)
                .setMessage(R.string.thien_table_required_message)
                .setNegativeButton(R.string.thien_close, null)
                .setPositiveButton(R.string.thien_table_required_scan, (dialog, which) ->
                        NavHostFragment.findNavController(fragment).navigate(R.id.joinShopFragment))
                .show();
        return false;
    }
}
