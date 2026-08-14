package com.example.CineBook.service;

import com.example.CineBook.dto.auth.*;
import com.example.CineBook.dto.sysUser.UserInfoResponse;
import com.example.CineBook.dto.sysUser.UserProfileResponse;

import java.util.UUID;

public interface AuthService {
    RegisterResponse register(RegisterRequest request);
    LoginResponse login(LoginRequest request, String device, String ipAddress);
    LoginResponse refreshToken(UUID sessionId, String refreshToken);
    void logout(String accessToken, UUID sessionId);
    UserProfileResponse getCurrentUser();
    void processForgotPassword(ForgotPasswordRequestDTO request);
    void processResetPassword(ResetPasswordRequestDTO request);
}
