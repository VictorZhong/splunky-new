# Splunky · Architecture

**Audience:** engineers picking up the codebase. Read this once before opening a PR.
**Status:** v1 ships login + summary + log table; v2 ships timeline, heatmap, Ask drawer; v3 reserves call-chain.
**Last updated:** 2026-05-09

---

## 1. Why Splunky exists

Engineers debugging microservice incidents in our test environments spend most of their time:

1. **Picking the right Splunk index** for the env they're in.
2. **Crafting a query** that's both narrow enough to return in time and broad enough to actually catch the failure.
3. **Reading 200+ log lines** to find the one that matters.

Splunky collapses those three steps into one input box. The user pastes a stack trace, a correlation id, a Splunk URL, or a plain English description; Splunky picks an SPL template, runs it under the user's own Splunk credentials, and feeds the rows to an LLM that produces a structured diagnosis.

Two design choices shape everything else:

- **The user's Splunk credentials never leave RAM.** They're never persisted. This rules out a stateless API tier — we keep an in-memory session and carry the validated `com.splunk.Service` per session.
- **Raw Splunk log content is never persisted.** We persist *metadata* (executed SPL, derived timeline, summary, chat history) but not the raw rows. They're available for the lifetime of the active run, then discarded.

The MVP is intentionally test-environment-only. We don't ship to prod until we've replaced the personal Copilot LLM with an internal gateway.

---

## 2. High-level architecture

```mermaid
flowchart LR
    subgraph Browser
        UI[Splunky UI<br/>Vite + React + TS]
    end

    subgraph "Splunky service (Spring Boot 3 / Java 17)"
        API[REST controllers<br/>/api/sessions<br/>/api/investigations]
        SESS[SessionCredentialManager]
        INV[InvestigationService<br/>+ FollowUp services]
        PLN[SplunkQueryPlanner]
        SUM[InvestigationSummaryService]
        SPL[Splunk client<br/>SplunkSdkSearcher]
        LLM[LlmRouter<br/>+ LlmProvider impls]
        PER[Persistence<br/>JPA + Flyway]
    end

    UI -->|HTTPS<br/>X-Splunky-Session-Id| API
    API --> SESS
    API --> INV
    INV --> PLN
    INV --> SPL
    INV --> SUM
    PLN --> LLM
    SUM --> LLM
    SESS -.validates.-> SPL
    SPL --> SPLUNK[(Splunk REST<br/>via Splunk Java SDK)]
    LLM --> COPILOT[(GitHub Copilot<br/>chat completions)]
    LLM --> REMOTE[(Remote OpenAI-compatible<br/>API)]
    INV --> PER
    SUM --> PER
    PER --> DB[(PostgreSQL 16<br/>spky_* tables)]
```

**Key boundaries:**

- The browser never talks to Splunk or the LLM directly. Everything is proxied through the Splunky service.
- The Splunky service holds Splunk credentials only in `ConcurrentHashMap<UUID, UserSession>`; no Redis, no JWT.
- LLM credentials live in `spky_llm_credential` (one row per provider) — operators insert them by hand. There's no admin UI.

---

## 3. Repository layout

```
splunky/
├── docs/                          design + handoff documents
│   ├── ARCHITECTURE.md            (this file)
│   ├── IMPLEMENTATION_PLAN.md     ER diagram, API contract, decision log
│   └── SPLUNKY_HANDOFF.md         frontend visual spec (tokens, components)
├── splunky-service/               Java 17 backend, package root com.wpb.spky
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/wpb/spky/
│       │   ├── api/               REST controllers (session, investigation)
│       │   ├── session/           UserSession + SessionCredentialManager
│       │   ├── splunk/            Splunk SDK adapter + URL parser
│       │   ├── investigation/     orchestration (intent → plan → execute → summarize → followup)
│       │   ├── llm/               LlmRouter + provider impls + use-case routing
│       │   ├── persistence/       JPA stores + entities + repositories
│       │   ├── config/            @ConfigurationProperties roots
│       │   └── common/            error model, global exception handler
│       └── main/resources/
│           ├── application.yml
│           └── db/migration/      Flyway V1..V4
├── splunky-web/                   Vite + React + TS frontend
│   └── src/
│       ├── app/                   router, config
│       ├── features/auth/         login, session store, ProtectedRoute
│       ├── features/investigation/
│       │   ├── pages/             InvestigationInputPage, InvestigationResultsPage
│       │   ├── components/        AISummaryCard, LogTable, AskDrawer,
│       │   │                      TimelineChart, ServiceHeatmap, …
│       │   ├── api.ts             HTTP client → /api
│       │   ├── store.ts           in-memory map of investigation results + chat
│       │   └── types.ts           UI-facing types
│       ├── shared/components/     AppShell, TopBar
│       └── styles/                tokens.css + global.css
├── compose.yaml                   Postgres 16 for local dev
└── README.md                      runbook
```

The two modules build and deploy independently — there's no parent POM and no monorepo tooling. Backend dev runs on port 8080, frontend on 5173 with a `/api` proxy. For PCF/static frontend deployment, `public/config.js` is copied to `dist/config.js`; set `window.__SPLUNKY_CONFIG__.apiBaseUrl` to the backend route, for example `https://<service-route>/api`.

---

## 4. Backend module breakdown

### 4.1 `api`

Three controllers, all under `/api`:

- **`SessionController`** — `POST /api/sessions/splunk-login`, `GET /api/sessions/current`, `DELETE /api/sessions/current`. Owns the `X-Splunky-Session-Id` header convention.
- **`InvestigationController`** — `POST /api/investigations`, `GET /api/investigations/{id}`, `POST /api/investigations/{id}/follow-ups`.
- **`QueryTemplateController`** — read-only listing of approved SPL templates (used for transparency, not yet surfaced in the v1 UI).

Errors flow through `common.GlobalExceptionHandler`, which translates `ResponseStatusException`, `SplunkConnectivityException`, and `IllegalArgumentException` into the FE's expected error-card variants (`auth-expired`, `query-timeout`, `query-unparseable`, `zero-results`).

### 4.2 `session`

`SessionCredentialManager` is the only place Splunk passwords live. It maintains a `ConcurrentHashMap<UUID, UserSession>` indexed by an opaque session id. On login it **synchronously calls `SplunkSessionService.relogin(session)`**, which actually opens a Splunk `Service` and runs `service.login()`. If that throws, no Splunky session is issued and the API returns 401 — the user finds out their Splunk password is wrong on the login screen, not five seconds later when their query fails.

The cached `Service` instance from that login probe is keyed by session id inside `SplunkSessionService`, so the first investigation reuses it without re-authenticating.

Sessions auto-expire after `splunky.session.ttl-minutes` (default 30); every authenticated request refreshes `lastActivityAt`. There's no background sweeper — the expiry check happens lazily on the next access.

### 4.3 `splunk`

A thin wrapper around the Splunk Java SDK (`com.splunk:splunk:1.9.5`).

| Class | Role |
|---|---|
| `SplunkSessionService` | Opens / caches `com.splunk.Service` per Splunky session. SSL trust-all for internal Splunk endpoints, gated by `splunky.splunk.trust-all-ssl`. |
| `SplunkSearcher` (interface) + `SplunkSdkSearcher` | Submits search jobs, polls until done, fetches result rows (capped). |
| `SplunkUrlParser` | Detects pasted Splunk URLs and extracts SID, SPL, earliest, latest — so users can paste a URL from a colleague and skip query planning. |
| `ParsedSplunkUrl`, `SplunkSearchRequest`, `SplunkSearchResult` | Plain records carrying inputs/outputs across the boundary. |

Splunk env routing is driven by `splunky.splunk.environments` — a simple map of canonicalized env names to base URLs. The frontend's `dev` / `prod-1` / `prod-2` slugs map to backend keys `DEV` / `PROD_ON_PREM` / `PROD_AWS`.

### 4.4 `investigation`

The orchestration layer. The flow for a fresh `POST /api/investigations`:

1. **Detect input type** (correlation id, stack trace, Splunk URL, NL) — regex-based, no LLM.
2. **Plan SPL** via `SplunkQueryPlanner.plan(rawText, timeRange)`. Either:
   - The LLM returns a JSON `{ spl, earliest, latest, reason }` for use case `LlmUseCase.PLANNING` *(today the planner uses a prompt rather than picking from the template registry; once we surface user-visible templates the planner should pick a `templateId` and parameter map instead).*
   - Or the heuristic fallback — for a correlation-id input, `index=* "abc-123" | head 200`.
3. **Execute SPL** through `SplunkSdkSearcher`, capped at `splunky.splunk.result-row-limit` rows.
4. **Build evidence views** in `investigation.evidence`:
   - `TimelineBuilder` produces a sorted `List<TimelineEvent>` with normalized severity and inferred event types (`EXCEPTION`, `TIMEOUT`, `RETRY`, `INBOUND_REQUEST`, …).
   - `ServiceHeatmapBuilder` consumes that timeline and produces a `ServiceHeatmapView` — per-service rollup with an 8-bucket sparkline, sorted descending by error count, capped at top 10 services (handoff §7.3).
   - The frontend renders these directly; v2's TimelineChart and ServiceHeatmap have **no** client-side derivation.
5. **Summarize** via `InvestigationSummaryService.summarize(...)`. Sends a compact evidence pack — never the full row payload — to the LLM under use case `LlmUseCase.DIAGNOSIS`. Falls back to a deterministic summary when the LLM is unavailable.
6. **Write through** to persistence. The `InvestigationPersistenceStore` writes `spky_investigation` + `spky_investigation_run` + `spky_chat_message` rows synchronously. `result_payload_json` carries the timeline, heatmap, summary, and SPL records — but **`rawLogs` is stripped before serialization** (the `JpaInvestigationPersistenceStore.stripRawLogs(...)` invariant; covered by `JpaInvestigationPersistenceStoreTest`).

For follow-ups (`POST /api/investigations/{id}/follow-ups`), `InvestigationService.followUp(...)` orchestrates two LLM steps:

- **`FollowUpClassifierService`** picks one of `ANSWER_FROM_CURRENT_RESULT`, `REFINE_ANALYSIS`, `RERUN_QUERY`, `NEW_INVESTIGATION`. Use case: `LlmUseCase.FOLLOWUP_CLASSIFY`. Falls back to a keyword classifier when the LLM is unavailable. The LLM is asked to return strict JSON; the service strips a `\`\`\`json` fence if present.
- **`FollowUpAnswerService`** composes the assistant reply with `LlmUseCase.FOLLOWUP_ANSWER`. The system prompt differs by `wasRequeried`: re-query replies start with one sentence describing what the new query found.

The result is a `FollowUpResponse` with a `badge` field — `from-cache` when no Splunk re-query happened, `requeried` when the active result was replaced. The frontend uses that badge directly to render the Ask drawer message (handoff §10.4).

### 4.5 `llm`

Two providers behind a common `LlmProvider` interface:

- **`CopilotPersonalLlmProvider`** — talks to GitHub Copilot's chat completions endpoint. Bootstraps from `LLM_API_KEY` env or from `spky_llm_credential.api_key`. Refreshes the short-lived chat session token by calling `https://api.github.com/copilot_internal/v2/token` and writing it back into the credential row.
- **`RemoteApiLlmProvider`** — OpenAI-compatible remote endpoint. It keeps the legacy `splunky.llm.remote.{base-url, api-key, model}` Bearer path, and also supports the chat2pay-style `splunky.llm.remote.models[]` registry. A model entry can declare `auth: IB2B`; the provider then calls `Ib2bTokenClient` first, sends the returned JWT as `X-zzzz-E2E-Trust-Token`, and adds `X-zzzz-Request-Correlation-Id` to the LLM call.

Both honor a per-request `model` override carried in `LlmCompletionRequest.model`. That field is set by `LlmSelection.complete(...)` based on the per-use-case override the router resolved.

`LlmRouter.select(LlmUseCase)` runs this precedence:

```
                 +----------------------+
prompt sent  →   |  per-use-case        |  splunky.use-cases.<key>.{provider, model}
                 |  override            |
                 +----------+-----------+
                            | unavailable
                            v
                 +----------------------+
                 |  global primary      |  splunky.llm.primary-provider
                 +----------+-----------+
                            | unavailable
                            v
                 +----------------------+
                 |  global fallback     |  splunky.llm.fallback-provider
                 +----------+-----------+
                            | unavailable
                            v
                       Optional.empty()
                       (caller falls back to deterministic path)
```

The model override is preserved across the fallback chain — if a use case wants `gpt-4o-mini` and the primary provider is down, the request still goes out with `model=gpt-4o-mini` to the fallback. This matches `LlmRouterUseCaseTest.selectFallsBackToGlobalChainWhenOverrideProviderUnavailable`.

Use cases (defined in `LlmUseCase`):

| Key | Where it fires | Purpose |
|---|---|---|
| `INTENT` | reserved (intent detection currently inlined into PLANNING) | classify input as correlation-id / stack-trace / NL / URL |
| `PLANNING` | `SplunkQueryPlanner.plan(...)` | generate SPL + earliest/latest from raw text |
| `DIAGNOSIS` | `InvestigationSummaryService.summarize(...)` | turn evidence into AI summary card payload |
| `FOLLOWUP_CLASSIFY` | `FollowUpClassifierService.classify(...)` | cache vs requery vs new investigation |
| `FOLLOWUP_ANSWER` | `FollowUpAnswerService.answer(...)` | compose Ask-drawer reply |
| `TITLE` | reserved | cheap-model run-title summarization |

### 4.6 `persistence`

JPA + Flyway. Tables prefixed `spky_`. Migrations:

- `V1__init_spky_tables.sql` — investigation, run, chat message, query execution, audit, query template (seed via V2).
- `V2__seed_query_templates.sql` — initial SPL templates.
- `V3__audit_staff_session_fields.sql` — augments audit columns.
- `V4__simplify_llm_credential_storage.sql` — the only LLM credential table; one row per provider, plain text, no encryption (operator-managed).
- `V5__enforce_timestamp_defaults.sql` — hardens audit timestamp defaults for databases migrated from earlier local iterations.

`InvestigationPersistenceStore` is the write-through entrypoint used by `InvestigationService`. Two implementations selected by `splunky.persistence.enabled`:

| Bean | Profile | Use |
|---|---|---|
| `JpaInvestigationPersistenceStore` | `enabled=true` (default) | writes `spky_investigation`, `spky_investigation_run`, `spky_chat_message` |
| `NoopInvestigationPersistenceStore` | `enabled=false` | unit tests; no DB required |

The store also exposes `loadInvestigation(investigationId)` and `loadConversation(investigationId)`. `InvestigationService.get(...)` first checks the live in-memory aggregate, then rehydrates the active run from `spky_investigation_run.result_payload_json` and chat history from `spky_chat_message` when route state is missing. DB-rehydrated results intentionally return an empty `rawLogs` list; timeline, heatmap, summary, SPL records, and suggested follow-ups are restored from derived payload JSON.

**The persistence layer never sees raw Splunk row content.** `JpaInvestigationPersistenceStore.stripRawLogs(...)` walks the in-memory `InvestigationResult` and excludes the `rawLogs` field before serialization. Pinned by a unit test that JSON-serializes the stripped payload and greps for sentinel content.

The `splunky.persistence.enabled=false` profile swaps in `Noop*Store` and `InMemoryLlmCredentialStore` for unit tests so no DB is required for the mvn test run.

---

## 5. Frontend module breakdown

### 5.1 Stack

- **Build:** Vite 5 + React 18 + TypeScript 5 + react-router-dom 6.
- **No state library.** Two tiny `useSyncExternalStore`-backed in-memory stores (`sessionStore`, `investigationStore`).
- **No HTTP library.** Plain `fetch` with a single `authHeaders()` helper.
- **No CSS framework.** Hand-rolled CSS keyed off `:root` design tokens (see [`docs/SPLUNKY_HANDOFF.md`](SPLUNKY_HANDOFF.md) §2). Tokens are role-named so a future dark mode is a class swap.

### 5.2 Page topology

```
/login                       LoginPage          (no TopBar)
/investigate                 InvestigationInputPage
/investigate/:id             InvestigationResultsPage
                             ├── QuerySummaryStrip
                             ├── SplPanelPreview (collapsed v1)
                             ├── AISummaryCard      (with inline ask)
                             ├── ViewSelector       (List | Timeline | Heatmap | Call-chain)
                             ├── one of:
                             │     LogTable
                             │     TimelineChart    (SVG, derived from logs)
                             │     ServiceHeatmap   (SVG, derived from logs)
                             │     <preview stub>
                             └── AskDrawer          (slides in from right when open)
```

`InvestigationInputPage` sends an explicit `TimeRange` with every new
investigation. Users can choose quick presets (15m, 30m, 1h, 4h, 24h) or a
custom start/end datetime; the backend keeps a one-hour fallback only for API
clients that omit `timeRange`.

The shell uses a CSS grid that compresses the main column from 1fr to `1fr 400px` when the drawer opens — handoff §3.2 mandates "main content compresses; never overlays."

### 5.3 State + data flow

```mermaid
flowchart LR
    Login -- POST /api/sessions/splunk-login --> Backend
    Backend -- session id --> Login
    Login --> sessionStore[(sessionStore<br/>in-memory)]
    Input[InvestigationInputPage] -- POST /api/investigations --> Backend
    Backend -- result --> Input
    Input --> investigationStore[(investigationStore<br/>by investigation id)]
    Results[InvestigationResultsPage] -- read --> investigationStore
    AskDrawer -- POST /api/investigations/{id}/follow-ups --> Backend
    AskDrawer -- append messages, replace result --> investigationStore
    investigationStore -- useSyncExternalStore --> Results
    investigationStore -- useSyncExternalStore --> AskDrawer
```

Both stores are pure module-level singletons. They re-emit on every mutation; subscribed components re-render via React's `useSyncExternalStore`.

**Why no browser persistence:** Splunk credentials must not survive tab close (handoff §6.1), and active results can carry raw Splunk rows we don't want sitting in `localStorage`. The frontend keeps only module-level state and rehydrates missing route state with `GET /api/investigations/{id}` while the backend session is still active. A full tab reload still requires login again because the Splunk credential-bearing session id is not persisted in browser storage.

---

## 6. Core flows (sequence diagrams)

### 6.1 Login + first investigation

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant UI as Splunky UI
    participant API as SessionController
    participant SCM as SessionCredentialManager
    participant SSS as SplunkSessionService
    participant Splunk
    participant InvCtl as InvestigationController
    participant InvSvc as InvestigationService
    participant Plan as SplunkQueryPlanner
    participant Search as SplunkSearcher
    participant Sum as InvestigationSummaryService
    participant LLM as LlmRouter

    User->>UI: pick env, enter username/password
    UI->>API: POST /api/sessions/splunk-login {env, user, password}
    API->>SCM: start(user, password, env)
    SCM->>SSS: relogin(probeSession)  # synchronous validation
    SSS->>Splunk: Service.connect().login()
    alt invalid credentials
        Splunk--xSSS: AuthenticationException
        SSS--xSCM: SplunkConnectivityException
        SCM--xAPI: 401 invalid_credentials
        API--xUI: 401  (login screen shows inline error)
    else success
        Splunk-->>SSS: Service (cached under sessionId)
        SCM->>SCM: store UserSession (in-memory)
        SCM-->>API: SessionResponse
        API-->>UI: 200 + session id
        UI->>UI: sessionStore.set(...)
    end

    User->>UI: paste error / corr-id / Splunk URL
    UI->>InvCtl: POST /api/investigations {rawText, timeRange}
    InvCtl->>SCM: require(sessionId) → UserSession
    InvCtl->>InvSvc: start(session, request)

    InvSvc->>Plan: plan(rawText, timeRange)
    Plan->>LLM: select(PLANNING).complete(prompt)
    LLM-->>Plan: { spl, earliest, latest, reason }
    Plan-->>InvSvc: SplunkSearchRequest

    InvSvc->>Search: search(session, request)
    Search->>SSS: getService(session)  # reuses cached login
    Search->>Splunk: submit job + poll + fetch rows
    Splunk-->>Search: rows
    Search-->>InvSvc: SplunkSearchResult

    InvSvc->>Sum: summarize(input, query, result)
    Sum->>LLM: select(DIAGNOSIS).complete(evidence pack)
    LLM-->>Sum: { status, confidence, hypothesis, ... }
    Sum-->>InvSvc: DiagnosisSummary

    InvSvc-->>InvCtl: Investigation
    InvCtl-->>UI: Investigation JSON
    UI->>UI: investigationStore.set(id, mapped result)
    UI->>User: render AI summary + log table
```

### 6.2 Follow-up routing (cache vs re-query)

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant UI as Splunky UI<br/>(AskDrawer)
    participant API as InvestigationController
    participant InvSvc as InvestigationService
    participant Cls as FollowUpClassifierService
    participant Ans as FollowUpAnswerService
    participant Plan as SplunkQueryPlanner
    participant Search as SplunkSearcher
    participant Sum as InvestigationSummaryService
    participant LLM as LlmRouter

    User->>UI: type "expand to last 1 hour"
    UI->>API: POST /investigations/{id}/follow-ups {message}
    API->>InvSvc: followUp(session, id, request)
    InvSvc->>Cls: classify(prompt, currentSummary)
    Cls->>LLM: select(FOLLOWUP_CLASSIFY).complete(...)
    LLM-->>Cls: {"action": "RERUN_QUERY"}

    alt RERUN_QUERY
        InvSvc->>Plan: plan(refinedRawText, timeRange)
        Plan->>LLM: select(PLANNING).complete(...)
        Plan-->>InvSvc: SplunkSearchRequest
        InvSvc->>Search: search(session, request)
        Search-->>InvSvc: SplunkSearchResult
        InvSvc->>Sum: summarize(...)
        Sum->>LLM: select(DIAGNOSIS).complete(...)
        Sum-->>InvSvc: DiagnosisSummary
        InvSvc->>Ans: answer(prompt, refreshedInv, wasRequeried=true)
        Ans->>LLM: select(FOLLOWUP_ANSWER).complete(...)
        Ans-->>InvSvc: assistant reply
        InvSvc-->>API: FollowUpResponse{badge="requeried", resultRefreshed=true, updatedResult=...}
    else ANSWER_FROM_CURRENT_RESULT / REFINE_ANALYSIS
        InvSvc->>Ans: answer(prompt, currentInv, wasRequeried=false)
        Ans->>LLM: select(FOLLOWUP_ANSWER).complete(...)
        Ans-->>InvSvc: assistant reply
        InvSvc-->>API: FollowUpResponse{badge="from-cache", resultRefreshed=false}
    else NEW_INVESTIGATION
        InvSvc->>InvSvc: start(session, new request)  # full flow
        InvSvc-->>API: FollowUpResponse{badge="requeried", resultRefreshed=true}
    end

    API-->>UI: FollowUpResponse
    UI->>UI: appendMessages(user + assistant)
    alt resultRefreshed
        UI->>UI: replaceResult(id, updated)
        UI->>User: drawer shows "requeried" badge<br/>+ "Main view updated" link<br/>main view re-renders with new logs
    else
        UI->>User: drawer shows "from-cache" badge
    end
```

### 6.3 LLM provider selection per call

```mermaid
sequenceDiagram
    autonumber
    participant Caller as Caller<br/>(Planner / Summary / Followup)
    participant Router as LlmRouter
    participant Conf as SplunkyProperties<br/>.useCases
    participant Sel as LlmSelection
    participant Prov as Provider<br/>(Copilot or Remote)

    Caller->>Router: select(LlmUseCase.X)
    Router->>Conf: lookup useCases.get("x")
    Conf-->>Router: { provider?, model? }  (or null)
    alt override provider available
        Router-->>Caller: LlmSelection(overrideProv, modelOverride)
    else override missing or unavailable
        Router->>Router: try primary
        alt primary available
            Router-->>Caller: LlmSelection(primary, modelOverride)
        else
            Router->>Router: try fallback
            alt fallback available
                Router-->>Caller: LlmSelection(fallback, modelOverride)
            else
                Router-->>Caller: Optional.empty()  (deterministic fallback path)
            end
        end
    end

    Caller->>Sel: complete(LlmCompletionRequest)
    Sel->>Sel: req.withModel(modelOverride) if modelOverride != null
    Sel->>Prov: complete(effectiveRequest)
    Prov-->>Sel: LlmCompletionResponse{provider, model, content, toolCalls}
    Sel-->>Caller: response
```

---

## 7. Cross-cutting flow diagrams

### 7.1 Investigation lifecycle (state)

```mermaid
stateDiagram-v2
    [*] --> Empty: user lands on /investigate
    Empty --> Loading: submit input
    Loading --> Results: backend returns evidence + summary
    Loading --> ErrorAuth: 401
    Loading --> ErrorTimeout: 408
    Loading --> ErrorUnparseable: 422
    Loading --> ZeroResults: 200 result_count == 0

    Results --> AskDrawer: focus inline followup<br/>or ask button
    AskDrawer --> Results: cache reply (badge=from-cache)
    AskDrawer --> Loading: re-query (badge=requeried)
    Results --> Empty: edit query
    ErrorAuth --> [*]: sign out, back to /login
```

### 7.2 LLM-vs-fallback decision (per call)

```mermaid
flowchart TD
    A[caller: select(useCase)] --> B{router.select returns selection?}
    B -- yes --> C[selection.complete prompt]
    C --> D{remote call ok?}
    D -- yes --> E[parse + use response]
    D -- no, exception --> F[deterministic fallback]
    B -- no, Optional.empty --> F
    E --> G[continue]
    F --> G[continue with fallback content]
```

This is the pattern in every LLM call site: the LLM is treated as an enhancement, never a hard dependency. Tests cover both legs (`FollowUpServicesTest` runs both paths; `LlmRouterUseCaseTest` covers the `Optional.empty()` branch).

---

## 8. Data model

### 8.1 ER diagram (current persistence schema)

```mermaid
erDiagram
    SPKY_USER_ACCOUNT ||--o{ SPKY_USER_SESSION : owns
    SPKY_USER_ACCOUNT ||--o{ SPKY_INVESTIGATION : owns
    SPKY_USER_SESSION ||--o{ SPKY_INVESTIGATION : context
    SPKY_INVESTIGATION ||--o{ SPKY_INVESTIGATION_RUN : has
    SPKY_INVESTIGATION ||--o{ SPKY_CHAT_MESSAGE : has
    SPKY_INVESTIGATION_RUN ||--o{ SPKY_CHAT_MESSAGE : "tagged to"
    SPKY_LLM_CREDENTIAL ||..|| SPKY_USE_CASE : "selected by router"

    SPKY_USER_ACCOUNT {
      uuid user_id PK
      text username
      text display_name
      text status
      timestamptz last_login_at
    }
    SPKY_USER_SESSION {
      uuid session_id PK
      uuid user_id FK
      text splunk_username
      text environment
      text status
      timestamptz started_at
      timestamptz expires_at
    }
    SPKY_INVESTIGATION {
      uuid investigation_id PK
      uuid user_id FK
      uuid session_id FK
      text title
      text environment
      text initial_input_type
      text initial_input_text
      uuid active_run_id FK
      text status
      timestamptz created_at
      timestamptz updated_at
    }
    SPKY_INVESTIGATION_RUN {
      uuid run_id PK
      uuid investigation_id FK
      int  run_no
      text trigger_type "INITIAL | FOLLOW_UP_RERUN | MANUAL_RERUN"
      text user_prompt
      text intent
      jsonb detected_entities_json
      timestamptz time_range_from
      timestamptz time_range_to
      text status
      text final_status
      text failure_point
      text hypothesis
      text confidence
      jsonb summary_json
      jsonb result_payload_json "timeline + heatmap + queries (NO raw rows)"
      timestamptz created_at
      timestamptz completed_at
    }
    SPKY_CHAT_MESSAGE {
      uuid message_id PK
      uuid investigation_id FK
      uuid run_id FK
      text role         "USER | ASSISTANT | SYSTEM"
      text message_type
      text content
      text action       "ANSWER_FROM_CURRENT_RESULT | REFINE_ANALYSIS | RERUN_QUERY | NEW_INVESTIGATION"
      jsonb metadata_json
      timestamptz created_at
    }
    SPKY_LLM_CREDENTIAL {
      text provider PK   "COPILOT_PERSONAL | REMOTE_API"
      text api_key
      text session_token
      timestamptz session_token_expires_at
      jsonb metadata_json
      timestamptz updated_at
    }
```

### 8.2 What is intentionally NOT in the database

- **Splunk username/password** — held only in `UserSession` in memory, dropped on logout/expiry/JVM restart.
- **Raw Splunk log payloads** — kept in the active run's `InvestigationResult` in memory until that run is replaced; never written to `spky_*`.
- **Chat conversation past the active session** — for v1 the chat lives in `investigationStore` (browser memory) and `InvestigationService.investigations` (server memory). Wiring it through `SPKY_CHAT_MESSAGE` is the next persistence step.

---

## 9. API contract

Base path: `/api`. Auth: opaque `X-Splunky-Session-Id` header issued by `POST /api/sessions/splunk-login`.

| Method | Path | Body | Notes |
|---|---|---|---|
| POST | `/api/sessions/splunk-login` | `{ splunkUsername, splunkPassword, environment }` | 401 if Splunk validates fails — no session row written |
| GET | `/api/sessions/current` | — | 401 when missing/expired |
| DELETE | `/api/sessions/current` | — | clears server-side session + cached Splunk Service |
| POST | `/api/investigations` | `{ rawText, selectedInputTypes?, timeRange?, apiName? }` | returns full `Investigation` aggregate |
| GET | `/api/investigations/{id}` | — | refetch the active run |
| POST | `/api/investigations/{id}/follow-ups` | `{ message }` | returns `FollowUpResponse{actionType, badge, assistantMessage, resultRefreshed, updatedResult?}` |

**Error mapping** (consumed by the FE's `ErrorCard`):

| HTTP | Cause | FE variant |
|---|---|---|
| 401 (login) | bad Splunk credentials | inline message under password field |
| 401 (other) | session expired | `auth-expired` |
| 408 | Splunk job timeout | `query-timeout` |
| 422 | unparseable input | `query-unparseable` |
| 200 + `result_count == 0` | nothing matched | `zero-results` |

---

## 10. Important technical decisions (and why)

### 10.1 Splunk credentials in RAM, no shared session store

We considered Redis or a JWT containing the Splunk credential. Both make horizontal scaling easier — but both store the credential somewhere durable, even if briefly. The cost of trapping ourselves into single-instance deployment for v1 (resolvable later with sticky sessions) was lower than the risk of writing user passwords to anywhere on disk.

The trade-off shows up in two places:
- `splunky-service` is single-replica until we re-evaluate.
- We can't expire idle sessions across instances; only locally.

### 10.2 LLM use-case routing (chat2pay pattern)

The earliest version had a single `llmRouter.current()` call site. As we added Splunk planning, diagnosis, and follow-up classification, we needed to route different prompts to different models — diagnosis wants the strongest model we have, title summarization wants the cheapest, follow-up classification wants something with a fast first-token response.

`LlmRouter.select(LlmUseCase)` consolidates this without touching call sites: each call site names its use case once, and operators tune the matrix from `application.yml`. The router falls back gracefully (override → primary → fallback → empty) and preserves the model override across the fallback so a use case still pins its desired model on whichever provider ends up serving the request.

This pattern was lifted from the chat2pay codebase, where the same shape was already production-tested.

### 10.3 Splunk SDK over plain REST

The SDK adds a heavyweight dep (and forces us to add `splunk.jfrog.io` as a Maven repo), but it gets us:
- Job submission + polling + result paging without rebuilding it.
- Correct authentication header rotation for our internal Splunk endpoints.
- Forward compatibility with future SDK upgrades.

The cost: when the SDK's HTTP layer trips on internal SSL, we have a `trust-all-ssl` escape hatch (`splunky.splunk.trust-all-ssl=true`) — a calculated risk for *test-environment-only*. We do **not** ship this to prod without TLS cert pinning.

### 10.4 LLM as enhancement, not requirement

Every LLM call site has a deterministic fallback. The investigation will still complete with no LLM credentials configured — the AI summary card just shows a less-rich body, the follow-up classifier uses keywords, and the Ask drawer answers from the existing summary.

This makes local dev painless (you can boot the backend without any Copilot key) and shields users from "the AI is down" outages — they still get the SPL panel, the raw log table, and the timeline.

### 10.5 Backend-built evidence views

`TimelineChart` and `ServiceHeatmap` consume `result.timeline` and `result.heatmap`
from the backend. `TimelineBuilder` derives timeline events from the active
Splunk result rows in memory; `ServiceHeatmapBuilder` rolls those events into
per-service buckets. The raw Splunk rows still return to the browser for the
active list view, but they are stripped before persistence and are not used by
the frontend to infer timeline/heatmap data.

### 10.6 Plain-text LLM credentials, no admin UI

We deliberately stripped the `LlmCredentialController` and `crypto` properties. Reasoning:

- Splunky is operator-deployed in test envs. The DB is already access-controlled.
- An admin UI is a security surface (auth, audit, rate limit) that costs more to build correctly than the value it delivers in MVP.
- Encryption-at-rest with a key managed by us isn't actually encryption — the key would live in `application.yml` next to the encrypted blob.

If we ever ship multi-tenant or move to a shared cluster, this decision flips.

---

## 11. Build, test, run

### 11.1 Backend

```bash
cd splunky-service
mvn test                      # backend unit tests (JUnit 5 + AssertJ)
mvn spring-boot:run           # localhost:8080
```

Key env vars (full list in [`application.yml`](../splunky-service/src/main/resources/application.yml)):

```
DB_URL, DB_USER, DB_PASSWORD          # Postgres connection
LLM_API_KEY                            # Copilot bootstrap, optional
SPKY_LLM_PRIMARY_PROVIDER              # COPILOT_PERSONAL | REMOTE_API
SPKY_USE_CASE_DIAGNOSIS_PROVIDER       # per-use-case override
SPKY_USE_CASE_DIAGNOSIS_MODEL
REMOTE_LLM_IB2B_TOKEN_URL              # token translator for remote auth=IB2B
REMOTE_LLM_IB2B_USERNAME
REMOTE_LLM_IB2B_PASSWORD
SPLUNK_DEV_URL, SPLUNK_PROD_*_URL      # Splunk endpoints
SPLUNK_TRUST_ALL_SSL                   # internal-cert escape hatch
```

Provisioning credentials is direct SQL — no admin endpoint:

```sql
INSERT INTO spky_llm_credential (provider, api_key, updated_at)
VALUES ('COPILOT_PERSONAL', '<github_token>', now())
ON CONFLICT (provider) DO UPDATE SET api_key = EXCLUDED.api_key, updated_at = now();
```

### 11.2 Frontend

```bash
cd splunky-web
npm install
npm run dev                   # localhost:5173, /api proxied to :8080
npm run build                 # production bundle (~75 KB gzip JS)
npm run lint                  # tsc --noEmit
```

For PCF Staticfile deployment, overwrite `dist/config.js` with the backend
route before `cf push`, then push `dist/`. `public/Staticfile` enables history
fallback for React Router routes such as `/investigate/:id`.

### 11.3 Database

```bash
docker compose up -d postgres
# psql postgresql://splunky:splunky@localhost:5432/splunky
```

Flyway runs on backend boot. Tear-down:

```bash
docker compose down -v        # destroys spky_pg_data
```

---

## 12. Open questions / next milestones

- **Shareable investigations** — decide whether/how to expose DB-rehydrated derived results when the original Splunk credential session has expired.
- **Surface SPL templates in the UI** so users see which template Splunky used and can swap to another. The `QueryTemplateController` and `QueryTemplateRepository` are already in place.
- **Streaming Ask-drawer responses** — backend already uses Copilot's chat completions, which supports SSE; the FE has a typing indicator slot ready.
- **Richer backend evidence builders** — `timeline` and service heatmap are authoritative today; next populate `serviceGraph` and `downstreamCalls` from real Splunk rows.
- **Multi-instance deployment** — sticky sessions or a credential-bearer model that doesn't put Splunk passwords on the wire to a shared store.
