
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.Orders;
import com.stockflow.persistence.Repositories.Suppliers;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.OrderInput;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class OrderService {
    public record Line(Long articleId, String article, int quantity) {}
    public record Summary(Long id, String code, Long supplierId, Long createdBy, OrderStatus status,
                          LocalDate expectedDate, Instant createdAt, Instant updatedAt) {}
    public record Detail(Summary summary, String note, List<Line> items) {}
    private final Orders orders;
    private final Suppliers suppliers;
    private final CatalogService catalog;
    private final ActivityService activity;

    public OrderService(Orders orders, Suppliers suppliers, CatalogService catalog, ActivityService activity) {
        this.orders = orders;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public Page<Summary> list(Actor actor, String search, Long supplierId, OrderStatus status, Pageable page) {
        actor.require("orders.manage");
        Specification<SupplierOrder> filter = Specification.unrestricted();
        if (search != null && !search.isBlank()) {
            filter = filter.and((root, query, cb) -> cb.like(cb.lower(root.get("code")), CatalogService.contains(search), '\\'));
        }
        if (supplierId != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("supplierId"), supplierId));
        }
        if (status != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        return orders.findAll(filter, page).map(OrderService::summary);
    }

    @Transactional(readOnly = true)
    public Detail detail(Actor actor, Long id) {
        actor.require("orders.manage");
        return detail(orders.findById(id).orElseThrow(Failure::missing));
    }

    public Detail create(Actor actor, OrderInput input) {
        actor.require("orders.manage");
        var order = new SupplierOrder();
        order.code = String.format(Locale.ROOT, "CMD-%d-%05d", LocalDate.now().getYear(), orders.nextReference());
        order.status = OrderStatus.draft;
        order.createdBy = actor.id();
        order.createdAt = Instant.now();
        apply(order, input);
        orders.save(order);
        var after = detail(order);
        activity.audit(actor, "create", "order", order.id, null, after);
        return after;
    }

    public Detail edit(Actor actor, Long id, OrderInput input) {
        var order = locked(actor, id);
        requireDraft(order);
        var before = detail(order);
        order.items.clear();
        orders.flush();
        apply(order, input);
        var after = detail(order);
        activity.audit(actor, "update", "order", id, before, after);
        return after;
    }

    public void delete(Actor actor, Long id) {
        var order = locked(actor, id);
        requireDraft(order);
        activity.audit(actor, "delete", "order", id, detail(order), null);
        orders.delete(order);
    }

    public Detail transition(Actor actor, Long id, OrderStatus status) {
        var order = locked(actor, id);
        if (!validTransition(order.status, status)) {
            throw Failure.conflict("Ce changement de statut de commande est impossible.");
        }
        var before = detail(order);
        order.status = status;
        order.updatedAt = Instant.now();
        var after = detail(order);
        activity.audit(actor, status.name(), "order", id, before, after);
        return after;
    }

    static boolean validTransition(OrderStatus current, OrderStatus target) {
        return switch (current) {
            case draft -> target == OrderStatus.ordered || target == OrderStatus.cancelled;
            case ordered -> target == OrderStatus.received || target == OrderStatus.cancelled;
            case received, cancelled -> false;
        };
    }

    private void apply(SupplierOrder order, OrderInput input) {
        if (!suppliers.existsById(input.supplierId())) {
            throw Failure.invalid("Fournisseur introuvable.");
        }
        RequestService.checkDistinct(input.items());
        order.supplierId = input.supplierId();
        order.expectedDate = input.expectedDate();
        order.note = input.note();
        order.updatedAt = Instant.now();
        for (var line : input.items()) {
            var article = catalog.activeArticle(line.articleId());
            var item = new OrderItem();
            item.order = order;
            item.articleId = article.id;
            item.quantity = line.quantity();
            order.items.add(item);
        }
    }

    private SupplierOrder locked(Actor actor, Long id) {
        actor.require("orders.manage");
        return orders.lock(id).orElseThrow(Failure::missing);
    }

    private static void requireDraft(SupplierOrder order) {
        if (order.status != OrderStatus.draft) {
            throw Failure.conflict("Seul un brouillon peut être modifié ou supprimé.");
        }
    }

    private static Summary summary(SupplierOrder order) {
        return new Summary(order.id, order.code, order.supplierId, order.createdBy, order.status, order.expectedDate,
                order.createdAt, order.updatedAt);
    }

    private Detail detail(SupplierOrder order) {
        var labels = catalog.articleLabels(order.items.stream().map(item -> item.articleId).toList());
        return new Detail(summary(order), order.note, order.items.stream().map(i -> new Line(i.articleId, labels.get(i.articleId), i.quantity)).toList());
    }
}
