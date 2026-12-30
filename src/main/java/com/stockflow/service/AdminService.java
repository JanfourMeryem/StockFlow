
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.*;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@Transactional
public class AdminService {
    public record UserView(Long id, String name, String email, String phone, Long departmentId,
                           boolean active, List<Long> roleIds, List<String> roles) {}
    public record RoleView(Long id, String name, boolean core, Set<String> permissions) {}

    private final Accounts accounts;
    private final Roles roles;
    private final Permissions permissions;
    private final Departments departments;
    private final Settings settings;
    private final PasswordEncoder passwords;
    private final ActivityService activity;

    public AdminService(Accounts accounts, Roles roles, Permissions permissions, Departments departments,
                        Settings settings, PasswordEncoder passwords, ActivityService activity) {
        this.accounts = accounts;
        this.roles = roles;
        this.permissions = permissions;
        this.departments = departments;
        this.settings = settings;
        this.passwords = passwords;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public Page<UserView> users(Actor actor, String search, Pageable page) {
        actor.require("users.manage");
        return accounts.findByDeletedAtIsNullAndNameContainingIgnoreCaseOrDeletedAtIsNullAndEmailContainingIgnoreCase(
                search, search, page).map(AdminService::view);
    }

    @Transactional(readOnly = true)
    public UserView user(Actor actor, Long id) {
        actor.require("users.manage");
        return view(account(id));
    }

    public UserView saveUser(Actor actor, Long id, AccountInput input) {
        actor.require("users.manage");
        accounts.lockAdministration();
        Account user = id == null ? new Account() : accounts.lockById(id)
                .filter(account -> account.deletedAt == null).orElseThrow(Failure::missing);
        var before = id == null ? null : view(user);
        var assigned = new LinkedHashSet<>(roles.findAllById(input.roleIds()));
        if (assigned.size() != input.roleIds().size()) {
            throw Failure.invalid("Un rôle sélectionné est introuvable.");
        }
        requireDelegation(actor, user.roles);
        requireDelegation(actor, assigned);
        if (actor.id().equals(id) && (!input.active() || !assigned.equals(user.roles))) {
            throw Failure.conflict("La désactivation et le changement de rôle de votre propre compte sont interdits.");
        }
        if (input.departmentId() != null && !departments.existsById(input.departmentId())) {
            throw Failure.invalid("Service introuvable.");
        }
        String email = input.email().strip().toLowerCase(Locale.ROOT);
        if (accounts.findByEmail(email).filter(other -> !other.id.equals(id)).isPresent()) {
            throw Failure.conflict("Cette adresse courriel est déjà utilisée.");
        }
        Instant now = Instant.now();
        if (id == null) {
            user.createdAt = now;
            setPassword(user, input.password(), now);
        } else if (input.password() != null && !input.password().isBlank()) {
            setPassword(user, input.password(), now);
        }
        user.name = input.name().strip();
        user.email = email;
        user.phone = input.phone();
        user.departmentId = input.departmentId();
        if (user.active != input.active()) {
            user.credentialsChangedAt = now;
        }
        if (id != null && user.roles.stream().anyMatch(role -> role.name.equals("super-admin"))
                && (!input.active() || assigned.stream().noneMatch(role -> role.name.equals("super-admin")))) {
            requireOtherAdmin(id);
        }
        user.active = input.active();
        user.roles.clear();
        user.roles.addAll(assigned);
        user.updatedAt = now;
        accounts.save(user);
        var after = view(user);
        activity.audit(actor, id == null ? "create" : "update", "user", user.id, before, after);
        return after;
    }

    public void deleteUser(Actor actor, Long id) {
        actor.require("users.manage");
        accounts.lockAdministration();
        if (id.equals(actor.id())) {
            throw Failure.conflict("Vous ne pouvez pas supprimer votre compte depuis cette page.");
        }
        var user = accounts.lockById(id).filter(account -> account.deletedAt == null).orElseThrow(Failure::missing);
        requireDelegation(actor, user.roles);
        if (user.roles.stream().anyMatch(role -> role.name.equals("super-admin"))) {
            requireOtherAdmin(id);
        }
        var before = view(user);
        user.active = false;
        user.deletedAt = Instant.now();
        user.updatedAt = user.deletedAt;
        user.credentialsChangedAt = user.deletedAt;
        activity.audit(actor, "delete", "user", id, before, null);
    }

    @Transactional(readOnly = true)
    public List<RoleView> roles(Actor actor) {
        if (!actor.can("users.manage")) {
            actor.require("roles.manage");
        }
        return roles.findAll(Sort.by("name")).stream().map(AdminService::view).toList();
    }

    @Transactional(readOnly = true)
    public List<String> permissionNames(Actor actor) {
        actor.require("roles.manage");
        return permissions.findAll(Sort.by("name")).stream().map(p -> p.name).toList();
    }

    public RoleView saveRole(Actor actor, Long id, RoleInput input) {
        actor.require("roles.manage");
        accounts.lockAdministration();
        Role role = id == null ? new Role() : roles.findById(id).orElseThrow(Failure::missing);
        var before = id == null ? null : view(role);
        requireDelegation(actor, List.of(role));
        if (!actor.permissions().containsAll(input.permissions())) {
            throw new AccessDeniedException("Vous ne pouvez déléguer que vos propres permissions.");
        }
        if (permissions.findAllById(input.permissions()).size() != input.permissions().size()) {
            throw Failure.invalid("Permission inconnue.");
        }
        if (role.core && !role.name.equals(input.name())) {
            throw Failure.conflict("Un rôle système ne peut pas être renommé.");
        }
        if ("super-admin".equals(role.name) && !input.permissions().containsAll(Set.of("roles.manage", "users.manage"))) {
            throw Failure.conflict("Le rôle super-admin doit conserver l’administration des utilisateurs et des rôles.");
        }
        if (roles.findByName(input.name()).filter(other -> !other.id.equals(id)).isPresent()) {
            throw Failure.conflict("Ce rôle existe déjà.");
        }
        role.name = input.name();
        role.permissions.clear();
        role.permissions.addAll(input.permissions());
        roles.save(role);
        var after = view(role);
        activity.audit(actor, id == null ? "create" : "update", "role", role.id, before, after);
        return after;
    }

    public void deleteRole(Actor actor, Long id) {
        actor.require("roles.manage");
        accounts.lockAdministration();
        Role role = roles.findById(id).orElseThrow(Failure::missing);
        requireDelegation(actor, List.of(role));
        if (role.core || accounts.existsWithRole(id)) {
            throw Failure.conflict("Ce rôle est protégé ou affecté à un utilisateur.");
        }
        activity.audit(actor, "delete", "role", id, view(role), null);
        roles.delete(role);
    }

    @Transactional(readOnly = true)
    public UserView profile(Actor actor) {
        return view(account(actor.id()));
    }

    public UserView updateProfile(Actor actor, ProfileInput input) {
        var user = accounts.lockById(actor.id()).orElseThrow(Failure::missing);
        var before = view(user);
        user.name = input.name().strip();
        user.phone = input.phone();
        user.updatedAt = Instant.now();
        var after = view(user);
        activity.audit(actor, "update", "user", user.id, before, after);
        return after;
    }

    public void changePassword(Actor actor, PasswordInput input) {
        var user = accounts.lockById(actor.id()).orElseThrow(Failure::missing);
        if (!passwords.matches(input.currentPassword(), user.passwordHash)) {
            throw Failure.invalid("Le mot de passe actuel est incorrect.");
        }
        setPassword(user, input.newPassword(), Instant.now());
        user.updatedAt = user.credentialsChangedAt;
        activity.audit(actor, "password_changed", "user", user.id, null, null);
    }

    @Transactional(readOnly = true)
    public String applicationName() {
        // The existing Flyway seed stays intact. Display the current brand for its legacy value.
        return settings.findById("app_name")
                .map(setting -> setting.value.strip())
                .filter(name -> !name.matches("(?iu)uemf[\\s\\p{Z}_-]*stock"))
                .orElse("StockFlow");
    }

    public String updateName(Actor actor, SettingInput input) {
        actor.require("settings.manage");
        var setting = settings.findById("app_name").orElseThrow(Failure::missing);
        var before = setting.value;
        setting.value = input.value().strip();
        activity.audit(actor, "update", "setting", 0L, before, setting.value);
        return setting.value;
    }

    private void requireOtherAdmin(Long id) {
        if (!accounts.existsOtherActiveAdmin(id)) {
            throw Failure.conflict("Au moins un super-administrateur actif doit être conservé.");
        }
    }

    private static void requireDelegation(Actor actor, Iterable<Role> roles) {
        for (Role role : roles) {
            if (!actor.permissions().containsAll(role.permissions)) {
                throw new AccessDeniedException("Ce rôle contient des permissions que vous ne détenez pas.");
            }
        }
    }

    private Account account(Long id) {
        return accounts.findById(id).filter(user -> user.deletedAt == null).orElseThrow(Failure::missing);
    }

    private void setPassword(Account user, String password, Instant now) {
        if (password == null || password.isBlank() || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw Failure.invalid("Le mot de passe doit contenir au moins 12 caractères et au maximum 72 octets.");
        }
        user.passwordHash = passwords.encode(password);
        user.credentialsChangedAt = now;
    }

    private static UserView view(Account user) {
        return new UserView(user.id, user.name, user.email, user.phone, user.departmentId, user.active,
                user.roles.stream().map(role -> role.id).sorted().toList(),
                user.roles.stream().map(role -> role.name).sorted().toList());
    }

    private static RoleView view(Role role) {
        return new RoleView(role.id, role.name, role.core, Set.copyOf(role.permissions));
    }
}
