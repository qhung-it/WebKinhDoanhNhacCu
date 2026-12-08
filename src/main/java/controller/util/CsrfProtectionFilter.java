package controller.util;

import controller.User.CsrfTokenServlet;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Validates synchronizer tokens for state-changing session-backed API requests. */
@WebFilter(urlPatterns = {
        "/user/*", "/api/store/*", "/admin/api/*",
        "/cart/*", "/wishlist/*", "/orders/*", "/reviews/*",
        "/payments/*", "/deposits/*", "/contacts", "/newsletter", "/api/account/*"
})
public class CsrfProtectionFilter implements Filter {
    private static final String TOKEN_HEADER = "X-CSRF-Token";
    private static final String MESSAGE = "Yêu cầu không hợp lệ hoặc phiên bảo mật đã hết hạn. Tải lại trang rồi thử lại.";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        if (!isStateChanging(httpRequest.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession session = httpRequest.getSession(false);
        Object expectedValue = session == null ? null : session.getAttribute(CsrfTokenServlet.SESSION_ATTRIBUTE);
        String supplied = httpRequest.getHeader(TOKEN_HEADER);
        if (!(expectedValue instanceof String expected) || supplied == null || supplied.length() > 128
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {

            httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
            httpResponse.setHeader("Cache-Control", "no-store");
            httpResponse.setCharacterEncoding("UTF-8");
            httpResponse.setContentType("application/json;charset=UTF-8");
            httpResponse.getWriter().write(ApiUtil.GSON.toJson(java.util.Map.of(
                    "error", "CSRF token invalid",
                    "message", MESSAGE
            )));
            
            return;
        }

        chain.doFilter(request, response);
    }

    private boolean isStateChanging(String method) {
        return switch (method.toUpperCase(Locale.ROOT)) {
            case "POST", "PUT", "PATCH", "DELETE" -> true;
            default -> false;
        };
    }
}
