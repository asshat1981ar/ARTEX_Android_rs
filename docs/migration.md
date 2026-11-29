# Migration investigation

Baseline: ARTEX v0.7.0, commit 22ae88afabf66e47e73644a0528d8b427c4c80b8. The upstream system has a Go planner/worker engine, PostgreSQL-backed asset and exploration graphs, a Next.js UI, traffic capture, external tools, LLM providers, and intercept approvals. Scope enforcement, budgets, evidence lineage, and prompt-injection controls remain on that server.

## Decomposition and design review

- Functional decomposition: configuration/authentication → task control → agent execution and scoped tools → evidence capture → findings and review. Android initially replaces only the operator interface.
- Dependency analysis: execution depends on PostgreSQL, process tools, long-running workers and capture infrastructure; none can be assumed to work in an ordinary Android sandbox.
- TRIZ-style contradiction: keep mobile operation lightweight while retaining heavy, long-lived testing. Separate by location: run orchestration and tools on the server and expose operator workflows on the phone.
- Thinking hats review: facts—upstream already exposes bearer-authenticated HTTP APIs; risks—mobile background limits, credential handling, TLS, approval mistakes and version drift; benefits—portable review; options—native Kotlin shell with Rust core versus a Rust UI; decision—native shell for platform integration.
- Shizuku may support particular privileged Android integrations, but it does not provide root, bypass app sandbox limitations generally, or replace server-side scope enforcement. Investigate per feature before adding it.

## API baseline

Login POST /api/auth/login returns a token. GET /api/tasks returns a tasks array; POST /api/tasks/{id}/control accepts pause or resume. GET /api/intercept/pending returns pending requests; POST /api/intercept/pending/{id}/decide accepts allowed or denied. GET /api/exploration/findings returns an array; finding and bound traffic endpoints use standalone finding IDs. GET /api/health reports a version, but no formal compatibility negotiation was identified.

## Follow-on work

1. Verify full workflows against a running tagged server and real devices; improve pagination and evidence navigation.
2. Add durable secure session handling, app lifecycle and accessibility coverage, and formal compatibility tests.
3. Prototype narrowly scoped on-device tools and Android capture with informed operator consent; evaluate Shizuku availability, Android version differences, and resource budgets for each capability.
4. Assess feature parity and migration needs without weakening upstream approval, scope, evidence, or secret-handling controls.
