package com.dukaanai.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class AuthDtos {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class LoginRequest {
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        private String email;

        @NotBlank(message = "Password is required")
        private String password;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RegisterRequest {
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        private String email;

        @NotBlank(message = "Password is required")
        private String password;

        @NotBlank(message = "Full name is required")
        private String fullName;

        private String phone;

        @NotBlank(message = "Shop name is required")
        private String shopName;

        private String shopAddress;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AuthResponse {
        private String token;
        @Builder.Default
        private String tokenType = "Bearer";
        private String userId;
        private String email;
        private String fullName;
        private String shopId;
        private String shopName;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UserDto {
        private String id;
        private String email;
        private String fullName;
        private String phone;
        private String shopId;
        private String shopName;
        private String language;
        private boolean lowStockNotif;
        private boolean paymentNotif;
        private boolean khataNotif;
    }

    public record SettingsRequest(
            @NotBlank @Size(max = 255) String fullName,
            @NotBlank @Size(max = 255) String shopName,
            @NotNull @Pattern(regexp = "en|hi|te|kn|ta|ml|mr|bn|gu|pa|or") String language,
            @NotNull Boolean lowStockNotif,
            @NotNull Boolean paymentNotif,
            @NotNull Boolean khataNotif) {}
}
