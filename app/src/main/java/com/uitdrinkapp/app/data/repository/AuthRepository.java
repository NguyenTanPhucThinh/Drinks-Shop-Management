package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.User;

public interface AuthRepository {
    /** An account has one role; the same email can have a buyer and a seller account. Null when not found. */
    User login(String email, String password, User.Role role);
    /** False when this email already has an account with this role. */
    boolean register(String fullName, String email, String phone, String password, User.Role role);
    boolean isLoggedIn();
    User getCurrentUser();
    User findById(String id);                    // null nếu không có
    User updateProfile(String fullName, String phone);
    /** Replaces the signed-in profile's picture with one copied into the app (file://). May use the network. */
    User updateAvatar(String image);
    void logout();
}
