package org.example.tenatdesk.user;

import org.example.tenatdesk.common.error.ConflictException;
import org.example.tenatdesk.common.error.ResourceNotFoundException;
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

    private final UserRepository users;
    private final Passwords passwords;

    public UserService(UserRepository users, Passwords passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    /** Duplicates are checked here; a concurrent duplicate still hits uk_users_tenant_email (409). */
    @Transactional
    public User create(CreateUserRequest request) {
        String email = Passwords.normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new ConflictException("A user with email '%s' already exists".formatted(email));
        }
        return users.save(new User(email, passwords.hash(request.password()), request.fullName().strip(), request.role()));
    }

    /** Another tenant's user id gives 404, exactly like a non-existent one. */
    public User get(UUID id) {
        return users.findById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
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
            user.changeRole(request.role());
        }
        if (request.enabled() != null && request.enabled() != user.isEnabled()) {
            if (self) {
                throw new ConflictException("You cannot disable your own account");
            }
            user.setEnabled(request.enabled());
        }
        return user;
    }
}
