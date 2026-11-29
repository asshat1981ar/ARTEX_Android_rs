# ARTEX Android migration investigation

Baseline: [BaaRai/ARTEX v0.7.0](https://github.com/BaaRai/ARTEX/tree/v0.7.0), commit `22ae88afabf66e47e73644a0528d8b427c4c80b8`. The Android project is an early companion, not a port of the execution engine. It must be validated against a running baseline server before use for operational decisions.

## Functional and dependency decomposition

| Capability | Upstream implementation and dependency | Initial location and migration implication |
| --- | --- | --- |
| Operator UI and API | Embedded Next.js UI, Go HTTP API, JWT, SSE | Native Android UI and Rust client; server remains authoritative. API shapes come from tagged server code, not assumptions about later versions. |
| Orchestration | Go engine, planner, workers, norma SDK, LLM providers, durable task state | Server; long-running autonomous jobs cannot depend on the phone staying awake or connected. |
| Knowledge and evidence | PostgreSQL asset and exploration graphs, anchors, evidence snapshots, traffic blobs | Server; preserve standalone finding IDs, evidence provenance and versioning. The mobile UI retrieves linked evidence. |
| Execution | Scanner binaries, Bash/HTTP tools, browser capture and MCP integrations | Server initially. Scanner and browser dependencies need individual Android feasibility checks; there is no equivalent general-purpose host environment on Android. |
| Controls | Interception rules and approval gate, scope, budgets, network target gate, executor isolation | Server is the enforcement authority. Android sends explicit operator decisions and must not silently approve or bypass failures. |
| Capture and reporting | Recording MITM proxy, extension ingestion, replay, retests, exports | Server capture initially. Android VPN-based capture and Android browser differences require separate feasibility work. |

Sources: upstream [architecture overview](https://github.com/BaaRai/ARTEX/blob/v0.7.0/README.md#architecture), [architecture details](https://github.com/BaaRai/ARTEX/blob/v0.7.0/docs/ARCHITECTURE.md), [compose configuration](https://github.com/BaaRai/ARTEX/blob/v0.7.0/docker-compose.yml), and [tool image](https://github.com/BaaRai/ARTEX/blob/v0.7.0/Dockerfile). The supplied compose deployment uses PostgreSQL 16, persists task data and keys, and binds API and proxy to loopback by default. A phone needs an explicitly configured secure route to the server.

**Scope nuance:** upstream describes task scope as coverage scope, while its separate network target gate is off by default. The mobile client must not claim that declaring scope alone enforces network boundaries; present the actual server configuration and retain approval and scope context. See the tagged [README controls](https://github.com/BaaRai/ARTEX/blob/v0.7.0/README.md#control-without-slowing-down).

## Design reasoning

- **Functional decomposition:** split operator input and review from state, agent scheduling, tools, evidence, and enforcement. Failure or suspension of the phone must not change server task state.
- **Dependency mapping:** PostgreSQL, native scanner processes, external providers, capture infrastructure, and durable keys make a complete on-device rewrite a separate project. Rewriting the UI first offers a measurable vertical slice without reimplementing those dependencies.
- **TRIZ-style contradictions:** mobile portability conflicts with persistent, resource-intensive workers; separate them by location. Operator speed conflicts with safe approval decisions; show the requested action and require an explicit decision, while preserving server gates. Offline access conflicts with current evidence and decisions; display connectivity and freshness rather than assuming a cached action remains valid.
- **Six thinking hats:** facts—ARTEX exposes authenticated HTTP endpoints; benefits—portable review; risks—network loss, stale approvals, API drift, evidence disclosure; feelings—approval context must be legible enough to inspire confidence; alternatives—native Kotlin shell plus Rust core, Rust UI, or remote web UI; process—validate a thin end-to-end slice before adding on-device execution. The named six-hat method has six roles; an additional review pass checks assumptions and unresolved questions below.
- **Automated TRIZ / STriz:** no dedicated solver or validated knowledge base was available in this investigation. The contradictions above are a manual TRIZ-style analysis, not a claim that either automated method was run.

## Android and Shizuku constraints

- Android [background-work guidance](https://developer.android.com/develop/background-work/background-tasks) distinguishes persistent scheduled work, foreground work and short asynchronous work. None guarantees that an arbitrary long-lived autonomous process survives background restrictions, battery management or process death. Server-side execution remains the reliable default.
- Android [VPNService](https://developer.android.com/develop/connectivity/vpn) can provide a user-approved VPN interface for a dedicated capture experiment, but does not by itself decrypt TLS or reproduce the upstream browser extension. Certificate trust, certificate pinning, routing, another active VPN and app exclusions need device-level investigation before promising parity.
- [Shizuku API documentation](https://github.com/RikkaApps/Shizuku-API) describes an optional user-authorized service running with shell/ADB or root identity. ADB shell is not root, its permissions vary by Android version, and it cannot simply access other apps' private data. On non-rooted devices it must be started again after reboot. Binder availability and permission denial are normal states. Shizuku does not replace an ARTEX target gate or justify granting broad privileges to the autonomous engine.
- Use HTTPS with validated certificates, avoid storing sensitive traffic unnecessarily, and keep server credentials out of logs and backups. The present prototype keeps the session in memory; persistent credential storage and lifecycle recovery are follow-on work.

## API baseline

Tagged server routes include `POST /api/auth/login` returning a bearer token; `GET /api/tasks` returns a `tasks` array; and `POST /api/tasks/{id}/control` accepts `pause` or `resume`. Pending interception decisions use `GET /api/intercept/pending` and `POST /api/intercept/pending/{id}/decide` with `allowed` or `denied`. Unpaginated `GET /api/exploration/findings` returns a bare array; finding and bound traffic endpoints use standalone finding IDs. `GET /api/health` reports a version, but no formal compatibility negotiation was identified. See [server routes](https://github.com/BaaRai/ARTEX/blob/v0.7.0/server/server.go) and [finding traffic routes](https://github.com/BaaRai/ARTEX/blob/v0.7.0/server/finding_traffic.go).

## Prioritized roadmap and acceptance gates

1. **Prove the companion slice:** run a tagged server and exercise login, task creation/control, approval allow/deny and bound traffic through an emulator and a physical device. Verify denial, expired sessions, stale requests, transport failure, and version mismatch. Confirm the displayed action and decision match server state.
2. **Harden the client:** add typed, contract-tested responses and pagination; lifecycle-safe cancellation/reconnection; accessible approval and evidence views; secure session handling; and actionable network and incompatibility errors. Do not equate a request timeout with a failed server-side mutation; refresh state before retrying.
3. **Extend server parity:** prioritize scope visibility, task details and progress, evidence body pagination, triage and reports. Preserve provenance, approval semantics, and server-side access controls.
4. **Research on-device capabilities:** prototype one bounded, operator-initiated function at a time with explicit scope and cancellation. Measure battery, process survival, Android version and ABI support; establish a capability matrix for plain Android, optional Shizuku shell, and root. Keep privileged paths opt-in and fail closed when unavailable.
5. **Reassess engine migration:** only after measurable device and compatibility evidence, decide whether any Rust component should run locally. Design explicit trust, policy, storage, evidence and synchronization boundaries before moving autonomous execution.

Open questions requiring experiments: supported ARTEX versions and schema evolution; server deployment/TLS setup; emulator and physical-device coverage; what evidence body sizes and pagination are practical; whether any particular Android capture or privileged capability provides sufficient value; and how upstream licenses and third-party binaries apply if components are redistributed. This document records hypotheses and an investigation order, not proof of Android parity.
