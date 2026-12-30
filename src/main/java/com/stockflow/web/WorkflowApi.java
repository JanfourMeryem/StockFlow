
package com.stockflow.web;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.*;
import com.stockflow.service.Inputs.*;
import com.stockflow.service.RequestService.Queue;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

import static com.stockflow.web.ApiSupport.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "basic")
public class WorkflowApi {
    private final StockService stock;
    private final RequestService requests;
    private final OrderService orders;

    public WorkflowApi(StockService stock, RequestService requests, OrderService orders) {
        this.stock = stock;
        this.requests = requests;
        this.orders = orders;
    }

    @GetMapping("/stock/movements")
    ResultPage<Movement> history(@AuthenticationPrincipal Actor actor, @RequestParam(required = false) Long articleId,
                                 @RequestParam(required = false) MovementType type, @RequestParam(required = false) Instant from,
                                 @RequestParam(required = false) Instant until, @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(stock.history(actor, articleId, type, from, until,
                page(page, size, Sort.by(Sort.Direction.DESC, "movedAt", "id"))));
    }

    @GetMapping("/stock/movements/{id}")
    Movement movement(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        return stock.movement(actor, id);
    }

    @PostMapping("/stock/movements")
    org.springframework.http.ResponseEntity<Movement> move(@AuthenticationPrincipal Actor actor,
                                                            @Valid @RequestBody MovementInput input) {
        return stock.move(actor, input).map(move -> org.springframework.http.ResponseEntity
                .status(HttpStatus.CREATED).body(move)).orElseGet(() -> org.springframework.http.ResponseEntity.noContent().build());
    }

    @PostMapping("/stock/inventory")
    List<Movement> inventory(@AuthenticationPrincipal Actor actor, @Valid @RequestBody InventoryInput input) {
        return stock.inventory(actor, input);
    }

    @GetMapping("/requests")
    ResultPage<RequestService.Summary> requests(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "visible") Queue queue,
                                                @RequestParam(required = false) RequestStatus status,
                                                @RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(requests.list(actor, queue, status, search, page(page, size, newest())));
    }

    @GetMapping("/requests/{id}")
    RequestService.Detail request(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        return requests.detail(actor, id);
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    RequestService.Detail submit(@AuthenticationPrincipal Actor actor, @Valid @RequestBody RequestInput input) {
        return requests.submit(actor, input);
    }

    @PostMapping("/requests/{id}/decision")
    RequestService.Detail decide(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody DecisionInput input) {
        return requests.decide(actor, id, input);
    }

    @GetMapping("/orders")
    ResultPage<OrderService.Summary> orders(@AuthenticationPrincipal Actor actor, @RequestParam(defaultValue = "") String search,
                                            @RequestParam(required = false) Long supplierId, @RequestParam(required = false) OrderStatus status,
                                            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResultPage.from(orders.list(actor, search, supplierId, status, page(page, size, newest())));
    }

    @GetMapping("/orders/{id}")
    OrderService.Detail order(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        return orders.detail(actor, id);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderService.Detail createOrder(@AuthenticationPrincipal Actor actor, @Valid @RequestBody OrderInput input) {
        return orders.create(actor, input);
    }

    @PutMapping("/orders/{id}")
    OrderService.Detail editOrder(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody OrderInput input) {
        return orders.edit(actor, id, input);
    }

    @DeleteMapping("/orders/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOrder(@AuthenticationPrincipal Actor actor, @PathVariable Long id) {
        orders.delete(actor, id);
    }

    @PostMapping("/orders/{id}/status")
    OrderService.Detail orderStatus(@AuthenticationPrincipal Actor actor, @PathVariable Long id, @Valid @RequestBody OrderDecision input) {
        return orders.transition(actor, id, input.status());
    }

    static Sort newest() {
        return Sort.by(Sort.Direction.DESC, "createdAt", "id");
    }
}
