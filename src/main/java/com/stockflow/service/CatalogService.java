
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.*;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.*;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@Transactional
public class CatalogService {
    public record ArticleFilter(String search, Long categoryId, Long supplierId, ArticleStatus status, boolean lowStock) {}
    public record ArticleView(Long id, String code, String reference, String designation, Long categoryId,
                              Long supplierId, String brand, String unit, int minimumQuantity, String location,
                              BigDecimal price, ArticleStatus status, boolean hasImage, int quantity, LocalDate addedDate) {}
    public record Image(String contentType, byte[] bytes) {}
    private final Articles articles;
    private final Stocks stocks;
    private final Categories categories;
    private final Suppliers suppliers;
    private final Departments departments;
    private final Orders orders;
    private final ArticleImages images;
    private final ActivityService activity;

    public CatalogService(Articles articles, Stocks stocks, Categories categories, Suppliers suppliers,
                          Departments departments, Orders orders, ArticleImages images, ActivityService activity) {
        this.articles = articles;
        this.stocks = stocks;
        this.categories = categories;
        this.suppliers = suppliers;
        this.departments = departments;
        this.orders = orders;
        this.images = images;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public Page<ArticleView> articles(Actor actor, ArticleFilter filter, Pageable page) {
        actor.require("articles.view");
        var results = articles.findAll(articleFilter(filter), page);
        var quantities = stocks.findAllById(results.map(a -> a.id).getContent()).stream()
                .collect(Collectors.toMap(s -> s.articleId, s -> s.quantity));
        return results.map(article -> view(article, quantities.getOrDefault(article.id, 0)));
    }

    @Transactional(readOnly = true)
    public ArticleView article(Actor actor, Long id) {
        actor.require("articles.view");
        return snapshot(activeArticle(id));
    }

    @Transactional(readOnly = true)
    public long articleCount(Actor actor, ArticleFilter filter) {
        actor.require("articles.view");
        return articles.count(articleFilter(filter));
    }

    @Transactional(readOnly = true)
    public List<ArticleView> activeOptions(Actor actor) {
        actor.require("articles.view");
        return articles.findAll(articleFilter(new ArticleFilter("", null, null, ArticleStatus.active, false)),
                Sort.by("designation")).stream().map(article -> view(article, 0)).toList();
    }

    public ArticleView saveArticle(Actor actor, Long id, ArticleInput input) {
        actor.require(id == null ? "articles.create" : "articles.update");
        Article article = id == null ? new Article() : articles.lockActiveRecord(id).orElseThrow(Failure::missing);
        var before = id == null ? null : snapshot(article);
        if (!categories.existsById(input.categoryId()) ||
                input.supplierId() != null && !suppliers.existsById(input.supplierId())) {
            throw Failure.invalid("Catégorie ou fournisseur introuvable.");
        }
        String code = input.code().strip();
        if (articles.findByCode(code).filter(other -> !other.id.equals(id)).isPresent()) {
            throw Failure.conflict("Ce code article est déjà utilisé.");
        }
        article.code = code;
        article.reference = input.reference();
        article.designation = input.designation().strip();
        article.categoryId = input.categoryId();
        article.supplierId = input.supplierId();
        article.brand = input.brand();
        article.unit = input.unit().strip();
        article.minimumQuantity = input.minimumQuantity() == null ? (id == null ? 5 : article.minimumQuantity) : input.minimumQuantity();
        article.location = input.location();
        article.price = input.price();
        article.status = input.status();
        article.updatedAt = Instant.now();
        if (id == null) {
            article.createdBy = actor.id();
            article.createdAt = article.updatedAt;
            article.addedDate = LocalDate.now();
            articles.save(article);
            var stock = new Stock();
            stock.articleId = article.id;
            stocks.save(stock);
            activity.notifyPermission("requests.create", "article_created",
                    "Nouvel article : " + article.designation, "/articles/" + article.id);
        }
        var after = snapshot(article);
        activity.audit(actor, id == null ? "create" : "update", "article", article.id, before, after);
        return after;
    }

    public void archiveArticle(Actor actor, Long id) {
        actor.require("articles.delete");
        var article = articles.lockActiveRecord(id).orElseThrow(Failure::missing);
        activity.audit(actor, "delete", "article", id, snapshot(article), null);
        article.deletedAt = Instant.now();
        article.updatedAt = article.deletedAt;
    }

    public void saveImage(Actor actor, Long id, byte[] bytes) {
        actor.require("articles.update");
        var article = articles.lockActiveRecord(id).orElseThrow(Failure::missing);
        if (bytes.length == 0 || bytes.length > 2 * 1024 * 1024) {
            throw Failure.invalid("La taille maximale d'une image est de 2 Mo.");
        }
        String contentType = imageType(bytes);
        var image = new ArticleImage();
        image.id = id;
        image.bytes = bytes;
        images.save(image);
        article.imageType = contentType;
        article.updatedAt = Instant.now();
        activity.audit(actor, "update_image", "article", id, null, java.util.Map.of("contentType", contentType));
    }

    @Transactional(readOnly = true)
    public Image image(Actor actor, Long id) {
        actor.require("articles.view");
        var article = activeArticle(id);
        return new Image(article.imageType, images.findById(id).orElseThrow(Failure::missing).bytes);
    }

    @Transactional(readOnly = true)
    public List<Category> categories(Actor actor) {
        requireCatalogRead(actor, "categories.manage");
        return categories.findAll(Sort.by("name"));
    }

    @Transactional(readOnly = true)
    public Category category(Actor actor, Long id) {
        requireCatalogRead(actor, "categories.manage");
        return categories.findById(id).orElseThrow(Failure::missing);
    }

    public Category saveCategory(Actor actor, Long id, CategoryInput input) {
        actor.require("categories.manage");
        categories.lockHierarchy();
        var category = id == null ? new Category() : categories.findById(id).orElseThrow(Failure::missing);
        var before = id == null ? null : categoryValues(category);
        var visited = new HashSet<Long>();
        for (Long parent = input.parentId(); parent != null;) {
            if (Objects.equals(id, parent) || !visited.add(parent)) {
                throw Failure.invalid("La hiérarchie des catégories ne peut pas contenir de cycle.");
            }
            parent = categories.findById(parent).orElseThrow(() -> Failure.invalid("Catégorie parente introuvable.")).parentId;
        }
        String slug = slug(input.slug() == null || input.slug().isBlank() ? input.name() : input.slug());
        if (slug.isEmpty() || slug.length() > 150) {
            throw Failure.invalid("Identifiant de catégorie invalide.");
        }
        category.slug = slug;
        category.name = input.name().strip();
        category.parentId = input.parentId();
        category.description = input.description();
        category.icon = input.icon();
        categories.save(category);
        activity.audit(actor, id == null ? "create" : "update", "category", category.id, before, categoryValues(category));
        return category;
    }

    public void deleteCategory(Actor actor, Long id) {
        actor.require("categories.manage");
        categories.lockHierarchy();
        var category = categories.findById(id).orElseThrow(Failure::missing);
        if (categories.existsByParentId(id) || articles.existsByCategoryId(id)) {
            throw Failure.conflict("Cette catégorie est utilisée par des catégories ou des articles.");
        }
        activity.audit(actor, "delete", "category", id, categoryValues(category), null);
        categories.delete(category);
    }

    @Transactional(readOnly = true)
    public List<Supplier> suppliers(Actor actor) {
        if (!actor.can("orders.manage")) {
            requireCatalogRead(actor, "suppliers.manage");
        }
        return suppliers.findAll(Sort.by("name"));
    }

    @Transactional(readOnly = true)
    public Supplier supplier(Actor actor, Long id) {
        requireCatalogRead(actor, "suppliers.manage");
        return suppliers.findById(id).orElseThrow(Failure::missing);
    }

    public Supplier saveSupplier(Actor actor, Long id, SupplierInput input) {
        actor.require("suppliers.manage");
        var supplier = id == null ? new Supplier() : suppliers.findById(id).orElseThrow(Failure::missing);
        var before = id == null ? null : supplierValues(supplier);
        supplier.name = input.name().strip();
        supplier.contact = input.contact();
        supplier.phone = input.phone();
        supplier.email = input.email();
        supplier.address = input.address();
        suppliers.save(supplier);
        activity.audit(actor, id == null ? "create" : "update", "supplier", supplier.id, before, supplierValues(supplier));
        return supplier;
    }

    public void deleteSupplier(Actor actor, Long id) {
        actor.require("suppliers.manage");
        var supplier = suppliers.findById(id).orElseThrow(Failure::missing);
        if (articles.existsBySupplierId(id) || orders.existsBySupplierId(id)) {
            throw Failure.conflict("Ce fournisseur est associé à un article ou à une commande.");
        }
        activity.audit(actor, "delete", "supplier", id, supplierValues(supplier), null);
        suppliers.delete(supplier);
    }

    @Transactional(readOnly = true)
    public List<Department> departments(Actor actor) {
        if (!actor.can("users.manage")) {
            actor.require("departments.manage");
        }
        return departments.findAll(Sort.by("name"));
    }

    @Transactional(readOnly = true)
    public Department department(Actor actor, Long id) {
        actor.require("departments.manage");
        return departments.findById(id).orElseThrow(Failure::missing);
    }

    public Department saveDepartment(Actor actor, Long id, DepartmentInput input) {
        actor.require("departments.manage");
        var department = id == null ? new Department() : departments.findById(id).orElseThrow(Failure::missing);
        var before = id == null ? null : departmentValues(department);
        department.name = input.name().strip();
        department.code = input.code().strip();
        departments.save(department);
        activity.audit(actor, id == null ? "create" : "update", "department", department.id, before, departmentValues(department));
        return department;
    }

    public void deleteDepartment(Actor actor, Long id) {
        actor.require("departments.manage");
        var department = departments.findById(id).orElseThrow(Failure::missing);
        if (departments.inUse(id)) {
            throw Failure.conflict("Ce service est associé à un utilisateur ou à une demande.");
        }
        activity.audit(actor, "delete", "department", id, departmentValues(department), null);
        departments.delete(department);
    }

    java.util.Map<Long, String> articleLabels(List<Long> ids) {
        return articles.findAllById(ids).stream()
                .collect(Collectors.toMap(article -> article.id, article -> article.code + " — " + article.designation));
    }

    Article activeArticle(Long id) {
        return articles.findByIdAndDeletedAtIsNull(id).orElseThrow(Failure::missing);
    }

    private ArticleView snapshot(Article article) {
        return view(article, stocks.findById(article.id).orElseThrow(Failure::missing).quantity);
    }

    private static ArticleView view(Article article, int quantity) {
        return new ArticleView(article.id, article.code, article.reference, article.designation, article.categoryId,
                article.supplierId, article.brand, article.unit, article.minimumQuantity, article.location,
                article.price, article.status, article.imageType != null, quantity, article.addedDate);
    }

    private static Specification<Article> articleFilter(ArticleFilter filter) {
        return (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(cb.isNull(root.get("deletedAt")));
            if (filter.search() != null && !filter.search().isBlank()) {
                String term = contains(filter.search());
                predicates.add(cb.or(cb.like(cb.lower(root.get("code")), term, '\\'),
                        cb.like(cb.lower(root.get("designation")), term, '\\'),
                        cb.like(cb.lower(root.get("reference")), term, '\\')));
            }
            if (filter.categoryId() != null) {
                predicates.add(cb.equal(root.get("categoryId"), filter.categoryId()));
            }
            if (filter.supplierId() != null) {
                predicates.add(cb.equal(root.get("supplierId"), filter.supplierId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.lowStock()) {
                var stock = query.subquery(Long.class);
                var entry = stock.from(Stock.class);
                stock.select(entry.get("articleId")).where(cb.equal(entry.get("articleId"), root.get("id")),
                        cb.le(entry.get("quantity"), root.get("minimumQuantity")));
                predicates.add(cb.exists(stock));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    static String contains(String input) {
        return "%" + input.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                .replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static void requireCatalogRead(Actor actor, String management) {
        if (!actor.can("articles.view")) {
            actor.require(management);
        }
    }

    private static String slug(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static String imageType(byte[] bytes) {
        if (startsWith(bytes, 137, 80, 78, 71, 13, 10, 26, 10)) {
            return "image/png";
        }
        if (startsWith(bytes, 255, 216, 255)) {
            return "image/jpeg";
        }
        if (startsWith(bytes, 71, 73, 70, 56, 55, 97) || startsWith(bytes, 71, 73, 70, 56, 57, 97)) {
            return "image/gif";
        }
        throw Failure.invalid("Formats d'image acceptés : PNG, JPEG et GIF.");
    }

    private static boolean startsWith(byte[] bytes, int... signature) {
        if (bytes.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (Byte.toUnsignedInt(bytes[i]) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static CategoryInput categoryValues(Category c) {
        return new CategoryInput(c.name, c.slug, c.parentId, c.description, c.icon);
    }

    private static SupplierInput supplierValues(Supplier s) {
        return new SupplierInput(s.name, s.contact, s.phone, s.email, s.address);
    }

    private static DepartmentInput departmentValues(Department d) {
        return new DepartmentInput(d.code, d.name);
    }
}
