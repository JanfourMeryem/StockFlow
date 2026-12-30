
package com.stockflow.web;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.*;
import com.stockflow.service.Inputs.*;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.stockflow.web.Screens.*;

@Controller
public class HomePages {
    private final AdminService admin;
    private final ActivityService activity;
    private final CatalogService catalog;
    private final RequestService requests;
    private final OrderService orders;
    private final DashboardService dashboard;

    public HomePages(AdminService admin, ActivityService activity, CatalogService catalog, RequestService requests,
                     OrderService orders, DashboardService dashboard) {
        this.admin = admin;
        this.activity = activity;
        this.catalog = catalog;
        this.requests = requests;
        this.orders = orders;
        this.dashboard = dashboard;
    }

    @GetMapping("/login")
    String login(@AuthenticationPrincipal Actor actor) { return actor == null ? "login" : "redirect:/"; }

    @GetMapping("/")
    String dashboard(@AuthenticationPrincipal Actor actor, Model model) {
        model.addAttribute("title", "Tableau de bord");
        var stats = new ArrayList<Row>();
        var single = ApiSupport.page(0, 1, Sort.by("id"));
        if (actor.can("articles.view")) {
            stats.add(row(List.of(new Link("Articles", "/articles")), "Articles",
                    catalog.articleCount(actor, new CatalogService.ArticleFilter("", null, null, null, false))));
            stats.add(row(List.of(new Link("Stock faible", "/articles?low_stock=1")), "Stock faible",
                    catalog.articleCount(actor, new CatalogService.ArticleFilter("", null, null, null, true))));
        }
        if (actor.can("requests.view.own")) {
            stats.add(row(List.of(new Link("Mes demandes", "/requests?queue=own")), "Mes demandes",
                    requests.list(actor, RequestService.Queue.own, null, "", single).getTotalElements()));
        }
        if (actor.can("requests.approve.chef")) {
            stats.add(row(List.of(new Link("Demandes à approuver", "/requests?queue=chef")), "Demandes à approuver",
                    requests.list(actor, RequestService.Queue.chef, null, "", single).getTotalElements()));
        }
        if (actor.can("requests.validate.stock")) {
            stats.add(row(List.of(new Link("Demandes à valider", "/requests?queue=stock")), "Demandes à valider",
                    requests.list(actor, RequestService.Queue.stock, null, "", single).getTotalElements()));
        }
        if (actor.can("orders.manage")) {
            stats.add(row(List.of(new Link("Commandes", "/orders")), "Commandes fournisseurs",
                    orders.list(actor, "", null, OrderStatus.ordered, single).getTotalElements()));
        }
        if (actor.can("statistics.view")) {
            model.addAttribute("movementPoints", dashboard.movements(actor));
        }
        if (actor.can("requests.view.own")) {
            model.addAttribute("requestCounts", dashboard.requests(actor));
        }
        model.addAttribute("stats", stats);
        model.addAttribute("notices", activity.notifications(actor, ApiSupport.page(0, 5, Sort.unsorted())).getContent());
        return "dashboard";
    }

    @GetMapping("/notifications")
    String notifications(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "0") int page,
                         Model model, HttpServletRequest request) {
        var notices = activity.notifications(actor, ApiSupport.page(page, 20, Sort.unsorted()));
        model.addAttribute("title", "Notifications");
        model.addAttribute("notices", notices.getContent());
        pagination(model, request, notices);
        return "notifications";
    }

    @PostMapping("/notifications/{id}/read")
    String read(@AuthenticationPrincipal Actor actor, @PathVariable UUID id) {
        activity.markRead(actor, id);
        return "redirect:/notifications";
    }

    @PostMapping("/notifications/read-all")
    String readAll(@AuthenticationPrincipal Actor actor) {
        activity.markAllRead(actor);
        return "redirect:/notifications";
    }

    @GetMapping("/profile")
    String profile(@AuthenticationPrincipal Actor actor, Model model) {
        var user = admin.profile(actor);
        model.addAttribute("actions", List.of(new Link("Mot de passe", "/profile/password")));
        return form(model, "Profil", "/profile", "/", List.of(field("name", "Nom", "text", user.name(), true),
                field("phone", "Téléphone", "tel", user.phone(), false)));
    }

    @PostMapping("/profile")
    String profile(@AuthenticationPrincipal Actor actor, @Valid @ModelAttribute ProfileInput input, RedirectAttributes flash) {
        admin.updateProfile(actor, input);
        flash.addFlashAttribute("success", "Profil mis à jour.");
        return "redirect:/profile";
    }

    @GetMapping("/profile/password")
    String password(Model model) {
        return form(model, "Modifier le mot de passe", "/profile/password", "/profile", List.of(
                field("currentPassword", "Mot de passe actuel", "password", null, true),
                field("newPassword", "Nouveau mot de passe", "password", null, true)));
    }

    @PostMapping("/profile/password")
    String password(@AuthenticationPrincipal Actor actor, @Valid @ModelAttribute PasswordInput input) {
        admin.changePassword(actor, input);
        return "redirect:/login";
    }
}
