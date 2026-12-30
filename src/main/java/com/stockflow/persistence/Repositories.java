
package com.stockflow.persistence;

import com.stockflow.persistence.Model.*;
import jakarta.persistence.LockModeType;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Configuration
@EnableJpaRepositories(considerNestedRepositories = true)
public class Repositories {
    public interface Departments extends JpaRepository<Department, Long> {
        @Query(value = """
                select exists(select 1 from app_user where department_id = :id)
                    or exists(select 1 from supply_request where department_id = :id)
                """, nativeQuery = true)
        boolean inUse(Long id);
    }

    public interface Permissions extends JpaRepository<Permission, String> {}

    public interface Roles extends JpaRepository<Role, Long> {
        Optional<Role> findByName(String name);
    }

    public interface Accounts extends JpaRepository<Account, Long> {
        Optional<Account> findByEmail(String email);

        @Query(value = "select 1 from pg_advisory_xact_lock(7123001)", nativeQuery = true)
        int lockAdministration();

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select a from Account a where a.id = :id")
        Optional<Account> lockById(Long id);

        @Query(value = """
                select exists(select 1 from app_user u join user_role ur on ur.user_id = u.id
                    join app_role r on r.id = ur.role_id
                    where r.name = 'super-admin' and u.active and u.deleted_at is null and u.id <> :id)
                """, nativeQuery = true)
        boolean existsOtherActiveAdmin(Long id);

        @Query(value = "select exists(select 1 from user_role where role_id = :id)", nativeQuery = true)
        boolean existsWithRole(Long id);

        Page<Account> findByDeletedAtIsNullAndNameContainingIgnoreCaseOrDeletedAtIsNullAndEmailContainingIgnoreCase(
                String name, String email, Pageable page);

        @Query("""
                select distinct a.id from Account a join a.roles r join r.permissions p
                where a.active = true and a.deletedAt is null and p = :permission
                """)
        List<Long> recipients(String permission);

        @Query("""
                select distinct a.id from Account a join a.roles r join r.permissions p
                where a.active = true and a.deletedAt is null and p = :permission and a.departmentId = :departmentId
                """)
        List<Long> departmentalRecipients(String permission, Long departmentId);
    }

    public interface Categories extends JpaRepository<Category, Long> {
        @Query(value = "select 1 from pg_advisory_xact_lock(7123002)", nativeQuery = true)
        int lockHierarchy();

        boolean existsByParentId(Long id);
    }

    public interface Suppliers extends JpaRepository<Supplier, Long> {}

    public interface Articles extends JpaRepository<Article, Long>, JpaSpecificationExecutor<Article> {
        Optional<Article> findByIdAndDeletedAtIsNull(Long id);
        Optional<Article> findByCode(String code);
        boolean existsByCategoryId(Long id);
        boolean existsBySupplierId(Long id);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select a from Article a where a.id = :id and a.deletedAt is null")
        Optional<Article> lockActiveRecord(Long id);
    }

    public interface Stocks extends JpaRepository<Stock, Long> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from Stock s where s.articleId = :id")
        Optional<Stock> lock(Long id);
    }

    public interface ArticleImages extends JpaRepository<ArticleImage, Long> {}

    public interface Movements extends JpaRepository<Movement, Long>, JpaSpecificationExecutor<Movement> {
        List<Movement> findAllByRequestIdOrderById(Long requestId);

        @Query("""
                select m.type, count(m), sum(m.quantity) from Movement m
                where m.movedAt >= :start and m.movedAt < :end group by m.type
                """)
        List<Object[]> totals(Instant start, Instant end);
    }

    public interface Requests extends JpaRepository<SupplyRequest, Long>, JpaSpecificationExecutor<SupplyRequest> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select r from SupplyRequest r where r.id = :id")
        Optional<SupplyRequest> lock(Long id);

        @Query(value = "select nextval('request_reference_seq')", nativeQuery = true)
        long nextReference();

        long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant start, Instant end);

        long countByRequesterIdAndStatusIn(Long requesterId, List<RequestStatus> statuses);
    }

    public interface Orders extends JpaRepository<SupplierOrder, Long>, JpaSpecificationExecutor<SupplierOrder> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select o from SupplierOrder o where o.id = :id")
        Optional<SupplierOrder> lock(Long id);

        @Query(value = "select nextval('order_reference_seq')", nativeQuery = true)
        long nextReference();

        boolean existsBySupplierId(Long id);
    }

    public interface Notifications extends JpaRepository<Notification, UUID> {
        Page<Notification> findByUserIdOrderByCreatedAtDesc(Long id, Pageable page);
        long countByUserIdAndReadAtIsNull(Long id);

        @Modifying
        @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
        int readAll(Long userId, Instant now);

        @Modifying
        @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.id = :id and n.readAt is null")
        int readOne(Long userId, UUID id, Instant now);

        boolean existsByIdAndUserId(UUID id, Long userId);
    }

    public interface Audits extends JpaRepository<AuditLog, Long> {
        Page<AuditLog> findBySubjectTypeContainingIgnoreCaseOrderByCreatedAtDesc(String subject, Pageable page);
    }

    public interface Settings extends JpaRepository<Setting, String> {}
}
