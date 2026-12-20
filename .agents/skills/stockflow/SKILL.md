---
name: stockflow
description: Implement or review StockFlow, the academic Java/Spring Boot migration of StockManagement-Docker, including domain workflows, UI parity, persistence, security, tests and DevOps infrastructure.
---

# StockFlow implementation

Build the approved scope as a simple single-module Maven Spring Boot application. Preserve the original application’s intended functionality and visual design. Software industrialization is the academic objective. Avoid innovation, redesign and unnecessary architectural complexity.

## Select the relevant references

- [Domain model](references/domain-model.md) for entities, associations, database schema and migrations.
- [Business rules](references/business-rules.md) for workflows, permissions, validation, notifications, reporting and integrity.
- [UI conventions](references/ui-conventions.md) for Thymeleaf templates, assets, navigation and layout.
- [Technical conventions](references/technical-conventions.md) for Java, dependencies, architecture, tests, Docker, CI/CD and Kubernetes.

All Laravel paths in these references are relative to the read-only sibling `../StockManagement-Docker/` from the StockFlow project root.

## Implementation workflow

1. Identify the approved feature and relevant academic requirement. Read the matching reference files only.
2. Consult the named Laravel source files when exact behavior or presentation needs confirmation. Treat the domain's intended rules as authoritative and distinguish incomplete code or defects from requirements.
3. Integrate the feature into existing Spring Boot packages, keeping responsibilities clear and preserving existing callers. When a business decision is genuinely unspecified, clarify it before encoding a new rule.
4. Verify through the normal entry points, including authorization and transactional behavior where relevant. Build and test using Maven Wrapper. Report results and any unresolved discrepancies.

Apply the boundaries in `AGENTS.md` throughout.
