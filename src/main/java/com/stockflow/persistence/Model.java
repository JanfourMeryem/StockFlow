
package com.stockflow.persistence;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Database mappings. Foreign-key IDs are used across aggregates so archived records stay addressable. */
public final class Model {
    private Model() {}

    @MappedSuperclass
    public abstract static class Identified {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        public Long id;
    }

    @Entity(name = "Department") @Table(name = "department")
    public static class Department extends Identified {
        public String code;
        public String name;
    }

    @Entity(name = "Permission") @Table(name = "permission")
    public static class Permission {
        @Id public String name;
    }

    @Entity(name = "Role") @Table(name = "app_role")
    public static class Role extends Identified {
        public String name;
        public boolean core;

        @ElementCollection
        @CollectionTable(name = "role_permission", joinColumns = @JoinColumn(name = "role_id"))
        @Column(name = "permission_name")
        public Set<String> permissions = new LinkedHashSet<>();
    }

    @Entity(name = "Account") @Table(name = "app_user")
    public static class Account extends Identified {
        public String name;
        public String email;
        public String passwordHash;
        public String phone;
        public Long departmentId;
        public boolean active;
        public Instant credentialsChangedAt;
        public Instant deletedAt;
        public Instant createdAt;
        public Instant updatedAt;

        @ManyToMany
        @JoinTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"),
                inverseJoinColumns = @JoinColumn(name = "role_id"))
        public Set<Role> roles = new LinkedHashSet<>();
    }

    @Entity(name = "Category") @Table(name = "category")
    public static class Category extends Identified {
        public String name;
        public String slug;
        public Long parentId;
        public String description;
        public String icon;
    }

    @Entity(name = "Supplier") @Table(name = "supplier")
    public static class Supplier extends Identified {
        public String name;
        public String contact;
        public String phone;
        public String email;
        public String address;
    }

    public enum ArticleStatus { active, inactive, discontinued }

    @Entity(name = "Article") @Table(name = "article")
    public static class Article extends Identified {
        public String code;
        public String reference;
        public String designation;
        public Long categoryId;
        public Long supplierId;
        public String brand;
        public String unit;
        public int minimumQuantity;
        public String location;
        public BigDecimal price;
        @Enumerated(EnumType.STRING) public ArticleStatus status;
        public String imageType;
        public Long createdBy;
        public LocalDate addedDate;
        public Instant createdAt;
        public Instant updatedAt;
        public Instant deletedAt;
    }

    @Entity(name = "ArticleImage") @Table(name = "article_image")
    public static class ArticleImage {
        @Id public Long id;
        @Column(name = "image") public byte[] bytes;
    }

    @Entity(name = "Stock") @Table(name = "stock")
    public static class Stock {
        @Id public Long articleId;
        public int quantity;
        public Instant lastMovementAt;
        public Long updatedBy;
    }

    public enum MovementType { entry, exit, adjustment, inventory }

    @Entity(name = "Movement") @Table(name = "stock_movement")
    public static class Movement extends Identified {
        public Long articleId;
        @Enumerated(EnumType.STRING) public MovementType type;
        public int quantity;
        public int previousQuantity;
        public int newQuantity;
        public Long requestId;
        public Long supplierId;
        public String reason;
        public Long performedBy;
        public Instant movedAt;
    }

    public enum RequestStatus { pending_chef, pending_stock, rejected_by_chef, rejected_by_stock, completed, cancelled }
    public enum Priority { low, normal, high }

    @Entity(name = "SupplyRequest") @Table(name = "supply_request")
    public static class SupplyRequest extends Identified {
        public String code;
        public Long requesterId;
        public Long departmentId;
        @Enumerated(EnumType.STRING) public RequestStatus status;
        @Enumerated(EnumType.STRING) public Priority priority;
        public LocalDate neededDate;
        public Long chefId;
        public String chefComment;
        public Instant chefDecidedAt;
        public Long stockManagerId;
        public String stockComment;
        public Instant stockDecidedAt;
        public Instant createdAt;

        @OneToMany(mappedBy = "request", cascade = CascadeType.ALL, orphanRemoval = true)
        @OrderBy("id")
        public List<RequestItem> items = new ArrayList<>();
    }

    @Entity(name = "RequestItem") @Table(name = "request_item")
    public static class RequestItem extends Identified {
        @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "request_id")
        public SupplyRequest request;
        public Long articleId;
        public int requestedQuantity;
        public Integer approvedQuantity;
        public String unit;
    }

    public enum OrderStatus { draft, ordered, received, cancelled }

    @Entity(name = "SupplierOrder") @Table(name = "supplier_order")
    public static class SupplierOrder extends Identified {
        public String code;
        public Long supplierId;
        public Long createdBy;
        @Enumerated(EnumType.STRING) public OrderStatus status;
        public LocalDate expectedDate;
        public String note;
        public Instant createdAt;
        public Instant updatedAt;

        @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
        @OrderBy("id")
        public List<OrderItem> items = new ArrayList<>();
    }

    @Entity(name = "OrderItem") @Table(name = "supplier_order_item")
    public static class OrderItem extends Identified {
        @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "order_id")
        public SupplierOrder order;
        public Long articleId;
        public int quantity;
    }

    @Entity(name = "Notification") @Table(name = "notification")
    public static class Notification {
        @Id public UUID id;
        public Long userId;
        public String type;
        public String message;
        public String link;
        public Instant createdAt;
        public Instant readAt;
    }

    @Entity(name = "AuditLog") @Table(name = "audit_log")
    public static class AuditLog extends Identified {
        public Long actorId;
        public String action;
        public String subjectType;
        public Long subjectId;
        @JdbcTypeCode(SqlTypes.JSON) public String oldValues;
        @JdbcTypeCode(SqlTypes.JSON) public String newValues;
        public String ipAddress;
        public String userAgent;
        public String requestPath;
        public String requestMethod;
        public Instant createdAt;
    }

    @Entity(name = "Setting") @Table(name = "app_setting")
    public static class Setting {
        @Id @Column(name = "setting_key") public String key;
        public String value;
        public String type;
        public String settingGroup;
    }
}
