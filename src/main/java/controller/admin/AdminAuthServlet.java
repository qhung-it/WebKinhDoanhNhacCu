package controller.admin;

import com.google.gson.JsonObject;
import controller.service.impl.UserServiceImpl;
import controller.service.intf.UserService;
import controller.util.ApiUtil;
import model.Role;
import model.entity.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@WebServlet("/admin/api/auth/*")
public class AdminAuthServlet extends HttpServlet {

    private final UserService userService = new UserServiceImpl();

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if ("PATCH".equalsIgnoreCase(req.getMethod())) {
            doPatch(req, resp);
            return;
        }
        super.service(req, resp);
    }

    /**
     * admin.js gọi khi tải trang để biết đã đăng nhập chưa
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession s = req.getSession(false);
        Object u = (s == null) ? null : s.getAttribute("adminUser");

        if (u == null) {
            ApiUtil.error(resp, 401, "Chưa đăng nhập");
            return;
        }

        ApiUtil.ok(resp, u);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();

        if (path.equals("/login")) {
            JsonObject b = ApiUtil.body(req);
            String email = ApiUtil.str(b, "email");
            String pass = passwordValue(b, "password");

            if (email == null || pass == null) {
                ApiUtil.error(resp, 400, "Nhập email và mật khẩu");
                return;
            }

            User u = userService.dangNhap(email, pass);

            // Cùng một thông báo cho "sai mật khẩu" và "không phải admin" để không lộ thông tin
            if (u == null || u.getRole() != Role.ADMIN) {
                ApiUtil.error(resp, 401, "Sai email hoặc mật khẩu");
                return;
            }

            HttpSession s = req.getSession(false);
            if (s == null) {
                s = req.getSession(true);
            } else {
                req.changeSessionId(); // prevent session fixation while preserving the session CSRF token
            }
            Map<String, Object> info = toSession(u);
            s.setAttribute("adminUser", info);
            ApiUtil.ok(resp, info);

        } else if (path.equals("/logout")) {
            HttpSession s = req.getSession(false);
            if (s != null) {
                s.invalidate();
            }
            ApiUtil.ok(resp, Map.of("ok", true));

        } else {
            ApiUtil.error(resp, 404, "Không tìm thấy");
        }
    }

    protected void doPatch(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession session = req.getSession(false);
        if (session == null || session.getAttribute("adminUser") == null) {
            ApiUtil.error(resp, 401, "Chưa đăng nhập");
            return;
        }

        JsonObject body = ApiUtil.body(req);
        String current = passwordValue(body, "currentPassword");
        String next = passwordValue(body, "newPassword");

        @SuppressWarnings("unchecked")
        Map<String, Object> admin = (Map<String, Object>) session.getAttribute("adminUser");
        if (current == null || !userService.xacThucMatKhau(String.valueOf(admin.get("id")), current)) {
            ApiUtil.error(resp, 400, "Mật khẩu hiện tại không chính xác");
            return;
        }

        if (!userService.matKhauHopLe(next)) {
            ApiUtil.error(resp, 400, "Mật khẩu mới cần ít nhất 8 ký tự");
            return;
        }

        userService.doiMatKhau(String.valueOf(admin.get("id")), next);
        ApiUtil.ok(resp, Map.of("ok", true));
    }

    private Map<String, Object> toSession(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getUserId());
        m.put("name", u.getFullName());
        m.put("email", u.getEmail());
        m.put("role", u.getRole().name().toLowerCase()); // "admin" khớp với ROLES.admin trong admin.js
        return m;
    }

    private String passwordValue(JsonObject body, String key) {
        return body.has(key) && body.get(key).isJsonPrimitive()
                && body.getAsJsonPrimitive(key).isString()
                ? body.get(key).getAsString() : null;
    }
}
