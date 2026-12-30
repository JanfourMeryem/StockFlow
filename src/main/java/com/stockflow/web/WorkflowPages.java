
package com.stockflow.web;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.*;
import com.stockflow.service.Inputs.*;
import com.stockflow.service.RequestService.Queue;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static com.stockflow.web.Screens.*;

@Controller
public class WorkflowPages {
    private final CatalogService catalog;
    private final StockService stock;
    private final RequestService requests;
    private final OrderService orders;

    public WorkflowPages(CatalogService catalog, StockService stock, RequestService requests, OrderService orders) {
        this.catalog = catalog;
        this.stock = stock;
        this.requests = requests;
        this.orders = orders;
    }

    @GetMapping("/stock/movements")
    String history(@AuthenticationPrincipal Actor actor, @RequestParam(required = false) Long articleId,
                   @RequestParam(required = false) MovementType type, @RequestParam(required = false) LocalDate from,
                   @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") int page,
                   Model model, HttpServletRequest request) {
        var zone = ZoneId.systemDefault();
        var moves = stock.history(actor, articleId, type, from == null ? null : from.atStartOfDay(zone).toInstant(),
                to == null ? null : to.plusDays(1).atStartOfDay(zone).toInstant(),
                ApiSupport.page(page, 25, Sort.by(Sort.Direction.DESC, "movedAt", "id")));
        var actions = new ArrayList<Link>();
        if (actor.can("stock.manage")) {
            actions.add(new Link("Entrée", "/stock/movements/new?type=entry"));
            actions.add(new Link("Sortie", "/stock/movements/new?type=exit"));
            actions.add(new Link("Ajustement", "/stock/movements/new?type=adjustment"));
        }
        if (actor.can("stock.inventory")) {
            actions.add(new Link("Inventaire", "/stock/inventory"));
        }
        if (actor.can("exports.generate")) {
            var export = org.springframework.web.util.UriComponentsBuilder.fromPath("/exports/movements.csv");
            if (articleId != null) { export.queryParam("articleId", articleId); }
            if (type != null) { export.queryParam("type", type); }
            if (from != null) { export.queryParam("from", from.atStartOfDay(zone).toInstant()); }
            if (to != null) { export.queryParam("until", to.plusDays(1).atStartOfDay(zone).toInstant()); }
            actions.add(new Link("Export CSV", export.build().toUriString()));
        }
        model.addAttribute("filters", List.of(field("articleId", "N° article", "number", articleId, false),
                select("type", "Type", type, choices(MovementType.values()), false),
                field("from", "Du", "date", from, false), field("to", "Au", "date", to, false)));
        pagination(model, request, moves);
        return table(model, "Mouvements de stock", List.of("Article", "Type", "Quantité", "Avant", "Après", "Date", "Motif"),
                moves.map(m -> row(m.type == MovementType.entry ? List.of(new Link("Bon d'entrée", "/documents/entry/" + m.id)) : List.of(),
                        m.articleId, m.type, m.quantity, m.previousQuantity, m.newQuantity, m.movedAt, m.reason)).getContent(), actions);
    }

    @GetMapping("/stock/movements/new")
    String movement(@AuthenticationPrincipal Actor actor, @RequestParam MovementType type, Model model) {
        actor.require("stock.manage");
        if (type == MovementType.inventory) {
            throw Failure.invalid("Utilisez l'écran d'inventaire.");
        }
        var fields = new ArrayList<Field>();
        fields.add(field("type", "", "hidden", type, true));
        fields.add(select("articleId", "Article", null, articleOptions(actor), true));
        fields.add(field("quantity", type == MovementType.adjustment ? "Nouvelle quantité" : "Quantité", "number", null, true));
        if (type == MovementType.entry) {
            fields.add(select("supplierId", "Fournisseur", null, supplierOptions(actor), false));
        }
        fields.add(field("reason", "Motif", "textarea", null, type == MovementType.adjustment));
        return form(model, display(type) + " de stock", "/stock/movements", "/stock/movements", fields);
    }

    @PostMapping("/stock/movements")
    String move(@AuthenticationPrincipal Actor actor, @Valid @ModelAttribute MovementInput input, RedirectAttributes flash) {
        stock.move(actor, input);
        flash.addFlashAttribute("success", "Mouvement enregistré.");
        return "redirect:/stock/movements";
    }

    @GetMapping("/stock/inventory")
    String inventory(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "0") int page,
                     Model model, HttpServletRequest request) {
        actor.require("stock.inventory");
        var articles = catalog.articles(actor, new CatalogService.ArticleFilter("", null, null, ArticleStatus.active, false),
                ApiSupport.page(page, 100, Sort.by("designation", "id")));
        model.addAttribute("title", "Inventaire physique");
        model.addAttribute("articles", articles.getContent());
        pagination(model, request, articles);
        return "inventory";
    }

    @PostMapping("/stock/inventory")
    String inventory(@AuthenticationPrincipal Actor actor, @Valid @ModelAttribute InventoryInput input, RedirectAttributes flash) {
        stock.inventory(actor, input);
        flash.addFlashAttribute("success", "Comptage enregistré.");
        return "redirect:/stock/movements";
    }

    @GetMapping("/requests")
    String requests(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "visible") Queue queue,
                    @RequestParam(required = false) RequestStatus status, @RequestParam(defaultValue = "") String search,
                    @RequestParam(defaultValue = "0") int page, Model model, HttpServletRequest request) {
        var result = requests.list(actor, queue, status, search, ApiSupport.page(page, 25, WorkflowApi.newest()));
        var actions = new ArrayList<Link>();
        if (actor.can("requests.create")) {
            actions.add(new Link("Nouvelle demande", "/requests/new"));
        }
        if (actor.can("exports.generate")) {
            var export = org.springframework.web.util.UriComponentsBuilder.fromPath("/exports/requests.csv")
                    .queryParam("queue", queue).queryParam("search", search);
            if (status != null) { export.queryParam("status", status); }
            actions.add(new Link("Export CSV", export.build().encode().toUriString()));
        }
        String title = switch (queue) {
            case own -> "Mes demandes";
            case chef -> "Demandes à approuver";
            case stock -> "Demandes à valider";
            case visible -> "Demandes internes";
        };
        model.addAttribute("filters", List.of(field("queue", "", "hidden", queue, true),
                field("search", "Référence", "search", search, false),
                select("status", "Statut", status, choices(RequestStatus.values()), false)));
        pagination(model, request, result);
        return table(model, title, List.of("Référence", "Demandeur", "Service", "Statut", "Priorité", "Date souhaitée"),
                result.map(r -> row(List.of(new Link("Voir", "/requests/" + r.id())), r.code(), r.requesterId(),
                        r.departmentId(), r.status(), r.priority(), r.neededDate())).getContent(), actions);
    }

    @GetMapping("/requests/new")
    String requestForm(@AuthenticationPrincipal Actor actor, Model model) {
        actor.require("requests.create");
        lines(model, actor, List.of(new Line("", "1")));
        return form(model, "Nouvelle demande", "/requests", "/requests?queue=own", List.of(
                select("priority", "Priorité", Priority.normal, choices(Priority.values()), true),
                field("neededDate", "Date souhaitée", "date", null, false)));
    }

    @PostMapping("/requests")
    String submit(@AuthenticationPrincipal Actor actor, @Valid @ModelAttribute RequestInput input, RedirectAttributes flash) {
        var request = requests.submit(actor, input);
        flash.addFlashAttribute("success", "Demande envoyée.");
        return "redirect:/requests/" + request.summary().id();
    }

    @GetMapping("/requests/{id}")
    String request(@AuthenticationPrincipal Actor actor, @PathVariable Long id, Model model) {
        var detail = requests.detail(actor, id);
        model.addAttribute("title", detail.summary().code());
        model.addAttribute("detail", detail);
        var decisions = new ArrayList<Option>();
        var state = detail.summary().status();
        if (state == RequestStatus.pending_chef) {
            if (actor.id().equals(detail.summary().requesterId())) {
                decisions.add(option(DecisionType.cancel, "Annuler la demande"));
            }
            if (actor.can("requests.approve.chef") && actor.departmentId() != null
                    && actor.departmentId().equals(detail.summary().departmentId())) {
                decisions.add(option(DecisionType.approve_chef, "Approuver"));
                decisions.add(option(DecisionType.reject_chef, "Rejeter"));
            }
        }
        if (state == RequestStatus.pending_stock && actor.can("requests.validate.stock")) {
            decisions.add(option(DecisionType.approve_stock, "Valider la sortie"));
            decisions.add(option(DecisionType.reject_stock, "Rejeter"));
        }
        model.addAttribute("decisions", decisions);
        model.addAttribute("canFill", decisions.stream().anyMatch(option -> option.value().equals("approve_stock")));
        return "request";
    }

    @PostMapping("/requests/{id}/decision")
    String decision(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @ModelAttribute DecisionInput input, RedirectAttributes flash) {
        requests.decide(actor, id, input);
        flash.addFlashAttribute("success", "Décision enregistrée.");
        return "redirect:/requests/" + id;
    }

    @GetMapping("/orders")
    String orders(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search,
                  @RequestParam(required = false) OrderStatus status, @RequestParam(required = false) Long supplierId,
                  @RequestParam(defaultValue = "0") int page, Model model, HttpServletRequest request) {
        var result = orders.list(actor, search, supplierId, status, ApiSupport.page(page, 25, WorkflowApi.newest()));
        model.addAttribute("filters", List.of(field("search", "Référence", "search", search, false),
                select("supplierId", "Fournisseur", supplierId, supplierOptions(actor), false),
                select("status", "Statut", status, choices(OrderStatus.values()), false)));
        pagination(model, request, result);
        return table(model, "Commandes fournisseurs", List.of("Référence", "Fournisseur", "Statut", "Date prévue"),
                result.map(o -> row(List.of(new Link("Voir", "/orders/" + o.id())), o.code(), o.supplierId(), o.status(),
                        o.expectedDate())).getContent(), List.of(new Link("Nouvelle commande", "/orders/new")));
    }

    @GetMapping({"/orders/new", "/orders/{id}/edit"})
    String orderForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require("orders.manage");
        var order = id == null ? null : orders.detail(actor, id);
        if (order != null && order.summary().status() != OrderStatus.draft) {
            throw Failure.conflict("Seul un brouillon peut être modifié.");
        }
        lines(model, actor, order == null ? List.of(new Line("", "1")) : order.items().stream()
                .map(item -> new Line(item.articleId().toString(), Integer.toString(item.quantity()))).toList());
        return form(model, id == null ? "Nouvelle commande" : "Modifier la commande", CatalogPages.path("orders", id),
                "/orders", List.of(select("supplierId", "Fournisseur", order == null ? null : order.summary().supplierId(),
                            supplierOptions(actor), true),
                        field("expectedDate", "Date prévue", "date", order == null ? null : order.summary().expectedDate(), false),
                        field("note", "Note", "textarea", order == null ? null : order.note(), false)));
    }

    @PostMapping({"/orders", "/orders/{id}"})
    String saveOrder(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                     @Valid @ModelAttribute OrderInput input, RedirectAttributes flash) {
        var result = id == null ? orders.create(actor, input) : orders.edit(actor, id, input);
        flash.addFlashAttribute("success", "Commande enregistrée.");
        return "redirect:/orders/" + result.summary().id();
    }

    @GetMapping("/orders/{id}")
    String order(@AuthenticationPrincipal Actor actor, @PathVariable Long id, Model model) {
        var detail = orders.detail(actor, id);
        model.addAttribute("title", detail.summary().code());
        model.addAttribute("detail", detail);
        model.addAttribute("supplier", catalog.supplier(actor, detail.summary().supplierId()).name);
        return "order";
    }

    @PostMapping("/orders/{id}/status")
    String changeOrder(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @ModelAttribute OrderDecision input, RedirectAttributes flash) {
        orders.transition(actor, id, input.status());
        flash.addFlashAttribute("success", "Statut de la commande mis à jour.");
        return "redirect:/orders/" + id;
    }

    @PostMapping("/orders/{id}/delete")
    String deleteOrder(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        orders.delete(actor, id);
        flash.addFlashAttribute("success", "Brouillon supprimé.");
        return "redirect:/orders";
    }

    private void lines(Model model, Actor actor, List<Line> lines) {
        model.addAttribute("lines", lines);
        model.addAttribute("articleOptions", articleOptions(actor));
    }

    private List<Option> articleOptions(Actor actor) {
        return catalog.activeOptions(actor).stream().map(a -> option(a.id(), a.code() + " — " + a.designation())).toList();
    }

    private List<Option> supplierOptions(Actor actor) {
        return catalog.suppliers(actor).stream().map(s -> option(s.id, s.name)).toList();
    }
}
