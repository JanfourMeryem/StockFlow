
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.*;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@Transactional
public class StockService {
    private final Articles articles;
    private final Stocks stocks;
    private final Movements movements;
    private final Suppliers suppliers;
    private final ActivityService activity;

    public StockService(Articles articles, Stocks stocks, Movements movements, Suppliers suppliers,
                        ActivityService activity) {
        this.articles = articles;
        this.stocks = stocks;
        this.movements = movements;
        this.suppliers = suppliers;
        this.activity = activity;
    }

    public Optional<Movement> move(Actor actor, MovementInput input) {
        actor.require("stock.manage");
        if (input.type() == MovementType.inventory) {
            throw Failure.invalid("Utilisez l'opération d'inventaire.");
        }
        if (input.type() == MovementType.adjustment && (input.reason() == null || input.reason().isBlank())) {
            throw Failure.invalid("Le motif est obligatoire pour un ajustement.");
        }
        if (input.supplierId() != null && (input.type() != MovementType.entry || !suppliers.existsById(input.supplierId()))) {
            throw Failure.invalid("Sélectionnez un fournisseur valide pour une entrée.");
        }
        return change(actor, input.articleId(), input.type(), input.quantity(), input.supplierId(), null, input.reason());
    }

    public List<Movement> inventory(Actor actor, InventoryInput input) {
        actor.require("stock.inventory");
        var result = new ArrayList<Movement>();
        input.counts().entrySet().stream().filter(entry -> entry.getValue() != null)
                .sorted(Map.Entry.comparingByKey()).forEach(entry ->
                        change(actor, entry.getKey(), MovementType.inventory, entry.getValue(), null, null,
                                "Inventaire physique").ifPresent(result::add));
        return List.copyOf(result);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void fulfill(Actor actor, SupplyRequest request) {
        actor.require("requests.validate.stock");
        request.items.stream().filter(item -> item.approvedQuantity > 0)
                .sorted(Comparator.comparing(item -> item.articleId))
                .forEach(item -> change(actor, item.articleId, MovementType.exit, item.approvedQuantity,
                        null, request.id, "Demande " + request.code));
    }

    @Transactional(readOnly = true)
    public Page<Movement> history(Actor actor, Long articleId, MovementType type, Instant from, Instant until, Pageable page) {
        if (!actor.can("stock.inventory")) {
            actor.require("stock.manage");
        }
        Specification<Movement> filter = Specification.unrestricted();
        if (articleId != null) {
            filter = filter.and((r, q, cb) -> cb.equal(r.get("articleId"), articleId));
        }
        if (type != null) {
            filter = filter.and((r, q, cb) -> cb.equal(r.get("type"), type));
        }
        if (from != null) {
            filter = filter.and((r, q, cb) -> cb.greaterThanOrEqualTo(r.get("movedAt"), from));
        }
        if (until != null) {
            filter = filter.and((r, q, cb) -> cb.lessThan(r.get("movedAt"), until));
        }
        return movements.findAll(filter, page);
    }

    @Transactional(readOnly = true)
    public Movement movement(Actor actor, Long id) {
        if (!actor.can("stock.inventory")) {
            actor.require("stock.manage");
        }
        return movements.findById(id).orElseThrow(Failure::missing);
    }

    private Optional<Movement> change(Actor actor, Long articleId, MovementType type, int quantity,
                                      Long supplierId, Long requestId, String reason) {
        var article = articles.lockActiveRecord(articleId).orElseThrow(Failure::missing);
        var stock = stocks.lock(articleId).orElseThrow(() -> new IllegalStateException("Stock article manquant."));
        int before = stock.quantity;
        int after = resultingQuantity(before, type, quantity);
        if (before == after) {
            return Optional.empty();
        }
        var movement = new Movement();
        movement.articleId = articleId;
        movement.type = type;
        movement.quantity = Math.abs(after - before);
        movement.previousQuantity = before;
        movement.newQuantity = after;
        movement.supplierId = supplierId;
        movement.requestId = requestId;
        movement.reason = reason;
        movement.performedBy = actor.id();
        movement.movedAt = Instant.now();
        stock.quantity = after;
        stock.updatedBy = actor.id();
        stock.lastMovementAt = movement.movedAt;
        movements.save(movement);
        activity.audit(actor, type.name(), "stock", articleId, Map.of("quantity", before), movement);
        if (after <= article.minimumQuantity) {
            activity.notifyPermission("stock.manage", "low_stock", "Stock faible : " + article.designation,
                    "/articles/" + articleId);
        }
        return Optional.of(movement);
    }

    static int resultingQuantity(int before, MovementType type, int quantity) {
        if (quantity < 0 || quantity == 0 && (type == MovementType.entry || type == MovementType.exit)) {
            throw Failure.invalid("La quantité doit être positive pour une entrée ou une sortie.");
        }
        return switch (type) {
            case entry -> {
                if (Integer.MAX_VALUE - before < quantity) {
                    throw Failure.conflict("La quantité maximale de stock serait dépassée.");
                }
                yield before + quantity;
            }
            case exit -> {
                if (quantity > before) {
                    throw Failure.conflict("Stock insuffisant.");
                }
                yield before - quantity;
            }
            case adjustment, inventory -> quantity;
        };
    }
}
