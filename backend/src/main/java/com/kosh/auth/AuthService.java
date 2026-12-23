package com.kosh.auth;

import com.kosh.account.Account;
import com.kosh.account.AccountRepository;
import com.kosh.common.ApiException;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository users;
    private final AccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AuthService(UserRepository users, AccountRepository accounts, PasswordEncoder passwordEncoder, Clock clock) {
        this.users = users;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /**
     * Creates the user AND their wallet in one database transaction: either both rows exist or neither.
     * A user without a wallet could log in but never send or receive money (a broken account).
     */
    @Transactional
    public User register(RegisterRequest request) {
        String email = request.email(); // already normalized by RegisterRequest
        // @Size counts characters; BCrypt limits bytes. "é" is 2 bytes in UTF-8, so check bytes too.
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException("VALIDATION_FAILED", HttpStatus.BAD_REQUEST, "password: too long");
        }
        // Friendly check for the common case...
        if (users.existsByEmail(email)) {
            throw emailTaken();
        }

        Instant now = clock.instant();
        User user = new User(request.fullName(), email, passwordEncoder.encode(request.password()), Role.USER, now);
        try {
            // ...and the UNIQUE constraint for the race: two requests can both pass existsByEmail.
            // saveAndFlush sends the INSERT now, so a duplicate fails here, inside our try.
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw emailTaken();
        }
        accounts.save(Account.walletFor(user.getId(), now));
        return user;
    }

    /** One email = one account, regardless of case or stray spaces. */
    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static ApiException emailTaken() {
        return new ApiException("EMAIL_TAKEN", HttpStatus.CONFLICT, "An account with this email already exists");
    }
}
