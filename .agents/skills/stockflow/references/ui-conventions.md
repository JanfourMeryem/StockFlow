# UI conventions

Preserve the existing UEMF Stock interface, French labels, responsive behavior, navigation, Bootstrap classes, layout measurements, charts, forms, status badges and document appearance.

## Reuse and adaptation

- Reuse compatible `resources/css/app.scss`, `resources/js/app.js`, `resources/js/bootstrap.js`, `public/fonts/` and compiled CSS/JS in `public/build/assets/` where appropriate. Refer to `public/build/manifest.json` for matching bundles. Keep assets served locally with working font URLs. Avoid editing minified bundles by hand.
- Convert Blade pages under `resources/views/` to Thymeleaf templates. Retain the markup and component placement. Map includes and layout components to fragments, routes to Thymeleaf URLs, form bindings/errors to Spring MVC forms, CSRF to Spring Security, and permission conditionals to authorized view models/security expressions.
- Use consistent server-side rendering. DataTables, Chart.js, Bootstrap Icons, sidebar and theme behavior have existing compatible JavaScript and CSS. Preserve data contracts and DOM hooks. The existing theme and sidebar preferences use localStorage.

## Key source references

| Concern | Laravel reference |
| --- | --- |
| Application shell | `resources/views/layouts/app.blade.php`, `sidebar.blade.php`, `guest.blade.php`, `flash-messages.blade.php` |
| Common components | `resources/views/components/` |
| Theme and responsiveness | `resources/css/app.scss`, `resources/js/app.js` |
| Catalogue search and filters | `resources/views/articles/index.blade.php`, `app/Http/Controllers/ArticleController.php::data` |
| Dashboard charts | `resources/views/dashboard.blade.php`, `app/Http/Controllers/DashboardController.php` |
| Request actions and badges | `resources/views/requests/` |
| Notifications | `resources/views/layouts/notification-bell.blade.php`, `resources/views/notifications/` |
| PDF appearance | `resources/views/pdf/` and its partials |

Maintain the catalogue DataTables server-side pagination, sorting, search and filter JSON contract (`draw`, counts, data and safely rendered action content). Reproduce the existing permission-dependent navigation and actions, backed by independent server-side authorization. Use the original forms/pages as the visual reference and compare applicable screens and documents when verification is available.
