# Domain model

Preserve business concepts and database constraints. Use numeric entity identifiers, UUID notifications, `BigDecimal` prices, date/time types matching source semantics, and explicit string enum mappings.

## Business entities

All business entities below have an `id` primary key. Most have creation and update timestamps. User and Article also have soft deletion timestamps. AuditLog records creation time only.

| Entity | Business attributes beyond timestamps and ID |
| --- | --- |
| User | name, email, password hash, phone, department, active, email verification, remember token |
| Department | name, code |
| Category | name, slug, parent, description, icon |
| Supplier | name, contact name, phone, email, address |
| Article | code, reference, designation, category, brand, unit, minimum quantity, location, supplier, price, status, image path, added date, creator |
| Stock | article, quantity, last movement timestamp, updater |
| StockMovement | article, type, absolute quantity, before/after quantities, optional request and supplier, reason, performer, movement date |
| SupplyRequest (Laravel `Request`) | code, requester, department, status, priority, needed date, chef and stock manager decisions, decision timestamps and comments |
| RequestItem | request, article, requested/approved quantities, unit at submission |
| AuditLog | actor, action, subject type and ID, old/new JSON values, IP, user agent, URL, method |
| Setting | key, value, type, group |

Role and Permission are persistent, configurable concepts related many-to-many. Users are assigned roles through the admin interface. Notifications belong to users and store a type, payload, read timestamp and creation/update timestamps.

## Associations and constraints

- Unique user email, department code, category slug, article code, request code and setting key. Unique stock `article_id` establishes an Article–Stock one-to-one relationship. Create both together.
- A department has many users and requests. A request belongs to a requester and optionally to a department, chef and stock manager. A request contains at least one item by application validation.
- Category has optional self-referencing parent and many articles. Supplier may supply many articles and movements. Article has many request items and stock movements. Movements belong to one article and performer and optionally a request and supplier.
- Preserve foreign key deletion behavior from migrations. Article category, request-item article, movement article and movement performer restrict physical deletion. Stock depends on article, items on request, and requests on requester (cascade on physical deletion). Nullable associations use `SET NULL`. Ordinary user/article removal uses soft deletion, preserving historical references.
- Price is decimal (10,2), article minimum quantity defaults to 5, stock defaults to 0, approved quantity is nullable until stock validation. PostgreSQL constraints must preserve nonnegative quantity semantics of unsigned MySQL fields.

| Enum | Stored values |
| --- | --- |
| Article status | `active`, `inactive`, `discontinued` |
| Request status | `pending_chef`, `pending_stock`, `rejected_by_chef`, `rejected_by_stock`, `completed`, `cancelled` |
| Request priority | `low`, `normal`, `high` |
| Movement type | `entry`, `exit`, `adjustment`, `inventory` |

## Seed data and sources

Reproduce existing reference data when requested. Seed roles/permissions, departments, categories, suppliers, users and the 147 catalogue entries in dependency order. New seed stock is zero. Supply credentials through secure configuration. Confirm actual requirements for live historical-data transfer separately.

Source files are `app/Models/`, `database/migrations/` (especially `2026_07_16_101612` through `2026_07_16_101622`), and `database/seeders/`. The permission and notification migrations are `2026_07_16_094918_create_permission_tables.php` and `2026_07_16_094926_create_notifications_table.php`.
