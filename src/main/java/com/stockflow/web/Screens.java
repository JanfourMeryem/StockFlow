
package com.stockflow.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.Model;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class Screens {
    public record Link(String label, String path) {}
    public record Row(List<String> cells, List<Link> links) {}
    public record Option(String value, String label) {}
    public record Field(String name, String label, String type, String value, List<Option> options,
                        List<String> selected, boolean required) {}
    public record Line(String articleId, String quantity) {}
    public record Operation(String label, String action, String name, String value) {}

    static Row row(List<Link> links, Object... cells) {
        return new Row(Arrays.stream(cells).map(Screens::display).toList(), links);
    }

    static Field field(String name, String label, String type, Object value, boolean required) {
        return new Field(name, label, type, value == null ? "" : value.toString(), List.of(), List.of(), required);
    }

    static Field select(String name, String label, Object value, List<Option> options, boolean required) {
        return new Field(name, label, "select", value == null ? "" : value.toString(), options, List.of(), required);
    }

    static Field multiple(String name, String label, List<?> selected, List<Option> options, boolean required) {
        return new Field(name, label, "multiple", "", options, selected.stream().map(Object::toString).toList(), required);
    }

    static Option option(Object value, String label) {
        return new Option(value.toString(), label);
    }

    static List<Option> choices(Enum<?>[] values) {
        return Arrays.stream(values).map(value -> option(value, display(value))).toList();
    }

    public static String display(Object value) {
        if (value == null || value.toString().isBlank()) {
            return "—";
        }
        return switch (value.toString()) {
            case "active" -> "Actif";
            case "inactive" -> "Inactif";
            case "discontinued" -> "Discontinué";
            case "pending_chef" -> "En attente du chef";
            case "pending_stock" -> "En attente du stock";
            case "rejected_by_chef" -> "Rejetée par le chef";
            case "rejected_by_stock" -> "Rejetée par le stock";
            case "completed" -> "Terminée";
            case "cancelled" -> "Annulée";
            case "draft" -> "Brouillon";
            case "ordered" -> "Commandée";
            case "received" -> "Reçue";
            case "normal" -> "Normale";
            case "low" -> "Basse";
            case "high" -> "Haute";
            case "entry" -> "Entrée";
            case "exit" -> "Sortie";
            case "adjustment" -> "Ajustement";
            case "inventory" -> "Inventaire";
            default -> value.toString();
        };
    }

    static String table(Model model, String title, List<String> headings, List<Row> rows, List<Link> actions) {
        model.addAttribute("title", title);
        model.addAttribute("headings", headings);
        model.addAttribute("rows", rows);
        model.addAttribute("actions", actions);
        return "table";
    }

    static String form(Model model, String title, String action, String back, List<Field> fields) {
        model.addAttribute("title", title);
        model.addAttribute("action", action);
        model.addAttribute("back", back);
        model.addAttribute("fields", fields);
        return "form";
    }

    static void pagination(Model model, HttpServletRequest request, Page<?> page) {
        model.addAttribute("total", page.getTotalElements());
        if (page.hasPrevious()) {
            model.addAttribute("previous", pageUrl(request, page.getNumber() - 1));
        }
        if (page.hasNext()) {
            model.addAttribute("next", pageUrl(request, page.getNumber() + 1));
        }
    }

    private static String pageUrl(HttpServletRequest request, int number) {
        var builder = UriComponentsBuilder.fromPath(request.getRequestURI());
        request.getParameterMap().forEach((name, values) -> {
            if (!name.equals("page")) {
                for (String value : values) {
                    builder.queryParam(name, value);
                }
            }
        });
        return builder.queryParam("page", number).build().encode().toUriString();
    }

    // Render browser errors before the global Problem Details handler. REST controllers stay outside this advice.
    @Order(-1)
    @ControllerAdvice(assignableTypes = {HomePages.class, CatalogPages.class, WorkflowPages.class, AdminPages.class, DocumentPages.class})
    static class FormErrors {
        @ExceptionHandler(AccessDeniedException.class)
        ModelAndView forbidden() {
            var view = error(HttpStatus.FORBIDDEN, List.of("Votre compte ne dispose pas de l’autorisation nécessaire pour cette page."));
            view.addObject("title", "Accès refusé");
            return view;
        }

        @ExceptionHandler(ResponseStatusException.class)
        ModelAndView service(ResponseStatusException failure) {
            return error(HttpStatus.valueOf(failure.getStatusCode().value()), List.of(Objects.requireNonNullElse(
                    failure.getReason(), "La demande n'a pas pu être traitée.")));
        }

        @ExceptionHandler(BindException.class)
        ModelAndView invalid(BindException failure) {
            return error(HttpStatus.BAD_REQUEST, failure.getFieldErrors().stream()
                    .map(FormErrors::fieldMessage).distinct().toList());
        }

        private static String fieldMessage(FieldError error) {
            String field = switch (error.getField()) {
                case "name" -> "Nom";
                case "email" -> "Courriel";
                case "password" -> "Mot de passe";
                case "currentPassword" -> "Mot de passe actuel";
                case "newPassword" -> "Nouveau mot de passe";
                case "code" -> "Code";
                case "designation" -> "Désignation";
                case "categoryId" -> "Catégorie";
                case "supplierId" -> "Fournisseur";
                case "roleIds" -> "Rôles";
                case "quantity" -> "Quantité";
                case "minimumQuantity" -> "Quantité minimale";
                case "items" -> "Articles";
                case "decision" -> "Décision";
                case "value" -> "Valeur";
                default -> error.getField().endsWith(".quantity") ? "Quantité d’article" : "Valeur saisie";
            };
            Object[] arguments = error.getArguments();
            String message = switch (Objects.requireNonNullElse(error.getCode(), "")) {
                case "NotBlank", "NotNull", "NotEmpty" -> "Ce champ est obligatoire.";
                case "Email" -> "Saisissez une adresse de courriel valide.";
                case "Positive" -> "Saisissez un nombre strictement positif.";
                case "PositiveOrZero" -> "Saisissez un nombre positif ou nul.";
                case "Size" -> arguments != null && arguments.length == 3
                        ? "Longueur ou nombre d’éléments autorisé : de %s à %s.".formatted(arguments[2], arguments[1])
                        : "Vérifiez la longueur ou le nombre d’éléments.";
                default -> "Vérifiez le format ou la valeur saisie.";
            };
            return field + " : " + message;
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        ModelAndView conflict() {
            return error(HttpStatus.CONFLICT, List.of("Une valeur existe déjà ou la ressource est encore utilisée."));
        }

        private static ModelAndView error(HttpStatus status, List<String> messages) {
            var view = new ModelAndView("form-error");
            view.setStatus(status);
            view.addObject("title", "Opération impossible");
            view.addObject("messages", messages);
            return view;
        }
    }
}
