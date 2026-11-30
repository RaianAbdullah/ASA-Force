package com.asa.workforce.auth.service;

import com.asa.workforce.audit.AuditService;
import com.asa.workforce.auth.dto.*;
import com.asa.workforce.entity.Department;
import com.asa.workforce.entity.Employee;
import com.asa.workforce.entity.Employee.Status;
import com.asa.workforce.entity.PasswordResetToken;
import com.asa.workforce.entity.RefreshTokenSession;
import com.asa.workforce.notification.PushNotificationService;
import com.asa.workforce.repository.DepartmentRepository;
import com.asa.workforce.repository.EmployeeRepository;
import com.asa.workforce.repository.PasswordResetRepository;
import com.asa.workforce.repository.PushTokenRepository;
import com.asa.workforce.repository.RefreshTokenRepository;
import com.asa.workforce.security.JwtService;
import com.asa.workforce.security.RefreshTokenService;
import com.asa.workforce.security.TokenBlacklistService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private static final int OTP_EXPIRY_MINUTES = 5;
    private static final int MAX_OTP_ATTEMPTS   = 3;
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final int LOGIN_LOCK_MINUTES = 30;

    private static final int RESET_TOKEN_EXPIRY_MINUTES = 15;

    private final EmployeeRepository      employeeRepository;
    private final DepartmentRepository    departmentRepository;
    private final PushTokenRepository     pushTokenRepository;
    private final PasswordResetRepository passwordResetRepository;
    private final RefreshTokenRepository  refreshTokenRepository;
    private final BCryptPasswordEncoder   passwordEncoder;
    private final JwtService              jwtService;
    private final RefreshTokenService     refreshTokenService;
    private final TokenBlacklistService   blacklistService;
    private final AuditService            auditService;
    private final PushNotificationService pushService;
    private final com.asa.workforce.notification.CredentialDeliveryService delivery;
    private final SecureRandom            secureRandom = new SecureRandom();

    @Value("${app.otp.log-to-console:false}")
    private boolean otpLogToConsole;

    @Value("${jwt.refresh-expiry-days:3}")
    private int refreshExpiryDays;

    // ── Register ─────────────────────────────────────────────────────────────

    @Transactional
    public RegisterResponse register(RegisterRequest req, HttpServletRequest httpRequest) {
        if (employeeRepository.existsByNationalId(req.getNationalId())) {
            auditService.log(AuditService.REGISTER, null,
                    Map.of("nationalId", mask(req.getNationalId()), "reason", "duplicate_national_id"),
                    httpRequest);
            throw new IllegalArgumentException("National ID already registered");
        }
        if (employeeRepository.existsByPhoneNumber(req.getPhoneNumber())) {
            throw new IllegalArgumentException("Phone number already registered");
        }

        Department dept = null;
        if (req.getDepartmentId() != null && !req.getDepartmentId().isBlank()) {
            dept = departmentRepository.findById(UUID.fromString(req.getDepartmentId())).orElse(null);
        }

        String otp    = generateOtp();
        OffsetDateTime xAt = OffsetDateTime.now().plusMinutes(OTP_EXPIRY_MINUTES);

        Employee employee = Employee.builder()
                .nationalId(req.getNationalId())
                .firstNameAr(req.getFirstNameAr())
                .middleNameAr(req.getMiddleNameAr())
                .lastNameAr(req.getLastNameAr())
                .phoneNumber(req.getPhoneNumber())
                .department(dept)
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .status(Status.PENDING_VERIFICATION)
                .otpCode(passwordEncoder.encode(otp))
                .otpExpiresAt(xAt)
                .build();

        employee = employeeRepository.save(employee);

        delivery.send(employee.getPhoneNumber(), "ASA-Force verification code: " + otp + ". Expires in 5 minutes.");

        auditService.log(AuditService.REGISTER, employee,
                Map.of("maskedId", mask(req.getNationalId())), httpRequest);

        List<String> adminTokens = pushTokenRepository.findAdminPushTokens();
        pushService.sendToTokens(adminTokens,
                "طلب تسجيل جديد — New Registration",
                employee.getFirstNameAr() + " " + employee.getLastNameAr() + " is awaiting OTP verification",
                Map.of("type", "new_registration", "employeeId", employee.getId().toString()));

        return RegisterResponse.builder()
                .employeeId(employee.getId().toString())
                .nationalId(mask(req.getNationalId()))
                .status(employee.getStatus().name())
                .message("Registration submitted. Please verify with the OTP sent to your phone.")
                .maskedPhone(maskPhone(req.getPhoneNumber()))
                .otpHint(otpLogToConsole ? "[DEV] OTP logged to server console" : null)
                .build();
    }

    // ── Resend OTP ───────────────────────────────────────────────────────────

    @Transactional
    public void resendOtp(ResendOtpRequest req, HttpServletRequest httpRequest) {
        // Silently succeed for unknown national IDs or accounts that are not in
        // PENDING_VERIFICATION state.  Returning the same generic response
        // regardless of outcome prevents callers from enumerating account
        // existence or inferring account lifecycle status.
        Optional<Employee> empOpt = employeeRepository.findByNationalId(req.getNationalId());
        if (empOpt.isEmpty() || empOpt.get().getStatus() != Status.PENDING_VERIFICATION) {
            log.debug("[AUTH] resend-otp: no eligible account for nationalId={}",
                    mask(req.getNationalId()));
            return;
        }

        Employee employee = empOpt.get();
        String otp   = generateOtp();
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(OTP_EXPIRY_MINUTES);

        employee.setOtpCode(passwordEncoder.encode(otp));
        employee.setOtpExpiresAt(expiresAt);
        employee.setOtpAttempts((short) 0);
        employeeRepository.save(employee);

        delivery.send(employee.getPhoneNumber(), "ASA-Force verification code: " + otp + ". Expires in 5 minutes.");

        auditService.log(AuditService.REGISTER, employee,
                Map.of("action", "otp_resend", "maskedId", mask(req.getNationalId())), httpRequest);
        log.info("[AUTH] OTP resent for nationalId={}", mask(req.getNationalId()));
    }

    // ── Verify OTP ───────────────────────────────────────────────────────────

    @Transactional(noRollbackFor = {IllegalArgumentException.class, IllegalStateException.class})
    public VerifyOtpResponse verifyOtp(VerifyOtpRequest req, HttpServletRequest httpRequest) {
        Employee employee = employeeRepository.findForAuthentication(req.getNationalId())
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        if (employee.getStatus() != Status.PENDING_VERIFICATION) {
            throw new IllegalStateException("Account is not awaiting OTP verification");
        }
        if (employee.getOtpAttempts() >= MAX_OTP_ATTEMPTS) {
            auditService.log(AuditService.OTP_LOCKED, employee,
                    Map.of("attempts", employee.getOtpAttempts()), httpRequest);
            throw new IllegalStateException(
                    "Account locked after " + MAX_OTP_ATTEMPTS +
                    " failed OTP attempts. Please contact HR.");
        }
        if (employee.getOtpExpiresAt() == null || OffsetDateTime.now().isAfter(employee.getOtpExpiresAt())) {
            throw new IllegalStateException("OTP has expired. Please request a new one.");
        }
        if (!passwordEncoder.matches(req.getOtpCode(), employee.getOtpCode())) {
            employee.setOtpAttempts((short) (employee.getOtpAttempts() + 1));
            employeeRepository.save(employee);
            auditService.log(AuditService.OTP_VERIFY_FAILURE, employee,
                    Map.of("attempts", employee.getOtpAttempts(),
                           "remaining", MAX_OTP_ATTEMPTS - employee.getOtpAttempts()),
                    httpRequest);
            int remaining = MAX_OTP_ATTEMPTS - employee.getOtpAttempts();
            throw new IllegalArgumentException(
                    "Invalid OTP code. " + remaining + " attempt(s) remaining.");
        }

        employee.setOtpCode(null);
        employee.setOtpExpiresAt(null);
        employee.setOtpAttempts((short) 0);
        employee.setStatus(Status.PENDING_APPROVAL);
        employeeRepository.save(employee);

        auditService.log(AuditService.OTP_VERIFY_SUCCESS, employee,
                Map.of("status", "PENDING_APPROVAL"), httpRequest);
        log.info("[AUTH] Employee {} OTP verified → PENDING_APPROVAL", mask(req.getNationalId()));

        List<String> adminTokens = pushTokenRepository.findAdminPushTokens();
        pushService.sendToTokens(adminTokens,
                "موظف ينتظر الموافقة — Awaiting Approval",
                employee.getFirstNameAr() + " " + employee.getLastNameAr() + " has verified their OTP",
                Map.of("type", "pending_approval", "employeeId", employee.getId().toString()));

        return VerifyOtpResponse.builder()
                .status(Status.PENDING_APPROVAL.name())
                .message("OTP verified. Your account is pending admin approval.")
                .build();
    }

    // ── Login ─────────────────────────────────────────────────────────────────

    // Save failed login counts even when login ends with an error.
    @Transactional(noRollbackFor = {IllegalArgumentException.class, IllegalStateException.class})
    public LoginResponse login(LoginRequest req, HttpServletRequest httpRequest) {
        Employee employee = employeeRepository.findForAuthentication(req.getNationalId())
                .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));

        checkLoginLock(employee, httpRequest);
        checkPassword(employee, req.getPassword(), httpRequest);
        checkAccountStatus(employee);
        clearLoginFailures(employee);
        return createLoginSession(employee, httpRequest);
    }

    // Stop login while the temporary lock is still active.
    private void checkLoginLock(Employee employee, HttpServletRequest httpRequest) {
        if (employee.getLoginLockedUntil() != null &&
                OffsetDateTime.now().isBefore(employee.getLoginLockedUntil())) {
            auditService.log(AuditService.LOGIN_LOCKED, employee,
                    Map.of("lockedUntil", employee.getLoginLockedUntil().toString()), httpRequest);
            throw new IllegalStateException(
                    "Account temporarily locked due to too many failed login attempts. " +
                    "Try again in " + LOGIN_LOCK_MINUTES + " minutes.");
        }
    }

    // BCrypt compares the entered password with the saved hash. Never store the plain password.
    private void checkPassword(Employee employee, String password, HttpServletRequest httpRequest) {
        if (!passwordEncoder.matches(password, employee.getPasswordHash())) {
            short attempts = (short) (employee.getLoginAttempts() + 1);
            employee.setLoginAttempts(attempts);
            if (attempts >= MAX_LOGIN_ATTEMPTS) {
                employee.setLoginLockedUntil(OffsetDateTime.now().plusMinutes(LOGIN_LOCK_MINUTES));
                employee.setLoginAttempts((short) 0);
                log.warn("[SECURITY] Account {} locked after {} failed login attempts",
                        mask(employee.getNationalId()), MAX_LOGIN_ATTEMPTS);
            }
            employeeRepository.save(employee);
            auditService.log(AuditService.LOGIN_FAILURE, employee,
                    Map.of("attempts", attempts), httpRequest);
            throw new IllegalArgumentException("Invalid credentials");
        }
    }

    private void checkAccountStatus(Employee employee) {
        // A correct password is not enough: the account must also be approved.
        Status accountStatus = employee.getStatus();
        if (accountStatus == Status.PENDING_VERIFICATION) {
            throw new IllegalStateException("Please verify your OTP first.");
        }
        if (accountStatus == Status.PENDING_APPROVAL) {
            throw new IllegalStateException("Your account is pending admin approval.");
        }
        if (accountStatus == Status.SUSPENDED) {
            throw new IllegalStateException("Your account has been suspended. Contact HR.");
        }
        if (accountStatus == Status.REJECTED) {
            throw new IllegalStateException("Your registration was rejected. Contact HR.");
        }
    }

    // A successful login starts a fresh count of failed attempts.
    private void clearLoginFailures(Employee employee) {
        employee.setLoginAttempts((short) 0);
        employee.setLoginLockedUntil(null);
        employeeRepository.save(employee);
    }

    // Return a short-lived access token and a refresh token for renewing this login.
    private LoginResponse createLoginSession(Employee employee, HttpServletRequest httpRequest) {
        String accessToken = jwtService.generateToken(employee);
        String deviceInfo = truncate(httpRequest.getHeader("User-Agent"), 200);
        String refreshToken = refreshTokenService.createForEmployee(employee, deviceInfo);

        auditService.log(AuditService.LOGIN_SUCCESS, employee,
                Map.of("role", employee.getRole().name()), httpRequest);
        log.info("[AUTH] Login success: {} role={}", mask(employee.getNationalId()), employee.getRole());

        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .accessExpiresInSeconds((long) jwtService.getAccessExpiryMinutes() * 60)
                .refreshExpiresInDays(refreshExpiryDays)
                .employeeId(employee.getId().toString())
                .role(employee.getRole().name())
                .roles(employee.getRoles().stream().map(Employee.Role::name).toList())
                .nameAr(fullNameAr(employee))
                .departmentNameAr(employee.getDepartment() != null
                        ? employee.getDepartment().getNameAr()
                        : null)
                .status(employee.getStatus().name())
                .mustChangePassword(employee.isMustChangePassword())
                .build();
    }

    // ── Token Refresh ─────────────────────────────────────────────────────────

    @Transactional(noRollbackFor = IllegalStateException.class)
    public LoginResponse refresh(RefreshRequest req, HttpServletRequest httpRequest) {
        RefreshTokenService.RotationResult result;
        try {
            result = refreshTokenService.rotate(req.getRefreshToken());
        } catch (SecurityException ex) {
            // Reuse detected or invalid — audit and propagate
            auditService.log(AuditService.REFRESH_REUSE_DETECTED, null,
                    Map.of("reason", ex.getMessage()), httpRequest);
            throw new IllegalStateException(ex.getMessage());
        }

        Employee employee = result.employee();

        // Verify account is still ACTIVE
        if (employee.getStatus() != Status.ACTIVE) {
            // Immediately revoke the new token just created during rotation
            refreshTokenService.revokeAllForEmployee(employee.getId());
            throw new IllegalStateException("Account is no longer active");
        }

        String newAccessToken = jwtService.generateToken(employee);

        auditService.log(AuditService.REFRESH_SUCCESS, employee,
                Map.of("role", employee.getRole().name()), httpRequest);

        return LoginResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(result.newRawToken())
                .tokenType("Bearer")
                .accessExpiresInSeconds((long) jwtService.getAccessExpiryMinutes() * 60)
                .refreshExpiresInDays(refreshExpiryDays)
                .employeeId(employee.getId().toString())
                .role(employee.getRole().name())
                .roles(employee.getRoles().stream().map(Employee.Role::name).toList())
                .nameAr(fullNameAr(employee))
                .departmentNameAr(employee.getDepartment() != null
                        ? employee.getDepartment().getNameAr()
                        : null)
                .status(employee.getStatus().name())
                .mustChangePassword(employee.isMustChangePassword())
                .build();
    }

    // ── Logout ────────────────────────────────────────────────────────────────

    @Transactional
    public void logout(String bearerHeader, LogoutRequest body, HttpServletRequest httpRequest) {
        // 1. Blacklist the access token jti
        if (bearerHeader != null && bearerHeader.startsWith("Bearer ")) {
            String token    = bearerHeader.substring(7);
            String jti      = jwtService.extractJti(token);
            Instant expiry  = jwtService.extractExpiry(token);
            String natId    = jwtService.extractSubjectUnchecked(token);

            Employee employee = null;
            try { employee = employeeRepository.findByNationalId(natId).orElse(null); }
            catch (Exception ignored) {}

            if (jti != null) {
                blacklistService.revoke(
                        jti, employee,
                        expiry != null
                            ? OffsetDateTime.ofInstant(expiry, ZoneOffset.UTC)
                            : OffsetDateTime.now().plusMinutes(jwtService.getAccessExpiryMinutes()),
                        "LOGOUT");
            }

            // 2. Revoke refresh token if client sent it
            if (body != null && body.getRefreshToken() != null
                    && !body.getRefreshToken().isBlank()) {
                refreshTokenService.revokeToken(body.getRefreshToken());
            }

            auditService.log(AuditService.LOGOUT, employee,
                    Map.of("maskedId", mask(natId)), httpRequest);
            log.info("[AUTH] Logout: {}", mask(natId));
        }
    }

    // ── Status check ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public StatusResponse getStatus(String nationalId) {
        Employee employee = employeeRepository.findByNationalId(nationalId).orElse(null);

        if (employee == null) {
            return StatusResponse.builder()
                    .nationalId(mask(nationalId))
                    .status("UNKNOWN")
                    .message("No account found for this ID.")
                    .build();
        }

        String message = switch (employee.getStatus()) {
            case PENDING_VERIFICATION -> "OTP verification pending.";
            case PENDING_APPROVAL     -> "Account awaiting admin approval.";
            case ACTIVE               -> "Account is active.";
            case SUSPENDED            -> "Account is suspended. Contact HR.";
            case REJECTED             -> "Registration was rejected. Contact HR.";
        };

        return StatusResponse.builder()
                .nationalId(mask(nationalId))
                .status(employee.getStatus().name())
                .message(message)
                .build();
    }

    // ── Forgot / Reset Password ───────────────────────────────────────────────

    /**
     * Initiates a password reset. Always returns HTTP 200 (no enumeration).
     * In dev mode (app.otp.log-to-console=true), the raw token is printed to the log.
     */
    @Transactional
    public void forgotPassword(ForgotPasswordRequest req, HttpServletRequest httpRequest) {
        Employee employee = employeeRepository.findByNationalId(req.getNationalId()).orElse(null);

        auditService.log(AuditService.FORGOT_PASSWORD, employee,
                Map.of("maskedId", mask(req.getNationalId())), httpRequest);

        if (employee == null || employee.getStatus() != Status.ACTIVE) {
            // Silent — don't reveal whether the account exists
            return;
        }

        // Invalidate any outstanding tokens for this employee
        passwordResetRepository.invalidatePreviousTokens(employee.getId(), OffsetDateTime.now());

        // Generate a cryptographically random 32-byte token (64-char hex)
        byte[] raw = new byte[32];
        secureRandom.nextBytes(raw);
        String rawHex  = HexFormat.of().formatHex(raw);
        String hash    = sha256Hex(rawHex);

        PasswordResetToken prt = PasswordResetToken.builder()
                .employee(employee)
                .tokenHash(hash)
                .expiresAt(OffsetDateTime.now().plusMinutes(RESET_TOKEN_EXPIRY_MINUTES))
                .build();
        passwordResetRepository.save(prt);

        delivery.send(employee.getPhoneNumber(), "ASA-Force password reset token: " + rawHex + ". Expires in 15 minutes. Use it on the reset-password screen.");
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest req, HttpServletRequest httpRequest) {
        String hash = sha256Hex(req.getResetToken());
        PasswordResetToken prt = passwordResetRepository.findByTokenHash(hash)
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired reset token"));

        if (!prt.isValid()) {
            throw new IllegalArgumentException("Invalid or expired reset token");
        }

        Employee employee = prt.getEmployee();

        if (employee.getStatus() != Status.ACTIVE) {
            throw new IllegalStateException("Account is not active");
        }

        // Mark token as used
        prt.setUsedAt(OffsetDateTime.now());
        passwordResetRepository.save(prt);

        // Reset password and record timestamp
        employee.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        employee.setPasswordChangedAt(OffsetDateTime.now());
        employee.setMustChangePassword(false);
        employee.setLoginAttempts((short) 0);
        employee.setLoginLockedUntil(null);
        employeeRepository.save(employee);

        // Revoke all refresh sessions — forces re-login on all devices
        int revoked = refreshTokenService.revokeAllForEmployee(employee.getId());

        auditService.log(AuditService.PASSWORD_RESET, employee,
                Map.of("sessionsRevoked", revoked), httpRequest);
        log.info("[AUTH] Password reset complete for nationalId={} — {} sessions revoked",
                mask(employee.getNationalId()), revoked);
    }

    // ── Change Password ───────────────────────────────────────────────────────

    @Transactional
    public void changePassword(String nationalId, ChangePasswordRequest req, HttpServletRequest httpRequest) {
        Employee employee = employeeRepository.findByNationalId(nationalId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        if (!passwordEncoder.matches(req.getCurrentPassword(), employee.getPasswordHash())) {
            auditService.log(AuditService.LOGIN_FAILURE, employee,
                    Map.of("reason", "change_password_wrong_current"), httpRequest);
            throw new IllegalArgumentException("Current password is incorrect");
        }

        employee.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        employee.setPasswordChangedAt(OffsetDateTime.now());
        employee.setMustChangePassword(false);
        employee.setMustChangePassword(false);   // clear forced-change flag set by admin creation
        employeeRepository.save(employee);

        // Revoke all refresh sessions — user must re-login on all devices
        int revoked = refreshTokenService.revokeAllForEmployee(employee.getId());

        auditService.log(AuditService.PASSWORD_CHANGED, employee,
                Map.of("sessionsRevoked", revoked), httpRequest);
        log.info("[AUTH] Password changed for nationalId={} — {} sessions revoked",
                mask(nationalId), revoked);
    }

    // ── Session Management ────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SessionDto> getSessions(String nationalId) {
        Employee employee = employeeRepository.findByNationalId(nationalId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        return refreshTokenRepository
                .findActiveByEmployeeId(employee.getId(), OffsetDateTime.now())
                .stream()
                .map(s -> SessionDto.builder()
                        .id(s.getId().toString())
                        .deviceInfo(s.getDeviceInfo())
                        .issuedAt(s.getIssuedAt())
                        .expiresAt(s.getExpiresAt())
                        .lastUsedAt(s.getLastUsedAt())
                        .build())
                .toList();
    }

    @Transactional
    public void revokeSession(String nationalId, UUID sessionId, HttpServletRequest httpRequest) {
        Employee employee = employeeRepository.findByNationalId(nationalId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        RefreshTokenSession session = refreshTokenRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found"));

        // Security: ensure the session belongs to this employee
        if (!session.getEmployee().getId().equals(employee.getId())) {
            throw new SecurityException("Session does not belong to this account");
        }

        if (!session.isRevoked()) {
            session.setRevokedAt(OffsetDateTime.now());
            refreshTokenRepository.save(session);
        }

        auditService.log(AuditService.SESSION_REVOKED, employee,
                Map.of("sessionId", sessionId.toString()), httpRequest);
    }

    @Transactional
    public void logoutAll(String bearerHeader, HttpServletRequest httpRequest) {
        if (bearerHeader == null || !bearerHeader.startsWith("Bearer ")) return;
        String token   = bearerHeader.substring(7);
        String jti     = jwtService.extractJti(token);
        String natId   = jwtService.extractSubjectUnchecked(token);
        Instant expiry = jwtService.extractExpiry(token);

        Employee employee = null;
        try { employee = employeeRepository.findByNationalId(natId).orElse(null); } catch (Exception ignored) {}

        if (jti != null) {
            blacklistService.revoke(jti, employee,
                    expiry != null
                        ? OffsetDateTime.ofInstant(expiry, ZoneOffset.UTC)
                        : OffsetDateTime.now().plusMinutes(jwtService.getAccessExpiryMinutes()),
                    "LOGOUT_ALL");
        }

        int revoked = 0;
        if (employee != null) {
            employee.setPasswordChangedAt(OffsetDateTime.now());
            employeeRepository.save(employee);
            revoked = refreshTokenService.revokeAllForEmployee(employee.getId());
        }

        auditService.log(AuditService.LOGOUT_ALL, employee,
                Map.of("maskedId", mask(natId), "sessionsRevoked", revoked), httpRequest);
        log.info("[AUTH] Logout-all: {} — {} sessions revoked", mask(natId), revoked);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String generateOtp() {
        return String.valueOf(100_000 + secureRandom.nextInt(900_000));
    }

    private String mask(String id) {
        if (id == null || id.length() < 4) return "****";
        return "*".repeat(id.length() - 4) + id.substring(id.length() - 4);
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) return "****";
        return "*".repeat(phone.length() - 4) + phone.substring(phone.length() - 4);
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** Builds the full Arabic display name, including middle name when present. */
    private static String fullNameAr(Employee employee) {
        String mid = employee.getMiddleNameAr();
        if (mid != null && !mid.isBlank()) {
            return employee.getFirstNameAr() + " " + mid.trim() + " " + employee.getLastNameAr();
        }
        return employee.getFirstNameAr() + " " + employee.getLastNameAr();
    }
}
