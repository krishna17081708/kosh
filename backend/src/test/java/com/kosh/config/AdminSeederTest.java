package com.kosh.config;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.kosh.account.AccountRepository;
import com.kosh.auth.AuthService;
import com.kosh.auth.RegisterRequest;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import com.kosh.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class AdminSeederTest {

    private final String squatter = TestData.uniqueEmail("squatter");
    @Autowired private AdminSeeder seeder;
    @Autowired private UserRepository users;
    @Autowired private AccountRepository accounts;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private AuthService authService;
    @Autowired private Clock clock;

    // Read from .env only to check the stored hash; never printed.
    @Value("${kosh.admin.email}") private String adminEmail;
    @Value("${kosh.admin.password}") private String adminPassword;

    @Test
    void startupCreatedAdminWithHashedPasswordAndNoWalletAndRerunIsHarmless() {
        User admin = users.findByEmail(AuthService.normalizeEmail(adminEmail)).orElseThrow();

        assertEquals(Role.ADMIN, admin.getRole());
        assertTrue(passwordEncoder.matches(adminPassword, admin.getPasswordHash()));
        assertTrue(accounts.findByUserId(admin.getId()).isEmpty(), "admins have no wallet (D15)");

        assertDoesNotThrow(() -> seeder.run(null)); // every restart runs it again: must be idempotent
    }

    @Test
    void refusesToPromoteAnExistingNormalUser() {
        authService.register(new RegisterRequest("Squatter", squatter, "squatter-pass-1"));
        AdminSeeder hijacked = new AdminSeeder(users, passwordEncoder, clock, squatter, "admin-pass-123");

        assertThrows(IllegalStateException.class, () -> hijacked.run(null));
        assertEquals(Role.USER, users.findByEmail(squatter).orElseThrow().getRole());
    }
}
