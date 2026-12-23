package com.uitdrinkapp.app.ui.auth;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.textfield.TextInputEditText;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentRegisterBinding;
import com.uitdrinkapp.app.ui.seller.main.SellerMainActivity;
import com.uitdrinkapp.app.utils.Background;

public class RegisterFragment extends Fragment {
    private FragmentRegisterBinding binding;
    private User.Role selectedRole = User.Role.BUYER;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRegisterBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AuthRepository auth = RepositoryProvider.get(requireContext()).auth();

        binding.btnRegisterRoleBuyer.setOnClickListener(v -> setRegisterRole(User.Role.BUYER));
        binding.btnRegisterRoleSeller.setOnClickListener(v -> setRegisterRole(User.Role.SELLER));
        setRegisterRole(selectedRole);

        binding.btnRegister.setOnClickListener(clicked -> {
            String email = read(binding.etRegisterEmail);
            String phone = read(binding.etRegisterPhone);
            String username = read(binding.etRegisterUsername);
            CharSequence passwordValue = binding.etRegisterPassword.getText();
            CharSequence confirmValue = binding.etRegisterConfirm.getText();
            String password = passwordValue == null ? "" : passwordValue.toString();
            String confirm = confirmValue == null ? "" : confirmValue.toString();

            boolean valid = true;

            boolean emailOk = !email.isEmpty() && email.contains("@");
            binding.tilRegisterEmail.setError(email.isEmpty() ? getString(R.string.vy_error_required)
                    : (email.contains("@") ? null : getString(R.string.vy_error_email)));
            valid &= emailOk;

            boolean phoneOk = !phone.isEmpty();
            binding.tilRegisterPhone.setError(phoneOk ? null : getString(R.string.vy_error_required));
            valid &= phoneOk;

            boolean userOk = !username.isEmpty();
            binding.tilRegisterUsername.setError(userOk ? null : getString(R.string.vy_error_required));
            valid &= userOk;

            boolean passOk = password.length() >= 6;
            binding.tilRegisterPassword.setError(passOk ? null : getString(R.string.vy_error_password_short));
            valid &= passOk;

            boolean sameOk = password.equals(confirm);
            binding.tilRegisterConfirm.setError(sameOk ? null : getString(R.string.vy_error_password_mismatch));
            valid &= sameOk;

            if (!valid) return;

            String fullName = username.isEmpty() ? email : username;
            User.Role role = selectedRole;

            Buttons.busy(binding.btnRegister, true);
            Background.run(() -> auth.register(fullName, email, phone, password, role), (created, error) -> {
                if (binding == null) return;
                Buttons.busy(binding.btnRegister, false);
                if (error != null) {
                    binding.tilRegisterEmail.setError(Background.messageOf(error));
                } else if (!Boolean.TRUE.equals(created)) {
                    binding.tilRegisterEmail.setError(getString(role == User.Role.SELLER
                            ? R.string.vy_error_email_exists_seller : R.string.vy_error_email_exists_buyer));
                } else if (role == User.Role.SELLER) {
                    startActivity(new Intent(requireContext(), SellerMainActivity.class));
                    requireActivity().finish();
                } else {
                    NavHostFragment.findNavController(this).navigate(R.id.homeFragment, null,
                            new NavOptions.Builder().setPopUpTo(R.id.loginFragment, true).build());
                }
            });
        });

        View.OnClickListener socialClickListener = v ->
                Toast.makeText(requireContext(), R.string.home_unavailable, Toast.LENGTH_SHORT).show();

        binding.btnSocialGoogle.setOnClickListener(v -> {
            User.Role role = selectedRole;
            GoogleSignIn.start(this, v, role, user -> {
                if (role == User.Role.SELLER) {
                    startActivity(new Intent(requireContext(), SellerMainActivity.class));
                    requireActivity().finish();
                } else {
                    NavHostFragment.findNavController(this).navigate(R.id.homeFragment, null,
                            new NavOptions.Builder().setPopUpTo(R.id.loginFragment, true).build());
                }
            });
        });
        binding.btnSocialWechat.setOnClickListener(socialClickListener);
        binding.btnSocialFacebook.setOnClickListener(socialClickListener);

        binding.tvRegisterGoLogin.setOnClickListener(clicked ->
                NavHostFragment.findNavController(this).popBackStack());
    }

    private void setRegisterRole(User.Role role) {
        selectedRole = role;
        boolean seller = role == User.Role.SELLER;
        if (seller) {
            binding.btnRegisterRoleBuyer.setBackgroundResource(android.R.color.transparent);
            binding.btnRegisterRoleBuyer.setTextColor(getResources().getColor(R.color.text_secondary));
            binding.btnRegisterRoleSeller.setBackgroundResource(R.drawable.bg_role_selected_orange);
            binding.btnRegisterRoleSeller.setTextColor(Color.WHITE);
            binding.btnRegister.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#D94A00")));
        } else {
            binding.btnRegisterRoleBuyer.setBackgroundResource(R.drawable.bg_role_selected_green);
            binding.btnRegisterRoleBuyer.setTextColor(Color.WHITE);
            binding.btnRegisterRoleSeller.setBackgroundResource(android.R.color.transparent);
            binding.btnRegisterRoleSeller.setTextColor(getResources().getColor(R.color.text_secondary));
            binding.btnRegister.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(R.color.home_green)));
        }
    }

    private static String read(TextInputEditText field) {
        CharSequence value = field.getText();
        return value == null ? "" : value.toString().trim();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
