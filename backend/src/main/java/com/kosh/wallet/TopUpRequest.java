package com.kosh.wallet;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Bean Validation covers the fixed rules (D16): at least ₹1, at most 2 decimals. 10.005 is REJECTED, never
 * rounded. Jackson reads a JSON number into BigDecimal from its text, so no double rounding happens on the way.
 * The configurable limits (₹50,000 / ₹1,00,000 a day) are checked in TopUpService.
 */
public record TopUpRequest(
        @NotNull @DecimalMin("1.00") @Digits(integer = 17, fraction = 2) BigDecimal amount) {
}
