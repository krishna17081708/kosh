package com.kosh.auth;

import com.kosh.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts FAILED logins in fixed time windows and refuses further attempts once a limit is reached (429).
 *
 * Two keys, because each alone has a hole:
 * - per IP only: an attacker with many IPs (a botnet) guesses one account freely;
 * - per email only: anyone can lock a real user out by failing on purpose with their email.
 * "email + IP" stops one machine hammering one account without letting it lock the owner out elsewhere; "IP"
 * stops one machine spraying many accounts. Still open (documented): a distributed attack on one email.
 *
 * In memory, per application instance: a restart forgets the counts, and two instances would each allow the limit.
 * A shared store (Redis, or a DB table) fixes that at the cost of a network call per login.
 */
@Component
public class LoginRateLimiter {

    /** Above this many tracked keys, expired windows are swept, so random emails can't grow memory forever. */
    private static final int SWEEP_ABOVE = 10_000;

    private final LoginRateLimitProperties limits;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> failures = new ConcurrentHashMap<>();

    public LoginRateLimiter(LoginRateLimitProperties limits, Clock clock) {
        this.limits = limits;
        this.clock = clock;
    }

    /** Called BEFORE the password check: a refused attempt costs no BCrypt work and reveals nothing. */
    public void checkAllowed(String email, String ip) {
        Instant now = clock.instant();
        if (count(emailKey(email, ip), now) >= limits.perEmailAndIp() || count(ipKey(ip), now) >= limits.perIp()) {
            throw new ApiException("TOO_MANY_ATTEMPTS", HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed login attempts. Try again later.");
        }
    }

    public void recordFailure(String email, String ip) {
        Instant now = clock.instant();
        if (failures.size() > SWEEP_ABOVE) {
            failures.values().removeIf(w -> w.expired(now, limits));
        }
        // compute() is atomic per key: two parallel failures both count (no lost update).
        for (String key : new String[] {emailKey(email, ip), ipKey(ip)}) {
            failures.compute(key, (k, w) -> w == null || w.expired(now, limits) ? new Window(now, 1) : w.plusOne());
        }
    }

    /** A correct password ends the guessing for this account from this IP. The IP counter stays (spraying). */
    public void recordSuccess(String email, String ip) {
        failures.remove(emailKey(email, ip));
    }

    private int count(String key, Instant now) {
        Window w = failures.get(key);
        return w == null || w.expired(now, limits) ? 0 : w.count();
    }

    private static String emailKey(String email, String ip) { return "e:" + email + "|" + ip; }
    private static String ipKey(String ip) { return "ip:" + ip; }

    private record Window(Instant start, int count) {
        Window plusOne() { return new Window(start, count + 1); }
        boolean expired(Instant now, LoginRateLimitProperties l) { return !now.isBefore(start.plus(l.window())); }
    }
}
