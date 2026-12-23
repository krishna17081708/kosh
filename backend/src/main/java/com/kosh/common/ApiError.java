package com.kosh.common;

import java.time.Instant;

/** The one error body shape for the whole API (PLAN §9): {code, message, timestamp}. */
public record ApiError(String code, String message, Instant timestamp) {
}
