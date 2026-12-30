
package com.stockflow.web;

import com.stockflow.service.Failure;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@Configuration
@OpenAPIDefinition(info = @Info(title = "StockFlow", version = "1",
        description = "Gestion des stocks, demandes internes et commandes fournisseurs. Les écritures exigent un jeton CSRF."))
@SecurityScheme(name = "basic", type = SecuritySchemeType.HTTP, scheme = "basic")
public class ApiSupport {
    public ApiSupport() {
        org.springdoc.core.utils.SpringDocUtils.getConfig().addRequestWrapperToIgnore(com.stockflow.security.Actor.class);
    }
    public record ResultPage<T>(List<T> items, int page, int size, long total) {
        static <T> ResultPage<T> from(Page<T> result) {
            return new ResultPage<>(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements());
        }
    }

    static Pageable page(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > 200) {
            throw Failure.invalid("Page ou taille de page invalide.");
        }
        return PageRequest.of(page, size, sort);
    }

    @RestControllerAdvice(basePackageClasses = ApiSupport.class, annotations = org.springframework.web.bind.annotation.RestController.class)
    static class Errors {
        @ExceptionHandler(BindException.class)
        ProblemDetail validation(BindException exception) {
            var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les champs saisis.");
            problem.setProperty("errors", exception.getFieldErrors().stream()
                    .map(error -> error.getField() + " : " + error.getDefaultMessage()).toList());
            return problem;
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        ProblemDetail integrity() {
            return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                    "Une valeur existe déjà ou la ressource est encore utilisée.");
        }
    }
}
