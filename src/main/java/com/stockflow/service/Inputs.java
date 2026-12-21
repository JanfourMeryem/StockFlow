
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Inputs {
    private Inputs() {}

    public record DepartmentInput(@NotBlank @Size(max = 40) String code, @NotBlank @Size(max = 150) String name) {}
    public record CategoryInput(@NotBlank @Size(max = 150) String name, @Size(max = 150) String slug,
                                @Positive Long parentId, @Size(max = 500) String description,
                                @Size(max = 80) String icon) {}
    public record SupplierInput(@NotBlank @Size(max = 150) String name, @Size(max = 150) String contact,
                                @Size(max = 40) String phone, @Email @Size(max = 254) String email,
                                @Size(max = 500) String address) {}
    public record ArticleInput(@NotBlank @Size(max = 80) String code, @Size(max = 100) String reference,
                               @NotBlank @Size(max = 200) String designation, @NotNull @Positive Long categoryId,
                               @Positive Long supplierId, @Size(max = 100) String brand,
                               @NotBlank @Size(max = 50) String unit, @PositiveOrZero Integer minimumQuantity,
                               @Size(max = 150) String location, @Digits(integer = 8, fraction = 2)
                               @DecimalMin("0") BigDecimal price, @NotNull ArticleStatus status) {}
    public record MovementInput(@NotNull @Positive Long articleId, @NotNull MovementType type,
                                @NotNull @PositiveOrZero Integer quantity, @Positive Long supplierId,
                                @Size(max = 500) String reason) {}
    public record InventoryInput(@NotNull @Size(max = 500)
                                 Map<@NotNull @Positive Long, @PositiveOrZero Integer> counts) {}

    public record LineInput(@NotNull @Positive Long articleId, @NotNull @Positive Integer quantity) {}
    public record RequestInput(@NotNull Priority priority, @FutureOrPresent LocalDate neededDate,
                               @NotEmpty @Size(max = 100) List<@NotNull @Valid LineInput> items) {}
    public enum DecisionType { cancel, approve_chef, reject_chef, approve_stock, reject_stock }
    public record DecisionInput(@NotNull DecisionType decision, @Size(max = 500) String comment,
                                @Size(max = 100) Map<@NotNull @Positive Long, @PositiveOrZero Integer> quantities) {}
    public record OrderInput(@NotNull @Positive Long supplierId, LocalDate expectedDate, @Size(max = 500) String note,
                             @NotEmpty @Size(max = 100) List<@NotNull @Valid LineInput> items) {}
    public record OrderDecision(@NotNull OrderStatus status) {}

    public record AccountInput(@NotBlank @Size(max = 150) String name, @NotBlank @Email @Size(max = 254) String email,
                               @Size(max = 72) String password, @Size(max = 40) String phone,
                               @Positive Long departmentId, boolean active,
                               @NotEmpty @Size(max = 30) Set<@NotNull @Positive Long> roleIds) {}
    public record RoleInput(@NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,79}") String name,
                            @Size(max = 100) Set<@NotBlank String> permissions) {
        public RoleInput {
            permissions = permissions == null ? Set.of() : permissions;
        }
    }
    public record ProfileInput(@NotBlank @Size(max = 150) String name, @Size(max = 40) String phone) {}
    public record PasswordInput(@NotBlank @Size(max = 72) String currentPassword,
                                @NotBlank @Size(min = 12, max = 72) String newPassword) {}
    public record SettingInput(@NotBlank @Size(max = 150) String value) {}
}
