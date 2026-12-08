package org.example.tenatdesk.user;

import jakarta.validation.Valid;
import org.example.tenatdesk.common.web.PageResponse;
import org.example.tenatdesk.security.CurrentUser;
import org.example.tenatdesk.user.dto.CreateUserRequest;
import org.example.tenatdesk.user.dto.UpdateUserRequest;
import org.example.tenatdesk.user.dto.UserResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** Any signed-in tenant user. */
    @GetMapping("/me")
    UserResponse me() {
        return UserResponse.from(userService.get(CurrentUser.id()));
    }

    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('ADMIN', 'AGENT')")
    PageResponse<UserResponse> list(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.ASC) Pageable pageable) {
        return PageResponse.from(userService.list(pageable), UserResponse::from);
    }

    @GetMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'AGENT')")
    UserResponse get(@PathVariable UUID id) {
        return UserResponse.from(userService.get(id));
    }

    @PostMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        User user = userService.create(request);
        return ResponseEntity.created(URI.create("/api/users/" + user.getId())).body(UserResponse.from(user));
    }

    @PatchMapping("/users/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    UserResponse update(@PathVariable UUID id, @RequestBody UpdateUserRequest request) {
        return UserResponse.from(userService.update(id, request, CurrentUser.id()));
    }
}
