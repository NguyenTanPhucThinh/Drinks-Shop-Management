package com.uitdrinkapp.app.ui.auth;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;

import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentLoginBinding;
import com.uitdrinkapp.app.ui.seller.main.SellerMainActivity;
import com.uitdrinkapp.app.utils.Background;

public class LoginFragment extends Fragment {
    private FragmentLoginBinding binding;
    private boolean isSellerMode = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLoginBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AuthRepository auth = RepositoryProvider.get(requireContext()).auth();

        // Role switch listeners
        binding.btnRoleBuyer.setOnClickListener(v -> setSellerMode(false));
        binding.btnRoleSeller.setOnClickListener(v -> setSellerMode(true));
        // Coming back from the register screen rebuilds the view with the buyer tab selected.
        if (isSellerMode) setSellerMode(true);

        binding.btnLogin.setOnClickListener(clicked -> {
            CharSequence emailValue = binding.etLoginEmail.getText();
            CharSequence passwordValue = binding.etLoginPassword.getText();
            String email = emailValue == null ? "" : emailValue.toString().trim();
            String password = passwordValue == null ? "" : passwordValue.toString();

            boolean valid = true;
            if (email.isEmpty()) {
                binding.tilLoginEmail.setError(getString(R.string.vy_error_required));
                valid = false;
            } else {
                binding.tilLoginEmail.setError(null);
            }
            if (password.isEmpty()) {
                binding.tilLoginPassword.setError(getString(R.string.vy_error_required));
                valid = false;
            } else {
                binding.tilLoginPassword.setError(null);
            }
            if (!valid) return;

            User.Role role = isSellerMode ? User.Role.SELLER : User.Role.BUYER;
            Buttons.busy(binding.btnLogin, true);
            Background.run(() -> auth.login(email, password, role), (user, error) -> {
                if (binding == null) return;
                Buttons.busy(binding.btnLogin, false);
                if (error != null) {
                    binding.tilLoginPassword.setError(Background.messageOf(error));
                } else if (user == null) {
                    binding.tilLoginPassword.setError(getString(role == User.Role.SELLER
                            ? R.string.vy_error_login_failed_seller : R.string.vy_error_login_failed_buyer));
                } else {
                    openHome(role);
                }
            });
        });

        View.OnClickListener socialClick = v -> android.widget.Toast
                .makeText(requireContext(), R.string.home_unavailable, android.widget.Toast.LENGTH_SHORT).show();
        binding.btnLoginGoogle.setOnClickListener(v -> {
            User.Role role = isSellerMode ? User.Role.SELLER : User.Role.BUYER;
            GoogleSignIn.start(this, v, role, user -> openHome(role));
        });
        binding.btnLoginWechat.setOnClickListener(socialClick);
        binding.btnLoginFacebook.setOnClickListener(socialClick);

        binding.tvLoginForgot.setOnClickListener(v -> ForgotPasswordDialog.show(this,
                binding.etLoginEmail.getText() == null ? "" : binding.etLoginEmail.getText().toString().trim()));

        binding.tvLoginGoRegister.setOnClickListener(clicked ->
                NavHostFragment.findNavController(this).navigate(R.id.registerFragment));
    }

    private void openHome(User.Role role) {
        if (role == User.Role.SELLER) {
            startActivity(new Intent(requireContext(), SellerMainActivity.class));
            requireActivity().finish();
            return;
        }
        NavHostFragment.findNavController(this).navigate(R.id.homeFragment, null,
                new NavOptions.Builder().setPopUpTo(R.id.loginFragment, true).build());
    }

    private void setSellerMode(boolean seller) {
        this.isSellerMode = seller;
        int colorPrimary = seller ? Color.parseColor("#D94A00") : getResources().getColor(R.color.home_green);

        if (seller) {
            binding.flLoginLogoBg.setBackgroundResource(R.drawable.bg_circle_orange);
            binding.tvLoginSubtitle.setVisibility(View.VISIBLE);
            binding.btnRoleBuyer.setBackgroundResource(android.R.color.transparent);
            binding.btnRoleBuyer.setTextColor(getResources().getColor(R.color.text_secondary));
            binding.btnRoleSeller.setBackgroundResource(R.drawable.bg_role_selected_orange);
            binding.btnRoleSeller.setTextColor(Color.WHITE);
            binding.etLoginEmail.setText("seller@uit.edu.vn");
            binding.etLoginPassword.setText("123456");
            binding.tvLoginHintDemo.setText(R.string.vy_login_hint_seller_demo);
        } else {
            binding.flLoginLogoBg.setBackgroundResource(R.drawable.bg_circle_green);
            binding.tvLoginSubtitle.setVisibility(View.GONE);
            binding.btnRoleBuyer.setBackgroundResource(R.drawable.bg_role_selected_green);
            binding.btnRoleBuyer.setTextColor(Color.WHITE);
            binding.btnRoleSeller.setBackgroundResource(android.R.color.transparent);
            binding.btnRoleSeller.setTextColor(getResources().getColor(R.color.text_secondary));
            binding.etLoginEmail.setText("demo@uit.edu.vn");
            binding.etLoginPassword.setText("123456");
            binding.tvLoginHintDemo.setText(R.string.vy_login_hint_demo);
        }

        binding.btnLogin.setBackgroundTintList(ColorStateList.valueOf(colorPrimary));
        binding.tvLoginGoRegister.setTextColor(colorPrimary);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
