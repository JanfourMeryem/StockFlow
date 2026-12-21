
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.*;
import com.stockflow.security.Actor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class DocumentService {
    public record Table(String title, List<String> headers, List<List<String>> rows) {}
    private static final Sort RECENT = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final Sort MOVEMENT_DATE = Sort.by(Sort.Direction.DESC, "movedAt", "id");
    private final CatalogService catalog;
    private final StockService stock;
    private final RequestService requests;
    private final Movements movements;
    private final Requests requestStore;
    private final Categories categories;
    private final Suppliers suppliers;
    private final Articles articles;

    public DocumentService(CatalogService catalog, StockService stock, RequestService requests, Movements movements,
                           Requests requestStore, Categories categories, Suppliers suppliers, Articles articles) {
        this.catalog = catalog;
        this.stock = stock;
        this.requests = requests;
        this.movements = movements;
        this.requestStore = requestStore;
        this.categories = categories;
        this.suppliers = suppliers;
        this.articles = articles;
    }

    public Table articles(Actor actor, CatalogService.ArticleFilter filter) {
        actor.require("exports.generate");
        var categoryNames = categories.findAll().stream().collect(Collectors.toMap(c -> c.id, c -> c.name));
        var supplierNames = suppliers.findAll().stream().collect(Collectors.toMap(s -> s.id, s -> s.name));
        return new Table("Catalogue des articles", List.of("code", "designation", "categorie", "reference",
                "marque", "unite", "seuil_mini", "emplacement", "fournisseur", "prix", "statut", "stock"),
                collect(Sort.by("code"), page -> catalog.articles(actor, filter, page), a -> cells(a.code(),
                        a.designation(), categoryNames.get(a.categoryId()), a.reference(), a.brand(), a.unit(),
                        a.minimumQuantity(), a.location(), supplierNames.get(a.supplierId()), a.price(), a.status(), a.quantity())));
    }

    public Table inventory(Actor actor) {
        actor.require("stock.inventory");
        var filter = new CatalogService.ArticleFilter("", null, null, ArticleStatus.active, false);
        return new Table("Inventaire physique", List.of("Code", "Désignation", "Unité", "Stock", "Comptage"),
                collect(Sort.by("designation", "id"), page -> catalog.articles(actor, filter, page),
                        a -> cells(a.code(), a.designation(), a.unit(), a.quantity(), "")));
    }

    public Table movements(Actor actor, Long articleId, MovementType type, Instant from, Instant until) {
        actor.require("exports.generate");
        return new Table("Historique des mouvements", List.of("ID", "Article", "Type", "Quantité", "Avant", "Après", "Date", "Motif"),
                collect(MOVEMENT_DATE, page -> stock.history(actor, articleId, type, from, until, page),
                        move -> cells(move.id, move.articleId, move.type, move.quantity, move.previousQuantity,
                                move.newQuantity, move.movedAt, move.reason)));
    }

    public Table requests(Actor actor, RequestService.Queue queue, RequestStatus status, String search) {
        actor.require("exports.generate");
        return new Table("Demandes internes", List.of("Référence", "Demandeur", "Service", "Statut", "Priorité", "Date souhaitée"),
                collect(RECENT, page -> requests.list(actor, queue, status, search, page),
                        r -> cells(r.code(), r.requesterId(), r.departmentId(), r.status(), r.priority(), r.neededDate())));
    }

    public Table entry(Actor actor, Long id) {
        var movement = stock.movement(actor, id);
        if (movement.type != MovementType.entry) {
            throw Failure.missing();
        }
        String supplier = movement.supplierId == null ? "" : suppliers.findById(movement.supplierId).map(s -> s.name).orElse("");
        return new Table("Bon d'entrée #" + id, List.of("Champ", "Valeur"), List.of(
                cells("Date", movement.movedAt), cells("Article", articleLabel(movement.articleId)),
                cells("Quantité", movement.quantity), cells("Fournisseur", supplier),
                cells("Stock précédent", movement.previousQuantity), cells("Nouveau stock", movement.newQuantity),
                cells("Motif", movement.reason)));
    }

    public Table delivery(Actor actor, Long id) {
        var request = requests.detail(actor, id);
        if (request.summary().status() != RequestStatus.completed) {
            throw Failure.conflict("Le bon de sortie est disponible après validation de la demande.");
        }
        return new Table("Bon de sortie " + request.summary().code(), List.of("Article", "Demandé", "Livré", "Unité"),
                request.items().stream().map(i -> cells(articleLabel(i.articleId()), i.requestedQuantity(),
                        i.approvedQuantity(), i.unit())).toList());
    }

    public Table period(Actor actor, int year, Integer month) {
        actor.require("reports.generate");
        if (year < 1900 || year > 9999 || month != null && (month < 1 || month > 12)) {
            throw Failure.invalid("Période invalide.");
        }
        var start = YearMonth.of(year, month == null ? 1 : month);
        var zone = ZoneId.systemDefault();
        var rows = new ArrayList<List<String>>();
        int months = month == null ? 12 : 1;
        for (int offset = 0; offset < months; offset++) {
            var period = start.plusMonths(offset);
            var startInstant = period.atDay(1).atStartOfDay(zone).toInstant();
            var endInstant = period.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
            var totals = movements.totals(startInstant, endInstant).stream()
                    .collect(Collectors.toMap(row -> (MovementType) row[0], row -> row));
            rows.add(cells(period, total(totals, MovementType.entry, 2), total(totals, MovementType.exit, 2),
                    total(totals, MovementType.adjustment, 1), total(totals, MovementType.inventory, 1),
                    requestStore.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(startInstant, endInstant)));
        }
        return new Table(month == null ? "Rapport annuel " + year : "Rapport mensuel " + start,
                List.of("Période", "Entrées", "Sorties", "Ajustements", "Inventaires", "Demandes"), rows);
    }

    private String articleLabel(Long id) {
        return articles.findById(id).map(a -> a.code + " — " + a.designation).orElse("#" + id);
    }

    private static Object total(Map<MovementType, Object[]> totals, MovementType type, int column) {
        return totals.containsKey(type) ? totals.get(type)[column] : 0;
    }

    private static <T> List<List<String>> collect(Sort sort, Function<Pageable, Page<T>> finder, Function<T, List<String>> row) {
        var result = new ArrayList<List<String>>();
        Pageable page = PageRequest.of(0, 200, sort);
        while (true) {
            var batch = finder.apply(page);
            if (batch.getTotalElements() > 10_000) {
                throw Failure.invalid("Le document est limité à 10 000 lignes. Affinez les filtres.");
            }
            batch.forEach(item -> result.add(row.apply(item)));
            if (!batch.hasNext()) {
                return result;
            }
            page = batch.nextPageable();
        }
    }

    private static List<String> cells(Object... values) {
        return Arrays.stream(values).map(value -> value == null ? "" : value.toString()).toList();
    }
}
