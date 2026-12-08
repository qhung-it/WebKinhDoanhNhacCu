package controller.service.impl;

import controller.service.intf.UserService;
import controller.util.AccountInputValidation;
import controller.util.EmailVerificationTokens;
import controller.util.PasswordHashService;
import controller.util.PasswordPolicy;
import model.Role;
import model.dao.impl.CustomerRankDAOImpl;
import model.dao.impl.UserDAOImpl;
import model.dao.intf.CustomerRankDAO;
import model.dao.intf.UserDAO;
import model.entity.CustomerRank;
import model.entity.User;

import java.time.Instant;
import java.util.List;

public class UserServiceImpl implements UserService {

    private final UserDAO userDAO;
    private final CustomerRankDAO customerRankDAO;

    public UserServiceImpl() {
        this.userDAO = new UserDAOImpl();
        this.customerRankDAO = new CustomerRankDAOImpl();
    }

    @Override
    public boolean dangKy(User user) {
        if (user == null || !matKhauHopLe(user.getPassword())
                || !hoTenHopLe(user.getFullName()) || !emailHopLe(user.getEmail())) {
            return false;
        }
        user.setEmail(AccountInputValidation.normalizeEmail(user.getEmail()));
        user.setPassword(PasswordHashService.hash(user.getPassword()));
        return userDAO.save(user);
    }

    @Override
    public boolean dangKyChoXacMinh(User user, String tokenHash, Instant expiresAt) {
        if (user == null || tokenHash == null || expiresAt == null) return false;
        user.setEmailVerified(false);
        user.setPendingEmail(null);
        user.setEmailVerificationTokenHash(tokenHash);
        user.setEmailVerificationExpiresAt(expiresAt);
        return dangKy(user);
    }

    @Override
    public boolean yeuCauDoiEmail(String userId, String email, String tokenHash, Instant expiresAt) {
        if (!emailHopLe(email) || tokenHash == null || expiresAt == null) return false;
        User user = userDAO.findById(userId);
        if (user == null) return false;

        String normalizedEmail = AccountInputValidation.normalizeEmail(email);
        if (normalizedEmail.equalsIgnoreCase(user.getEmail())
                || userDAO.existsByEmailExceptUser(normalizedEmail, userId)) return false;
        User pendingOwner = userDAO.findByPendingEmail(normalizedEmail);
        if (pendingOwner != null && !userId.equals(pendingOwner.getUserId())) return false;

        user.setPendingEmail(normalizedEmail);
        user.setEmailVerificationTokenHash(tokenHash);
        user.setEmailVerificationExpiresAt(expiresAt);
        return userDAO.update(user);
    }

    @Override
    public User xacNhanEmail(String rawToken) {
        if (rawToken == null || !rawToken.matches("[0-9]{6}")) return null;
        User user = userDAO.findByEmailVerificationTokenHash(EmailVerificationTokens.hash(rawToken));
        if (user == null || user.getEmailVerificationExpiresAt() == null
                || !user.getEmailVerificationExpiresAt().isAfter(Instant.now())) return null;

        if (user.getPendingEmail() != null && !user.getPendingEmail().isBlank()) {
            if (userDAO.existsByEmailExceptUser(user.getPendingEmail(), user.getUserId())) return null;
            user.setEmail(user.getPendingEmail());
            user.setPendingEmail(null);
        }
        user.setEmailVerified(true);
        user.setEmailVerificationTokenHash(null);
        user.setEmailVerificationExpiresAt(null);
        return userDAO.update(user) ? user : null;
    }

    @Override
    public boolean matKhauHopLe(String password) {
        return PasswordPolicy.isValid(password);
    }

    @Override
    public boolean hoTenHopLe(String fullName) {
        return AccountInputValidation.isValidFullName(fullName);
    }

    @Override
    public boolean emailHopLe(String email) {
        return AccountInputValidation.isValidEmail(email);
    }

    @Override
    public User dangNhap(String email, String password) {
        User user = userDAO.findByEmail(email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT));

        if (user == null || password == null || password.length() > 128) {
            return null;
        }

        String storedPassword = user.getPassword();
        boolean valid = PasswordHashService.isHash(storedPassword)
                ? PasswordHashService.verify(storedPassword, password)
                : storedPassword != null && storedPassword.equals(password);
        if (!valid || !user.isEmailVerified()) {
            return null;
        }

        // Upgrade legacy plaintext credentials on the first successful login.
        if (!PasswordHashService.isHash(storedPassword)) {
            user.setPassword(PasswordHashService.hash(password));
            if (!userDAO.update(user)) {
                return null;
            }
        }

        return user;
    }

    @Override
    public boolean emailDaTonTai(String email) {
        return userDAO.existsByEmail(email) || userDAO.existsByPendingEmail(email);
    }

    @Override
    public boolean xacThucMatKhau(String userId, String password) {
        User user = userDAO.findById(userId);
        if (user == null || password == null || password.length() > 128) {
            return false;
        }

        String storedPassword = user.getPassword();
        boolean valid = PasswordHashService.isHash(storedPassword)
                ? PasswordHashService.verify(storedPassword, password)
                : storedPassword != null && storedPassword.equals(password);

        if (valid && !PasswordHashService.isHash(storedPassword)) {
            user.setPassword(PasswordHashService.hash(password));
            return userDAO.update(user);
        }

        return valid;
    }

    @Override
    public void dangXuat() {
        // Xử lý đăng xuất sẽ được thực hiện ở Controller/Session
    }

    @Override
    public boolean suaThongTin(User user) {
        if (user == null || !hoTenHopLe(user.getFullName()) || !emailHopLe(user.getEmail())) return false;
        user.setFullName(user.getFullName().trim());
        user.setEmail(AccountInputValidation.normalizeEmail(user.getEmail()));
        return userDAO.update(user);
    }

    @Override
    public void doiMatKhau(String userId, String matKhauMoi) {
        if (!matKhauHopLe(matKhauMoi)) {
            throw new IllegalArgumentException("Mật khẩu mới phải có tối thiểu 8 ký tự");
        }
        User user = userDAO.findById(userId);

        if (user == null) {
            return;
        }

        user.setPassword(PasswordHashService.hash(matKhauMoi));
        userDAO.update(user);
    }

    @Override
    public void xoaUser(String userId) {
        userDAO.delete(userId);
    }

    @Override
    public User timUser(String userId) {
        return userDAO.findById(userId);
    }

    @Override
    public List<User> getDanhSachUser() {
        return userDAO.findAll();
    }

    @Override
    public List<User> getUserTheoRole(Role role) {
        return userDAO.findByRole(role);
    }

    @Override
    public void capNhatHangKhachHang(String userId, String rankId) {

        if (userId == null || userId.trim().isEmpty()) {
            return;
        }

        if (rankId == null || rankId.trim().isEmpty()) {
            return;
        }

        User user = userDAO.findById(userId);

        if (user == null) {
            return;
        }

        CustomerRank customerRank = customerRankDAO.findById(rankId);

        if (customerRank == null) {
            return;
        }

        user.setCustomerRank(customerRank);

        userDAO.update(user);
    }

    @Override
    public List<User> getLichSuMuaHang(String userId) {
        return userDAO.findByOrderHistory(userId);
    }
}
