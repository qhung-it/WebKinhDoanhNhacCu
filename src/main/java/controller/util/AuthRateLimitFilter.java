package controller.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** Process-local auth limits. Use a shared store when running multiple application instances. */
@WebFilter(urlPatterns = {"/user/*", "/api/store/*", "/api/account/*", "/admin/api/auth/*"})
public class AuthRateLimitFilter implements Filter {
    private static final Logger LOGGER = Logger.getLogger(AuthRateLimitFilter.class.getName());

    // Broad enough for shared networks; this is a request-volume limit, not a failed-password limit.
    private static final int LOGIN_IP_LIMIT = 120;
    private static final long LOGIN_IP_WINDOW_MS = 15 * 60 * 1000L;
    private static final int REGISTER_IP_LIMIT = 20;
    private static final long REGISTER_IP_WINDOW_MS = 60 * 60 * 1000L;
    private static final int VERIFY_IP_LIMIT = 10;
    private static final long VERIFY_IP_WINDOW_MS = 15 * 60 * 1000L;

    // Failed logins receive a fixed five-minute cooldown, without progressively longer lockouts.
    private static final int ACCOUNT_FAILURE_LIMIT = 10;
    private static final int ACCOUNT_IP_FAILURE_LIMIT = 5;
    private static final long FAILURE_WINDOW_MS = 15 * 60 * 1000L;
    private static final long FAILURE_COOLDOWN_MS = 5 * 60 * 1000L;
    private static final int MAX_TRACKED_KEYS = 20_000;
    private static final int MAX_JSON_BODY_BYTES = 16 * 1024;

    private final Map<String, Bucket> buckets = new LinkedHashMap<>(256, 0.75f, true);
    private long requestsSinceCleanup;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        if (!"POST".equalsIgnoreCase(httpRequest.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        Endpoint endpoint = match(httpRequest);
        if (endpoint == null) {
            chain.doFilter(request, response);
            return;
        }

        String remoteAddress = httpRequest.getRemoteAddr();
        String ipKey = endpoint.name().toLowerCase(Locale.ROOT) + "-ip:" + remoteAddress;
        int ipLimit = endpoint == Endpoint.LOGIN ? LOGIN_IP_LIMIT
                : endpoint == Endpoint.VERIFY ? VERIFY_IP_LIMIT : REGISTER_IP_LIMIT;
        long ipWindow = endpoint == Endpoint.LOGIN ? LOGIN_IP_WINDOW_MS
                : endpoint == Endpoint.VERIFY ? VERIFY_IP_WINDOW_MS : REGISTER_IP_WINDOW_MS;
        Decision ipDecision = consume(ipKey, ipLimit, ipWindow);
        if (!ipDecision.allowed) {
            reject(httpRequest, httpResponse, endpoint.path, ipDecision);
            return;
        }

        HttpServletRequest requestForChain = httpRequest;
        String normalizedEmail = null;
        if (endpoint == Endpoint.LOGIN) {
            PreparedLogin prepared = prepareLogin(httpRequest);
            if (prepared.tooLarge) {
                httpResponse.setStatus(413);
                httpResponse.setHeader("Cache-Control", "no-store");
                return;
            }
            requestForChain = prepared.request;
            normalizedEmail = prepared.email;

            if (normalizedEmail != null) {
                String emailKey = emailKey(normalizedEmail);
                Decision failureDecision = blocked("failed-account:" + emailKey);
                Decision pairDecision = blocked("failed-pair:" + remoteAddress + ':' + emailKey);
                Decision decision = laterRetry(failureDecision, pairDecision);
                if (decision != null) {
                    reject(httpRequest, httpResponse, endpoint.path, decision);
                    return;
                }
            }
        }

        chain.doFilter(requestForChain, response);

        // Authentication servlets use 401 for bad credentials. Successful login clears failed-attempt counters.
        if (endpoint == Endpoint.LOGIN && normalizedEmail != null) {
            int status = httpResponse.getStatus();
            String emailKey = emailKey(normalizedEmail);
            String accountBucket = "failed-account:" + emailKey;
            String pairBucket = "failed-pair:" + remoteAddress + ':' + emailKey;
            if (status == HttpServletResponse.SC_UNAUTHORIZED) {
                recordFailure(accountBucket, ACCOUNT_FAILURE_LIMIT);
                recordFailure(pairBucket, ACCOUNT_IP_FAILURE_LIMIT);
            } else if (status >= 200 && status < 300) {
                clear(accountBucket);
                clear(pairBucket);
            }
        }
    }

    private Endpoint match(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo() == null ? "" : request.getPathInfo();
        if ("/user".equals(servletPath)) {
            if ("/login".equals(pathInfo)) return Endpoint.LOGIN;
            if ("/register".equals(pathInfo)) return Endpoint.REGISTER;
        } else if ("/api/store".equals(servletPath)) {
            if ("/auth/login".equals(pathInfo)) return Endpoint.LOGIN;
            if ("/auth/register".equals(pathInfo)) return Endpoint.REGISTER;
        } else if ("/api/account/verify".equals(servletPath)) {
            return Endpoint.VERIFY;
        } else if ("/admin/api/auth".equals(servletPath) && "/login".equals(pathInfo)) {
            return Endpoint.LOGIN;
        }
        return null;
    }

    private PreparedLogin prepareLogin(HttpServletRequest request) throws IOException {
        if ("/user".equals(request.getServletPath())) {
            String email = request.getParameter("email");
            return new PreparedLogin(request, normalize(email), false);
        }

        if (request.getContentType() == null
                || !request.getContentType().toLowerCase(Locale.ROOT).contains("application/json")) {
            return new PreparedLogin(request, normalize(request.getParameter("email")), false);
        }

        byte[] body = request.getInputStream().readNBytes(MAX_JSON_BODY_BYTES + 1);
        if (body.length > MAX_JSON_BODY_BYTES) {
            return new PreparedLogin(request, null, true);
        }
        CachedBodyRequest wrapped = new CachedBodyRequest(request, body);
        String email = null;
        try {
            JsonElement root = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            if (root.isJsonObject() && root.getAsJsonObject().has("email")
                    && root.getAsJsonObject().get("email").isJsonPrimitive()
                    && root.getAsJsonObject().get("email").getAsJsonPrimitive().isString()) {
                email = root.getAsJsonObject().get("email").getAsString();
            }
        } catch (RuntimeException ignored) {
            // Let the endpoint return its usual malformed-body response; IP request limits still apply.
        }
        return new PreparedLogin(wrapped, normalize(email), false);
    }

    private Decision consume(String key, int maxRequests, long windowMs) {
        long now = System.currentTimeMillis();
        synchronized (buckets) {
            cleanupIfNeeded(now);
            Bucket bucket = buckets.get(key);
            if (bucket == null || now - bucket.windowStartedAt >= windowMs) {
                bucket = new Bucket(now);
                buckets.put(key, bucket);
                trimToCapacity();
            }
            if (bucket.count < maxRequests) {
                bucket.count++;
                return Decision.allow();
            }
            return Decision.blocked(
                    secondsUntil(bucket.windowStartedAt + windowMs, now),
                    markLogged(bucket));
        }
    }

    private Decision blocked(String key) {
        long now = System.currentTimeMillis();
        synchronized (buckets) {
            cleanupIfNeeded(now);
            Bucket bucket = buckets.get(key);
            if (bucket == null || bucket.blockedUntil <= now) return null;
            return Decision.blocked(secondsUntil(bucket.blockedUntil, now), markLogged(bucket));
        }
    }

    private void recordFailure(String key, int threshold) {
        long now = System.currentTimeMillis();
        synchronized (buckets) {
            cleanupIfNeeded(now);
            Bucket bucket = buckets.get(key);
            if (bucket == null || now - bucket.windowStartedAt >= FAILURE_WINDOW_MS) {
                bucket = new Bucket(now);
                buckets.put(key, bucket);
                trimToCapacity();
            }
            bucket.count++;
            if (bucket.count >= threshold) {
                bucket.blockedUntil = now + FAILURE_COOLDOWN_MS;
                bucket.rejectionLogged = false;
            }
        }
    }

    private void clear(String key) {
        synchronized (buckets) {
            buckets.remove(key);
        }
    }

    private boolean markLogged(Bucket bucket) {
        boolean first = !bucket.rejectionLogged;
        bucket.rejectionLogged = true;
        return first;
    }

    private Decision laterRetry(Decision first, Decision second) {
        if (first == null) return second;
        if (second == null) return first;
        return first.retryAfterSeconds >= second.retryAfterSeconds ? first : second;
    }

    private void reject(HttpServletRequest request, HttpServletResponse response,
                        String endpoint, Decision decision) throws IOException {
        if (decision.firstRejection) {
            LOGGER.warning("Authentication rate limit reached for endpoint " + endpoint);
        }
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(decision.retryAfterSeconds));
        response.setHeader("Cache-Control", "no-store");
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        if ("/user".equals(request.getServletPath())) {
            response.getWriter().write("{\"message\":\"Quá nhiều yêu cầu. Vui lòng thử lại sau.\"}");
        } else {
            response.getWriter().write("{\"error\":\"Quá nhiều yêu cầu. Vui lòng thử lại sau.\"}");
        }
    }

    private void cleanupIfNeeded(long now) {
        if (++requestsSinceCleanup < 256) return;
        Iterator<Bucket> iterator = buckets.values().iterator();
        while (iterator.hasNext()) {
            Bucket bucket = iterator.next();
            if (now - bucket.windowStartedAt >= REGISTER_IP_WINDOW_MS && bucket.blockedUntil <= now) {
                iterator.remove();
            }
        }
        requestsSinceCleanup = 0;
    }

    private void trimToCapacity() {
        while (buckets.size() > MAX_TRACKED_KEYS) {
            buckets.remove(buckets.keySet().iterator().next());
        }
    }

    private String normalize(String email) {
        return email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private String emailKey(String email) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(email.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) result.append(String.format("%02x", value));
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private long secondsUntil(long deadline, long now) {
        return Math.max(1, (deadline - now + 999) / 1000);
    }

    private enum Endpoint {
        LOGIN("login"), REGISTER("register"), VERIFY("verify");
        final String path;
        Endpoint(String path) { this.path = path; }
    }

    private static final class PreparedLogin {
        final HttpServletRequest request;
        final String email;
        final boolean tooLarge;
        PreparedLogin(HttpServletRequest request, String email, boolean tooLarge) {
            this.request = request;
            this.email = email;
            this.tooLarge = tooLarge;
        }
    }

    private static final class Bucket {
        final long windowStartedAt;
        int count;
        long blockedUntil;
        boolean rejectionLogged;
        Bucket(long windowStartedAt) { this.windowStartedAt = windowStartedAt; }
    }

    private static final class Decision {
        final boolean allowed;
        final long retryAfterSeconds;
        final boolean firstRejection;
        private Decision(boolean allowed, long retryAfterSeconds, boolean firstRejection) {
            this.allowed = allowed;
            this.retryAfterSeconds = retryAfterSeconds;
            this.firstRejection = firstRejection;
        }
        static Decision allow() { return new Decision(true, 0, false); }
        static Decision blocked(long retryAfterSeconds, boolean firstRejection) {
            return new Decision(false, retryAfterSeconds, firstRejection);
        }
    }

    private static final class CachedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;
        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }
        @Override
        public BufferedReader getReader() {
            String encoding = getCharacterEncoding() == null ? "UTF-8" : getCharacterEncoding();
            return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(body),
                    java.nio.charset.Charset.forName(encoding)));
        }
        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override public boolean isFinished() { return input.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    if (listener == null) throw new IllegalArgumentException("ReadListener must not be null");
                    try {
                        if (!isFinished()) listener.onDataAvailable();
                        if (isFinished()) listener.onAllDataRead();
                    } catch (IOException exception) {
                        listener.onError(exception);
                    }
                }
                @Override public int read() { return input.read(); }
                @Override public int read(byte[] bytes, int offset, int length) {
                    return input.read(bytes, offset, length);
                }
            };
        }
    }
}
