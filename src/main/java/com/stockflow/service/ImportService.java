
package com.stockflow.service;

import com.stockflow.persistence.Model.ArticleStatus;
import com.stockflow.persistence.Repositories.Articles;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.*;
import jakarta.validation.Validator;
import org.apache.commons.csv.CSVFormat;
import org.apache.poi.ss.usermodel.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ImportService {
    public record Error(int row, String message) {}
    public record Result(int created, int updated, List<Error> errors) {}
    private record ImportRow(int row, Map<String, String> values) {}

    private final CatalogService catalog;
    private final Articles articles;
    private final Validator validator;
    private final TransactionTemplate transaction;

    public ImportService(CatalogService catalog, Articles articles, Validator validator, PlatformTransactionManager manager) {
        this.catalog = catalog;
        this.articles = articles;
        this.validator = validator;
        this.transaction = new TransactionTemplate(manager);
    }

    public Result importArticles(Actor actor, String filename, byte[] file) {
        actor.require("articles.create");
        actor.require("articles.update");
        if (filename == null || file.length == 0 || file.length > 2 * 1024 * 1024) {
            throw Failure.invalid("Sélectionnez un fichier CSV ou XLSX de 2 Mo maximum.");
        }
        var rows = parse(filename.toLowerCase(Locale.ROOT), file);
        int created = 0;
        int updated = 0;
        var errors = new ArrayList<Error>();
        for (var row : rows) {
            try {
                boolean inserted = Boolean.TRUE.equals(transaction.execute(status -> importRow(actor, row.values())));
                if (inserted) {
                    created++;
                } else {
                    updated++;
                }
            } catch (ResponseStatusException failure) {
                errors.add(new Error(row.row(), failure.getReason()));
            } catch (IllegalArgumentException failure) {
                errors.add(new Error(row.row(), "Nombre ou statut invalide."));
            } catch (DataIntegrityViolationException failure) {
                errors.add(new Error(row.row(), "Conflit avec une ligne existante."));
            }
        }
        return new Result(created, updated, List.copyOf(errors));
    }

    private boolean importRow(Actor actor, Map<String, String> row) {
        String code = required(row, "code");
        String designation = required(row, "designation");
        String categoryName = required(row, "categorie");
        Long category = catalog.categories(actor).stream().filter(c -> c.name.equalsIgnoreCase(categoryName)).map(c -> c.id)
                .findFirst().orElseGet(() -> catalog.saveCategory(actor, null,
                        validate(new CategoryInput(categoryName, null, null, null, null))).id);
        Long supplier = null;
        if (row.containsKey("fournisseur")) {
            String name = row.get("fournisseur");
            supplier = catalog.suppliers(actor).stream().filter(s -> s.name.equalsIgnoreCase(name)).map(s -> s.id)
                    .findFirst().orElseGet(() -> catalog.saveSupplier(actor, null,
                            validate(new SupplierInput(name, null, null, null, null))).id);
        }
        var existing = articles.findByCode(code);
        if (existing.isPresent() && existing.get().deletedAt != null) {
            throw Failure.conflict("Le code appartient à un article archivé.");
        }
        var input = new ArticleInput(code, row.get("reference"), designation, category, supplier, row.get("marque"),
                row.getOrDefault("unite", "Unité"), row.containsKey("seuil_mini") ? Integer.valueOf(row.get("seuil_mini")) : null,
                row.get("emplacement"), row.containsKey("prix") ? new BigDecimal(row.get("prix").replace(',', '.')) : null,
                ArticleStatus.valueOf(row.getOrDefault("statut", "active")));
        catalog.saveArticle(actor, existing.map(a -> a.id).orElse(null), validate(input));
        return existing.isEmpty();
    }

    private <T> T validate(T input) {
        var violations = validator.validate(input);
        if (!violations.isEmpty()) {
            throw Failure.invalid(violations.stream().map(v -> v.getPropertyPath() + " : " + v.getMessage())
                    .sorted().collect(java.util.stream.Collectors.joining(", ")));
        }
        return input;
    }

    private static List<ImportRow> parse(String filename, byte[] file) {
        try {
            if (filename.endsWith(".csv")) {
                return csv(file);
            }
            if (filename.endsWith(".xlsx")) {
                return xlsx(file);
            }
        } catch (IOException | java.io.UncheckedIOException | IllegalArgumentException exception) {
            throw Failure.invalid("Le fichier ne peut pas être lu.");
        }
        throw Failure.invalid("Formats d'import acceptés : CSV et XLSX.");
    }

    private static List<ImportRow> csv(byte[] file) throws IOException {
        String content = new String(file, StandardCharsets.UTF_8).replaceFirst("^\uFEFF", "");
        String firstLine = content.lines().findFirst().orElse("");
        char separator = firstLine.indexOf(';') >= 0 ? ';' : ',';
        var format = CSVFormat.DEFAULT.builder().setDelimiter(separator).setHeader().setSkipHeaderRecord(true).get();
        var rows = new ArrayList<ImportRow>();
        try (var parser = format.parse(new StringReader(content))) {
            for (var record : parser) {
                var values = new HashMap<String, String>();
                record.toMap().forEach((name, value) -> put(values, name, value));
                append(rows, (int) record.getRecordNumber() + 1, values);
            }
        }
        return rows;
    }

    private static List<ImportRow> xlsx(byte[] file) throws IOException {
        var rows = new ArrayList<ImportRow>();
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(file))) {
            var sheet = workbook.getSheetAt(0);
            var formatter = new DataFormatter(Locale.ROOT);
            var header = sheet.getRow(sheet.getFirstRowNum());
            if (header == null || header.getLastCellNum() > 50 || sheet.getLastRowNum() > 1001) {
                throw Failure.invalid("Le tableau doit contenir une ligne d'en-tête et au maximum 1 000 lignes.");
            }
            for (Row row : sheet) {
                if (row.getRowNum() == header.getRowNum()) {
                    continue;
                }
                var values = new HashMap<String, String>();
                for (int column = 0; column < header.getLastCellNum(); column++) {
                    var cell = row.getCell(column);
                    if (cell != null && cell.getCellType() == CellType.FORMULA) {
                        throw Failure.invalid("Les formules ne sont pas autorisées dans un fichier d'import.");
                    }
                    put(values, formatter.formatCellValue(header.getCell(column)), formatter.formatCellValue(cell));
                }
                append(rows, row.getRowNum() + 1, values);
            }
        }
        return rows;
    }

    private static void append(List<ImportRow> rows, int row, Map<String, String> values) {
        if (rows.size() >= 1000) {
            throw Failure.invalid("Le fichier est limité à 1 000 lignes.");
        }
        if (!values.isEmpty()) {
            rows.add(new ImportRow(row, values));
        }
    }

    private static void put(Map<String, String> values, String name, String value) {
        if (!name.isBlank() && value != null && !value.isBlank()) {
            String key = Normalizer.normalize(name.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                    .toLowerCase(Locale.ROOT).replace(' ', '_');
            values.put(key, value.strip());
        }
    }

    private static String required(Map<String, String> row, String field) {
        if (!row.containsKey(field)) {
            throw Failure.invalid("Champ obligatoire : " + field);
        }
        return row.get(field);
    }
}
