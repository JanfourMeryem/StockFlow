
package com.stockflow.web;

import com.stockflow.security.Actor;
import com.stockflow.service.*;
import com.stockflow.service.Inputs.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

import static com.stockflow.web.Screens.*;

@Controller
public class AdminPages {
    private final AdminService admin;
    private final CatalogService catalog;
    private final ActivityService activity;

    public AdminPages(AdminService admin, CatalogService catalog, ActivityService activity) {
        this.admin = admin;
        this.catalog = catalog;
        this.activity = activity;
    }

    @GetMapping("/admin/users")
    String users(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search,
                 @RequestParam(defaultValue = "0") int page, Model model, HttpServletRequest request) {
        var result = admin.users(actor, search, ApiSupport.page(page, 25, Sort.by("name", "id")));
        pagination(model, request, result);
        model.addAttribute("filters", List.of(field("search", "Rechercher", "search", search, false)));
        return table(model, "Utilisateurs", List.of("Nom", "Courriel", "Téléphone", "Rôles", "Statut"),
                result.map(u -> row(List.of(new Link("Modifier", "/admin/users/" + u.id() + "/edit")), u.name(),
                        u.email(), u.phone(), String.join(", ", u.roles()), u.active() ? "Actif" : "Inactif")).getContent(),
                List.of(new Link("Nouvel utilisateur", "/admin/users/new")));
    }

    @GetMapping({"/admin/users/new", "/admin/users/{id}/edit"})
    String userForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require("users.manage");
        var user = id == null ? null : admin.user(actor, id);
        if (!actor.id().equals(id)) {
            CatalogPages.deleteAction(model, "admin/users", id);
        }
        return form(model, "Utilisateur", CatalogPages.path("admin/users", id), "/admin/users", List.of(
                field("name", "Nom", "text", user == null ? null : user.name(), true),
                field("email", "Courriel", "email", user == null ? null : user.email(), true),
                field("password", id == null ? "Mot de passe" : "Nouveau mot de passe (facultatif)", "password", null, id == null),
                field("phone", "Téléphone", "tel", user == null ? null : user.phone(), false),
                select("departmentId", "Service", user == null ? null : user.departmentId(),
                        catalog.departments(actor).stream().map(d -> option(d.id, d.name)).toList(), false),
                select("active", "Statut", user == null || user.active(),
                        List.of(option(true, "Actif"), option(false, "Inactif")), true),
                multiple("roleIds", "Rôles", user == null ? List.of() : user.roleIds(), admin.roles(actor).stream()
                        .filter(role -> actor.permissions().containsAll(role.permissions()))
                        .map(role -> option(role.id(), role.name())).toList(), true)));
    }

    @PostMapping({"/admin/users", "/admin/users/{id}"})
    String saveUser(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                    @Valid @ModelAttribute AccountInput input, RedirectAttributes flash) {
        admin.saveUser(actor, id, input);
        flash.addFlashAttribute("success", "Utilisateur enregistré.");
        return "redirect:/admin/users";
    }

    @PostMapping("/admin/users/{id}/delete")
    String deleteUser(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        admin.deleteUser(actor, id);
        flash.addFlashAttribute("success", "Utilisateur supprimé.");
        return "redirect:/admin/users";
    }

    @GetMapping("/admin/roles")
    String roles(@AuthenticationPrincipal Actor actor, Model model) {
        actor.require("roles.manage");
        return table(model, "Rôles", List.of("Nom", "Type", "Permissions"), admin.roles(actor).stream()
                .map(r -> row(List.of(new Link("Modifier", "/admin/roles/" + r.id() + "/edit")), r.name(),
                        r.core() ? "Système" : "Personnalisé", r.permissions().size())).toList(),
                List.of(new Link("Nouveau rôle", "/admin/roles/new")));
    }

    @GetMapping({"/admin/roles/new", "/admin/roles/{id}/edit"})
    String roleForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require("roles.manage");
        var role = id == null ? null : admin.roles(actor).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow(Failure::missing);
        if (role != null && !role.core()) {
            CatalogPages.deleteAction(model, "admin/roles", id);
        }
        return form(model, "Rôle", CatalogPages.path("admin/roles", id), "/admin/roles", List.of(
                field("name", "Nom", role != null && role.core() ? "readonly" : "text", role == null ? null : role.name(), true),
                multiple("permissions", "Permissions", role == null ? List.of() : role.permissions().stream().toList(),
                        admin.permissionNames(actor).stream().filter(actor.permissions()::contains)
                                .map(p -> option(p, p)).toList(), false)));
    }

    @PostMapping({"/admin/roles", "/admin/roles/{id}"})
    String saveRole(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                    @Valid @ModelAttribute RoleInput input, RedirectAttributes flash) {
        admin.saveRole(actor, id, input);
        flash.addFlashAttribute("success", "Rôle enregistré.");
        return "redirect:/admin/roles";
    }

    @PostMapping("/admin/roles/{id}/delete")
    String deleteRole(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        admin.deleteRole(actor, id);
        flash.addFlashAttribute("success", "Rôle supprimé.");
        return "redirect:/admin/roles";
    }

    @GetMapping("/admin/audit")
    String audit(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String subject,
                 @RequestParam(defaultValue = "0") int page, Model model, HttpServletRequest request) {
        var result = activity.audits(actor, subject, ApiSupport.page(page, 25, Sort.unsorted()));
        pagination(model, request, result);
        model.addAttribute("filters", List.of(field("subject", "Type de ressource", "search", subject, false)));
        return table(model, "Journal d'audit", List.of("Date", "Acteur", "Action", "Ressource", "Avant", "Après"),
                result.map(a -> row(List.of(), a.createdAt, a.actorId, a.action, a.subjectType + " #" + a.subjectId,
                        a.oldValues, a.newValues)).getContent(), List.of());
    }

    @GetMapping("/admin/settings")
    String settings(@AuthenticationPrincipal Actor actor, Model model) {
        actor.require("settings.manage");
        return form(model, "Paramètres", "/admin/settings", "/",
                List.of(field("value", "Nom de l'application", "text", admin.applicationName(), true)));
    }

    @PostMapping("/admin/settings")
    String settings(@AuthenticationPrincipal Actor actor, @Valid @ModelAttribute SettingInput input, RedirectAttributes flash) {
        admin.updateName(actor, input);
        flash.addFlashAttribute("success", "Paramètres enregistrés.");
        return "redirect:/admin/settings";
    }
}
