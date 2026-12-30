
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.Requests;
import com.stockflow.security.Actor;
import com.stockflow.security.AccountDetails;
import com.stockflow.service.Inputs.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import static com.stockflow.persistence.Model.RequestStatus.*;

@Service
@Transactional
public class RequestService {
    public enum Queue { own, chef, stock, visible }
    public record ItemView(Long id, Long articleId, String article, int requestedQuantity, Integer approvedQuantity, String unit) {}
    public record Summary(Long id, String code, Long requesterId, Long departmentId, RequestStatus status,
                          Priority priority, LocalDate neededDate, Instant createdAt) {}
    public record Detail(Summary summary, Long chefId, String chefComment, Instant chefDecidedAt,
                         Long stockManagerId, String stockComment, Instant stockDecidedAt, List<ItemView> items) {}
    private final Requests requests;
    private final CatalogService catalog;
    private final StockService stock;
    private final ActivityService activity;
    private final AccountDetails accountDetails;

    public RequestService(Requests requests, CatalogService catalog, StockService stock, ActivityService activity,
                          AccountDetails accountDetails) {
        this.requests = requests;
        this.catalog = catalog;
        this.stock = stock;
        this.activity = activity;
        this.accountDetails = accountDetails;
    }

    @Transactional(readOnly = true)
    public Page<Summary> list(Actor actor, Queue queue, RequestStatus status, String search, Pageable page) {
        Specification<SupplyRequest> scope = switch (queue) {
            case own -> {
                actor.require("requests.view.own");
                yield own(actor);
            }
            case chef -> {
                actor.require("requests.approve.chef");
                yield department(actor).and(withStatus(pending_chef));
            }
            case stock -> {
                actor.require("requests.validate.stock");
                yield withStatus(pending_stock);
            }
            case visible -> {
                if (actor.can("requests.validate.stock")) {
                    yield Specification.unrestricted();
                }
                Specification<SupplyRequest> allowed = (r, q, cb) -> cb.disjunction();
                if (actor.can("requests.view.own")) {
                    allowed = allowed.or(own(actor));
                }
                if (actor.can("requests.view.department")) {
                    allowed = allowed.or(department(actor));
                }
                if (!actor.can("requests.view.own") && !actor.can("requests.view.department")) {
                    throw new AccessDeniedException("Consultation des demandes non autorisée.");
                }
                yield allowed;
            }
        };
        if (status != null) {
            scope = scope.and(withStatus(status));
        }
        if (search != null && !search.isBlank()) {
            scope = scope.and((r, q, cb) -> cb.like(cb.lower(r.get("code")), CatalogService.contains(search), '\\'));
        }
        return requests.findAll(scope, page).map(RequestService::summary);
    }

    @Transactional(readOnly = true)
    public Detail detail(Actor actor, Long id) {
        var request = requests.findById(id).orElseThrow(Failure::missing);
        if (!canRead(actor, request)) {
            throw Failure.missing();
        }
        return detail(request);
    }

    public Detail submit(Actor actor, RequestInput input) {
        actor.require("requests.create");
        if (input.neededDate() != null && input.neededDate().isBefore(LocalDate.now())) {
            throw Failure.invalid("La date souhaitée doit être aujourd'hui ou ultérieure.");
        }
        checkDistinct(input.items());
        var request = new SupplyRequest();
        request.requesterId = actor.id();
        request.departmentId = actor.departmentId();
        request.status = pending_chef;
        request.priority = input.priority();
        request.neededDate = input.neededDate();
        request.createdAt = Instant.now();
        request.code = String.format(Locale.ROOT, "DEM-%d-%05d", LocalDate.now().getYear(), requests.nextReference());
        for (LineInput line : input.items()) {
            var article = catalog.activeArticle(line.articleId());
            if (article.status != ArticleStatus.active) {
                throw Failure.invalid("Un article sélectionné est inactif.");
            }
            var item = new RequestItem();
            item.request = request;
            item.articleId = article.id;
            item.requestedQuantity = line.quantity();
            item.unit = article.unit;
            request.items.add(item);
        }
        requests.save(request);
        var result = detail(request);
        activity.audit(actor, "submit", "request", request.id, null, result);
        activity.notifyDepartment("requests.approve.chef", request.departmentId, "request_submitted",
                "Demande à traiter : " + request.code, link(request));
        return result;
    }

    public Detail decide(Actor actor, Long id, DecisionInput input) {
        var request = requests.lock(id).orElseThrow(Failure::missing);
        var identity = actor;
        actor = accountDetails.activeActor(identity.id())
                .filter(current -> Objects.equals(current.credentialsChangedAt(), identity.credentialsChangedAt()))
                .orElseThrow(() -> new AccessDeniedException("Compte inactif ou session expirée."));
        var before = detail(request);
        switch (input.decision()) {
            case cancel -> {
                if (!actor.id().equals(request.requesterId)) {
                    throw Failure.missing();
                }
                requireStatus(request, pending_chef);
                request.status = cancelled;
            }
            case approve_chef, reject_chef -> {
                actor.require("requests.approve.chef");
                if (actor.departmentId() == null || !actor.departmentId().equals(request.departmentId)) {
                    throw Failure.missing();
                }
                requireStatus(request, pending_chef);
                boolean approved = input.decision() == DecisionType.approve_chef;
                requireRejectionReason(input, approved);
                request.status = approved ? pending_stock : rejected_by_chef;
                request.chefId = actor.id();
                request.chefDecidedAt = Instant.now();
                request.chefComment = input.comment();
                if (approved) {
                    activity.notifyPermission("requests.validate.stock", "request_approved",
                            "Demande prête pour le stock : " + request.code, link(request));
                } else {
                    notifyRequester(request, "Demande rejetée par le chef : ");
                }
            }
            case approve_stock, reject_stock -> {
                actor.require("requests.validate.stock");
                requireStatus(request, pending_stock);
                boolean approved = input.decision() == DecisionType.approve_stock;
                requireRejectionReason(input, approved);
                if (approved) {
                    assignQuantities(request, input);
                    stock.fulfill(actor, request);
                }
                request.status = approved ? completed : rejected_by_stock;
                request.stockManagerId = actor.id();
                request.stockDecidedAt = Instant.now();
                request.stockComment = input.comment();
                notifyRequester(request, approved ? "Demande terminée : " : "Demande rejetée par le stock : ");
            }
        }
        var after = detail(request);
        activity.audit(actor, input.decision().name(), "request", request.id, before, after);
        return after;
    }

    static boolean canRead(Actor actor, SupplyRequest request) {
        return actor.can("requests.validate.stock")
                || actor.can("requests.view.own") && actor.id().equals(request.requesterId)
                || actor.can("requests.view.department") && actor.departmentId() != null
                    && actor.departmentId().equals(request.departmentId);
    }

    static void assignQuantities(SupplyRequest request, DecisionInput input) {
        Set<Long> ids = new HashSet<>();
        request.items.forEach(item -> ids.add(item.id));
        if (input.quantities() != null && !ids.containsAll(input.quantities().keySet())) {
            throw Failure.invalid("Une ligne ne fait pas partie de la demande.");
        }
        for (RequestItem item : request.items) {
            var approved = input.quantities() == null ? null : input.quantities().get(item.id);
            if (approved != null && approved < 0) {
                throw Failure.invalid("Les quantités approuvées doivent être positives ou nulles.");
            }
            item.approvedQuantity = Objects.requireNonNullElse(approved, item.requestedQuantity);
        }
    }

    static void checkDistinct(List<LineInput> items) {
        var ids = new HashSet<Long>();
        if (items.isEmpty() || items.stream().anyMatch(item -> !ids.add(item.articleId()))) {
            throw Failure.invalid("Sélectionnez au moins un article et évitez les doublons.");
        }
    }

    private void notifyRequester(SupplyRequest request, String message) {
        activity.notifyUser(request.requesterId, "request_" + request.status, message + request.code, link(request));
    }

    private static String link(SupplyRequest request) {
        return "/requests/" + request.id;
    }

    private static void requireStatus(SupplyRequest request, RequestStatus expected) {
        if (request.status != expected) {
            throw Failure.conflict("Cette demande a déjà été traitée ou son statut ne permet pas cette action.");
        }
    }

    private static void requireRejectionReason(DecisionInput input, boolean approved) {
        if (!approved && (input.comment() == null || input.comment().isBlank())) {
            throw Failure.invalid("Le commentaire est obligatoire en cas de rejet.");
        }
    }

    private static Specification<SupplyRequest> own(Actor actor) {
        return (r, q, cb) -> cb.equal(r.get("requesterId"), actor.id());
    }

    private static Specification<SupplyRequest> department(Actor actor) {
        return (r, q, cb) -> actor.departmentId() == null ? cb.disjunction()
                : cb.equal(r.get("departmentId"), actor.departmentId());
    }

    private static Specification<SupplyRequest> withStatus(RequestStatus status) {
        return (r, q, cb) -> cb.equal(r.get("status"), status);
    }

    private static Summary summary(SupplyRequest request) {
        return new Summary(request.id, request.code, request.requesterId, request.departmentId, request.status,
                request.priority, request.neededDate, request.createdAt);
    }

    private Detail detail(SupplyRequest request) {
        var labels = catalog.articleLabels(request.items.stream().map(item -> item.articleId).toList());
        return new Detail(summary(request), request.chefId, request.chefComment, request.chefDecidedAt,
                request.stockManagerId, request.stockComment, request.stockDecidedAt,
                request.items.stream().map(item -> new ItemView(item.id, item.articleId, labels.get(item.articleId), item.requestedQuantity,
                        item.approvedQuantity, item.unit)).toList());
    }
}
