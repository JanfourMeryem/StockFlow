
package com.stockflow.service;

import com.stockflow.persistence.Model.*;
import com.stockflow.persistence.Repositories.*;
import com.stockflow.security.Actor;
import com.stockflow.service.Inputs.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

@Component
public class BootstrapData implements ApplicationRunner {
    private final Environment environment;
    private final Accounts accounts;
    private final Roles roles;
    private final Settings settings;
    private final PasswordEncoder encoder;
    private final CatalogService catalog;
    private final StockService stock;

    public BootstrapData(Environment environment, Accounts accounts, Roles roles, Settings settings,
                         PasswordEncoder encoder, CatalogService catalog, StockService stock) {
        this.environment = environment;
        this.accounts = accounts;
        this.roles = roles;
        this.settings = settings;
        this.encoder = encoder;
        this.catalog = catalog;
        this.stock = stock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        String email = environment.getProperty("STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL", "").strip().toLowerCase(Locale.ROOT);
        String password = environment.getProperty("STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD", "");
        boolean demo = environment.getProperty("STOCKFLOW_DEMO_ENABLED", Boolean.class, false);
        if (email.isEmpty() && password.isEmpty() && !demo) {
            return;
        }
        accounts.lockAdministration();
        var adminRole = roles.findByName("super-admin").orElseThrow();
        Account admin = email.isEmpty() ? null : accounts.findByEmail(email).orElse(null);
        if (!accounts.existsOtherActiveAdmin(-1L)) {
            if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || email.length() > 254 || admin != null) {
                throw new IllegalStateException("Une adresse d'administrateur valide et disponible est requise.");
            }
            admin = createAccount("Administrateur StockFlow", email, password, adminRole, null);
        }
        if (!demo || settings.existsById("demo_seeded")) {
            return;
        }
        if (admin == null || !admin.active || admin.deletedAt != null || !admin.roles.contains(adminRole)) {
            throw new IllegalStateException("Le jeu de démonstration requiert l'adresse d'un super-administrateur actif.");
        }
        String demoPassword = environment.getProperty("STOCKFLOW_DEMO_PASSWORD", "");
        validatePassword(demoPassword);
        if (encoder.matches(demoPassword, admin.passwordHash)) {
            throw new IllegalStateException("Le mot de passe de démonstration doit être différent du mot de passe administrateur.");
        }
        var actor = new Actor(admin.id, admin.name, admin.email, null, null, true,
                admin.credentialsChangedAt, Set.copyOf(adminRole.permissions));
        var department = catalog.saveDepartment(actor, null, new DepartmentInput("DEMO-LOG", "Logistique (démo)"));
        var category = catalog.saveCategory(actor, null, new CategoryInput("Petites fournitures (démo)", "demo-fournitures",
                null, "Catalogue fictif pour démonstration", null));
        var supplier = catalog.saveSupplier(actor, null, new SupplierInput("Fournitures Atlas (démo)", "Contact fictif",
                null, "atlas@example.invalid", null));
        createAccount("Responsable stock (démo)", "stock@example.invalid", demoPassword,
                roles.findByName("responsable-stock").orElseThrow(), department.id);
        createAccount("Chef de service (démo)", "chef@example.invalid", demoPassword,
                roles.findByName("chef-service").orElseThrow(), department.id);
        createAccount("Employé (démo)", "employe@example.invalid", demoPassword,
                roles.findByName("employe").orElseThrow(), department.id);
        var article = catalog.saveArticle(actor, null, new ArticleInput("DEMO-PAP", null, "Ramette de papier A4",
                category.id, supplier.id, null, "ramette", 5, "Étagère A", new BigDecimal("48.00"), ArticleStatus.active));
        catalog.saveArticle(actor, null, new ArticleInput("DEMO-ENV", null, "Enveloppes kraft",
                category.id, supplier.id, null, "boîte", 5, "Étagère A", new BigDecimal("35.00"), ArticleStatus.active));
        stock.move(actor, new MovementInput(article.id(), MovementType.entry, 20, supplier.id, "Stock fictif de démonstration"));
        var marker = new Setting();
        marker.key = "demo_seeded";
        marker.value = "true";
        marker.type = "boolean";
        marker.settingGroup = "internal";
        settings.save(marker);
    }

    private Account createAccount(String name, String email, String password, Role role, Long departmentId) {
        validatePassword(password);
        var account = new Account();
        account.name = name;
        account.email = email;
        account.passwordHash = encoder.encode(password);
        account.departmentId = departmentId;
        account.active = true;
        account.createdAt = Instant.now();
        account.updatedAt = account.createdAt;
        account.credentialsChangedAt = account.createdAt;
        account.roles.add(role);
        return accounts.save(account);
    }

    private static void validatePassword(String password) {
        if (password.isBlank() || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Un mot de passe de 12 caractères minimum et de 72 octets maximum est requis.");
        }
    }
}
