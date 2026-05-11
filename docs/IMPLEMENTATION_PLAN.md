# Splunky · Implementation Plan

**Last updated:** 2026-05-09
**Goal:** rebuild Splunky end-to-end (backend + frontend) by reusing the largely-complete `splunky-old` backend, upgrading the LLM layer with `chat2pay`'s use-case-aware router, and shipping a fresh frontend that matches `docs/SPLUNKY_HANDOFF.md`.

---

## 1 · Reuse map

| Source | What to take | Notes |
|--------|--------------|-------|
| `splunky-old/splunky-service` | Splunk client (`SplunkSdkSearcher`, `SplunkUrlParser`, `SplunkSessionService`), `splunk.*` models, `session.*`, JPA persistence (`spky_*` tables), Flyway migrations, `pom.xml`, package root `com.wpb.spky`, `SplunkyProperties` | Keep table prefix `spky_` and base packages 1:1. |
| `splunky-old/splunky-service` | `LlmProvider` interface, `CopilotPersonalLlmProvider`, `RemoteApiLlmProvider`, `ChatCompletionPayloads`, `LlmHttpClients`, `LlmProxyConfig`, `LlmCompletionRequest/Response`, `LlmCredentialStore`, `JpaLlmCredentialStore`, `LlmCredentialEntity` | Already supports two providers + DB-backed credential storage. |
| `chat2pay/chat2pay-app` | `LlmUseCase` enum + per-use-case provider/model override pattern in `LlmRouter.select(useCase) → LlmSelection(provider, modelOverride)` | Port this on top of splunky-old's router so different call sites (intent / planning / diagnosis / followup-classification / followup-answer / title) can pin different models. |
| `splunky-old/splunky-web` | Architecture only (router, providers, mocks pattern). Visual design is REPLACED. | Components and tokens come from the new handoff doc. |
| `docs/SPLUNKY_HANDOFF.md` (this repo) | Tokens, components, copy, page states, accessibility rules. Source of truth for FE. | v1 ship target. v2 stubbed but visible. |

---

## 2 · Backend architecture

```
splunky-service/
└── src/main/java/com/wpb/spky/
    ├── SplunkyServiceApplication.java
    ├── api/                     REST controllers + DTOs
    │   ├── SessionController
    │   ├── InvestigationController         POST /api/query, GET /api/query/{id}
    │   ├── FollowUpController              POST /api/query/{id}/ask
    │   ├── LlmCredentialController         admin: list/upsert credentials
    │   └── dto/                            request + response DTOs aligned to FE contract
    ├── session/                 server-side Splunk-credential session
    ├── investigation/
    │   ├── InvestigationService            initial /query orchestration
    │   ├── FollowUpService                 /ask routing
    │   ├── intent/                         input classification (URL / corr-id / stack / NL)
    │   ├── planning/SplunkQueryPlanner     intent → template → SPL
    │   ├── evidence/                       timeline + heatmap + (later) call-chain builders
    │   └── summary/InvestigationSummaryService    LLM-driven summary + confidence
    ├── splunk/                  ported from splunky-old (Searcher, UrlParser, Session*)
    ├── llm/                     ported, plus:
    │   ├── LlmUseCase                      enum: INTENT, PLANNING, DIAGNOSIS, FOLLOWUP_CLASSIFY, FOLLOWUP_ANSWER, TITLE
    │   ├── LlmSelection                    record(provider, modelOverride)
    │   └── LlmRouter                       use-case-aware select() (chat2pay style)
    ├── persistence/             JPA stores + entities (spky_*)
    ├── config/SplunkyProperties extended with `splunky.use-cases.<key>.{provider,model}`
    ├── common/                  global exception handler, error response shape
    └── audit/                   minimal audit hooks (optional in MVP)
```

### 2.1 LLM router upgrade

```java
public Optional<LlmSelection> select(LlmUseCase useCase) {
    // 1) per-use-case override (provider + optional model)
    // 2) global splunky.llm.primary-provider
    // 3) global splunky.llm.fallback-provider
    // 4) Optional.empty()
}
```

Each provider stays unchanged but accepts a `modelOverride` from `LlmCompletionRequest`. If null, providers fall back to their configured default model (already implemented for both Copilot and Remote API).

### 2.2 Credential storage

Reuse splunky-old's `spky_llm_credential`. One row per `LlmProviderType`. Fields:

| Column | Type | Use |
|---|---|---|
| `provider` | varchar PK | `COPILOT_PERSONAL` / `REMOTE_API` |
| `api_key` | text | GitHub token (Copilot) or remote API bearer key |
| `session_token` | text | Copilot short-lived chat token (refreshed by provider) |
| `session_token_expires_at` | timestamptz | refresh trigger |
| `metadata_json` | jsonb | base_url, default model, proxy, etc. — overrides for `application.yml` |
| `updated_at` | timestamptz | bookkeeping |

The Splunk **user** credential remains session-only (in-memory) — never persisted.

---

## 3 · Database (Postgres 16)

### 3.1 ER diagram

```mermaid
erDiagram
    SPKY_INVESTIGATION ||--o{ SPKY_INVESTIGATION_RUN : has
    SPKY_INVESTIGATION ||--o{ SPKY_CHAT_MESSAGE : has
    SPKY_INVESTIGATION_RUN ||--o{ SPKY_QUERY_EXECUTION : has
    SPKY_INVESTIGATION_RUN ||--|| SPKY_INVESTIGATION_RESULT : "active result (json)"
    SPKY_QUERY_TEMPLATE }o--o{ SPKY_QUERY_EXECUTION : "rendered from"
    SPKY_LLM_CREDENTIAL ||..|| SPKY_LLM_USE_CASE : "selected by router"

    SPKY_INVESTIGATION {
        uuid investigation_id PK
        text title
        text environment
        text created_by
        timestamptz created_at
        uuid active_run_id FK
    }
    SPKY_INVESTIGATION_RUN {
        uuid run_id PK
        uuid investigation_id FK
        text user_input
        text intent_type
        text status
        text summary_status
        text confidence
        text failure_point
        timestamptz started_at
        timestamptz completed_at
    }
    SPKY_CHAT_MESSAGE {
        uuid message_id PK
        uuid investigation_id FK
        uuid run_id FK
        text role
        text content
        text badge "from-cache | requeried"
        jsonb metadata
        timestamptz created_at
    }
    SPKY_QUERY_EXECUTION {
        uuid query_execution_id PK
        uuid run_id FK
        text template_id
        text rendered_spl
        text splunk_search_id
        int result_count
        bigint duration_ms
        text status
        timestamptz executed_at
    }
    SPKY_INVESTIGATION_RESULT {
        uuid run_id PK
        jsonb summary_json
        jsonb timeline_json
        jsonb heatmap_json
        jsonb call_chain_json
        jsonb spl_annotations_json
        timestamptz updated_at
    }
    SPKY_QUERY_TEMPLATE {
        text template_id PK
        text description
        text spl
        jsonb required_params
        jsonb defaults
        boolean enabled
    }
    SPKY_LLM_CREDENTIAL {
        text provider PK
        text api_key
        text session_token
        timestamptz session_token_expires_at
        jsonb metadata_json
        timestamptz updated_at
    }
    SPKY_LLM_USE_CASE {
        text use_case_key PK
        text provider
        text model
        timestamptz updated_at
    }
    SPKY_AUDIT_EVENT {
        uuid event_id PK
        text event_type
        text actor
        jsonb payload_json
        timestamptz occurred_at
    }
```

### 3.2 Flyway plan

| Version | Migration | Source |
|---|---|---|
| `V1__init_spky_tables.sql` | core tables (investigation, run, chat, query_exec, result, query_template, audit) | port from splunky-old `V1` |
| `V2__seed_query_templates.sql` | initial `FIND_BY_*` templates | port from splunky-old `V2` |
| `V3__llm_credential.sql` | `spky_llm_credential` (id = provider) | port from splunky-old `V4__simplify_llm_credential_storage.sql` |
| `V4__llm_use_case_overrides.sql` | new — `spky_llm_use_case` runtime override table | new |

### 3.3 Persistence rules (carried from solution design)

- Splunk **user** username/password is **never** persisted (server-side session only).
- Raw Splunk log payloads are **never** persisted; structured derivatives only.
- LLM credentials are scoped per provider; secret material lives in `spky_llm_credential`.

---

## 4 · API contract (aligned to FE handoff §12)

Base path: `/api`. JSON. Auth: opaque session cookie / `X-Splunky-Session` header issued by `POST /api/sessions/login`.

### 4.1 Session

| Method | Path | Body | Response |
|---|---|---|---|
| `POST` | `/api/sessions/login` | `{ env, username, password }` | 200 `{ session_id, env, user_email, splunk_base_url }` · 401 `{ error: 'invalid_credentials' }` |
| `POST` | `/api/sessions/logout` | — | 204 |
| `GET`  | `/api/sessions/current` | — | 200 `{ session_id, env, user_email, expires_at }` · 401 |

### 4.2 Investigation (initial query)

`POST /api/query`

```json
{
  "input": "NullPointerException in CheckoutService at 14:32 UTC ...",
  "time_range": { "earliest": "-1h@h", "latest": "now" },
  "env": "prod-1",
  "indexes": ["prod_app"]
}
```

Response 200:

```json
{
  "query_id": "uuid",
  "spl": "index=prod_app sourcetype=java earliest=-1h@h | ...",
  "spl_annotations": [{ "clause": "index=prod_app", "reason": "your env's app index" }],
  "result_count": 423,
  "duration_ms": 1820,
  "ai_summary": {
    "badge": "cause-identified",
    "confidence": "high",
    "headline": "DB pool saturation in CheckoutService caused 5xx spike",
    "findings": [
      { "icon": "ti-database-off", "body": "..." }
    ],
    "suggested_views": ["list", "timeline"]
  },
  "logs": [
    { "ts": "2026-05-09T14:32:01.024Z", "level": "ERROR", "service": "CheckoutService", "message": "...", "fields": { "request_id": "..." } }
  ],
  "trace_id": null,
  "call_chain": null
}
```

Error mapping:

| HTTP | Body `error` | FE error card |
|---|---|---|
| 401 | `auth_expired` | `auth-expired` |
| 408 | `query_timeout` (echo `spl`) | `query-timeout` |
| 422 | `query_unparseable` (echo `user_input`) | `query-unparseable` |
| 200 + `result_count: 0` | — | `zero-results` |

### 4.3 Follow-up

`POST /api/query/{query_id}/ask`

```json
{ "message": "Show me a timeline of the spike" }
```

Response:

```json
{
  "message_id": "uuid",
  "badge": "requeried",          // or "from-cache"
  "duration_ms": 1820,
  "new_count": 612,
  "body": "I expanded the time range ... Main view updated.",
  "result_refreshed": true,
  "updated_result": { /* same shape as POST /query response — only present when result_refreshed */ }
}
```

### 4.4 Admin: LLM credentials

| Method | Path | Notes |
|---|---|---|
| `GET`  | `/api/admin/llm/credentials` | masks `api_key`/`session_token` |
| `PUT`  | `/api/admin/llm/credentials/{provider}` | upsert `{ api_key?, session_token?, metadata? }` |
| `GET`  | `/api/admin/llm/use-cases` | list per-use-case overrides |
| `PUT`  | `/api/admin/llm/use-cases/{useCaseKey}` | `{ provider, model }` |

Behind a simple internal-only guard for MVP (e.g., header `X-Internal-Token`). No frontend page in v1 — `curl` only.

---

## 5 · Frontend plan

### 5.1 Stack

- Vite + React 18 + TypeScript
- React Router v6
- TanStack Query v5 (HTTP)
- MSW (Mock Service Worker) for offline dev — mocks live in `src/mocks/`
- CSS variables for tokens (no Tailwind / no MUI — handoff is design-system-light)
- Tabler-icons (referenced as `ti-*` in handoff)
- Vitest + Playwright (smoke only)

### 5.2 Directory layout

```
splunky-web/src/
├── app/                router, providers, query client, config (env)
├── styles/tokens.css   :root tokens from §2 of handoff (auto-themable)
├── shared/components/  TopBar, EnvPill, Button, SeverityPill, StatusBadge, ConfidenceChip, AppShell
├── features/
│   ├── auth/           LoginPage, sessionStore, SessionTimeoutWatcher, ProtectedRoute, sessionApi
│   ├── investigation/
│   │   ├── pages/      InvestigationInputPage, InvestigationResultsPage
│   │   ├── components/ QueryInput, TimeRangePicker, QuerySummaryStrip, AISummaryCard, LogTable, ErrorCard, ViewSelector, SPLPanel, AskDrawer, TimelineChart, ServiceHeatmap
│   │   ├── api/        queryApi (POST /api/query, /ask)
│   │   └── store/      activeQueryStore, drawerStore
│   └── admin/          (later) LLM credential admin panel
└── mocks/              login + query + ask MSW handlers
```

### 5.3 v1 ship checklist (matches handoff §1)

- Login (env picker + username + password) — no TopBar
- Empty / query state (TopBar + QueryInput + 4 chips + info hint)
- Results · list (TopBar + QuerySummaryStrip + AISummaryCard + LogTable + collapsed SPL preview)
- All four ErrorCard variants
- Session expiry → `auth-expired` flow
- WCAG-AA color contrast and form labelling

v2 (TimelineChart, ServiceHeatmap, ViewSelector, expanded SPLPanel, AskDrawer) is scaffolded behind feature toggles after v1 lands.

### 5.4 Non-negotiables from the handoff

- Tokens consumed via CSS vars; no raw hex
- Sentence case copy; weights only 400 / 500
- Splunk credentials stored only in React in-memory state — no localStorage/sessionStorage/cookie that survives tab close
- Severity pills both colored AND text-labelled; status badges both colored AND labelled
- Drawer compresses main content — never overlays
- Inline followup focus → opens AskDrawer with text carried over

---

## 6 · Implementation order

1. **Plan + DDL + API contract** (this doc) — DONE
2. **Backend skeleton**: `pom.xml`, `SplunkyServiceApplication`, `application.yml`, Flyway V1–V4
3. **Splunk client + session**: port `splunk.*`, `session.*`, `SessionController`, login + Splunk credential validation
4. **LLM layer**: port providers + credential store; add `LlmUseCase`/`LlmSelection`; new `LlmRouter` with use-case selection; add `splunky.use-cases.*` config and runtime overrides table
5. **Investigation orchestrator**: intent classification → template-based SPL planning → Splunk execute → log normalize → LLM diagnosis. Map to `POST /api/query` shape.
6. **Follow-up**: `POST /api/query/{id}/ask` — classify (cache vs re-query), persist chat, optionally re-run and replace active result.
7. **Admin endpoints** for LLM credentials + use-case overrides.
8. **Frontend skeleton**: Vite scaffold, tokens, shared components, router, MSW.
9. **Frontend v1 pages**: login + empty + results (list view) + 4 error states.
10. **Wire FE to BE**, replace mocks, end-to-end smoke.
11. **Frontend v2**: ViewSelector + TimelineChart + ServiceHeatmap + SPLPanel + AskDrawer.

---

## 7 · Confirmed decisions (2026-05-09)

1. **Module layout** — two-module repo, no parent POM. ✓
2. **Database** — Postgres 16 only; no H2 fallback. ✓
3. **Auth** — in-memory session map, no Redis. ✓
4. **LLM use cases** — keep starting set: `INTENT`, `PLANNING`, `DIAGNOSIS`, `FOLLOWUP_CLASSIFY`, `FOLLOWUP_ANSWER`, `TITLE`. ✓
5. **LLM credential management** — DB only, plain text, manual insert by operator. **No admin endpoints, no admin UI, no encryption.** Drop the `LlmCredentialController` and `crypto` properties.
6. **Splunk integration** — keep the Splunk Java SDK (`com.splunk:splunk:1.9.5`). ✓
7. **Frontend deployment** — separate (Vite dev server with CORS in dev; FE deployed as standalone static bundle in prod). ✓
8. **NEW — Splunk credential validation at login**: `POST /api/sessions/splunk-login` must call Splunk (`Service.connect().login()`) **before** issuing a Splunky session. On Splunk auth failure, return 401 `invalid_credentials` and do **not** create a session row. The cached `Service` instance from this validation is kept under the new session id so the first query reuses it instead of re-logging in.

## 8 · API URLs (carried from splunky-old, FE adapts)

The handoff doc's API sketch (`POST /query`, `POST /query/{id}/ask`) is advisory. We keep the existing splunky-old URLs because the orchestrator + DTOs already produce them:

- `POST /api/sessions/splunk-login` — start session, validates against Splunk synchronously
- `GET  /api/sessions/current`
- `DELETE /api/sessions/current`
- `POST /api/investigations` — initial query
- `GET  /api/investigations/{id}`
- `POST /api/investigations/{id}/follow-ups`

Session header: `X-Splunky-Session-Id`. The frontend will translate the FE-spec naming (`auth-expired`, `query-timeout`, `query-unparseable`, `zero-results`) from the BE's structured error responses.
