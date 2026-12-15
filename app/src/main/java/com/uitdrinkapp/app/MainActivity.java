package com.uitdrinkapp.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.content.res.ColorStateList;
import androidx.core.content.ContextCompat;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.NavGraph;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.HomeActivityBinding;
import com.uitdrinkapp.app.ui.seller.main.SellerMainActivity;

import androidx.core.view.WindowCompat;

public class MainActivity extends AppCompatActivity {
    private HomeActivityBinding binding;
    private Snackbar messageBar;
    private NavController nav;
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // THÊM MỚI: đã đăng nhập bằng tài khoản người bán thì chuyển thẳng sang màn Seller
        User currentUser = RepositoryProvider.get(this).auth().getCurrentUser();
        if (currentUser != null && currentUser.role == User.Role.SELLER) {
            startActivity(new Intent(this, SellerMainActivity.class));
            finish();
            return;
        }

        EdgeToEdge.enable(this);
        binding = HomeActivityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        boolean isNightMode = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        WindowCompat.getInsetsController(getWindow(), binding.getRoot())
                .setAppearanceLightStatusBars(!isNightMode);
        WindowCompat.getInsetsController(getWindow(), binding.getRoot())
                .setAppearanceLightNavigationBars(!isNightMode);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());
        NavHostFragment host = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
        if (host == null) throw new IllegalStateException("Missing navigation host");
        nav = host.getNavController();

        // Chưa đăng nhập thì mở màn Login, đã đăng nhập thì mở Home
        if (savedInstanceState == null) {
            NavGraph graph = nav.getNavInflater().inflate(R.navigation.nav_graph);
            boolean loggedIn = RepositoryProvider.get(this).auth().isLoggedIn();
            graph.setStartDestination(loggedIn ? R.id.homeFragment : R.id.loginFragment);
            nav.setGraph(graph);
        }

        nav.addOnDestinationChangedListener((controller, destination, arguments) -> {
            int id = destination.getId();

            boolean showBottomNav =
                    id == R.id.homeFragment ||
                            id == R.id.menuFragment ||
                            id == R.id.vouchersFragment ||
                            id == R.id.thien_history ||
                            id == R.id.thien_order_detail ||
                            id == R.id.profileFragment;

            binding.llBottomNav.setVisibility(
                    showBottomNav ? View.VISIBLE : View.GONE
            );

            selectTab(binding.btnNavHome, id == R.id.homeFragment);
            selectTab(binding.btnNavMenu, id == R.id.menuFragment);
            selectTab(binding.btnNavOrder, id == R.id.thien_cart);
            selectTab(binding.btnNavHistory, id == R.id.thien_history || id == R.id.thien_order_detail);
            selectTab(binding.btnNavVouchers, id == R.id.vouchersFragment);
            selectTab(binding.btnNavProfile, id == R.id.profileFragment);
            if (messageBar != null) messageBar.dismiss();
        });

        binding.btnNavHome.setOnClickListener(view -> nav.popBackStack(R.id.homeFragment, false));
        binding.btnNavVouchers.setOnClickListener(view -> openVouchers());
        binding.btnNavProfile.setOnClickListener(view -> openProfile());

        binding.btnNavMenu.setOnClickListener(view -> openMenu());

        binding.btnNavOrder.setOnClickListener(view ->
                nav.navigate(R.id.thien_flow));

        binding.btnNavHistory.setOnClickListener(view -> {
            if (nav.getCurrentDestination() != null
                    && nav.getCurrentDestination().getId() == R.id.thien_order_detail
                    && nav.popBackStack(R.id.thien_history, false)) return;
            if (nav.getCurrentDestination() != null &&
                    nav.getCurrentDestination().getId() == R.id.thien_history) {
                return;
            }

            nav.navigate(R.id.thien_flow);
            nav.navigate(R.id.thien_history, null,
                    new NavOptions.Builder()
                            .setPopUpTo(R.id.thien_cart, true)
                            .build());
        });

        // Also fires when the app comes back to the front, so a table cleared meanwhile is noticed.
        RepositoryProvider.get(this).tables().changes().observe(this, changed -> {
            if (RepositoryProvider.get(this).sessions().endIfTableCleared()) leaveClearedTable();
        });
    }

    private void leaveClearedTable() {
        nav.navigate(R.id.homeFragment, null,
                new NavOptions.Builder().setPopUpTo(R.id.homeFragment, true).build());
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.table_session_ended_title)
                .setMessage(R.string.table_session_ended_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    public void openVouchers() {
        if (nav.getCurrentDestination() == null) return;

        if (nav.getCurrentDestination().getId() != R.id.vouchersFragment) {
            nav.navigate(R.id.vouchersFragment);
        }
    }
    public void openMenu() {
        if (nav.getCurrentDestination() == null) return;

        if (nav.getCurrentDestination().getId() != R.id.menuFragment) {
            nav.navigate(R.id.menuFragment);
        }
    }
    public void openProfile() {
        if (nav.getCurrentDestination() == null) return;

        if (nav.getCurrentDestination().getId() != R.id.profileFragment) {
            nav.navigate(R.id.profileFragment);
        }
    }

    private void selectTab(ViewGroup tab, boolean selected) {
        tab.setSelected(selected);
        int color = ContextCompat.getColor(this, selected ? R.color.home_green : R.color.home_muted);
        ((ImageView) tab.getChildAt(0)).setImageTintList(ColorStateList.valueOf(color));
        ((TextView) tab.getChildAt(1)).setTextColor(color);
    }
    public void showMessage(int message) {
        if (messageBar == null) messageBar = Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_SHORT);
        messageBar.setText(message);
        messageBar.setAnchorView(binding.llBottomNav.getVisibility() == View.VISIBLE ? binding.llBottomNav : null);
        messageBar.show();
    }
}