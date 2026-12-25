package com.kosh.auth;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.kosh.account.Account;
import com.kosh.account.AccountRepository;
import com.kosh.account.AccountType;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import com.kosh.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full HTTP → controller → service → MySQL path. @Transactional rolls back after each test;
 * MockMvc runs on the test's thread, so the service joins the test transaction and nothing is kept.
 */
@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RegisterTest {

    private final String email = TestData.uniqueEmail("asha"); // new instance per test method → new email
    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository users;
    @Autowired private AccountRepository accounts;
    @Autowired private PasswordEncoder passwordEncoder;

    private static String body(String name, String email, String password) {
        return """
                {"fullName":"%s","email":"%s","password":"%s"}""".formatted(name, email, password);
    }

    @Test
    void registerStoresHashNotPasswordAndCreatesEmptyWallet() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body("Asha Rao", "  " + email.toUpperCase() + " ", "correct-horse-42")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User saved = users.findByEmail(email).orElseThrow();
        assertNotEquals("correct-horse-42", saved.getPasswordHash());
        assertTrue(passwordEncoder.matches("correct-horse-42", saved.getPasswordHash()));
        assertEquals(Role.USER, saved.getRole());

        Account wallet = accounts.findByUserId(saved.getId()).orElseThrow();
        assertEquals(AccountType.USER_WALLET, wallet.getType());
        assertEquals(0, wallet.getBalance().compareTo(new BigDecimal("0.00")));
    }

    @Test
    void duplicateEmailIgnoringCaseIs409() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body("Asha Rao", email, "correct-horse-42")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body("Someone Else", email.toUpperCase(), "another-pass-99")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

    @Test
    void invalidInputIs400WithErrorBody() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body("", "not-an-email", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }
}
