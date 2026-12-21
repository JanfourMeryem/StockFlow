
package com.stockflow.web;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.*;
import com.stockflow.service.DocumentService.Table;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.time.Year;
import java.util.List;

@Controller
public class DocumentPages {
    private final DocumentService documents;
    private final ImportService imports;

    public DocumentPages(DocumentService documents, ImportService imports) {
        this.documents = documents;
        this.imports = imports;
    }

    @GetMapping("/exports/articles.{format}")
    ResponseEntity<byte[]> articles(@AuthenticationPrincipal Actor actor, @PathVariable String format,
                                     @RequestParam(defaultValue = "") String search, @RequestParam(required = false) Long categoryId,
                                     @RequestParam(required = false) Long supplierId, @RequestParam(required = false) ArticleStatus status,
                                     @RequestParam(defaultValue = "false") boolean lowStock) throws IOException {
        return download(documents.articles(actor, new CatalogService.ArticleFilter(search, categoryId, supplierId, status, lowStock)),
                "articles", format);
    }

    @GetMapping("/exports/movements.{format}")
    ResponseEntity<byte[]> movements(@AuthenticationPrincipal Actor actor, @PathVariable String format,
                                      @RequestParam(required = false) Long articleId, @RequestParam(required = false) MovementType type,
                                      @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant until) throws IOException {
        return download(documents.movements(actor, articleId, type, from, until), "mouvements", format);
    }

    @GetMapping("/exports/requests.{format}")
    ResponseEntity<byte[]> requests(@AuthenticationPrincipal Actor actor, @PathVariable String format,
                                     @RequestParam(defaultValue = "visible") RequestService.Queue queue,
                                     @RequestParam(required = false) RequestStatus status,
                                     @RequestParam(defaultValue = "") String search) throws IOException {
        return download(documents.requests(actor, queue, status, search), "demandes", format);
    }

    @GetMapping("/documents/entry/{id}")
    ResponseEntity<byte[]> entry(@AuthenticationPrincipal Actor actor, @PathVariable Long id) throws IOException {
        return download(documents.entry(actor, id), "bon-entree-" + id, "pdf");
    }

    @GetMapping("/documents/delivery/{id}")
    ResponseEntity<byte[]> delivery(@AuthenticationPrincipal Actor actor, @PathVariable Long id) throws IOException {
        return download(documents.delivery(actor, id), "bon-sortie-" + id, "pdf");
    }

    @GetMapping("/documents/inventory")
    ResponseEntity<byte[]> inventory(@AuthenticationPrincipal Actor actor) throws IOException {
        return download(documents.inventory(actor), "inventaire", "pdf");
    }

    @GetMapping("/reports")
    String reports(@AuthenticationPrincipal Actor actor, @RequestParam(required = false) Integer year,
                   @RequestParam(required = false) Integer month, Model model) {
        int selectedYear = year == null ? Year.now().getValue() : year;
        var report = documents.period(actor, selectedYear, month);
        String url = "/documents/report?year=" + selectedYear + (month == null ? "" : "&month=" + month);
        model.addAttribute("filters", List.of(Screens.field("year", "Année", "number", selectedYear, true),
                Screens.field("month", "Mois (facultatif)", "number", month, false)));
        return Screens.table(model, report.title(), report.headers(), report.rows().stream()
                .map(row -> new Screens.Row(row, List.of())).toList(), List.of(new Screens.Link("Télécharger le PDF", url)));
    }

    @GetMapping("/documents/report")
    ResponseEntity<byte[]> report(@AuthenticationPrincipal Actor actor, @RequestParam int year,
                                   @RequestParam(required = false) Integer month) throws IOException {
        return download(documents.period(actor, year, month), "rapport-" + year, "pdf");
    }

    @GetMapping("/articles/import")
    String importPage(@AuthenticationPrincipal Actor actor, Model model) {
        actor.require("articles.create");
        actor.require("articles.update");
        model.addAttribute("title", "Importer des articles");
        return "import";
    }

    @PostMapping("/articles/import")
    String importFile(@AuthenticationPrincipal Actor actor, @RequestParam MultipartFile file, Model model) throws IOException {
        model.addAttribute("title", "Importer des articles");
        model.addAttribute("result", imports.importArticles(actor, file.getOriginalFilename(), file.getBytes()));
        return "import";
    }

    private static ResponseEntity<byte[]> download(Table table, String name, String format) throws IOException {
        var bytes = switch (format) {
            case "csv" -> DocumentRenderer.csv(table);
            case "xlsx" -> DocumentRenderer.xlsx(table);
            case "pdf" -> DocumentRenderer.pdf(table);
            default -> throw Failure.missing();
        };
        String contentType = switch (format) {
            case "csv" -> "text/csv;charset=UTF-8";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            default -> "application/pdf";
        };
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(contentType)).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(name + "." + format).build().toString()).body(bytes);
    }
}
