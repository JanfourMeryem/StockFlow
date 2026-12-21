
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.DecisionInput;
import com.stockflow.service.Inputs.DecisionType;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorkflowRulesTest {
    @Test
    void stockNeverBecomesNegativeOrOverflows() {
        assertEquals(0, StockService.resultingQuantity(8, MovementType.exit, 8));
        assertEquals(8, StockService.resultingQuantity(8, MovementType.inventory, 8));
        assertThrows(ResponseStatusException.class, () -> StockService.resultingQuantity(8, MovementType.exit, 9));
        assertThrows(ResponseStatusException.class, () -> StockService.resultingQuantity(Integer.MAX_VALUE, MovementType.entry, 1));
        assertThrows(ResponseStatusException.class, () -> StockService.resultingQuantity(8, MovementType.adjustment, -1));
    }

    @Test
    void stockApprovalPreservesDefaultZeroAndAboveRequestedQuantities() {
        var request = new SupplyRequest();
        for (long id = 1; id <= 3; id++) {
            var item = new RequestItem();
            item.id = id;
            item.requestedQuantity = 2;
            request.items.add(item);
        }
        RequestService.assignQuantities(request, new DecisionInput(DecisionType.approve_stock, null, Map.of(1L, 0, 2L, 3)));
        assertEquals(java.util.List.of(0, 3, 2), request.items.stream().map(i -> i.approvedQuantity).toList());
        assertThrows(ResponseStatusException.class, () -> RequestService.assignQuantities(request,
                new DecisionInput(DecisionType.approve_stock, null, Map.of(9L, 1))));
    }

    @Test
    void missingDepartmentsDoNotMatchAndTerminalOrdersStayTerminal() {
        var request = new SupplyRequest();
        request.requesterId = 2L;
        var chef = new Actor(1L, "Chef", "chef@example.invalid", null, null, true, Instant.now(),
                Set.of("requests.view.department"));
        assertFalse(RequestService.canRead(chef, request));
        assertTrue(OrderService.validTransition(OrderStatus.ordered, OrderStatus.received));
        assertFalse(OrderService.validTransition(OrderStatus.received, OrderStatus.ordered));
        assertFalse(OrderService.validTransition(OrderStatus.draft, OrderStatus.received));
    }
}
