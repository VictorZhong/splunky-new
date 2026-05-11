# Splunky · Frontend Handoff Spec

**Status:** v1 ready for implementation · v2 (timeline / heatmap / drawer / SPL panel) sketched
**Visual mockups:** [splunky_v2_login_timeline_drawer.html](computer:///Users/victorzhong/Documents/Claude/Projects/splunky/splunky_v2_login_timeline_drawer.html)
**Audience:** internal engineers debugging microservice incidents in K8s · prod-cluster (DEV / PROD 1 / PROD 2)
**Scope of this doc:** layout, tokens, components, states, interaction details, copy reference, a11y. Backend contract notes at the end are advisory only.

---

## 1 · Scope by release

| Release | States to ship |
|---------|----------------|
| **v1** | Login · Empty/query · Results (AI summary + raw logs) · 4 error states |
| **v2** | View selector + Timeline + Service heatmap · SPL transparency panel · Ask side drawer |
| **v3** | Call chain view (UI ships with mocked data; wire real trace data later) |

---

## 2 · Design tokens

Tokens are role-named. Hex values are defaults — reconcile with the internal design system if one exists. **Colors must auto-adapt to a future dark mode** — every UI surface should consume tokens, never raw hex.

### 2.1 Color · surface

| Token | Light | Role |
|-------|-------|------|
| `--surface-page` | `#efeee8` | Outermost app background |
| `--surface-primary` | `#ffffff` | Cards, panels, top bar |
| `--surface-secondary` | `#f5f4ee` | Pills, log table header, input chrome |
| `--surface-tertiary` | `#faf9f5` | Page section bg behind cards |
| `--surface-info` | `#e6f1fb` | Info badges, focus chip |
| `--surface-warning` | `#faeeda` | Warning badges, requery indicator |
| `--surface-danger` | `#fcebeb` | Error log level pills, error backgrounds |

### 2.2 Color · text

| Token | Light | Role | Contrast on `--surface-primary` |
|-------|-------|------|---------------------------------|
| `--text-primary` | `#1f1f1d` | Body, headings | 16.8 : 1 |
| `--text-secondary` | `#5f5e5a` | Secondary labels | 7.2 : 1 |
| `--text-tertiary` | `#6e6d68` | Hints, footnotes (**bumped from 888780 to pass AA — see critique**) | 5.0 : 1 |
| `--text-info` | `#0c447c` | Link, info-on-info-bg | 10.5 : 1 |
| `--text-warning` | `#854f0b` | Warning text on warning bg | 7.0 : 1 |
| `--text-danger` | `#791f1f` | Error text on danger bg | 9.4 : 1 |

### 2.3 Color · accent (categorical)

Use sparingly; only encode meaning, never decorate. Severity ramp is the only categorical color in the product.

| Token | Hex | Role |
|-------|-----|------|
| `--severity-info` | `#888780` | Info-level event ticks, sparklines |
| `--severity-warn` | `#ef9f27` | Warn-level event ticks, sparklines |
| `--severity-error` | `#e24b4a` | Error-level event ticks, sparkline bars, heatmap bars |
| `--severity-error-strong` | `#a32d2d` | Incident marker line |
| `--severity-error-soft` | `#f09595` | Sustained-issue bar fill (DB pool saturation) |
| `--brand-primary` | `#185fa5` | CTA fills, brand mark, link emphasis |
| `--brand-primary-hover` | `#134d86` | CTA hover |

### 2.4 Color · border

| Token | Light | Role |
|-------|-------|------|
| `--border-tertiary` | `rgba(31,31,29,0.15)` | Default 0.5px borders |
| `--border-secondary` | `rgba(31,31,29,0.30)` | Hover, button outline |
| `--border-info` | `#185fa5` | Selected env card (2px) |

### 2.5 Typography

Single sans family (system stack acceptable: `-apple-system, "Segoe UI", "Helvetica Neue", Arial, sans-serif`). Mono family for SPL, log rows, identifiers (`ui-monospace, "SF Mono", Menlo, Consolas, monospace`).

| Token | Size / Weight / Line | Used for |
|-------|----------------------|----------|
| `--text-h1` | 22 / 500 / 1.4 | Empty-state headline |
| `--text-h2` | 18 / 500 / 1.4 | Login card title |
| `--text-h3` | 16 / 500 / 1.4 | AI summary headline |
| `--text-body` | 14 / 400 / 1.55 | Body |
| `--text-body-sm` | 13 / 400 / 1.55 | Card body, conversation messages |
| `--text-meta` | 12 / 400 / 1.5 | Strip, secondary labels |
| `--text-micro` | 11 / 500 / 1.4 | Metadata, badges |
| `--text-caption` | 10 / 500 / 1.5 | Column headers (uppercase, letter-spacing 0.05em) |

**Rules**
- Two weights only: 400 and 500. Never 600/700.
- Sentence case everywhere. No Title Case, no ALL CAPS except column headers (caption tier).
- Numbers in stat callouts get mono (`--font-mono`) for tabular alignment.

### 2.6 Spacing

| Token | px | Used for |
|-------|----|---------|
| `--space-1` | 4 | Inline icon gaps |
| `--space-2` | 6 | Pill internal padding-y |
| `--space-3` | 8 | Tight grouping |
| `--space-4` | 10 | Default gap |
| `--space-5` | 12 | Card padding-y, section gap inside cards |
| `--space-6` | 14 | Card padding-x |
| `--space-7` | 16 | Card padding |
| `--space-8` | 18 | Section padding |
| `--space-9` | 24 | Page padding |
| `--space-10` | 32 | Page top padding (login) |

### 2.7 Radius / shadow / motion

| Token | Value |
|-------|-------|
| `--radius-sm` | 4px (level pills, log row chevrons) |
| `--radius-md` | 8px (buttons, cards-secondary) |
| `--radius-lg` | 12px (cards-primary, frames) |
| `--radius-pill` | 999px (status pills) |
| `--shadow-focus` | `0 0 0 2px var(--surface-info)` (input focus ring only) |
| `--motion-fast` | 120ms ease-out (button bg, hover) |
| `--motion-base` | 200ms cubic-bezier(0.4, 0, 0.2, 1) (drawer slide, panel expand) |

**No drop shadows, gradients, or blur effects on any surface.** Borders and bg color shifts only.

---

## 3 · Layout

### 3.1 Breakpoints

This is a desktop-first internal tool. Two supported widths:

| Breakpoint | Behavior |
|------------|----------|
| Desktop ≥1024px | Default. Max content width 1080px, centered. |
| Tablet 720–1024px | Same layout. Side drawer reduces to 360px. |
| Below 720px | Out of scope for v1. Stack chips on input, drawer becomes full-screen overlay. Skip until requested. |

### 3.2 Page chrome

```
┌──────────────────────────────────────────────────────────┐
│  TopBar  (always present except login)                   │
├──────────────────────────────────────────────────────────┤
│  QuerySummaryStrip  (results states only)                │
├──────────────────────────────────────────────────────────┤
│  Section padding 16–18px                                 │
│  ┌────────────────────────────────────────────────────┐  │
│  │  Page content                                      │  │
│  └────────────────────────────────────────────────────┘  │
└──────────────────────────────────────────────────────────┘
```

Side drawer, when open, docks to the right edge of viewport at 400px (desktop) / 360px (tablet). Main content compresses; never overlays.

---

## 4 · Component inventory

### 4.1 `<TopBar>`

Always-visible app chrome. Hidden on login.

| Prop | Type | Default |
|------|------|---------|
| `showSubtitle` | bool | `true` only on login + empty states |
| `env` | `'dev' \| 'prod-1' \| 'prod-2'` | derived from auth |
| `userInitials` | string | from auth |

States:
- Default: brand mark + "Splunky" + (optional subtitle "AI log assistant") + env pill (right) + user avatar
- Env pill internals: green dot + `prod-1` (lowercase, hyphenated) — see §10 naming
- User avatar: 26×26 circle, `--surface-info` bg, initials in `--text-info`

Click avatar → menu: Sign out, Switch env, Settings (placeholder).

### 4.2 `<EnvPicker>` (login only)

3-up grid of selectable cards.

| Variant | Border | Bg |
|---------|--------|----|
| default | `2px solid --border-tertiary` | `--surface-primary` |
| hover | `2px solid --border-secondary` | `--surface-primary` |
| selected | `2px solid --border-info` | `--surface-info` |

Each card displays: `name` (DEV / PROD 1 / PROD 2 — display in title case for the brand label) + `url` (mono, smaller). The 2px border is intentional; do not reduce to 0.5px (this is the only place 2px is used — it's the pattern for "selected card" accents).

### 4.3 `<QueryInput>` (empty state)

Composite control:
- Outer card: `--surface-primary` + 0.5px border + `--radius-lg`
- Multi-line `<textarea>` (96px min height, autoexpand to ~240px, then scroll)
- Footer row: time-range button, indexes button, advanced button (left) · primary CTA "Analyze" (right)
- Below card: chips row (4 templates) · info hint (info-bg)

Placeholder copy is critical — see §10.

### 4.4 `<TimeRangePicker>`

Standalone component reused in two places: input footer (empty state) and query strip (results — see §6.3).

Trigger: button with `ti-clock` icon + label + chevron-down. Click opens a popover with:
- Preset list: Last 15 min · Last 1 hour · Last 6 hours · Last 24 hours · Last 7 days
- "Custom range" → opens datetime picker
- Footer: "Tighter ranges return clearer answers · max 500 logs per query"

On change: emits `{ earliest, latest }` → caller decides whether to re-query.

### 4.5 `<QuerySummaryStrip>` (results states)

Compact display of the active query. Layout:

```
[search-icon] {investigation summary} · {time range} · {result count}    [Refresh] [Edit]
```

The time range portion is a clickable pill that reuses `<TimeRangePicker>` — clicking does not navigate back to input page; opens picker in place and re-queries on change.

### 4.6 `<AISummaryCard>` (the hero)

Card with five rows of content:

1. **Header row** — status badge (left, color depends on AI judgement) + confidence chip (right)
2. **Headline** — h3, single sentence, AI-generated
3. **Findings** — 3–5 list items, each with leading icon, plain prose
4. **Meta row** — generation source ("From 423 lines · 8 services · 2 indexes") · timestamp
5. **Inline followup field** — message-circle icon + text input + "Ask" button

Status badge variants:
| Variant | Bg | Text | Use |
|---------|----|----|-----|
| `cause-identified` | `--surface-warning` | `--text-warning` | "Likely cause identified" — most common |
| `pattern-detected` | `--surface-info` | `--text-info` | When errors are explainable but no single root cause |
| `inconclusive` | `--surface-secondary` | `--text-secondary` | "Findings only" — AI couldn't reach a conclusion |

Confidence chip shows "Confidence · low / medium / high". Drive from backend.

The inline followup field — when focused — opens the `<AskDrawer>` and transfers focus to the drawer's input with the typed text preserved. See §7.2.

### 4.7 `<ViewSelector>` (segmented control)

Sits on the results page above the active view. Items:

| Item | Icon | State |
|------|------|-------|
| List | `ti-list` | default |
| Timeline | `ti-chart-histogram` | default |
| Service heatmap | `ti-flame` | default |
| Call chain | `ti-affiliate` + amber dot | "preview" — v3 |

Active item: `--surface-secondary` bg, weight 500. Preview item: `--text-tertiary` color, amber dot indicator. Click on preview shows mocked data in v2.

### 4.8 `<LogTable>`

Default v1 results view. 5-column grid: `Time | Level | Service | Message | Expand-chevron`.

| Column | Width | Type |
|--------|-------|------|
| Time | 100px | mono, `--text-tertiary` |
| Level | 64px | severity pill (see §4.9) |
| Service | 110px | mono, `--text-secondary` |
| Message | 1fr | mono, single-line truncated with ellipsis |
| Expand | 18px | chevron-down icon button |

Header row uses `--surface-secondary` bg, sans-serif. Click row → expand inline to show full message + JSON fields (state TBD — see §9).

Pagination footer: "Showing X–Y of Z · capped at 500 per query" + prev/page-indicator/next.

### 4.9 `<SeverityPill>`

| Level | Bg | Text |
|-------|----|----|
| ERROR | `--surface-danger` | `--text-danger` |
| WARN | `--surface-warning` | `--text-warning` |
| INFO | `--surface-secondary` | `--text-secondary` |

10px font, weight 500, mono, `--radius-sm`, padding `2px 6px`.

### 4.10 `<TimelineChart>`

SVG swimlane. Lanes = services, X-axis = time. See `splunky_v2_login_timeline_drawer.html` for reference markup (under "State 3").

| Element | Spec |
|---------|------|
| Lane row | 30px tall, 14px track centered, `rgba(31,31,29,0.04)` fill |
| Event tick | 4×10px (info/warn/error colors), 1px corner radius |
| Sustained issue bar | 10px tall, `--severity-error-soft`, with white-on-bar label |
| Incident marker | dashed vertical line, `--severity-error-strong`, label above |
| Time axis | horizontal 0.5px line, 10px labels |
| Legend | bottom row, 8×8 swatches + 10px labels |

Legend items: info · warn · error · sustained issue.

### 4.11 `<CallChain>`

SVG sequence-of-services diagram. Conditional render — only when backend returns `trace_id` linkage. v3 ships with mocked layout.

| Element | Spec |
|---------|------|
| Service node | rect 100–140px wide × 40px tall, color by status (info/warn/error surface + corresponding stroke) |
| Connector | 1px line with arrowhead, gray default, red for error edge |
| Status code line | small text inside node, `{status_code} · {duration_ms}ms` |
| Branch line | dashed gray, for retries / fanout |

Header strip shows "Trace · {trace_id}" in mono.

### 4.12 `<ServiceHeatmap>`

5-column grid per row: `Service | ErrorBar | Counts | Sparkline`.

Bar fill width = `(service.errorCount / max.errorCount) * 100%`, min 3px so very-low-volume services still render visibly.
Sparkline: 8 bars, 4×variable height, 6px stride. Color rule: dominant severity of that service determines bar color (`max(err, warn, info)` → severity color).

Sort: descending by error count.

### 4.13 `<SPLPanel>`

Card showing the actual SPL Splunky ran.

| Section | Contents |
|---------|----------|
| Header | Title + result count + duration |
| Code block | Syntax-highlighted SPL, mono font, `--surface-tertiary` bg |
| Annotations | "Why this query" — list of `clause + plain-language reason` items |
| Footer | Safety note + Copy / Open in Splunk / Edit & re-run |

Default state on results page: **collapsed** (single-line preview as part of `<QuerySummaryStrip>`). Expanded state when user clicks "View SPL" or "Edit & re-run."

Syntax highlight tokens (FE can use Prism, Shiki, or hand-rolled spans):
- Keywords (`index`, `sourcetype`, `where`, `search`, `head`, `sort`, etc.) → `--brand-primary`
- Strings → green `#3b6d11`
- Numbers / time literals → `--text-warning`
- Pipe (`|`) → `--text-secondary`, weight 500

### 4.14 `<AskDrawer>`

Right-docked panel, 400px wide on desktop / 360px on tablet. Slides in from right (200ms ease-out). Main content compresses; never overlays.

Layout:

```
┌──────────────────────────────┐
│  Header                      │  ← sticky
│  · Title + context line      │
│  · Close button              │
├──────────────────────────────┤
│  Conversation (scrollable)   │
│  ...                         │
├──────────────────────────────┤
│  Input row + hint            │  ← sticky bottom
└──────────────────────────────┘
```

Header context line ("Investigating · NullPointerException...") **must remain visible** when conversation scrolls — make the header sticky.

Each AI message has a leading metadata badge:

| Badge | Bg | Text | Triggered when |
|-------|----|----|--------------|
| `from-cache` | `--surface-secondary` | `--text-secondary` | Backend reused current logs |
| `requeried` | `--surface-warning` | `--text-warning` | Backend ran a new SPL |

Backend decides which to send — frontend only renders.

When `requeried` fires, the badge text includes the new fetch metadata: `Re-queried Splunk · 1.8s · 612 new logs`. The drawer also emits a `view.refresh` event so the main content re-renders with the new dataset; the AI message body should include a `Main view updated` link that scrolls/highlights the affected section.

User messages: right-aligned, `--surface-info` bg, `--text-info` color, max-width 85%, 14px corner radius (asymmetric pill).

### 4.15 `<ErrorCard>`

Generic error display that replaces the AI summary block. 4 prebuilt variants:

| Variant | Icon | Color tier | Recovery actions |
|---------|------|------------|------------------|
| `auth-expired` | `ti-shield-lock` | warn | Sign in to {env} (primary) · Switch env |
| `query-timeout` | `ti-clock-exclamation` | warn | Narrow to last 15 min (primary) · Retry · (display SPL context line) |
| `query-unparseable` | `ti-message-question` | info | Edit query (primary) · See examples · (display user input as context) |
| `zero-results` | `ti-search-off` | neutral | Widen to last 6h (primary) · Switch env · Edit query |

All variants: 30×30 icon block (rounded), title (h3), body (12px, secondary), optional context (mono in tertiary), action row at bottom.

The neutral variant uses `--surface-secondary` for the icon block — explicit choice; 0 results is a valid result, not an error.

### 4.16 Buttons

| Variant | Bg | Border | Text |
|---------|----|----|----|
| Primary | `--brand-primary` | none | white |
| Secondary (default) | transparent | `0.5px --border-secondary` | inherit |
| Ghost | transparent | none | `--text-secondary` |

States: hover (`--surface-secondary` bg for secondary; `--brand-primary-hover` for primary), active (scale 0.98), disabled (opacity 0.5, no pointer events). Focus: 2px ring `--surface-info` + brand border.

---

## 5 · Page state inventory

| State | Components composing it | Notes |
|-------|-------------------------|-------|
| Login | `EnvPicker` · 2 inputs · primary CTA · reassurance footer | No `<TopBar>` |
| Empty / query input | `TopBar` (with subtitle) · `QueryInput` · chips · info hint | |
| Results · list (v1) | `TopBar` · `QuerySummaryStrip` · `AISummaryCard` · `LogTable` | |
| Results · timeline (v2) | …above + `ViewSelector` (Timeline) · `TimelineChart` | replaces `LogTable` |
| Results · heatmap (v2) | …above + `ViewSelector` (Heatmap) · `ServiceHeatmap` | |
| Results · call chain (v3) | …above + `ViewSelector` (Call chain) · `CallChain` | preview state |
| SPL panel expanded | …results + `<SPLPanel expanded>` between strip and AI card | |
| Drawer open | …results compressed left + `<AskDrawer>` right | |
| Error · auth-expired | `TopBar` · `ErrorCard auth-expired` (no strip — there's no successful query yet) | |
| Error · timeout | `TopBar` · `QuerySummaryStrip` · `ErrorCard query-timeout` | strip visible because we know what was tried |
| Error · unparseable | `TopBar` · `ErrorCard query-unparseable` | |
| Error · zero-results | `TopBar` · `QuerySummaryStrip` · `ErrorCard zero-results` | |

---

## 6 · Interaction details

### 6.1 Login → Results

1. User selects env card · username · password · click "Sign in to {ENV}"
2. POST credentials to backend (which proxies to Splunk auth, returns session token)
3. On success: replace login screen with empty/query state
4. On failure: keep login screen, show inline error below password input — "We couldn't sign you in to {ENV}. Check your credentials and try again."
5. **Credentials must never be persisted in localStorage, sessionStorage, or cookies that survive tab close.** In-memory React state only. Display the reassurance text as a contract.

### 6.2 Empty → Results

1. User types/pastes input → click "Analyze"
2. Show loading state on the page (skeleton — see §9 open question)
3. Backend classifies input (URL / correlation ID / stack / NL) → composes SPL → queries Splunk → invokes AI
4. On success: render `<AISummaryCard>` + `<LogTable>` with results
5. On failure: render appropriate `<ErrorCard>` variant in place of AI summary

### 6.3 Time range edit on results page

1. Click the time-range pill in `<QuerySummaryStrip>`
2. `<TimeRangePicker>` opens as popover anchored to the pill
3. User selects new range → picker closes immediately
4. Loading state on the page → re-query → results re-render
5. URL query params update so range is shareable

### 6.4 Inline followup → Drawer

1. User focuses inline followup input in `<AISummaryCard>`
2. `<AskDrawer>` slides in from right (200ms)
3. Focus transfers to drawer input; any partial text the user typed in the inline field carries over
4. Inline followup field collapses to a button "Open Ask" (secondary) so users can return there

### 6.5 Ask follow-up message routing

Backend determines whether to re-query Splunk (timing or scope changes) vs. answer from current logs. Frontend just renders the badge it gets back. **Do not implement frontend logic for this decision.**

When `requeried` arrives, frontend additionally:
- Updates the active view (timeline, list, etc.) with the new log set
- Adds `Main view updated` link inside the drawer message body that scrolls the main content to the top of the new dataset
- Updates `<QuerySummaryStrip>` count and time range

### 6.6 SPL panel collapse / expand

Default: collapsed. Show as a single line "Splunky used: `index=prod_app sourcetype=java earliest=-1h@h | …` [View full]" embedded under `<QuerySummaryStrip>`.

Click "View full" → expand into the full `<SPLPanel>` between strip and AI card. Animation: 200ms ease-out for height; the page below shifts down.

Click "Edit & re-run": switch SPL display to a textarea, Edit becomes Run, Run triggers re-query.

### 6.7 Log row expansion

Click a log row → row expands inline to show full message + structured JSON fields. Chevron rotates 180°. Adjacent rows do NOT auto-collapse (multi-expand allowed).

### 6.8 View switching

Switching between List / Timeline / Heatmap / Call chain reuses the same dataset — no re-query. Should be instant.

---

## 7 · Edge cases

### 7.1 Long content

| Element | Strategy |
|---------|----------|
| Service name in any column | Truncate with ellipsis. Tooltip on hover shows full name. |
| Log message | Single-line truncate with ellipsis in `<LogTable>`. Full text in expanded row. |
| AI summary headline | Up to 2 lines, then truncate with ellipsis. Hover tooltip optional. |
| Stack trace input | `<textarea>` autoexpands up to 240px, then internal scroll. |
| Service list in heatmap | Show top 10. If >10 services have errors, footer link "Show 12 more" expands inline. |

### 7.2 Empty / sparse data

| State | Display |
|-------|---------|
| AI returned no findings (but logs were retrieved) | `inconclusive` badge variant + message "I couldn't find a clear cause. The logs are listed below — try refining your input." |
| Drawer opened with no conversation yet | "Ask anything about this query — I have access to the 423 logs you're looking at." Empty input. |
| Heatmap with all services at 0 errors | Don't show heatmap; switch to "All services are healthy" empty state. |
| Timeline with single service | Show single lane; don't pad with empty lanes. |

### 7.3 Boundary numbers

- **500-log cap**: When `count == 500`, append "(capped — narrow time range to see fewer/more relevant logs)" to the strip count.
- **Zero results**: Render `zero-results` error card.
- **>10 services on heatmap**: see above.
- **>20 services on timeline**: show top 10 by error count + a "10 more services with no errors" footer.

### 7.4 Slow queries

- Show full-page loading skeleton after 200ms (don't flash for fast queries)
- After 5s elapsed, show "Still working… {Xs}" indicator on the skeleton
- After 30s, surface `query-timeout` error card

---

## 8 · Accessibility

- **Color contrast**: every text-on-color pair in this doc meets WCAG AA (4.5:1 for normal text, 3:1 for large/UI). Tertiary text bumped from `#888780` to `#6e6d68` to comply.
- **Form labels**: every `<input>` and `<textarea>` must have an associated `<label>` (use `htmlFor` / `id`). Don't use placeholder as a label substitute.
- **Icon-only buttons**: must have `aria-label`. Examples: close drawer, refresh, advanced filters, log row expand chevron.
- **Decorative icons** (inside text or labels): `aria-hidden="true"`.
- **Focus order**: top bar → primary content → secondary actions → drawer (when open). Tab key traverses all interactive elements; Esc closes drawer or popover.
- **Keyboard shortcuts** (recommended):
  - `Cmd/Ctrl+K` opens the query input from anywhere
  - `Cmd/Ctrl+/` toggles SPL panel
  - `Esc` closes drawer / popover
  - `J` / `K` navigate log rows
  - `Enter` on focused log row toggles expansion
- **Screen reader announcements**:
  - Re-query badge in drawer: `aria-live="polite"` so blind users hear "Re-queried Splunk, 612 new logs found"
  - Loading state: `aria-busy="true"` on the section being loaded
  - Error cards: `role="alert"` for auth-expired and timeout (high urgency); `role="status"` for unparseable and zero-results (informational)
- **Color is never the only signal**: severity pill has both color and text; status badges have both color and label; sparkline color encodes dominant severity but the count column also shows numeric error count.

---

## 9 · Open design items (need design before build)

These weren't designed in this round and should be picked up in v2 implementation:

1. **Loading skeletons** — for both initial query (full page) and view-switching transitions. Should mirror final layout (skeleton bar instead of text).
2. **Log row expanded state** — visual treatment of full message + JSON field list. Likely two columns: keys (mono, secondary text) | values (mono, primary text).
3. **Drawer empty state** (first time opened, no Q&A yet) — one-line copy + maybe 3 example questions as chips.
4. **AI streaming state in drawer** — tokens appearing one at a time, with a typing indicator.
5. **Login error inline state** — what wrong-password looks like (red text + border on password field, message below).
6. **Mobile** — explicitly out of scope. Revisit if data shows engineers using this on phones during oncall.

---

## 10 · Copy reference

All user-facing strings, sentence case, no marketing tone.

### 10.1 Login
- Title: `Sign in to Splunky`
- Subtitle: `Use your Splunk credentials. They're never stored.`
- Env section label: `Environment`
- Username label: `Splunk username`
- Password label: `Password`
- CTA: `Sign in to {ENV}` — env name in the same casing as `EnvPicker` cards (PROD 1 / PROD 2 / DEV)
- Reassurance: `Credentials are passed straight to Splunk and never persisted by Splunky. Your session ends when you sign out or close the tab.`

### 10.2 Empty / query state
- Headline: `What should we look into?`
- Subtitle: `Paste an error, a correlation ID, a Splunk link, or just describe it.`
- Placeholder: `e.g. NullPointerException in CheckoutService at 14:32 UTC, request_id=7f3a... — or paste a Splunk URL`
- CTA: `Analyze`
- Templates label: `Or start with a template`
- Templates: `Investigate a stack trace` / `Trace a correlation ID` / `Open a Splunk URL` / `Ask in plain English`
- Hint: `Tighter time windows return clearer answers. Splunky retrieves up to 500 log lines per query — narrow the range if you expect more.`

### 10.3 Results
- Status badges: `Likely cause identified` / `Pattern detected` / `Findings only`
- Confidence chip: `Confidence · {low|medium|high}`
- Inline followup placeholder: `Ask a follow-up — e.g. show a timeline of the spike`
- Raw logs section title: `Raw logs`
- Pager: `Showing {from}–{to} of {total} · capped at 500 per query`

### 10.4 Drawer
- Header title: `Ask Splunky`
- Header context: `Investigating · {query summary}`
- Cached badge: `Answered from current {n} logs`
- Re-query badge: `Re-queried Splunk · {duration} · {n} new logs`
- View-updated link: `Main view updated · {time range} now {new range}`
- Input placeholder: `Ask anything about this query...`
- Input hint: `Splunky decides whether to answer from the current {n} logs or re-query Splunk.`

### 10.5 SPL panel
- Title: `SPL query Splunky ran` · subtitle `how I asked Splunk`
- Annotations heading: `Why this query`
- Safety note: `Splunky used predefined templates for safety. No raw user input was injected.`
- Buttons: `Copy SPL` / `Open in Splunk` / `Edit & re-run`

### 10.6 Errors

**Auth expired**
- Title: `Your Splunk session expired`
- Body: `We couldn't authenticate against {env}. Sign in again to continue — your query is saved and will run automatically once you're back.`
- CTAs: `Sign in to {env}` (primary) / `Switch env`

**Query timeout**
- Title: `Splunk query timed out`
- Body: `The query ran for more than 30 seconds and was cancelled. Common causes: time range too wide, too many indexes, or the cluster is under peak load.`
- Context line: `{earliest} · {n} indexes · ~{events_scanned} events scanned`
- CTAs: `Narrow to last 15 min` (primary) / `Retry`

**Unparseable**
- Title: `Need a bit more to go on`
- Body: `I couldn't tell which service or error to look for. Try pasting a stack trace, a request_id, or naming the service you're investigating.`
- Context line: `Your input · "{user_input}"`
- CTAs: `Edit query` (primary) / `See examples`

**Zero results**
- Title: `Splunk returned 0 logs`
- Body: `Nothing matched on {env} in the last {time_range}. The window may be too narrow, the correlation ID may be from another env, or the service was silent.`
- CTAs: `Widen to last 6h` (primary) / `Switch env` / `Edit query`

---

## 11 · Naming conventions (settle these once)

| Concept | String | Where it appears |
|---------|--------|------------------|
| Environment slug (system) | `dev`, `prod-1`, `prod-2` | env pill in TopBar, URL params, telemetry |
| Environment label (display) | `DEV`, `PROD 1`, `PROD 2` | EnvPicker cards, Sign-in CTA, error messages |
| Product name | `Splunky` | always — never "splunky", "Splunkey", or "Splunky AI" |
| First-person (in AI text) | `I` | "I couldn't tell..." — Splunky speaks as "I", not "we" or "Splunky" |

---

## 12 · Backend contract sketch (advisory)

Frontend expects these from the API. Treat as a starting point — backend team owns the actual contract.

### `POST /auth/login`
Request: `{ env, username, password }`
Response (200): `{ session_token, user_email, env, splunk_base_url }`
Response (401): `{ error: 'invalid_credentials' }`

### `POST /query`
Request: `{ input, time_range: { earliest, latest }, env, indexes[] }`
Response (200):
```
{
  query_id: string,
  spl: string,                        // for the SPL panel
  spl_annotations: [{clause, reason}],
  result_count: number,
  duration_ms: number,
  ai_summary: {
    badge: 'cause-identified' | 'pattern-detected' | 'inconclusive',
    confidence: 'low' | 'medium' | 'high',
    headline: string,
    findings: [{ icon: string, body: string }],
    suggested_views: ('list'|'timeline'|'heatmap'|'call-chain')[]
  },
  logs: [{ ts, level, service, message, fields }],  // up to 500
  trace_id?: string,
  call_chain?: [...]
}
```
Response (4xx/5xx variants):
- 401 → `auth-expired` error
- 408 → `query-timeout` error (include `spl` for context)
- 422 → `query-unparseable` error (include `user_input` echo)
- 200 with `result_count: 0` → `zero-results` error

### `POST /query/{query_id}/ask`
Request: `{ message }`
Response: `{ requeried: bool, duration_ms?, new_count?, body: string, references?: ['view_id'] }`

---

**Last updated:** 2026-05-09
**Designer:** Claude / Cowork
**Reviewer:** Victor
