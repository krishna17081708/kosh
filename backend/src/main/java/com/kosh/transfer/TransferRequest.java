package com.kosh.transfer;

import com.kosh.auth.AuthService;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Amount rules as for top-up (D16): at least ₹1, at most 2 decimals, rejected never rounded. */
public record TransferRequest(
        @NotBlank @Email @Size(max = 255) String recipientEmail,
        @NotNull @DecimalMin("1.00") @Digits(integer = 17, fraction = 2) BigDecimal amount,
        @Size(max = 140) String note) {

    /** Runs before validation: normalise the email; a blank note becomes "no note". */
    public TransferRequest {
        recipientEmail = recipientEmail == null ? null : AuthService.normalizeEmail(recipientEmail);
        note = note == null || note.isBlank() ? null : note.trim();
    }
}
