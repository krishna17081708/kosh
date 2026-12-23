package com.kosh.config;

import com.kosh.auth.AuthService;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;

/**
 * Creates the admin account on startup from ADMIN_EMAIL / ADMIN_PASSWORD (PLAN §10).
 * Why not a Flyway migration? The password must be BCrypt-hashed from a secret that differs per
 * environment; a migration would put a fixed hash (or the secret) into Git forever.
 *
 * Runs after the context is fully started (ApplicationRunner), on every startup, so it must be idempotent.
 * The admin gets NO wallet (D15): an admin who also holds money could approve their own held transfers.
 */
@Component
public class AdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String email;
    private final String password;

    public AdminSeeder(UserRepository users, PasswordEncoder passwordEncoder, Clock clock,
                       @Value("${kosh.admin.email}") String email,
                       @Value("${kosh.admin.password}") String password) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.email = AuthService.normalizeEmail(email);
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Optional<User> existing = users.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != Role.ADMIN) {
                // Someone registered the admin email as a normal user first. Promoting them would hand
                // admin rights to whoever chose THAT account's password. Refuse to start instead.
                throw new IllegalStateException("ADMIN_EMAIL belongs to a non-admin user. Refusing to promote it.");
            }
            // Already seeded. We do not reset the password: changing ADMIN_PASSWORD later has no effect
            // on an existing admin (accepted; documented in .env.example).
            return;
        }
        int bytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (password.isBlank() || bytes < 8 || bytes > 72) {
            throw new IllegalStateException("ADMIN_PASSWORD must be 8 to 72 bytes.");
        }
        users.save(new User("Kosh Admin", email, passwordEncoder.encode(password), Role.ADMIN, clock.instant()));
        log.info("Admin account created (no wallet)."); // never log the email or password
    }
}
