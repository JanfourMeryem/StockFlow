
package com.stockflow.web;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.CatalogService;
import com.stockflow.service.CatalogService.*;
import com.stockflow.service.Failure;
import com.stockflow.service.Inputs.*;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.HtmlUtils;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.stockflow.web.Screens.*;

@Controller
public class CatalogPages {
    private final CatalogService catalog;

    public CatalogPages(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/articles")
    String articles(@AuthenticationPrincipal Actor actor, Model model) {
        actor.require("articles.view");
        model.addAttribute("title", "Articles");
        model.addAttribute("categories", catalog.categories(actor));
        model.addAttribute("suppliers", catalog.suppliers(actor));
        model.addAttribute("statuses", choices(ArticleStatus.values()));
        return "articles";
    }

    @GetMapping("/articles/data")
    @ResponseBody
    Map<String, Object> data(@AuthenticationPrincipal Actor actor, @RequestParam MultiValueMap<String, String> query) {
        int draw = number(query.getFirst("draw"), 0);
        int start = Math.max(0, number(query.getFirst("start"), 0));
        int length = Math.clamp(number(query.getFirst("length"), 25), 1, 200);
        var filter = new ArticleFilter(query.getFirst("search[value]"), id(query.getFirst("category_id")),
                id(query.getFirst("supplier_id")), status(query.getFirst("status")), "1".equals(query.getFirst("low_stock")));
        String column = switch (number(query.getFirst("order[0][column]"), 1)) {
            case 0 -> "code";
            case 2 -> "categoryId";
            case 3 -> "brand";
            default -> "designation";
        };
        var direction = "desc".equals(query.getFirst("order[0][dir]")) ? Sort.Direction.DESC : Sort.Direction.ASC;
        var categories = catalog.categories(actor).stream().collect(Collectors.toMap(c -> c.id, c -> c.name));
        var page = catalog.articles(actor, filter, ApiSupport.page(start / length, length, Sort.by(direction, column, "id")));
        var rows = page.getContent().stream().map(article -> Map.of(
                "code", HtmlUtils.htmlEscape(article.code()),
                "designation_link", "<a href=\"/articles/" + article.id() + "\">" + HtmlUtils.htmlEscape(article.designation()) + "</a>",
                "category_name", HtmlUtils.htmlEscape(categories.getOrDefault(article.categoryId(), "")),
                "brand", HtmlUtils.htmlEscape(display(article.brand())),
                "stock_badge", "<span class=\"badge text-bg-" + (article.quantity() <= article.minimumQuantity() ? "warning" : "success")
                        + "\">" + article.quantity() + "</span>",
                "status_badge", "<span class=\"badge text-bg-secondary\">" + display(article.status()) + "</span>",
                "actions", actor.can("articles.update") ? "<a class=\"btn btn-sm btn-outline-primary\" href=\"/articles/"
                        + article.id() + "/edit\">Modifier</a>" : "")).toList();
        long total = catalog.articleCount(actor, new ArticleFilter("", null, null, null, false));
        return Map.of("draw", draw, "recordsTotal", total, "recordsFiltered", page.getTotalElements(), "data", rows);
    }

    @GetMapping("/articles/{id}")
    String article(@AuthenticationPrincipal Actor actor, @PathVariable Long id, Model model) {
        var article = catalog.article(actor, id);
        model.addAttribute("title", article.designation());
        model.addAttribute("article", article);
        model.addAttribute("category", catalog.category(actor, article.categoryId()).name);
        if (article.supplierId() != null) {
            model.addAttribute("supplier", catalog.supplier(actor, article.supplierId()).name);
        }
        return "article";
    }

    @GetMapping({"/articles/new", "/articles/{id}/edit"})
    String articleForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require(id == null ? "articles.create" : "articles.update");
        var article = id == null ? null : catalog.article(actor, id);
        return form(model, id == null ? "Nouvel article" : "Modifier l'article",
                id == null ? "/articles" : "/articles/" + id, "/articles", List.of(
                field("code", "Code", "text", article == null ? null : article.code(), true),
                field("reference", "Référence", "text", article == null ? null : article.reference(), false),
                field("designation", "Désignation", "text", article == null ? null : article.designation(), true),
                select("categoryId", "Catégorie", article == null ? null : article.categoryId(),
                        catalog.categories(actor).stream().map(c -> option(c.id, c.name)).toList(), true),
                select("supplierId", "Fournisseur", article == null ? null : article.supplierId(),
                        catalog.suppliers(actor).stream().map(s -> option(s.id, s.name)).toList(), false),
                field("brand", "Marque", "text", article == null ? null : article.brand(), false),
                field("unit", "Unité", "text", article == null ? null : article.unit(), true),
                field("minimumQuantity", "Quantité minimale", "number", article == null ? 5 : article.minimumQuantity(), false),
                field("location", "Emplacement", "text", article == null ? null : article.location(), false),
                field("price", "Prix unitaire", "decimal", article == null ? null : article.price(), false),
                select("status", "Statut", article == null ? ArticleStatus.active : article.status(), choices(ArticleStatus.values()), true)));
    }

    @PostMapping({"/articles", "/articles/{id}"})
    String saveArticle(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                       @Valid @ModelAttribute ArticleInput input, RedirectAttributes flash) {
        var article = catalog.saveArticle(actor, id, input);
        flash.addFlashAttribute("success", "Article enregistré.");
        return "redirect:/articles/" + article.id();
    }

    @PostMapping("/articles/{id}/image")
    String image(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @RequestParam MultipartFile image, RedirectAttributes flash) throws IOException {
        catalog.saveImage(actor, id, image.getBytes());
        flash.addFlashAttribute("success", "Image enregistrée.");
        return "redirect:/articles/" + id;
    }

    @PostMapping("/articles/{id}/delete")
    String deleteArticle(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        catalog.archiveArticle(actor, id);
        flash.addFlashAttribute("success", "Article archivé.");
        return "redirect:/articles";
    }

    @GetMapping("/categories")
    String categories(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search, Model model) {
        var rows = catalog.categories(actor).stream().filter(c -> matches(c.name, search) || matches(c.slug, search))
                .map(c -> row(editLinks(actor, "categories", c.id), c.name, c.slug, c.description)).toList();
        model.addAttribute("filters", List.of(field("search", "Rechercher", "search", search, false)));
        return table(model, "Catégories", List.of("Nom", "Identifiant", "Description"), rows, createLink(actor, "categories"));
    }

    @GetMapping({"/categories/new", "/categories/{id}/edit"})
    String categoryForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require("categories.manage");
        var category = id == null ? new Category() : catalog.category(actor, id);
        deleteAction(model, "categories", id);
        return form(model, "Catégorie", path("categories", id), "/categories", List.of(
                field("name", "Nom", "text", category.name, true), field("slug", "Identifiant", "text", category.slug, false),
                select("parentId", "Catégorie parente", category.parentId, catalog.categories(actor).stream()
                        .filter(c -> !c.id.equals(id)).map(c -> option(c.id, c.name)).toList(), false),
                field("description", "Description", "textarea", category.description, false),
                field("icon", "Icône", "text", category.icon, false)));
    }

    @PostMapping({"/categories", "/categories/{id}"})
    String saveCategory(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                        @Valid @ModelAttribute CategoryInput input, RedirectAttributes flash) {
        catalog.saveCategory(actor, id, input);
        flash.addFlashAttribute("success", "Catégorie enregistrée.");
        return "redirect:/categories";
    }

    @PostMapping("/categories/{id}/delete")
    String deleteCategory(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        catalog.deleteCategory(actor, id);
        flash.addFlashAttribute("success", "Catégorie supprimée.");
        return "redirect:/categories";
    }

    @GetMapping("/suppliers")
    String suppliers(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search, Model model) {
        var rows = catalog.suppliers(actor).stream().filter(s -> matches(s.name, search) || matches(s.email, search))
                .map(s -> row(editLinks(actor, "suppliers", s.id), s.name, s.contact, s.phone, s.email, s.address)).toList();
        model.addAttribute("filters", List.of(field("search", "Rechercher", "search", search, false)));
        return table(model, "Fournisseurs", List.of("Nom", "Contact", "Téléphone", "Courriel", "Adresse"),
                rows, createLink(actor, "suppliers"));
    }

    @GetMapping({"/suppliers/new", "/suppliers/{id}/edit"})
    String supplierForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require("suppliers.manage");
        var supplier = id == null ? new Supplier() : catalog.supplier(actor, id);
        deleteAction(model, "suppliers", id);
        return form(model, "Fournisseur", path("suppliers", id), "/suppliers", List.of(
                field("name", "Nom", "text", supplier.name, true), field("contact", "Contact", "text", supplier.contact, false),
                field("phone", "Téléphone", "tel", supplier.phone, false), field("email", "Courriel", "email", supplier.email, false),
                field("address", "Adresse", "textarea", supplier.address, false)));
    }

    @PostMapping({"/suppliers", "/suppliers/{id}"})
    String saveSupplier(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                        @Valid @ModelAttribute SupplierInput input, RedirectAttributes flash) {
        catalog.saveSupplier(actor, id, input);
        flash.addFlashAttribute("success", "Fournisseur enregistré.");
        return "redirect:/suppliers";
    }

    @PostMapping("/suppliers/{id}/delete")
    String deleteSupplier(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        catalog.deleteSupplier(actor, id);
        flash.addFlashAttribute("success", "Fournisseur supprimé.");
        return "redirect:/suppliers";
    }

    @GetMapping("/departments")
    String departments(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search, Model model) {
        actor.require("departments.manage");
        var rows = catalog.departments(actor).stream().filter(d -> matches(d.name, search) || matches(d.code, search))
                .map(d -> row(editLinks(actor, "departments", d.id), d.code, d.name)).toList();
        model.addAttribute("filters", List.of(field("search", "Rechercher", "search", search, false)));
        return table(model, "Services", List.of("Code", "Nom"), rows, createLink(actor, "departments"));
    }

    @GetMapping({"/departments/new", "/departments/{id}/edit"})
    String departmentForm(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id, Model model) {
        actor.require("departments.manage");
        var department = id == null ? new Department() : catalog.department(actor, id);
        deleteAction(model, "departments", id);
        return form(model, "Service", path("departments", id), "/departments", List.of(
                field("code", "Code", "text", department.code, true), field("name", "Nom", "text", department.name, true)));
    }

    @PostMapping({"/departments", "/departments/{id}"})
    String saveDepartment(@AuthenticationPrincipal Actor actor, @PathVariable(required = false) Long id,
                          @Valid @ModelAttribute DepartmentInput input, RedirectAttributes flash) {
        catalog.saveDepartment(actor, id, input);
        flash.addFlashAttribute("success", "Service enregistré.");
        return "redirect:/departments";
    }

    @PostMapping("/departments/{id}/delete")
    String deleteDepartment(@AuthenticationPrincipal Actor actor, @PathVariable Long id, RedirectAttributes flash) {
        catalog.deleteDepartment(actor, id);
        flash.addFlashAttribute("success", "Service supprimé.");
        return "redirect:/departments";
    }

    static String path(String resource, Long id) {
        return "/" + resource + (id == null ? "" : "/" + id);
    }

    static void deleteAction(Model model, String resource, Long id) {
        if (id != null) {
            model.addAttribute("deleteAction", path(resource, id) + "/delete");
        }
    }

    static boolean matches(String value, String term) {
        return term.isBlank() || value != null && value.toLowerCase(java.util.Locale.ROOT).contains(term.toLowerCase(java.util.Locale.ROOT));
    }

    private static List<Link> editLinks(Actor actor, String resource, Long id) {
        return actor.can(resource + ".manage") ? List.of(new Link("Modifier", path(resource, id) + "/edit")) : List.of();
    }

    private static List<Link> createLink(Actor actor, String resource) {
        return actor.can(resource + ".manage") ? List.of(new Link("Ajouter", "/" + resource + "/new")) : List.of();
    }

    private static int number(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw Failure.invalid("Paramètre numérique invalide.");
        }
    }

    private static Long id(String value) {
        try {
            return value == null || value.isBlank() ? null : Long.valueOf(value);
        } catch (NumberFormatException exception) {
            throw Failure.invalid("Identifiant invalide.");
        }
    }

    private static ArticleStatus status(String value) {
        try {
            return value == null || value.isBlank() ? null : ArticleStatus.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw Failure.invalid("Statut inconnu.");
        }
    }
}
