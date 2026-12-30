
package com.stockflow.web;

import com.stockflow.persistence.Model.AuditLog;
import com.stockflow.security.Actor;
import com.stockflow.service.*;
import com.stockflow.service.AdminService.*;
import com.stockflow.service.Inputs.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.stockflow.web.ApiSupport.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "basic")
public class AdminApi {
    private final AdminService admin;
    private final ActivityService activity;
    private final DashboardService dashboard;

    public AdminApi(AdminService admin, ActivityService activity, DashboardService dashboard) {
        this.admin = admin;
        this.activity = activity;
        this.dashboard = dashboard;
    }

    @GetMapping("/dashboard/movements")
    List<DashboardService.MovementPoint> movements(@AuthenticationPrincipal Actor actor) {
        return dashboard.movements(actor);
    }

    @GetMapping("/dashboard/my-requests")
    DashboardService.RequestCounts requestCounts(@AuthenticationPrincipal Actor actor) {
        return dashboard.requests(actor);
    }

    @GetMapping("/csrf")
    CsrfToken csrf(CsrfToken token) { return token; }

    @GetMapping("/users")
    ResultPage<UserView> users(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search,
                               @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(admin.users(actor, search, page(page, size, Sort.by("name", "id"))));
    }

    @GetMapping("/users/{id}")
    UserView user(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { return admin.user(actor, id); }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    UserView create(@AuthenticationPrincipal Actor actor, @Valid @RequestBody AccountInput input) {
        return admin.saveUser(actor, null, input);
    }

    @PutMapping("/users/{id}")
    UserView edit(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody AccountInput input) {
        return admin.saveUser(actor, id, input);
    }

    @DeleteMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { admin.deleteUser(actor, id); }

    @GetMapping("/roles")
    List<RoleView> roles(@AuthenticationPrincipal Actor actor) { return admin.roles(actor); }

    @GetMapping("/roles/{id}")
    RoleView role(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        actor.require("roles.manage");
        return admin.roles(actor).stream().filter(role -> id.equals(role.id())).findFirst().orElseThrow(Failure::missing);
    }

    @GetMapping("/permissions")
    List<String> permissions(@AuthenticationPrincipal Actor actor) { return admin.permissionNames(actor); }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    RoleView createRole(@AuthenticationPrincipal Actor actor, @Valid @RequestBody RoleInput input) {
        return admin.saveRole(actor, null, input);
    }

    @PutMapping("/roles/{id}")
    RoleView updateRole(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody RoleInput input) {
        return admin.saveRole(actor, id, input);
    }

    @DeleteMapping("/roles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRole(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { admin.deleteRole(actor, id); }

    @GetMapping("/profile")
    UserView profile(@AuthenticationPrincipal Actor actor) { return admin.profile(actor); }

    @PutMapping("/profile")
    UserView editProfile(@AuthenticationPrincipal Actor actor, @Valid @RequestBody ProfileInput input) {
        return admin.updateProfile(actor, input);
    }

    @PutMapping("/profile/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void password(@AuthenticationPrincipal Actor actor, @Valid @RequestBody PasswordInput input) {
        admin.changePassword(actor, input);
    }

    @PutMapping("/settings/application-name")
    Map<String, String> setting(@AuthenticationPrincipal Actor actor, @Valid @RequestBody SettingInput input) {
        return Map.of("applicationName", admin.updateName(actor, input));
    }

    @GetMapping("/audit-logs")
    ResultPage<AuditLog> audit(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String subject,
                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(activity.audits(actor, subject, page(page, size, Sort.unsorted())));
    }

    @GetMapping("/notifications")
    ResultPage<ActivityService.Notice> notifications(@AuthenticationPrincipal Actor actor,
                                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(activity.notifications(actor, page(page, size, Sort.unsorted())));
    }

    @GetMapping("/notifications/unread")
    Map<String, Long> unread(@AuthenticationPrincipal Actor actor) { return Map.of("count", activity.unread(actor)); }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@AuthenticationPrincipal Actor actor, @PathVariable UUID id) { activity.markRead(actor, id); }

    @PostMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(@AuthenticationPrincipal Actor actor) { activity.markAllRead(actor); }
}
