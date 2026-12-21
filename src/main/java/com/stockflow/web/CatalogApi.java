
package com.stockflow.web;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.CatalogService;
import com.stockflow.service.CatalogService.*;
import com.stockflow.service.Inputs.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

import static com.stockflow.web.ApiSupport.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "basic")
public class CatalogApi {
    private final CatalogService catalog;

    public CatalogApi(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/articles")
    ResultPage<ArticleView> articles(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search,
                                    @RequestParam(required = false) Long categoryId, @RequestParam(required = false) Long supplierId,
                                    @RequestParam(required = false) ArticleStatus status, @RequestParam(defaultValue = "false") boolean lowStock,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(catalog.articles(actor, new ArticleFilter(search, categoryId, supplierId, status, lowStock),
                page(page, size, Sort.by("designation", "id"))));
    }

    @GetMapping("/articles/{id}")
    ArticleView article(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        return catalog.article(actor, id);
    }

    @PostMapping("/articles")
    @ResponseStatus(HttpStatus.CREATED)
    ArticleView createArticle(@AuthenticationPrincipal Actor actor, @Valid @RequestBody ArticleInput input) {
        return catalog.saveArticle(actor, null, input);
    }

    @PutMapping("/articles/{id}")
    ArticleView updateArticle(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody ArticleInput input) {
        return catalog.saveArticle(actor, id, input);
    }

    @DeleteMapping("/articles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteArticle(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        catalog.archiveArticle(actor, id);
    }

    @PutMapping(value = "/articles/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void upload(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @RequestPart MultipartFile image) throws IOException {
        catalog.saveImage(actor, id, image.getBytes());
    }

    @GetMapping("/articles/{id}/image")
    ResponseEntity<byte[]> image(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        var image = catalog.image(actor, id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.contentType())).body(image.bytes());
    }

    @GetMapping("/categories")
    List<Category> categories(@AuthenticationPrincipal Actor actor) { return catalog.categories(actor); }

    @GetMapping("/categories/{id}")
    Category category(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { return catalog.category(actor, id); }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    Category createCategory(@AuthenticationPrincipal Actor actor, @Valid @RequestBody CategoryInput input) {
        return catalog.saveCategory(actor, null, input);
    }

    @PutMapping("/categories/{id}")
    Category updateCategory(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody CategoryInput input) {
        return catalog.saveCategory(actor, id, input);
    }

    @DeleteMapping("/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { catalog.deleteCategory(actor, id); }

    @GetMapping("/suppliers")
    List<Supplier> suppliers(@AuthenticationPrincipal Actor actor) { return catalog.suppliers(actor); }

    @GetMapping("/suppliers/{id}")
    Supplier supplier(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { return catalog.supplier(actor, id); }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    Supplier createSupplier(@AuthenticationPrincipal Actor actor, @Valid @RequestBody SupplierInput input) {
        return catalog.saveSupplier(actor, null, input);
    }

    @PutMapping("/suppliers/{id}")
    Supplier updateSupplier(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody SupplierInput input) {
        return catalog.saveSupplier(actor, id, input);
    }

    @DeleteMapping("/suppliers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSupplier(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { catalog.deleteSupplier(actor, id); }

    @GetMapping("/departments")
    List<Department> departments(@AuthenticationPrincipal Actor actor) { return catalog.departments(actor); }

    @GetMapping("/departments/{id}")
    Department department(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { return catalog.department(actor, id); }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    Department createDepartment(@AuthenticationPrincipal Actor actor, @Valid @RequestBody DepartmentInput input) {
        return catalog.saveDepartment(actor, null, input);
    }

    @PutMapping("/departments/{id}")
    Department updateDepartment(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody DepartmentInput input) {
        return catalog.saveDepartment(actor, id, input);
    }

    @DeleteMapping("/departments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteDepartment(@AuthenticationPrincipal Actor actor, @PathVariable Long id) { catalog.deleteDepartment(actor, id); }
}
