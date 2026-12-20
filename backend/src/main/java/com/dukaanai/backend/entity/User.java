package com.dukaanai.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, unique = true)
    private String email;

    private String phone;

    @Column(nullable = false)
    private String password;

    private String fullName;

    @Column(length = 8)
    private String language;

    @Builder.Default
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean lowStockNotif = true;

    @Builder.Default
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean paymentNotif = true;

    @Builder.Default
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean khataNotif = true;

    @Builder.Default
    private String role = "ROLE_SHOPKEEPER";

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
