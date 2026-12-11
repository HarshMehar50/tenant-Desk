package org.example.tenatdesk.user;

import org.example.tenatdesk.audit.AuditAction;
import org.example.tenatdesk.audit.AuditService;
import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ConflictException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.common.error.ResourceNotFoundException;
import org.example.tenatdesk.security.CurrentUser;
import org.example.tenatdesk.user.dto.CreateUserRequest;
import org.example.tenatdesk.user.dto.UpdateUserRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** All methods run inside the caller's tenant; row-level security keeps them there. */
@Service
@Transactional(readOnly = true)
public class UserService {

    static final String AUDIT_ENTITY = "USER";

    private final UserRepository users;
    private final Passwords passwords;
    private final AuditService audit;

    public UserService(UserRepository users, Passwords passwords, AuditService audit) {
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
    }

    /** Duplicates are checked here; a concurrent duplicate still hits uk_users_tenant_email (409). */
    @Transactional
    public User create(CreateUserRequest request) {
        String email = Passwords.normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new ConflictException("A user with email '%s' already exists".formatted(email));
        }
        User user = users.save(
                new User(email, passwords.hash(request.password()), request.fullName().strip(), request.role()));
        audit.record(AuditAction.USER_CREATED, AUDIT_ENTITY, user.getId());
        return user;
    }

    /** Another tenant's user id gives 404, exactly like a non-existent one. */
    public User get(UUID id) {
        return users.findById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    /**
     * The signed-in user, freshly loaded. Tokens stay valid until they expire, so this is where a
     * disabled account is stopped straight away for operations that use it.
     */
    public User currentUser() {
        User user = users.findById(CurrentUser.id())
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED, "Account no longer exists"));
        if (!user.isEnabled()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Your account is disabled");
        }
        return user;
    }

    public Page<User> list(Pageable pageable) {
        return users.findAll(pageable);
    }

    /**
     * Admins can't demote or disable themselves. That guarantees every tenant keeps at least one
     * enabled admin, so a company can never lock itself out.
     */
    @Transactional
    public User update(UUID id, UpdateUserRequest request, UUID actingUserId) {
        User user = get(id);
        boolean self = user.getId().equals(actingUserId);
        if (request.role() != null && request.role() != user.getRole()) {
            if (self) {
                throw new ConflictException("You cannot change your own role");
            }
            audit.recordChange(AuditAction.USER_UPDATED, AUDIT_ENTITY, id, "role", user.getRole(), request.role());
            user.changeRole(request.role());
        }
        if (request.enabled() != null && request.enabled() != user.isEnabled()) {
            if (self) {
                throw new ConflictException("You cannot disable your own account");
            }
            audit.recordChange(AuditAction.USER_UPDATED, AUDIT_ENTITY, id, "enabled", user.isEnabled(), request.enabled());
            user.setEnabled(request.enabled());
        }
        return user;
    }
}
