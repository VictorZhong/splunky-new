# Splunky

AI-assisted log investigation tool. Two modules:

- `splunky-service/` — Spring Boot 3 + Java 17 backend (`com.wpb.spky`, Postgres, Splunk SDK)
- `splunky-web/` — Vite + React + TypeScript frontend

See [`docs/IMPLEMENTATION_PLAN.md`](docs/IMPLEMENTATION_PLAN.md) for the architecture and step-by-step plan.

## Local dev

### 1. Start Postgres

```bash
docker compose up -d postgres
```

The compose file uses `postgres:16`; Flyway creates and migrates the `spky_*`
schema on backend startup.

### 2. Insert LLM credentials (manual, plain text — no admin UI)

```sql
-- Connect: psql postgresql://splunky:splunky@localhost:5432/splunky
INSERT INTO spky_llm_credential (provider, api_key, updated_at)
VALUES ('COPILOT_PERSONAL', '<github-token>', now())
ON CONFLICT (provider) DO UPDATE SET api_key = EXCLUDED.api_key, updated_at = now();
```

`REMOTE_API` reads its endpoint and key from environment variables, not this
table; set `REMOTE_LLM_BASE_URL`, `REMOTE_LLM_API_KEY`, and `REMOTE_LLM_MODEL`.

### 3. Run the backend

```bash
cd splunky-service
mvn spring-boot:run
# http://localhost:8080
```

Optional env vars:
- `SPKY_LLM_PRIMARY_PROVIDER` (default `COPILOT_PERSONAL`)
- `SPKY_LLM_FALLBACK_PROVIDER` (default `REMOTE_API`)
- `REMOTE_LLM_BASE_URL`, `REMOTE_LLM_API_KEY`, `REMOTE_LLM_MODEL` for an OpenAI-compatible remote LLM
- `SPKY_USE_CASE_TITLE_PROVIDER` / `SPKY_USE_CASE_TITLE_MODEL` and friends — see `application.yml`
- `SPLUNK_DEV_URL`, `SPLUNK_PROD_ON_PREM_URL`, `SPLUNK_PROD_AWS_URL` — Splunk endpoints

The backend starts without reachable Splunk or LLM credentials. Splunk is only
contacted during `/api/sessions/splunk-login`; LLM calls fall back to
deterministic summaries/answers when no provider is configured.

### 4. Run the frontend

```bash
cd splunky-web
npm install
npm run dev
# http://localhost:5173 — proxies /api/* to localhost:8080
```

### 5. Deploy the frontend to PCF

Build the static bundle, then set the backend route in the generated runtime
config before pushing:

```bash
cd splunky-web
npm run build
cat > dist/config.js <<'EOF'
window.__SPLUNKY_CONFIG__ = {
  apiBaseUrl: "https://<splunky-service-route>/api"
};
EOF
cf push splunky-web -p dist -b staticfile_buildpack
```

`public/Staticfile` enables React Router history fallback on PCF. The backend
already allows CORS for `/api/**` and exposes the `X-Splunky-Session-Id`
header, so separate frontend/backend routes are supported.

## Tests

```bash
cd splunky-service && mvn test       # backend unit tests
cd splunky-web    && npm run lint    # tsc --noEmit
cd splunky-web    && npm run build
```

## Per-use-case LLM routing

The router (`com.wpb.spky.llm.LlmRouter#select(LlmUseCase)`) picks a provider per call site:

```yaml
splunky:
  use-cases:
    title:           # cheap local model for run-title summarization
      provider: REMOTE_API
      model: Qwen3-32B-AWQ
    diagnosis:       # main AI summary card uses Copilot's default
      provider: COPILOT_PERSONAL
```

Use cases: `INTENT`, `PLANNING`, `DIAGNOSIS`, `FOLLOWUP_CLASSIFY`, `FOLLOWUP_ANSWER`, `TITLE`.
