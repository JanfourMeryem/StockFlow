
package com.stockflow.service;

import com.stockflow.persistence.Model.MovementType;
import com.stockflow.persistence.Model.RequestStatus;
import com.stockflow.persistence.Repositories.Movements;
import com.stockflow.persistence.Repositories.Requests;
import com.stockflow.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class DashboardService {
    public record MovementPoint(String month, long entries, long exits) {}
    public record RequestCounts(long pending, long completed, long rejected, long cancelled) {}
    private final Movements movements;
    private final Requests requests;

    public DashboardService(Movements movements, Requests requests) {
        this.movements = movements;
        this.requests = requests;
    }

    public List<MovementPoint> movements(Actor actor) {
        actor.require("statistics.view");
        var firstMonth = YearMonth.now().minusMonths(5);
        var zone = ZoneId.systemDefault();
        var points = new ArrayList<MovementPoint>();
        for (int offset = 0; offset < 6; offset++) {
            var month = firstMonth.plusMonths(offset);
            var totals = movements.totals(month.atDay(1).atStartOfDay(zone).toInstant(),
                    month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant());
            points.add(new MovementPoint(month.toString(), total(totals, MovementType.entry), total(totals, MovementType.exit)));
        }
        return List.copyOf(points);
    }

    public RequestCounts requests(Actor actor) {
        actor.require("requests.view.own");
        long pending = count(actor, RequestStatus.pending_chef, RequestStatus.pending_stock);
        long completed = count(actor, RequestStatus.completed);
        long rejected = count(actor, RequestStatus.rejected_by_chef, RequestStatus.rejected_by_stock);
        return new RequestCounts(pending, completed, rejected, count(actor, RequestStatus.cancelled));
    }

    private long count(Actor actor, RequestStatus... statuses) {
        return requests.countByRequesterIdAndStatusIn(actor.id(), List.of(statuses));
    }

    private static long total(List<Object[]> totals, MovementType type) {
        return totals.stream().filter(row -> row[0] == type)
                .mapToLong(row -> ((Number) row[2]).longValue()).findFirst().orElse(0);
    }
}
