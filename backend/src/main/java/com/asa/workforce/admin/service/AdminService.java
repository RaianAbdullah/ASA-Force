package com.asa.workforce.admin.service;

import com.asa.workforce.admin.dto.AdminActionRequest;
import com.asa.workforce.admin.dto.ApproveRegistrationRequest;
import com.asa.workforce.admin.dto.CreateEmployeeRequest;
import com.asa.workforce.admin.dto.CreateEmployeeResponse;
import com.asa.workforce.admin.dto.EmployeeSummaryDto;
import com.asa.workforce.admin.dto.PendingEmployeeDto;
import com.asa.workforce.admin.dto.UpdateEmployeeRequest;
import com.asa.workforce.audit.AuditService;
import com.asa.workforce.entity.Department;
import com.asa.workforce.entity.Employee;
import com.asa.workforce.entity.Employee.Status;
import com.asa.workforce.notification.PushNotificationService;
import com.asa.workforce.repository.DepartmentRepository;
import com.asa.workforce.repository.EmployeeRepository;
import com.asa.workforce.repository.PushTokenRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminService {

    private final EmployeeRepository      employeeRepository;
    private final DepartmentRepository    departmentRepository;
    private final PushTokenRepository     pushTokenRepository;
    private final PushNotificationService pushService;
    private final AuditService            auditService;
    private final BCryptPasswordEncoder   passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();
    private static final char[] TEMP_PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%".toCharArray();

    // ── List pending ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<PendingEmployeeDto> listPending(int page, int size, String adminNationalId,
                                                HttpServletRequest httpRequest) {
        Employee admin = employeeRepository.findByNationalId(adminNationalId)
                .orElseThrow(() -> new IllegalArgumentException("Approver not found"));

        boolean isApprover = admin.getRole() == Employee.Role.SYSTEM_ADMIN
                || admin.getRole() == Employee.Role.MAIN_MANAGER;
        if (!isApprover) {
            throw new IllegalStateException("Only System Admins and Main Managers can view pending registrations");
        }

        auditService.log(AuditService.ADMIN_PENDING_VIEW, admin,
                Map.of("page", page, "size", size), httpRequest);

        return employeeRepository
                .findByStatus(Status.PENDING_APPROVAL,
                        PageRequest.of(page, size, Sort.by("updatedAt").descending()))
                .map(this::toDto);
    }

    // ── Approve ──────────────────────────────────────────────────────────────

    @Transactional
    public Map<String, Object> approve(UUID employeeId,
                                       ApproveRegistrationRequest approvalRequest,
                                       String adminNationalId,
                                       HttpServletRequest httpRequest) {
        Employee admin = employeeRepository.findByNationalId(adminNationalId)
                .orElseThrow(() -> new IllegalArgumentException("Admin not found"));
        Employee employee   = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        if (employee.getStatus() != Status.PENDING_APPROVAL) {
            throw new IllegalStateException(
                    "Employee is not in PENDING_APPROVAL status (current: " + employee.getStatus() + ")");
        }

        // Approval requires a real, active department from the database.
        Department department = departmentRepository
                .findById(approvalRequest.getDepartmentId())
                .filter(Department::getIsActive)
                .orElseThrow(() -> new IllegalArgumentException(
                        "An active department is required before approval"));

        // Save both the decision and who made it, so the approval can be traced later.
        employee.setDepartment(department);
        employee.setStatus(Status.ACTIVE);
        employee.setReviewedBy(admin.getId());
        employee.setReviewedAt(OffsetDateTime.now());
        employeeRepository.save(employee);

        auditService.log(AuditService.ADMIN_APPROVE, admin, "EMPLOYEE", employee.getId(),
                Map.of("employeeName", employee.getFirstNameAr() + " " + employee.getLastNameAr(),
                        "departmentId", department.getId().toString(),
                        "departmentName", department.getNameEn(),
                        "newStatus", "ACTIVE"),
                httpRequest);

        log.info("[ADMIN] {} approved employee {}", adminNationalId, employeeId);

        // Notify the employee — non-fatal: a push failure must never roll back the approval
        try {
            List<String> tokens = pushTokenRepository.findTokensByEmployeeId(employee.getId());
            pushService.sendToTokens(tokens,
                    "تمت الموافقة على حسابك — Account Approved",
                    "Your account has been approved. You can now sign in to ASA-Force.",
                    Map.of("type", "ACCOUNT_APPROVED"));
        } catch (Exception ex) {
            log.warn("[ADMIN] Push notification failed for approved employee {} — approval is still saved",
                    employeeId, ex);
        }

        return Map.of("employeeId", employeeId.toString(),
                "newStatus", "ACTIVE",
                "departmentId", department.getId().toString(),
                "departmentName", department.getNameAr(),
                "approvedBy", adminNationalId,
                "approvedAt", employee.getReviewedAt().toString());
    }

    // ── Reject ───────────────────────────────────────────────────────────────

    @Transactional
    public Map<String, Object> reject(UUID employeeId, String adminNationalId,
                                      AdminActionRequest req, HttpServletRequest httpRequest) {
        Employee admin = employeeRepository.findByNationalId(adminNationalId)
                .orElseThrow(() -> new IllegalArgumentException("Admin not found"));
        Employee employee   = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        if (employee.getStatus() != Status.PENDING_APPROVAL) {
            throw new IllegalStateException(
                    "Employee is not in PENDING_APPROVAL status (current: " + employee.getStatus() + ")");
        }

        String reason = req.getReason() != null ? req.getReason() : "No reason provided";
        employee.setStatus(Status.REJECTED);
        employee.setRejectionReason(reason);
        employee.setReviewedBy(admin.getId());
        employee.setReviewedAt(OffsetDateTime.now());
        employeeRepository.save(employee);

        auditService.log(AuditService.ADMIN_REJECT, admin, "EMPLOYEE", employee.getId(),
                Map.of("employeeName", employee.getFirstNameAr() + " " + employee.getLastNameAr(),
                        "reason", reason,
                        "newStatus", "REJECTED"),
                httpRequest);

        log.info("[ADMIN] {} rejected employee {} — reason: {}", adminNationalId, employeeId, reason);

        // Notify the employee — non-fatal: a push failure must never roll back the rejection
        try {
            List<String> tokens = pushTokenRepository.findTokensByEmployeeId(employee.getId());
            pushService.sendToTokens(tokens,
                    "تم رفض طلبك — Registration Rejected",
                    "Your registration request was not approved. Please contact HR for details.",
                    Map.of("type", "ACCOUNT_REJECTED"));
        } catch (Exception ex) {
            log.warn("[ADMIN] Push notification failed for rejected employee {} — rejection is still saved",
                    employeeId, ex);
        }

        return Map.of("employeeId", employeeId.toString(),
                "newStatus", "REJECTED",
                "rejectedBy", adminNationalId,
                "rejectedAt", employee.getReviewedAt().toString());
    }

    // ── DTO mapping ──────────────────────────────────────────────────────────

    private PendingEmployeeDto toDto(Employee employee) {
        return PendingEmployeeDto.builder()
                .id(employee.getId().toString())
                .nationalId(maskId(employee.getNationalId()))
                .firstNameAr(employee.getFirstNameAr())
                .middleNameAr(employee.getMiddleNameAr())
                .lastNameAr(employee.getLastNameAr())
                .maskedPhone(maskPhone(employee.getPhoneNumber()))
                .status(employee.getStatus().name())
                .registeredAt(employee.getCreatedAt())
                .otpVerifiedAt(employee.getUpdatedAt())
                .build();
    }

    // ── Create employee (admin-direct, no signup flow) ────────────────────────

    @Transactional
    public CreateEmployeeResponse createEmployee(CreateEmployeeRequest req,
                                                 String adminNationalId,
                                                 HttpServletRequest httpRequest) {
        if (employeeRepository.existsByNationalId(req.getNationalId())) {
            throw new IllegalArgumentException("National ID already registered");
        }
        if (employeeRepository.existsByPhoneNumber(req.getPhoneNumber())) {
            throw new IllegalArgumentException("Phone number already registered");
        }

        Department dept = null;
        if (req.getDepartmentId() != null && !req.getDepartmentId().isBlank()) {
            dept = departmentRepository.findById(UUID.fromString(req.getDepartmentId()))
                    .orElseThrow(() -> new IllegalArgumentException("Department not found"));
        }

        Employee.Role role;
        try {
            role = Employee.Role.valueOf(req.getRole());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid role: " + req.getRole());
        }

        Employee actor=employeeRepository.findByNationalId(adminNationalId).orElseThrow();
        if (role == Employee.Role.SYSTEM_ADMIN && actor.getRole()!=Employee.Role.SYSTEM_ADMIN
                && !actor.getRoles().contains(Employee.Role.SYSTEM_ADMIN)) throw new SecurityException("Only system administrators can create system administrators");
        // Generate an unpredictable one-time password; never derive credentials from identity data.
        String tempPassword = generateTemporaryPassword();

        Employee employee = Employee.builder()
                .nationalId(req.getNationalId())
                .fullNameEn(req.getFullNameEn())
                .firstNameAr(req.getFirstNameAr())
                .middleNameAr(req.getMiddleNameAr())
                .lastNameAr(req.getLastNameAr())
                .phoneNumber(req.getPhoneNumber())
                .department(dept)
                .passwordHash(passwordEncoder.encode(tempPassword))
                .role(role)
                .roles(java.util.Set.of(role))
                .status(Status.ACTIVE)
                .mustChangePassword(true)
                .build();

        employee = employeeRepository.save(employee);

        Employee admin = employeeRepository.findByNationalId(adminNationalId).orElse(null);
        auditService.log(AuditService.ADMIN_APPROVE, admin, "EMPLOYEE", employee.getId(),
                Map.of("action", "admin_created",
                       "employeeName", fullNameAr(employee),
                       "role", role.name()),
                httpRequest);

        log.info("[ADMIN] {} created employee {} ({})", adminNationalId, employee.getId(), role);

        return CreateEmployeeResponse.builder()
                .employeeId(employee.getId().toString())
                .nationalId(employee.getNationalId())
                .firstNameAr(employee.getFirstNameAr())
                .middleNameAr(employee.getMiddleNameAr())
                .lastNameAr(employee.getLastNameAr())
                .role(role.name())
                .departmentNameAr(dept != null ? dept.getNameAr() : null)
                .tempPassword(tempPassword)
                .message("Account created. Share the temporary password with the employee.")
                .build();
    }

    private List<Employee> scopedEmployees(String nationalId, boolean activeOnly) {
        Employee actor=employeeRepository.findByNationalId(nationalId).orElseThrow();
        var roles=new java.util.HashSet<>(actor.getRoles());roles.add(actor.getRole());
        if(roles.contains(Employee.Role.SYSTEM_ADMIN)||roles.contains(Employee.Role.MAIN_MANAGER)
                || (activeOnly && roles.contains(Employee.Role.WEEKEND_MANAGER))) {
            return activeOnly ? employeeRepository.findByStatusOrderByFirstNameArAsc(Status.ACTIVE)
                    : employeeRepository.findAll(Sort.by("firstNameAr"));
        }
        UUID dept=departmentRepository.findByManagerId(actor.getId())
                .orElseThrow(()->new SecurityException("No managed department")).getId();
        return activeOnly ? employeeRepository.findByDepartmentIdAndStatusOrderByFirstNameArAsc(dept,Status.ACTIVE)
                : employeeRepository.findByDepartmentIdOrderByFirstNameArAsc(dept);
    }

    // ── List all employees (admin employee management screen) ─────────────────

    @Transactional(readOnly = true)
    public List<EmployeeSummaryDto> listAllEmployees(String nationalId) {
        return scopedEmployees(nationalId, false)
                .stream()
                .map(e -> EmployeeSummaryDto.builder()
                        .fullNameEn(e.getFullNameEn())
                        .departmentNameEn(e.getDepartment() != null ? e.getDepartment().getNameEn() : null)
                        .id(e.getId())
                        .nationalId(e.getNationalId())
                        .firstNameAr(e.getFirstNameAr())
                        .middleNameAr(e.getMiddleNameAr())
                        .lastNameAr(e.getLastNameAr())
                        .departmentId(e.getDepartment() != null ? e.getDepartment().getId() : null)
                        .departmentNameAr(e.getDepartment() != null ? e.getDepartment().getNameAr() : null)
                        .role(e.getRole().name())
                        .roles(e.getRoles().stream().map(Employee.Role::name).toList())
                        .status(e.getStatus().name())
                        .maskedPhone(maskPhone(e.getPhoneNumber()))
                        .vacationDaysPerYear(e.getVacationDaysPerYear())
                        .build())
                .toList();
    }

    // ── List active employees (for pickers — schedules, vacations, etc.) ──────

    @Transactional(readOnly = true)
    public List<EmployeeSummaryDto> listActiveEmployees(String nationalId) {
        return scopedEmployees(nationalId, true)
                .stream()
                .map(e -> EmployeeSummaryDto.builder()
                        .fullNameEn(e.getFullNameEn())
                        .departmentNameEn(e.getDepartment() != null ? e.getDepartment().getNameEn() : null)
                        .id(e.getId())
                        .nationalId(maskId(e.getNationalId()))
                        .firstNameAr(e.getFirstNameAr())
                        .middleNameAr(e.getMiddleNameAr())
                        .lastNameAr(e.getLastNameAr())
                        .departmentId(e.getDepartment() != null ? e.getDepartment().getId() : null)
                        .departmentNameAr(e.getDepartment() != null ? e.getDepartment().getNameAr() : null)
                        .role(e.getRole().name())
                        .roles(e.getRoles().stream().map(Employee.Role::name).toList())
                        .build())
                .toList();
    }

    // ── Update employee (role, status, details, vacation days) ───────────────

    /** Builds the full Arabic display name, including middle name when present. */
    private static String fullNameAr(Employee employee) {
        String mid = employee.getMiddleNameAr();
        if (mid != null && !mid.isBlank()) {
            return employee.getFirstNameAr() + " " + mid.trim() + " " + employee.getLastNameAr();
        }
        return employee.getFirstNameAr() + " " + employee.getLastNameAr();
    }

    /** Role priority used to elect the primary role from a multi-role set. */
    private static final java.util.List<Employee.Role> ROLE_PRIORITY = java.util.List.of(
            Employee.Role.SYSTEM_ADMIN,
            Employee.Role.MAIN_MANAGER,
            Employee.Role.DEPARTMENT_MANAGER,
            Employee.Role.WEEKEND_MANAGER,
            Employee.Role.RESPONSIBLE_OFFICER,
            Employee.Role.EMPLOYEE
    );

    private Employee.Role highestRole(java.util.Set<Employee.Role> roles) {
        return ROLE_PRIORITY.stream().filter(roles::contains).findFirst()
                .orElse(Employee.Role.EMPLOYEE);
    }

    @Transactional
    public EmployeeSummaryDto updateEmployee(UUID employeeId, UpdateEmployeeRequest req, String actorId) {
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        Employee actor=employeeRepository.findByNationalId(actorId).orElseThrow();
        boolean systemAdmin=actor.getRole()==Employee.Role.SYSTEM_ADMIN || actor.getRoles().contains(Employee.Role.SYSTEM_ADMIN);
        boolean requestsAdmin="SYSTEM_ADMIN".equals(req.getRole()) || (req.getRoles()!=null && req.getRoles().contains("SYSTEM_ADMIN"));
        if (!systemAdmin && (employee.getRole()==Employee.Role.SYSTEM_ADMIN || employee.getRoles().contains(Employee.Role.SYSTEM_ADMIN) || requestsAdmin))
            throw new SecurityException("Only system administrators can manage system administrator accounts");
        if (actor.getId().equals(employee.getId()) && (req.getRole()!=null || req.getRoles()!=null || req.getStatus()!=null))
            throw new IllegalArgumentException("Use another administrator to change your own privileges or account status");

        if (req.getFullNameEn() != null) employee.setFullNameEn(req.getFullNameEn().trim());
        if (req.getFirstNameAr()   != null) employee.setFirstNameAr(req.getFirstNameAr());
        // Allow explicitly clearing middle name by sending empty string
        if (req.getMiddleNameAr()  != null) employee.setMiddleNameAr(req.getMiddleNameAr().isBlank() ? null : req.getMiddleNameAr().trim());
        if (req.getLastNameAr()    != null) employee.setLastNameAr(req.getLastNameAr());
        if (req.getPhoneNumber()   != null) employee.setPhoneNumber(req.getPhoneNumber());
        if (req.getVacationDaysPerYear() != null) employee.setVacationDaysPerYear(req.getVacationDaysPerYear());

        if (req.getRoles() != null && !req.getRoles().isEmpty()) {
            // Multi-role update — replace the roles set and elect a primary role.
            java.util.Set<Employee.Role> newRoles = new java.util.HashSet<>();
            for (String r : req.getRoles()) {
                try { newRoles.add(Employee.Role.valueOf(r)); }
                catch (IllegalArgumentException ex) { throw new IllegalArgumentException("Invalid role: " + r); }
            }
            employee.getRoles().clear();
            employee.getRoles().addAll(newRoles);
            employee.setRole(highestRole(newRoles));
        } else if (req.getRole() != null) {
            // Single-role fallback — replaces with exactly one role.
            try {
                Employee.Role r = Employee.Role.valueOf(req.getRole());
                employee.getRoles().clear();
                employee.getRoles().add(r);
                employee.setRole(r);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid role: " + req.getRole());
            }
        }

        if (req.getStatus() != null) {
            try { employee.setStatus(Employee.Status.valueOf(req.getStatus())); }
            catch (IllegalArgumentException ex) { throw new IllegalArgumentException("Invalid status: " + req.getStatus()); }
        }
        if (req.getDepartmentId() != null) {
            Department dept = departmentRepository.findById(req.getDepartmentId())
                    .orElseThrow(() -> new IllegalArgumentException("Department not found"));
            employee.setDepartment(dept);
        }

        employee = employeeRepository.save(employee);

        return EmployeeSummaryDto.builder()
                .fullNameEn(employee.getFullNameEn())
                .departmentNameEn(employee.getDepartment() != null ? employee.getDepartment().getNameEn() : null)
                .id(employee.getId())
                .nationalId(employee.getNationalId())
                .firstNameAr(employee.getFirstNameAr())
                .middleNameAr(employee.getMiddleNameAr())
                .lastNameAr(employee.getLastNameAr())
                .departmentId(employee.getDepartment() != null ? employee.getDepartment().getId() : null)
                .departmentNameAr(employee.getDepartment() != null ? employee.getDepartment().getNameAr() : null)
                .role(employee.getRole().name())
                .roles(employee.getRoles().stream().map(Employee.Role::name).toList())
                .status(employee.getStatus().name())
                .maskedPhone(maskPhone(employee.getPhoneNumber()))
                .vacationDaysPerYear(employee.getVacationDaysPerYear())
                .build();
    }

    // ── Delete employee (SYSTEM_ADMIN only) ─────────────────────────────────

    @Transactional
    public Map<String, Object> deleteEmployee(UUID employeeId, String adminNationalId) {
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found"));

        // Prevent self-deletion
        Employee admin = employeeRepository.findByNationalId(adminNationalId)
                .orElseThrow(() -> new IllegalStateException("Admin account not found"));
        if (admin.getId().equals(employee.getId())) {
            throw new IllegalStateException("You cannot delete your own account.");
        }

        String name = employee.getFirstNameAr() + " " + employee.getLastNameAr();
        employeeRepository.delete(employee);
        log.info("[ADMIN] Employee deleted: {} by admin {}", name, adminNationalId);

        return Map.of("message", "تم حذف الموظف بنجاح", "deletedName", name);
    }

    private String maskId(String id) {
        if (id == null || id.length() < 4) return "****";
        return "******" + id.substring(id.length() - 4);
    }

    private String maskPhone(String p) {
        if (p == null || p.length() < 4) return "****";
        return "*".repeat(p.length() - 4) + p.substring(p.length() - 4);
    }

    private String generateTemporaryPassword() {
        StringBuilder value = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            value.append(TEMP_PASSWORD_CHARS[secureRandom.nextInt(TEMP_PASSWORD_CHARS.length)]);
        }
        return value.toString();
    }
}
