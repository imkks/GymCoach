# GymCoach Documentation Index

Complete research, architecture, feature-gap audit, and production rollout documentation for **GymCoach** (native Android Jetpack Compose + on-device biomechanical pose analysis + offline-first gym tracker).

## Recommended Reading Order

| Doc | Focus | What You'll Find |
| :--- | :--- | :--- |
| **[01-market-and-oss-research.md](file:///Users/krish/Developer/tennis-engine/docs/01-market-and-oss-research.md)** | Research & Moat | Teardowns of **GymMane** & **openGym**, commercial benchmarks (Hevy, Strong, RP), and GymCoach's 3 category-defining differentiators. |
| **[02-product-spec-and-architecture.md](file:///Users/krish/Developer/tennis-engine/docs/02-product-spec-and-architecture.md)** | Original Product Spec | Five core product pillars, initial ER diagram, and clean MVVM architecture overview. |
| **[03-production-roadmap.md](file:///Users/krish/Developer/tennis-engine/docs/03-production-roadmap.md)** | High-Level Roadmap | Original 4-phase delivery plan, technical risk table, and core KPIs. |
| **[04-oss-code-ideas-and-integration.md](file:///Users/krish/Developer/tennis-engine/docs/04-oss-code-ideas-and-integration.md)** | Rogue Fusion v1 Mapping | Code-level mapping of ported GymMane + openGym algorithms into the shipped `tracker/` and `llm/` Kotlin packages. |
| **[05-cloudflare-r2-media-setup.md](file:///Users/krish/Developer/tennis-engine/docs/05-cloudflare-r2-media-setup.md)** | Media Hosting | Live Cloudflare R2 bucket config, catalog layout, and sync script usage (`cloudflare_r2_sync.py`). |
| **[06-feature-gap-audit-gymmane-opengym.md](file:///Users/krish/Developer/tennis-engine/docs/06-feature-gap-audit-gymmane-opengym.md)** | **Full Feature Gap Audit** | Exact diff of **GymMane** & **openGym** vs. current `GymCoach` (`71e70af`): 11 immediate code debts/bugs (incl. media licensing), 8-domain feature matrix with priorities, and explicit non-goals. |
| **[07-production-app-arrangement-and-ia.md](file:///Users/krish/Developer/tennis-engine/docs/07-production-app-arrangement-and-ia.md)** | **Production App Blueprint** | How to arrange every screen into a calm 5-tab IA, the `Settings → Modules` anti-bloat system, full target Kotlin package tree, 22-table Room SQLite schema, and concurrency/security design. |
| **[08-production-execution-plan-and-release-checklist.md](file:///Users/krish/Developer/tennis-engine/docs/08-production-execution-plan-and-release-checklist.md)** | **Execution Plan & Launch Gates** | Sequenced **M0 → M6** build milestones with test gates, Play Store legal/security/media-licensing checklist, and KPIs. |
