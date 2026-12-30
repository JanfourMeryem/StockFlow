# Business rules

## Authorization

Preserve configurable permissions and four protected core role names. Defaults come from `database/seeders/RolesAndPermissionsSeeder.php`.

| Role | Default functional scope |
| --- | --- |
| `super-admin` | All seeded permissions, subject to object-level policies |
| `responsable-stock` | Catalogue management, stock, inventory, stock request decisions, reports and statistics |
| `chef-service` | Catalogue consultation, own requests, approval/rejection of pending requests in their department |
| `employe` | Catalogue consultation and own requests |

Custom roles and editable permission assignments must work. Enforce server-side permissions, ownership, department and request status checks on reads, mutations and exports. Active accounts can authenticate; deactivate active sessions when an account becomes disabled. Core roles cannot be renamed or deleted. See `app/Policies/`, `app/Http/Requests/Auth/LoginRequest.php`, `app/Http/Middleware/EnsureUserIsActive.php` and `app/Http/Controllers/Admin/`.

## Catalogue and stock

- Articles require unique codes, designation, category, unit and status. Validate nonnegative prices and minimum quantities, nullable supplier and optional image (2 MB limit). New articles have zero stock; editing and import preserve existing quantities. Block removal of categories with children or articles and suppliers associated with articles, including soft-deleted references.
- All stock changes use one transactional stock service. Entry adds a positive integer. Exit subtracts a positive integer only when sufficient stock exists. Adjustment sets a nonnegative quantity and requires a reason. Inventory skips blank counts; unchanged counts generate no movement. For every change, record absolute movement quantity, previous/new stock, actor, date and optional links/reason. Movements are immutable through application operations.
- Lock stock rows and verify quantity within the transaction. Roll back related mutations together. Low-stock alert condition is quantity at or below the article's minimum.

Sources are `app/Http/Controllers/ArticleController.php`, `CategoryController.php`, `SupplierController.php`, `InventoryController.php`, `StockMovementController.php`, `app/Http/Requests/`, `app/Services/StockService.php` and `app/Imports/ArticlesImport.php`.

## Request lifecycle

| From | Operation | To |
| --- | --- | --- |
| New | Requester submits | `pending_chef` |
| `pending_chef` | Requester cancels | `cancelled` |
| `pending_chef` | Department manager approves | `pending_stock` |
| `pending_chef` | Department manager rejects | `rejected_by_chef` |
| `pending_stock` | Stock manager validates | `completed` |
| `pending_stock` | Stock manager rejects | `rejected_by_stock` |

Submission requires one or more distinct articles, positive integer quantities, valid priority and optional needed date today or later. The form lists active articles. Copy the requester department and item unit, and generate a unique `DEM-YYYY-00000` style reference. Chef approval reserves no stock. Decision comments are optional on approval and required on rejection (maximum 500 characters).

Stock validation records approved quantities (default to requested if omitted), checks availability and records linked exits for positive quantities. Save request, item quantities and stock changes atomically. A completed request has a PDF delivery note. Rejected and cancelled requests are terminal. Personal request listing filters by requester; chef queue by department and pending status; stock queue spans departments.

Sources are `app/Services/RequestWorkflowService.php`, `app/Policies/RequestPolicy.php`, `app/Http/Controllers/RequestController.php`, `RequestChefController.php`, `RequestStockController.php`, `app/Http/Requests/StoreSupplyRequestRequest.php` and `ValidateRequestRequest.php`.

## Notifications and documents

Database notifications on article creation go to users with request creation permission; low stock to stock managers and super admins; submission to departmental chefs; chef approval to stock managers; chef/stock rejection and final validation to requester. Preserve unread count, mark one/all read, linked resource and paginated history.

Catalogue Excel/CSV import creates or updates by code, can add categories/suppliers and reports invalid rows. Preserve article XLSX/CSV/PDF exports, movement XLSX/CSV/PDF history, request XLSX/CSV exports, inventory PDF, entry receipt, completed delivery note, monthly and annual reports. Audit before/after changes without password hashes or tokens.

Sources are `app/Listeners/`, `app/Notifications/`, `app/Http/Controllers/NotificationController.php`, `ImportController.php`, `ExportController.php`, `ReportController.php`, `app/Services/AuditLogService.php`, `app/Observers/AuditObserver.php`, and `app/Exports/`.

## Known defects and open decisions

- Lock and recheck request status and authorization inside its decision transaction to prevent duplicate withdrawals and conflicting transitions. Generate unique references safely without a shared temporary code, and initialize articles and stock atomically.
- Keep exports within the caller's authorized request scope, including users without a department. Enforce permissions on data endpoints as well as screens. Preserve historical references after soft deletion.
- Verify malformed inputs, category cycles, repeated decisions and insufficient stock. Reconcile the source's permissive approved quantities (above requested or all zero) and per-article inventory transaction behavior with the user if these affect the task. Do not invent new approval or inventory policy.
- Email verification is scaffolded but unenforced, mail delivery is log-based, department administration is absent, and exports have inconsistent permission checks. The stored application-name setting is not wired into the layout. Treat these as documented gaps; confirm intended behavior when implementing the affected feature rather than extrapolating new features.
