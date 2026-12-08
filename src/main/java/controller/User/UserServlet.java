package controller.User;

import controller.service.impl.AccountEmailNotificationService;
import controller.service.impl.OrderServiceImpl;
import controller.service.impl.UserServiceImpl;
import controller.util.UserSessionUtil;
import controller.util.EmailVerificationTokens;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import model.entity.Order;
import model.entity.Deposit;
import model.entity.User;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@WebServlet("/user/*")
public class UserServlet extends jakarta.servlet.http.HttpServlet {

    private static final com.google.gson.Gson JSON = new com.google.gson.Gson();
    private final UserServiceImpl service = new UserServiceImpl();
    private final OrderServiceImpl orders = new OrderServiceImpl();
    private final AccountEmailNotificationService accountEmailService = new AccountEmailNotificationService();

    protected void send(jakarta.servlet.http.HttpServletResponse response, int status, Object body)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        JSON.toJson(body, response.getWriter());
    }

    protected model.entity.User currentUser(jakarta.servlet.http.HttpServletRequest request) {
        return UserSessionUtil.currentUser(request);
    }

    protected String required(jakarta.servlet.http.HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    protected void unauthorized(jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        send(response, jakarta.servlet.http.HttpServletResponse.SC_UNAUTHORIZED,
                new ApiMessage("Please log in"));
    }

    protected static final class ApiMessage {
        public final String message;
        ApiMessage(String message) { this.message = message; }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        request.setCharacterEncoding("UTF-8");
        User user = currentUser(request);
        if (user == null) {
            unauthorized(response);
            return;
        }

        String path = request.getPathInfo();
        if ("/profile".equals(path)) {
            send(response, HttpServletResponse.SC_OK, profile(user));
            return;
        }
        if ("/orders".equals(path)) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Order order : orders.getDonHangTheoUser(user.getUserId())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("orderId", order.getOrderId());
                row.put("orderDate", order.getOrderDate() == null ? null : order.getOrderDate().toString());
                row.put("status", order.getOrderStatus());
                row.put("totalAmount", order.getTotalAmount());
                Deposit deposit = order.getDeposit();
                java.math.BigDecimal depositAmount = deposit == null || deposit.getAmount() == null
                        ? java.math.BigDecimal.ZERO : deposit.getAmount();
                row.put("depositAmount", depositAmount);
                row.put("depositStatus", deposit == null || deposit.getDepositStatus() == null
                        ? null : deposit.getDepositStatus().name());
                row.put("remainingAmount", order.getTotalAmount().subtract(depositAmount).max(java.math.BigDecimal.ZERO));
                result.add(row);
            }
            send(response, HttpServletResponse.SC_OK, result);
            return;
        }
        send(response, HttpServletResponse.SC_NOT_FOUND,
                new ApiMessage("Không tìm thấy chức năng"));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        request.setCharacterEncoding("UTF-8");
        String path = request.getPathInfo();
        if ("/register".equals(path)) {
            register(request, response);
            return;
        }
        if ("/login".equals(path)) {
            login(request, response);
            return;
        }

        User user = currentUser(request);
        if (user == null) {
            unauthorized(response);
            return;
        }
        if ("/logout".equals(path)) {
            request.getSession(false).invalidate();
            send(response, HttpServletResponse.SC_OK, new ApiMessage("Đã đăng xuất"));
            return;
        }
        if ("/profile".equals(path)) {
            updateProfile(request, response, user);
            return;
        }
        if ("/password".equals(path)) {
            changePassword(request, response, user);
            return;
        }
        send(response, HttpServletResponse.SC_NOT_FOUND,
                new ApiMessage("Không tìm thấy chức năng"));
    }

    private void register(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String name = required(request, "fullName");
        String email = required(request, "email");
        String password = request.getParameter("password");
        String phone = required(request, "phone");
        String address = request.getParameter("address");

        if (!service.hoTenHopLe(name) || !service.emailHopLe(email) || !service.matKhauHopLe(password)
                || phone == null || phone.length() > 40 || (address != null && address.length() > 1000)) {
            send(response, HttpServletResponse.SC_BAD_REQUEST,
                    new ApiMessage("Thông tin đăng ký không hợp lệ; mật khẩu tối thiểu 8 ký tự"));
            return;
        }

        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName(name);
        String normalizedEmail = email.trim().toLowerCase(java.util.Locale.ROOT);
        user.setEmail(normalizedEmail);
        user.setPassword(password);
        user.setPhone(phone);
        user.setAddress(address);

        try {
            if (service.emailDaTonTai(normalizedEmail)) {
                send(response, HttpServletResponse.SC_CONFLICT,
                        new ApiMessage("Email đã được sử dụng"));
                return;
            }

            String rawToken = EmailVerificationTokens.generate();

            if (!service.dangKyChoXacMinh(user, EmailVerificationTokens.hash(rawToken),
                    EmailVerificationTokens.expiresAt())) {
                if (service.emailDaTonTai(normalizedEmail)) {
                    send(response, HttpServletResponse.SC_CONFLICT,
                            new ApiMessage("Email đã được sử dụng"));
                    return;
                }
                send(response, HttpServletResponse.SC_CONFLICT,
                        new ApiMessage("Không thể tạo tài khoản"));
                return;
            }

            boolean verificationSent = accountEmailService.sendVerificationCode(user, rawToken, false);

            if (!verificationSent) {
                service.xoaUser(user.getUserId());
                send(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        new ApiMessage("Không gửi được mã xác nhận. Kiểm tra cấu hình email rồi thử đăng ký lại."));
                return;
            }
            
            send(response, HttpServletResponse.SC_ACCEPTED,
                    new ApiMessage("Mã xác nhận đã được gửi đến email."));
        } catch (RuntimeException exception) {
            send(response, HttpServletResponse.SC_CONFLICT,
                    new ApiMessage("Email đã được sử dụng hoặc dữ liệu không hợp lệ"));
        }
    }

    private void login(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        User user = service.dangNhap(
                required(request, "email"), request.getParameter("password"));
        if (user == null) {
            send(response, HttpServletResponse.SC_UNAUTHORIZED,
                    new ApiMessage("Thông tin đăng nhập không đúng"));
            return;
        }
        establishUserSession(request, user.getUserId());
        accountEmailService.sendLoginNotification(user);
        send(response, HttpServletResponse.SC_OK, profile(user));
    }

    private void updateProfile(HttpServletRequest request, HttpServletResponse response,
                               User user) throws IOException {
        String name = required(request, "fullName");
        String email = required(request, "email");
        String phone = required(request, "phone");
        String address = request.getParameter("address");
        if (!service.hoTenHopLe(name) || !service.emailHopLe(email) || phone == null || phone.length() > 40
                || (address != null && address.length() > 1000)) {
            send(response, HttpServletResponse.SC_BAD_REQUEST,
                    new ApiMessage("Thiếu thông tin hồ sơ"));
            return;
        }

        String normalizedEmail = email.trim().toLowerCase(java.util.Locale.ROOT);
        boolean emailChanged = !normalizedEmail.equalsIgnoreCase(user.getEmail());
        user.setFullName(name.trim());
        user.setPhone(phone);
        user.setAddress(address);
        if (emailChanged) {
            if (!service.suaThongTin(user)) {
                send(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, new ApiMessage("Không thể cập nhật hồ sơ"));
                return;
            }
            String rawToken = EmailVerificationTokens.generate();
            if (!service.yeuCauDoiEmail(user.getUserId(), normalizedEmail,
                    EmailVerificationTokens.hash(rawToken), EmailVerificationTokens.expiresAt())) {
                send(response, HttpServletResponse.SC_CONFLICT, new ApiMessage("Email đã được sử dụng hoặc không hợp lệ"));
                return;
            }
            User recipient = new User();
            recipient.setEmail(normalizedEmail);
            recipient.setFullName(user.getFullName());
            boolean sent = accountEmailService.sendVerificationCode(recipient, rawToken, true);
            send(response, sent ? HttpServletResponse.SC_ACCEPTED : HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    new ApiMessage("Yêu cầu đổi email đã lưu; email hiện tại được giữ nguyên đến khi xác nhận."));
            return;
        }
        user.setEmail(normalizedEmail);
        if (!service.suaThongTin(user)) {
            send(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    new ApiMessage("Không thể cập nhật hồ sơ"));
            return;
        }
        request.getSession().setAttribute("user", user.getUserId());
        send(response, HttpServletResponse.SC_OK, profile(user));
    }

    private void changePassword(HttpServletRequest request, HttpServletResponse response,
                               User user) throws IOException {
        String oldPassword = request.getParameter("oldPassword");
        String newPassword = request.getParameter("newPassword");
        if (oldPassword == null || newPassword == null
                || !service.xacThucMatKhau(user.getUserId(), oldPassword)
                || !service.matKhauHopLe(newPassword)) {
            send(response, HttpServletResponse.SC_BAD_REQUEST,
                    new ApiMessage("Mật khẩu hiện tại không đúng hoặc mật khẩu mới chưa hợp lệ"));
            return;
        }

        service.doiMatKhau(user.getUserId(), newPassword);
        request.getSession().setAttribute("user", user.getUserId());
        send(response, HttpServletResponse.SC_OK,
                new ApiMessage("Đổi mật khẩu thành công"));
    }

    private void establishUserSession(HttpServletRequest request, String userId) {
        jakarta.servlet.http.HttpSession session = request.getSession(false);
        if (session == null) {
            session = request.getSession(true);
        } else {
            request.changeSessionId();
        }
        session.setAttribute("user", userId);
    }

    private Map<String, Object> profile(User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userId", user.getUserId());
        result.put("fullName", user.getFullName());
        result.put("email", user.getEmail());
        result.put("phone", user.getPhone());
        result.put("address", user.getAddress());
        return result;
    }
}

