# DocuMind — RAG-based Document Q&A System

**Version:** 3.1 (single free-tier provider — Google Gemini)
**Purpose:** Campus placement portfolio project — Spring Boot backend developer profile, deployed as a live website
**Build window:** 2–3 days, with cloud deployment as a stretch goal (not blocking)
**Audience:** This document is written to be handed directly to an AI coding assistant to scaffold and build the project in one continuous pass, without needing follow-up clarification on architecture or scope.

> **Changelog from v3.0:** replaced the dual-provider setup (OpenRouter for chat + OpenAI for embeddings) with a single provider — Google Gemini — used for both chat and embeddings via one API key. This removes the two-bean configuration risk, and the build is now zero-cost on Gemini's free tier instead of requiring a paid OpenAI account.

---

## 1. Introduction

### 1.1 Purpose

DocuMind is a full-stack system that lets a user upload PDF documents through a browser, ask natural-language questions about their content, and get a grounded, source-cited answer. Retrieval uses vector similarity search; generation uses a Retrieval-Augmented Generation (RAG) pipeline — implemented entirely in Java using Spring AI and Spring MVC/Thymeleaf. Both chat and embedding calls go through Google Gemini's API on its free tier. No Python, no LangChain, no locally-hosted model, no paid API account required.

### 1.2 Scope

- Single-user system (no authentication/authorization)
- Server-rendered web frontend using Thymeleaf — upload page, document list, and a chat page
- Incremental document upload — new documents can be added at any time without reprocessing existing ones
- Multi-turn conversation (in-memory chat history for this build — see Section 4 for the tradeoff)
- Grounded refusal — the system explicitly says it doesn't have enough information when nothing relevant is retrieved, instead of guessing from general knowledge
- A lightweight evaluation harness (6–8 question/answer pairs) to measure retrieval quality with real numbers
- Single provider, single API key — Google Gemini (`gemini-2.5-flash` for chat, `text-embedding-004` for embeddings), both on the free tier. No local model runtime.
- Primary deliverable is a working local demo (Docker Compose); cloud deployment (Render) is a stretch goal attempted only after everything else works

### 1.3 Out of scope (including scope deliberately cut for the timeline)

- User accounts, login, multi-tenancy
- Non-PDF file formats
- Streaming token-by-token responses
- Any locally-run LLM or embedding model
- A separate JS frontend framework (React/Vue) — Thymeleaf is sufficient
- Topic-based metadata filtering — cut entirely for this build. The `topic` field is still captured on upload as harmless metadata, but there is no filtering logic, no UI control for it, and no eval test case for it.
- Duplicate-filename versioning/replace logic — simplified to a single rule: reject the upload with HTTP 409 if the filename already exists. No re-ingest, no version history.
- JDBC-persisted chat memory — using Spring AI's in-memory chat memory instead. History is lost on app restart; acceptable for a demo/interview context.
- A second AI provider — dropped entirely. v3.0 used OpenRouter for chat and OpenAI for embeddings, which required two API keys and two manually-configured beans. v3.1 uses Gemini for both, which Spring AI auto-configures from a single starter and a single key.
- Cloud deployment as a hard requirement — demoted to a stretch goal (Section 6.2). The local Docker Compose demo is the thing that must work.

### 1.4 Intended audience

This document is written to be handed directly to an AI coding assistant (or a developer) to scaffold and build the entire project in one continuous pass, without needing follow-up clarification on architecture or scope.

---

## 2. System Overview

### 2.1 High-level description

The system has two independent pipelines sharing one data store, fronted by a Thymeleaf web UI:

- **Ingestion pipeline** (runs once per uploaded document): browser file upload → text extraction (Tika) → chunking → embedding (Gemini `text-embedding-004`) → storage in vector database, tagged with metadata.
- **Query pipeline** (runs once per user question): question submitted from chat page → similarity search against vector store → top-k relevant chunks retrieved → chunks injected into LLM prompt as context → Gemini `gemini-2.5-flash` generates answer, or a grounded refusal if nothing relevant was found → answer rendered with source citations.

Both pipelines read/write the same PGVector-backed Postgres table, so documents can be added incrementally without rebuilding existing data. Neither pipeline loads a model into the application's own memory — every LLM/embedding call is an outbound HTTPS request to Gemini's API.

### 2.2 Pipeline flow (text diagram)

```
Ingestion:  Upload PDF -> Tika extract text -> Token splitter -> Embed (Gemini text-embedding-004)
            -> Store in PGVector (chunk + vector + metadata)

Query:      Question -> Retrieval advisor -> PGVector top-k similarity -> Prompt augmentation
            -> LLM call (Gemini gemini-2.5-flash) -> grounded answer OR grounded refusal
            -> cited answer rendered on page
```

### 2.3 Users

Single actor: "User" — uploads documents and asks questions through the browser. No role distinction required.

---

## 3. Functional Requirements

### FR1 — Document upload

- User can upload one or more PDF files, either via the Thymeleaf upload page (multipart form) or directly via REST.
- Each file is parsed, split into chunks, embedded via the Gemini embeddings API, and stored in the vector database.
- Each chunk is tagged with metadata: `filename`, `topic` (captured but unused for filtering in this build), `uploadedAt`.
- Max upload size is set explicitly to 10 MB (`spring.servlet.multipart.max-file-size`) — Spring's 1 MB default silently rejects most real PDFs.
- Duplicate filename upload is rejected with HTTP 409. No replace/version logic.

### FR2 — Document listing

- User can view a page (and/or call a REST endpoint) listing all currently ingested documents (filename, topic, upload date, chunk count), with a delete action next to each.

### FR3 — Document deletion

- User can delete a previously uploaded document by ID (from the list page or via REST), which removes its metadata record and all associated chunks/vectors from the vector store.

### FR4 — Query / chat

- User submits a natural-language question from a chat page (or via REST).
- System performs similarity search (top-k, default k=4–6) against the vector store. No topic filtering in this build.
- Retrieved chunks are injected into the LLM prompt as grounding context.
- Gemini generates an answer using only the retrieved context, not general knowledge.
- **Grounded refusal (required):** if no chunk in the retrieved context is relevant, the system must respond that it doesn't have enough information rather than answering from general knowledge. This must be an explicit instruction in the system/advisor prompt (e.g. *"If the context does not contain the answer, say you don't have enough information — do not use outside knowledge"*), not left implicit. This is what FR7's negative test case checks.
- Response includes the answer text and a list of source citations (filename + chunk identifier/page if available), rendered inline in the chat page.

### FR5 — Multi-turn conversation

- System maintains conversation history per `conversationId` using Spring AI's in-memory `ChatMemory` (not JDBC-backed in this build — history is lost on restart; documented as a known tradeoff for a demo/interview-scope project).
- `conversationId` is generated server-side (UUID) the first time a user opens `/chat` with no ID present, then carried forward via a hidden form field / URL query parameter on every subsequent request.
- Chat page displays the running conversation like a normal chat UI (question/answer bubbles), reloading history on page load by `conversationId`.

### FR6 — Incremental ingestion

- New documents can be uploaded after queries have already been made, without any manual reindexing step (verified via: upload doc A → query → upload doc B → query again → confirm doc B content is retrievable).

### FR7 — Evaluation harness (trimmed, still meaningful)

- Maintain a fixed set of **6–8 question/expected-answer pairs** in a version-controlled JSON file, spread across:
  - Multiple different uploaded documents — proves retrieval discriminates between sources, not just returns whatever's closest.
  - At least one **negative case**: a question with no good answer in any uploaded document, to verify the grounded-refusal behavior from FR4 actually works.
- Each entry: `{ "question": "...", "expectedSourceFile": "...", "expectedKeyword": "..." }` — `expectedSourceFile`/`expectedKeyword` are nullable for the negative case.
- A single script or `POST /api/eval/run` endpoint loops through the pairs and checks:
  - **Retrieval hit** — did the top-k chunks include one from `expectedSourceFile`? (plain string match, no LLM judging)
  - **Answer hit** — does the generated answer contain `expectedKeyword` (case-insensitive)?
  - **Negative-case check** — confirm the answer does not contain a fabricated keyword and/or does contain an "I don't have enough information" style phrase.
- Output is a printed/returned per-question breakdown: `X/N retrieval hits`, `Y/N answer hits`, plus which specific questions failed.
- Run it once with your initial chunk size/overlap/k, tweak one parameter, run again, and record the before/after numbers in the README — that comparison is the actual deliverable.
- **Note on free-tier rate limits:** since Gemini's free tier caps requests per minute, run the eval script with a small delay between calls (e.g. 2–3 seconds) so a 6–8 question batch doesn't trip a 429. This is a one-line addition to the eval loop, not a redesign.

### FR8 — Web frontend (Thymeleaf)

- `GET /` — landing/home page with links to upload and chat
- `GET /documents` — upload form + list, bound to `DocumentController`
- `GET /chat` — chat page; generates `conversationId` server-side if absent, otherwise reloads history for the given one
- Minimal but clean styling (plain CSS or Bootstrap via CDN) — functional and presentable is the bar, not a polished design system.

---

## 4. Non-Functional Requirements

| Category | Requirement |
|---|---|
| Language/Framework | Java 17+, Spring Boot 3.x, Spring AI (latest GA), Spring MVC + Thymeleaf for views |
| Vector store | PostgreSQL + PGVector extension |
| AI provider | Single hosted provider — Google Gemini. Chat via `gemini-2.5-flash`, embeddings via `text-embedding-004`. Both configured through Spring AI's Google GenAI starter with one API key — no custom beans required. |
| Cost | Free tier — no credit card required, no ongoing spend for a project at this scale. Free tier rate limits apply (requests/minute and requests/day); design the eval loop and demo flow to stay within them (see FR7 note). |
| No Python dependency | The entire pipeline must run without invoking Python, LangChain, or any non-JVM process |
| No local model runtime | The app never loads model weights or requires a GPU — all model calls are outbound HTTPS requests to Gemini |
| Chat memory | In-memory (Spring AI `InMemoryChatMemory`) for this build — simplest option; documented as a future improvement to switch to JDBC-backed persistence |
| Containerization | Postgres/PGVector runs via Docker Compose — this is the primary demo environment. App is also dockerized for the optional Render deployment. |
| Error handling | Centralized exception handling (`@ControllerAdvice`); meaningful HTTP status codes for invalid uploads (incl. oversized files), missing documents, empty queries, duplicate filenames, and rate-limit (429) responses from Gemini |
| Configurability | AI model names, chunk size, chunk overlap, and top-k externalized to `application.yml` |
| Testability | Core services (`DocumentService`, `ChatService`) have unit tests with mocked `VectorStore`/`ChatModel` where feasible |

---

## 5. System Architecture

### 5.1 Components

- `DocumentController` (REST) + `DocumentViewController` (Thymeleaf) / `DocumentService` — upload, list, delete
- `ChatController` (REST) + `ChatViewController` (Thymeleaf) / `ChatService` — query, wires `RetrievalAugmentationAdvisor` with the grounded-refusal system prompt
- **AiConfig** — not required as a custom class in this version. Spring AI's Google GenAI auto-configuration provides both the `ChatModel` and `EmbeddingModel` beans directly from `application.yml` properties, given a single `GEMINI_API_KEY`. The `VectorStore` auto-wires to the auto-configured `EmbeddingModel` with no manual bean wiring.
- `ChatMemoryConfig` — `InMemoryChatMemory` bean
- `EvalService` — runs the test question set and reports metrics (with a small inter-request delay to respect free-tier rate limits)
- `GlobalExceptionHandler` — centralized error responses, including handling for Gemini 429 rate-limit responses
- `VectorStore` bean (Spring AI PGVector auto-configuration, using the Gemini-backed `EmbeddingModel`)
- Thymeleaf templates: `index.html`, `documents.html`, `chat.html`, layout fragment for shared header/nav

### 5.2 Data model (minimum)

**DocumentMetadata**

| Field | Type |
|---|---|
| id | UUID |
| filename | String |
| topic | String (stored, unused for filtering) |
| uploadedAt | Timestamp |
| chunkCount | Integer |

**Vector store table** — managed by Spring AI's PGVector integration (chunk text, embedding vector, metadata JSON including `documentId`, `topic`, `filename`).

### 5.3 API surface

```
# REST (JSON) — usable directly via curl/Postman
POST   /api/documents/upload        multipart file upload, optional topic param
GET    /api/documents                list all documents
DELETE /api/documents/{id}          delete a document and its chunks
POST   /api/chat/query               { question, conversationId? }
GET    /api/chat/history/{conversationId}
POST   /api/eval/run                 trigger evaluation run, returns metrics

# Web (Thymeleaf, server-rendered HTML) — the live site
GET    /                             home page
GET    /documents                    upload form + list view
POST   /documents/upload             form submit -> redirects to /documents
POST   /documents/{id}/delete        form submit -> redirects to /documents
GET    /chat                         chat page (generates conversationId if absent)
POST   /chat/send                    form/AJAX submit -> renders new turn
```

---

## 6. Infrastructure & Deployment

### 6.1 Primary target: local Docker Compose

The thing that must work for your interview is the local demo — Postgres/PGVector via Docker Compose, app run via `./mvnw spring-boot:run` (or the packaged jar) on localhost. This removes all cloud risk and all cost risk from your critical path.

```yaml
# docker-compose.yml
services:
  postgres:
    image: pgvector/pgvector:pg16   # tag pinned
    environment:
      POSTGRES_DB: documind
      POSTGRES_USER: documind
      POSTGRES_PASSWORD: documind
    ports:
      - "5432:5432"
```

### 6.2 Stretch goal: deploy to Render

- Only attempt this after the local demo fully works and you have time left.
- Render's standard managed Postgres supports pgvector as a native extension — no special template needed. Enable it via Render's SQL console: `CREATE EXTENSION vector;`
- Create a Web Service from your GitHub repo (Dockerfile-based recommended).
- Set env vars on the Web Service: `SPRING_DATASOURCE_URL` (use Render's Internal Database URL once both services are on Render), `GEMINI_API_KEY`.
- Render auto-provisions an HTTPS domain — no manual TLS/Nginx setup needed.
- **Common pitfalls:** using the External DB URL instead of Internal once deployed (slower/blocked); missing `?sslmode=require` when connecting externally for debugging; forgetting to run `CREATE EXTENSION vector;` before the app's first boot; hitting Gemini free-tier rate limits if the deployed demo gets traffic from multiple reviewers at once — acceptable risk for an interview-scope project.

### 6.3 Sizing & cost

- **Compute:** a single small instance (1 vCPU, 512MB–1GB RAM) is enough — no GPU, no local model.
- **Database:** vector storage for a portfolio-scale dataset (a handful of documents) is a few MB — well within any free/starter tier.
- **AI costs:** $0. Gemini's free tier covers chat and embeddings for this project's entire build, test, and demo lifecycle. No card required, no spend cap needed — the constraint is rate limits (requests/minute, requests/day), not money.

### 6.4 Summary — what you actually need

- 1 small compute instance to run the Spring Boot app (local for the demo; Render if you deploy)
- 1 small Postgres instance with pgvector (Docker Compose locally; Render's managed Postgres if you deploy)
- No GPU, no local model — chat and embeddings are both called via Gemini's hosted API
- One API key — `GEMINI_API_KEY` — free tier, no billing account required
- A domain + free TLS certificate only if you deploy to Render and want a custom URL (Render's default domain already has HTTPS)

---

## 7. Build Instructions for AI Assistant — 2–3 Day Plan

Work through these in order. Each step should compile and be manually verifiable before moving to the next. Deployment (final step) is optional and only attempted if time remains.

### Day 1 — core pipeline

1. Scaffold Spring Boot project: `spring-ai-starter-model-google-genai`, `spring-ai-starter-vector-store-pgvector`, `spring-boot-starter-web`, `spring-boot-starter-thymeleaf`, `spring-boot-starter-data-jpa`, `postgresql` driver, `spring-boot-starter-validation`.
2. Set up `docker-compose.yml` with `pgvector/pgvector:pg16` (pinned tag). Confirm the app connects on startup.
3. Implement `DocumentMetadata` entity + repository first (plain JPA, no AI yet) — confirms DB wiring works.
4. Get a free Gemini API key from Google AI Studio. Add `GEMINI_API_KEY` to `application.yml` (via env var). Verify Spring AI's auto-configured `ChatModel` and `EmbeddingModel` beans are present on startup — no manual bean wiring needed.
5. Implement `DocumentService.ingest()`: `TikaDocumentReader` → `TokenTextSplitter` → attach metadata → `vectorStore.add()`. Test with one hardcoded PDF.
6. Implement `DocumentController` (REST) upload/list/delete — including 409-on-duplicate-filename and the 10MB max upload size config.
7. Implement `ChatService.query()` using `ChatClient` + `RetrievalAugmentationAdvisor`, with the grounded-refusal instruction in the system prompt. Confirm all model calls go through Gemini's hosted API.
8. Implement `ChatController` (REST) query endpoint. Confirm end-to-end via curl: upload → query → grounded answer with citation. Also manually test a question with no relevant document to confirm the grounded refusal fires correctly.

### Day 2 — frontend, evaluation, polish

1. Add `InMemoryChatMemory` for multi-turn support; implement server-side `conversationId` generation on first `/chat` visit.
2. Add `GlobalExceptionHandler` for validation, not-found, and Gemini rate-limit (429) cases.
3. Add the Thymeleaf frontend: `DocumentViewController`, `ChatViewController`, templates (`index.html`, `documents.html`, `chat.html`), shared layout, minimal CSS/Bootstrap. View controllers must delegate to the same `DocumentService`/`ChatService` as the REST controllers — no duplicated logic.
4. Build the eval dataset (6–8 pairs: multi-document coverage + one negative case) and `EvalService`, with a small delay between calls to respect free-tier RPM limits; run it, record baseline retrieval/answer accuracy.
5. Tune chunk size/overlap/top-k based on eval results; re-run eval; record improved numbers.
6. Write the README: architecture, setup steps, sample curl requests, eval results (before/after), and — if attempted — deployment notes.

### Day 3 (buffer, if used)

1. Fix anything left rough from Day 2; re-verify the full upload → query → grounded refusal → eval flow end to end.
2. Stretch goal only, if time remains: Dockerize the app and deploy to Render per Section 6.2.
3. Practice explaining the architecture and eval results out loud.

### Explicit constraints to enforce throughout

- Do not use LangChain, LangChain4j, or any Python subprocess at any point.
- Do not use any locally-run LLM or embedding model, and do not introduce a second AI provider — all calls go through Gemini's hosted API via Spring AI's single Google GenAI starter.
- Do not hardcode the API key — use an environment variable referenced in `application.yml`.
- Do not implement topic-based filtering, duplicate-filename versioning, or JDBC-backed chat memory — these are explicitly out of scope for this build (Section 1.3).
- The grounded-refusal instruction must be present in the system/advisor prompt, not assumed as default model behavior.
- Every retrieval call must be traceable back to source filename/chunk in the final response.
- Frontend (Thymeleaf) controllers must delegate to the same service layer as the REST controllers.
- Respect free-tier rate limits in the eval loop and any batch operation — add small delays between consecutive Gemini calls rather than firing requests in a tight loop.

---

## 8. Deliverables checklist

- [ ] Working REST API per Section 5.3
- [ ] Working Thymeleaf web pages (home, documents, chat) per Section 5.3
- [ ] Docker Compose for Postgres/PGVector (this is the primary, required demo environment)
- [ ] Grounded refusal verified working (manual test with an off-topic question)
- [ ] Populated eval dataset (6–8 pairs, multi-document + one negative case) + recorded before/after tuning metrics
- [ ] README with architecture overview, setup instructions, sample curl requests, and eval results
- [ ] Unit tests for `DocumentService` and `ChatService`
- [ ] Clean, documented `application.yml` with all tunable parameters externalized, and `GEMINI_API_KEY` as an env var
- [ ] (Stretch, optional) Live Render URL with HTTPS

---

## 9. Prompt to hand the AI assistant (copy-paste starter)

Paste this as your opening message in a fresh session, with this whole document attached or pasted above it:

> "Build the DocuMind project described in the attached SRS, in the exact order given in Section 7 (Day 1, then Day 2, then Day 3 if needed). Work through each numbered step fully — code, brief explanation, and a note on how to verify it compiles/runs — before moving to the next step. Don't skip ahead or batch multiple steps together. Stick to the explicit constraints in Section 7 — no LangChain, no Python, no local LLM/embedding model, no second AI provider, no hardcoded keys, no topic filtering, no duplicate-file versioning, no JDBC chat memory, and make sure the grounded-refusal instruction is actually in the system prompt, not assumed. Use Google Gemini (free tier) as the single provider for both chat and embeddings via Spring AI's Google GenAI starter. Treat Section 7's deployment step (Render) as optional — only attempt it after everything else works and is verified locally. Ask me only if something in the SRS is genuinely ambiguous — otherwise make the reasonable implementation choice and document it inline. Start with Day 1, Step 1."

This keeps the build linear and lets you resume mid-project by telling the assistant which day/step you're on if a session cuts off.
