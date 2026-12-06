# ExpenseLens — AI + Java Build Plan

Dec 6, 2026 · Ankit Aswar

> Snapshot of the live build plan, exported on 6 Dec 2026. The live doc is the source of truth: https://claude.ai/artifact/AmuDMSQmmZ666pSG9uUGr2. This copy is refreshed at the end of each phase.

## Overview

ExpenseLens turns receipts and bank/UPI SMS into a categorised expense ledger, then lets you ask questions about your spending in plain English. It is built in Java 21 with Spring Boot and Spring AI, step by step, so every package, class and method is explained as it is written.

**v1 features**

1. Sign up and log in (JWT).
2. Add an expense three ways: manual form, paste a bank/UPI SMS, upload a receipt photo.
3. AI extracts amount, merchant, date and category as validated JSON.
4. Smart categorisation that learns from your past corrections (RAG over your own history).
5. Monthly dashboard: totals by category, top merchants, budget alerts.
6. "Ask ExpenseLens": natural-language questions answered from your data, e.g. "How much did I spend on food in November?"

**Out of scope for v1:** bank account linking, multi-currency, shared/family accounts, mobile app.

## Architecture

*Architecture diagram (React UI, Spring Boot backend, data and AI services): see the [live build plan](https://claude.ai/artifact/AmuDMSQmmZ666pSG9uUGr2).*

Feature code never calls a model directly. It goes through `LlmClient`, which validates and retries, and only `LlmClient` talks to the provider.

**Main request flows**

1. **Paste SMS:** UI → `POST /ingest/sms` → regex parser → (if no match) LlmClient → validator → RAG suggests category → preview back to UI → user confirms → saved and embedded.
2. **Upload receipt:** same path, but the image goes to a vision model instead of regex.
3. **Ask a question:** UI → `POST /insights/ask` → LlmClient fills `SpendQuery` → validator → user-scoped SQL → LlmClient phrases the answer → UI shows answer and figures.

## Tech stack

Every choice is the industry-standard option, so each one is easy to justify in an interview.

| Layer | Choice | Why |
| --- | --- | --- |
| Language | Java 21 | LTS; records, sealed types and virtual threads are good talking points |
| Framework | Spring Boot 4.2 | Industry default for Java backends |
| AI library | Spring AI | One API over Ollama, Claude and OpenAI; structured output; embeddings; vector store |
| LLM (dev) | Ollama running a local model | Free, offline, no API key while learning |
| LLM (demo) | Claude or OpenAI via config | Better accuracy; switching is a properties change, not a code change |
| Database | PostgreSQL 16 + pgvector | One database for relational data and vector search |
| Migrations | Flyway | Versioned, reviewable schema changes |
| Security | Spring Security + JWT | Stateless auth, standard interview topic |
| Cache / rate limit | Redis + Bucket4j | Cache AI answers; cap LLM calls per user |
| Build | Maven | Most common in Java teams |
| Tests | JUnit 5, Mockito, Testcontainers | Real Postgres in tests, LLM mocked |
| Frontend | React + Vite + TypeScript + Tailwind | Same UI stack as MeetingMate, learned once |
| Packaging | Docker Compose | One command starts app, Postgres, Redis, Ollama |

The LLM provider is still open. The plan assumes Ollama locally and keeps Claude/OpenAI as a drop-in switch.

## Project structure

The project is a monorepo with a backend and a frontend, and the backend is organised **by feature**, not by layer. Each feature package owns its controller, service, repository and DTOs, which is how modern Spring teams structure code.

```
expenselens/
  backend/
    pom.xml
    src/main/java/com/expenselens/
      ExpenseLensApplication.java
      config/        # Security, CORS, Redis, AI client beans
      common/        # GlobalExceptionHandler, ApiError, base entity
      auth/          # User entity, register/login, JwtService, JwtFilter
      expense/       # Expense entity, CRUD API, monthly summary queries
      category/      # Category entity, default seed data
      ingest/        # SmsParser, ReceiptOcrService, ExtractionService (AI)
      ai/            # LlmClient wrapper, prompt templates, output validation
      rag/           # EmbeddingService, SimilarExpenseRetriever (pgvector)
      insight/       # AskService: question -> safe query -> answer
      budget/        # Budget entity, alert checks
    src/main/resources/
      application.yml
      prompts/       # extract-expense.st, categorise.st, ask.st
      db/migration/  # V1__init.sql, V2__pgvector.sql ...
    src/test/java/...
  frontend/
    src/pages/       # Login, Dashboard, AddExpense, Ask
    src/components/
    src/api/         # typed fetch client
  docker-compose.yml
  README.md
  docs/INTERVIEW.md
```

Inside each feature package the layering is the same: `Controller` (HTTP only) → `Service` (business rules) → `Repository` (Spring Data JPA). DTOs are Java `record`s, never entities, so the API shape and the database shape can change independently.

## Data model

Five tables cover v1. Every table carries `user_id`, and every query filters by it, so one user can never read another user's data.

| Table | Key columns | Notes |
| --- | --- | --- |
| users | id, email (unique), password\_hash, created\_at | BCrypt hash, never plain text |
| categories | id, user\_id (nullable), name, icon | `user_id` null = default category shared by all |
| expenses | id, user\_id, amount (NUMERIC 12,2), currency, merchant, category\_id, spent\_on (DATE), source (MANUAL/SMS/RECEIPT), raw\_text, ai\_confidence, user\_corrected (bool), created\_at | Index on (user\_id, spent\_on) for monthly queries |
| expense\_embeddings | expense\_id, embedding VECTOR(768) | HNSW index; text embedded = merchant + raw\_text |
| budgets | id, user\_id, category\_id, month, limit\_amount | One row per category per month |

Money is `NUMERIC` in the database and `BigDecimal` in Java, never `double`. That is a classic interview question.

## LLM integration

The LLM is treated as an unreliable external service: every call goes through one wrapper, returns typed JSON, and is validated before anything is saved.

**1. One entry point.** All AI calls go through `ai/LlmClient`, built on Spring AI's `ChatClient`. The rest of the app never sees provider details, so Ollama, Claude or OpenAI is picked in `application.yml`.

**2. Prompts as files.** Prompts live in `resources/prompts/*.st` (StringTemplate) with variables like `{smsText}` and `{categories}`. They can be versioned and reviewed like code.

**3. Structured output.** The extraction call asks for this Java record and Spring AI maps the reply into it:

```java
public record ExtractedExpense(
    BigDecimal amount, String currency, String merchant,
    LocalDate date, String category, double confidence) {}
```

**4. Validate, never trust.** `ExtractionValidator` checks the amount is positive, the date is not in the future, and the category exists. If the check fails, it retries once with the error added to the prompt. If it fails again, the expense is saved as "needs review" instead of guessing.

**5. Cheap path first.** A regex parser handles the common bank SMS formats (HDFC, ICICI, SBI, UPI). The LLM is called only when the regex fails. This cuts cost and latency.

**6. Resilience.** Timeouts, one retry with backoff, and a circuit breaker (Resilience4j). When the AI is down, manual entry still works.

**7. Cost control.** Redis caches identical questions for 10 minutes, and Bucket4j limits each user to 30 AI calls per hour.

**8. Receipts.** A photo goes to a vision-capable model with the same `ExtractedExpense` schema. Tesseract OCR is the offline fallback.

## RAG design

ExpenseLens uses retrieval in two places: to categorise new expenses from your own past choices, and to answer questions from your data without letting the LLM touch the database directly.

**A. Retrieval-augmented categorisation**

1. Each saved expense is embedded (merchant + raw text → 768-number vector) and stored in `expense_embeddings`.
2. A new expense is embedded the same way.
3. pgvector returns your 5 most similar past expenses by cosine distance, e.g. "ZOMATO\*ORDER" finds earlier Zomato rows.
4. Those 5 rows (with the category you chose or corrected) are put into the prompt as examples.
5. The LLM picks a category. If you correct it, `user_corrected = true` and that row teaches future suggestions.

The point to make in an interview: the model is never retrained. It gets better because retrieval feeds it your corrections.

**B. "Ask ExpenseLens" (safe question answering)**

The LLM never writes raw SQL. It fills an intent object, and Java turns that into a parameterised query:

```java
public record SpendQuery(
    Metric metric,          // TOTAL, AVERAGE, COUNT, TOP_MERCHANTS
    List<String> categories,
    LocalDate from, LocalDate to,
    String merchantContains) {}
```

1. The question plus today's date and your category list go to the LLM, which returns a `SpendQuery`.
2. `SpendQueryValidator` checks the dates and categories.
3. `InsightRepository` runs a JPA query that always adds `user_id = :currentUser`.
4. The numbers go back to the LLM to phrase a one-line answer, and the UI also shows the raw figures.

This blocks SQL injection and data leaks by design, which is a strong interview point.

## UI plan

The UI is four screens in React. It talks to the backend only through a REST API under `/api/v1`, with the JWT in an `Authorization` header.

| Screen | What it shows | API calls |
| --- | --- | --- |
| Login / Register | Email + password form | `POST /auth/register`, `POST /auth/login` |
| Dashboard | Month picker, total spent, pie by category, top 5 merchants, budget bars, recent expenses table | `GET /expenses/summary?month=`, `GET /expenses?page=` |
| Add expense | Three tabs: Manual, Paste SMS, Upload receipt. AI result shown as an editable form with a confidence badge before saving | `POST /ingest/sms`, `POST /ingest/receipt`, `POST /expenses` |
| Ask | Chat box; each answer shows the sentence plus the figures and filters used | `POST /insights/ask` |

Two UI rules matter:

- The AI result is always a **preview the user confirms**, never saved silently.
- The backend API is documented with OpenAPI (springdoc), so Swagger UI at `/swagger-ui.html` is a second demo surface.

## Build phases

The build runs in 10 phases, numbered 0 to 9. Each one ends with something that runs, and is committed before the next starts. Before each step I explain what it is for, then we write the code one file at a time, and then we run it.

**Phase 0 — Setup**

- [ ] Install JDK 21, Maven, Docker, Node 20; create the repo and `.gitignore`
- [x] Generate the Spring Boot project (Web, JPA, Validation, Security, Flyway, PostgreSQL)
- [x] `docker-compose.yml` with Postgres + pgvector and Redis; app starts and connects

* Learn: how Spring Boot auto-configuration and `application.yml` work

**Phase 1 — Core expense CRUD (no AI yet)**

- [ ] Flyway `V1__init.sql`: users, categories, expenses
- [ ] `Expense` entity, `ExpenseRepository`, `ExpenseService`, `ExpenseController`
- [ ] Request/response records, Bean Validation, `GlobalExceptionHandler`
- [ ] Monthly summary query (sum by category)

* Learn: JPA mapping, DTO vs entity, `BigDecimal`, layered design

**Phase 2 — Authentication**

- [ ] Register/login, BCrypt, `JwtService`, `JwtAuthFilter`, `SecurityConfig`
- [ ] Every query scoped to the logged-in user

* Learn: filter chain, stateless auth, why JWT

**Phase 3 — First LLM call**

- [ ] Add Spring AI + Ollama; `LlmClient` wrapper; a `/ai/ping` test endpoint
- [ ] Prompt template file and a first structured-output call

* Learn: tokens, temperature, system vs user prompt, structured output

**Phase 4 — SMS ingestion**

- [ ] `SmsRegexParser` for common bank formats, with unit tests
- [ ] `ExtractionService`: regex first, LLM fallback, `ExtractionValidator`, one retry
- [ ] `POST /ingest/sms` returns a preview

* Learn: validating LLM output, fallbacks, designing for failure

**Phase 5 — Receipt ingestion**

- [ ] Image upload (size and type checks), vision model call, same schema
- [ ] Tesseract fallback

* Learn: multipart upload, multimodal prompts

**Phase 6 — RAG categorisation**

- [ ] Flyway `V2__pgvector.sql`; `EmbeddingService`; embed on save
- [ ] `SimilarExpenseRetriever` (top-5 cosine); few-shot categorisation prompt
- [ ] Correction endpoint sets `user_corrected`

* Learn: embeddings, vector index (HNSW), few-shot prompting, RAG

**Phase 7 — Ask ExpenseLens + budgets**

- [ ] `SpendQuery` intent, validator, safe repository query, answer phrasing
- [ ] Budgets and over-budget alerts
- [ ] Redis cache, Bucket4j rate limit, Resilience4j circuit breaker

* Learn: why the LLM never writes SQL, caching, rate limiting

**Phase 8 — Frontend**

- [ ] Vite + React + TS + Tailwind; API client; login flow
- [ ] Dashboard with charts (Recharts), Add Expense tabs, Ask chat

* Learn: React state, protected routes, calling a JWT API

**Phase 9 — Polish and ship**

- [ ] Tests as listed under Testing and deployment; GitHub Actions CI
- [ ] Full Docker Compose; README with architecture diagram and GIF demo
- [ ] `docs/INTERVIEW.md` with design decisions and trade-offs
- [ ] Optional: deploy to Render or Railway

## Step-by-step guide

Phase 0 is done: the backend builds, starts in about 2 seconds, connects to Postgres, and `/actuator/health` returns `UP`. Every command below was run on this project on 6 Dec 2026. Each step says what to run, what you should see, and why it matters. A new step is added each time a phase is built.

| Phase | Status | What works at the end |
| --- | --- | --- |
| 0 — Setup | Done; push to GitHub pending | App starts and connects to Postgres + Redis |
| 1 — Core expense CRUD | Next | Add, list, edit and delete expenses through the REST API |
| 2–9 | Not started | See Build phases above |

**Tool versions on this machine:** Java 21.0.7, Maven 3.10.2, Docker 28.3.0, Node 25.9.0, Ollama 0.40.21, Spring Boot 4.2.0, Postgres 16.16, pgvector 0.8.7.

### Step 1 — Install the tools

You need five tools. Homebrew installs all of them on a Mac.

```bash
# JDK 21 (LTS) — the Java compiler and runtime
brew install openjdk@21

# Maven — downloads libraries and builds the jar
brew install maven

# Docker Desktop — runs Postgres and Redis in containers
brew install --cask docker

# Node — needed later for the React UI (Phase 8)
brew install node

# Ollama — runs the local LLM natively so it can use the Mac GPU
brew install ollama
```

Check each install. Every command should print a version, not "command not found".

```bash
java -version      # java version "21.0.7"
mvn -v             # Apache Maven 3.10.2 ... Java version: 21.0.7
docker --version   # Docker version 28.3.0
node -v            # v25.9.0
ollama --version   # 0.40.21
```

**Why it matters:** `mvn -v` also prints which Java Maven uses. If it shows a version other than 21, set `JAVA_HOME` to the JDK 21 folder; otherwise the build fails with "release version 21 not supported".

The plan said Node 20; Node 25 is installed and works for Vite and React.

### Step 2 — Create the project folder, .gitignore and Git repo

One root folder holds the backend, the future frontend and the Docker setup. This is called a monorepo: one repo, one clone, one link on your resume.

```bash
mkdir -p ~/projects/expenselens
cd ~/projects/expenselens
```

Create `.gitignore` in the root. It lists files Git must never commit.

```gitignore
# OS / editors
.DS_Store
.idea/
*.iml
.vscode/

# Env files (never commit secrets)
.env
.env.*

# Frontend
node_modules/
dist/
```

**Why it matters:** `.env` will hold API keys for Claude or OpenAI later. A key pushed to a public GitHub repo is found by bots within minutes.

**Turn the folder into a Git repo and make the first commit** (done 6 Dec 2026, commit `3170690`, 12 files):

```bash
git init -b main                 # -b main names the first branch main, not master
git add .
git status --short               # check: no target/, .idea/ or .env in the list
git commit -m "Phase 0: Spring Boot 4.2 skeleton, Postgres + pgvector and Redis via Docker"
git remote add origin https://github.com/Ankitaswar/expenselens.git
```

**Still to do — publish to GitHub** at [github.com/Ankitaswar](https://github.com/Ankitaswar):

1. On GitHub, click **New repository**. Name it `expenselens`, set it to **Public** (recruiters must be able to open it), and leave README, .gitignore and license unticked. The repo must be empty, or the first push is rejected.
2. Push:

   ```bash
   git push -u origin main      # -u remembers origin/main, so later you just type git push
   ```
3. When Git asks for a password, paste a **personal access token**, not your GitHub password. Create one at GitHub → Settings → Developer settings → Personal access tokens, with the `repo` scope.

The repo will live at `https://github.com/Ankitaswar/expenselens`. Pin it on your GitHub profile once the README is written (Phase 9).

Commit at the end of every phase. A history of small, named commits shows reviewers how you work.

### Step 3 — Generate the Spring Boot project

Spring Initializr builds a ready-to-run project skeleton. You can use the website [start.spring.io](https://start.spring.io) or this one command, which gives the same result.

```bash
cd ~/projects/expenselens
curl https://start.spring.io/starter.zip \
  -d type=maven-project \
  -d language=java \
  -d bootVersion=4.2.0 \
  -d javaVersion=21 \
  -d groupId=com.expenselens \
  -d artifactId=backend \
  -d name=ExpenseLens \
  -d "description=AI expense tracker" \
  -d packageName=com.expenselens \
  -d dependencies=web,data-jpa,validation,security,flyway,postgresql,actuator \
  -o backend.zip
unzip backend.zip -d backend && rm backend.zip
```

On the website, pick the same values: Project = Maven, Language = Java, Spring Boot = 4.2.0, Java = 21, and add the seven dependencies.

| Option | Value | Meaning |
| --- | --- | --- |
| groupId | `com.expenselens` | Your organisation, written as a reversed domain |
| artifactId | `backend` | The module name; the jar becomes `backend-0.0.1-SNAPSHOT.jar` |
| name | `ExpenseLens` | Gives the main class its name: `ExpenseLensApplication` |
| packageName | `com.expenselens` | Root Java package; every class lives under it |

What you get:

```text
backend/
├── mvnw, mvnw.cmd              # Maven wrapper: builds without a global Maven install
├── .mvn/wrapper/               # pins the Maven version (3.10.2)
├── pom.xml                     # dependencies and build settings (Step 4)
└── src/
    ├── main/java/com/expenselens/ExpenseLensApplication.java   # entry point
    ├── main/resources/application.properties                  # renamed to .yml in Step 5
    └── test/java/com/expenselens/ExpenseLensApplicationTests.java
```

Two files added by hand after generating:

```bash
mkdir -p backend/src/main/resources/db/migration
touch backend/src/main/resources/db/migration/.gitkeep   # Git does not track empty folders
```

The entry point is one annotation and one line:

```java
@SpringBootApplication          // = @Configuration + @EnableAutoConfiguration + @ComponentScan
public class ExpenseLensApplication {
    public static void main(String[] args) {
        SpringApplication.run(ExpenseLensApplication.class, args);   // starts Tomcat on port 8080
    }
}
```

**Why it matters:** `@ComponentScan` finds every `@Controller`, `@Service` and `@Repository` in `com.expenselens` and below. A class placed outside that package is silently ignored. That is a common beginner bug.

### Step 4 — pom.xml explained

`pom.xml` (Project Object Model) tells Maven three things: which parent to inherit settings from, which libraries to download, and how to build the jar. This is the project's file, with the empty metadata tags left out:

```xml
<project>
  <modelVersion>4.0.0</modelVersion>

  <!-- 1. Parent: inherits tested versions of every Spring library -->
  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.2.0</version>
    <relativePath/>
  </parent>

  <!-- 2. This project's own coordinates -->
  <groupId>com.expenselens</groupId>
  <artifactId>backend</artifactId>
  <version>0.0.1-SNAPSHOT</version>
  <name>ExpenseLens</name>
  <description>AI expense tracker</description>

  <properties>
    <java.version>21</java.version>
  </properties>

  <!-- 3. Libraries (no <version>: the parent supplies it) -->
  <dependencies>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-validation</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-flyway</artifactId></dependency>
    <dependency><groupId>org.flywaydb</groupId><artifactId>flyway-database-postgresql</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
    <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>

    <!-- one matching *-test starter per starter above, all <scope>test</scope> -->
  </dependencies>

  <!-- 4. Build: packages everything into one runnable jar -->
  <build>
    <plugins>
      <plugin>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-maven-plugin</artifactId>
      </plugin>
    </plugins>
  </build>
</project>
```

| Dependency | What it gives you | Used in |
| --- | --- | --- |
| `starter-webmvc` | REST controllers, JSON, embedded Tomcat on port 8080 | Every phase |
| `starter-data-jpa` | Hibernate + Spring Data repositories (`findByUserId(...)` with no SQL) | Phase 1 onward |
| `starter-validation` | `@NotNull`, `@Positive`, `@Size` on request records | Phase 1 onward |
| `starter-security` | Login, password hashing, protected endpoints | Phase 2 |
| `starter-flyway` + `flyway-database-postgresql` | Runs `V1__*.sql` migrations at startup | Phase 1 onward |
| `starter-actuator` | `/actuator/health` and metrics | Step 7, deployment |
| `postgresql` (runtime) | The JDBC driver; needed only when the app runs, not to compile | Every phase |

Scopes: no scope = compile and run; `runtime` = run only; `test` = tests only, never in the shipped jar.

**Bug fixed on 6 Dec 2026:** the parent version was `4.2.0.RELEASE`. That version does not exist on Maven Central, so the build failed with *Non-resolvable parent POM ... 4.2.0.RELEASE was not found*. Spring dropped the `.RELEASE` suffix in Boot 2.4; the correct value is `4.2.0`. Maven also caches the failure, so rebuild with `-U` (force update) after fixing it:

```bash
cd backend
./mvnw -U -DskipTests package
```

To list the published versions yourself:

```bash
curl -s https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-starter-parent/maven-metadata.xml | grep release
```

**Later phases add:** Spring AI (Ollama, pgvector), `spring-boot-starter-data-redis`, JJWT, Bucket4j and Testcontainers. Each is explained in its phase's step.

### Step 5 — application.yml explained

Spring reads its settings from `src/main/resources/application.yml`. Initializr creates `application.properties`; YAML is easier to read when settings nest, so it was replaced:

```bash
cd backend/src/main/resources
rm application.properties
touch application.yml
```

```yaml
spring:
  application:
    name: expenselens

  # ${VAR:default} = use the env variable if set, otherwise the dev default
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/expenselens}
    username: ${DB_USER:expenselens}
    password: ${DB_PASSWORD:expenselens}

  jpa:
    hibernate:
      ddl-auto: validate     # Flyway owns the schema; Hibernate only checks it
    open-in-view: false      # no lazy DB access from controllers
    properties:
      hibernate:
        format_sql: true

  flyway:
    enabled: true
    locations: classpath:db/migration

  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6380}

server:
  port: 8080

management:
  endpoints:
    web:
      exposure:
        include: health,info
  endpoint:
    health:
      show-details: always
```

| Setting | Why it is set this way |
| --- | --- |
| `${DB_URL:...}` | Works locally with no setup; in deployment you pass real values as env variables, so no password is committed |
| `ddl-auto: validate` | Hibernate never changes tables. Schema changes are Flyway SQL files you can review. `update` is fine for demos and dangerous in production |
| `open-in-view: false` | Forces all DB work into the service layer and stops hidden queries from controllers |
| `flyway.locations` | Migrations live in `db/migration`, named `V1__create_users.sql`, `V2__...` |
| Redis port `6380` | Port 6379 on this Mac is taken by another Redis, so Docker exposes Redis on 6380 |
| `management.*` | Exposes only `health` and `info`; other actuator endpoints can leak internals |

The Redis settings do nothing until a later phase adds `spring-boot-starter-data-redis`. They are here so the config is complete.

### Step 6 — docker-compose.yml: Postgres + pgvector and Redis

Docker runs Postgres and Redis in containers, so nothing is installed on the Mac itself and every developer gets the same versions. Create `docker-compose.yml` in the project root:

```yaml
# Start: docker compose up -d      Stop: docker compose down
# Ollama is NOT here in dev: it runs natively (brew) so it can use the Mac GPU.
services:
  postgres:
    image: pgvector/pgvector:pg16      # Postgres 16 with pgvector preinstalled
    container_name: expenselens-postgres
    environment:
      POSTGRES_DB: expenselens
      POSTGRES_USER: expenselens
      POSTGRES_PASSWORD: expenselens   # dev-only password
    ports:
      - "5432:5432"
    volumes:
      - pgdata:/var/lib/postgresql/data   # keeps data across restarts
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U expenselens -d expenselens"]
      interval: 5s
      timeout: 3s
      retries: 10

  redis:
    image: redis:7-alpine
    container_name: expenselens-redis
    ports:
      - "6380:6379"   # host 6379 is taken, so expose on 6380
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 10

volumes:
  pgdata:
```

| Line | Meaning |
| --- | --- |
| `image: pgvector/pgvector:pg16` | Normal Postgres 16 plus the `vector` extension used for RAG in Phase 6 |
| `ports: "6380:6379"` | `host:container`. The app connects to 6380 on your Mac; Redis listens on 6379 inside the container |
| `volumes: pgdata` | A named volume. Data survives `docker compose down`; only `down -v` deletes it |
| `healthcheck` | Docker marks the container `healthy` only when the database accepts connections |

Useful commands:

```bash
docker compose up -d          # start in the background
docker compose ps             # both should say (healthy)
docker compose logs -f postgres
docker exec -it expenselens-postgres psql -U expenselens   # SQL shell; \q to quit
docker exec -it expenselens-redis redis-cli ping          # PONG
docker compose down           # stop, keep data
```

The pgvector extension is available (version 0.8.7) but not switched on yet. Phase 6's first migration runs `CREATE EXTENSION IF NOT EXISTS vector;`.

### Step 7 — Run and verify

Run these in order from the project root. All of them passed on 6 Dec 2026.

1. Start the containers and wait for both to show `(healthy)`:

   ```bash
   docker compose up -d
   docker compose ps
   ```
2. Build the jar. The first build downloads about 100 MB of libraries; later builds take seconds.

   ```bash
   cd backend
   ./mvnw clean package -DskipTests     # creates target/backend-0.0.1-SNAPSHOT.jar
   ```
3. Run the app (either command works; stop it with Ctrl+C):

   ```bash
   ./mvnw spring-boot:run
   # or
   java -jar target/backend-0.0.1-SNAPSHOT.jar
   ```
4. In a second terminal, call the health endpoint:

   ```bash
   curl -s localhost:8080/actuator/health
   ```
5. Run the tests:

   ```bash
   ./mvnw test
   ```

**What you should see:**

| Check | Expected |
| --- | --- |
| App log | `Database: jdbc:postgresql://localhost:5432/expenselens (PostgreSQL 16.16)` then `Started ExpenseLensApplication in 1.6 seconds` |
| Health call | `"status":"UP"`, with `db` `UP` |
| `curl -i localhost:8080/` | `401 Unauthorized` |
| `./mvnw test` | `BUILD SUCCESS`; `contextLoads` passes |

Two log lines look alarming but are expected now:

- `No migrations found` — `db/migration` is empty until Phase 1 adds `V1__...sql`.
- `Using generated security password: ...` and the `401` — Spring Security locks every endpoint by default and makes a throwaway user. Phase 2 replaces this with JWT login.

**Common errors:**

| Error | Cause | Fix |
| --- | --- | --- |
| `Non-resolvable parent POM` | Wrong Spring Boot version in `pom.xml` | Use a published version (`4.2.0`), then `./mvnw -U package` |
| `Connection to localhost:5432 refused` | Postgres container not running | `docker compose up -d`, wait for `healthy` |
| `Port 8080 was already in use` | Another app, or an old run, holds the port | `lsof -i :8080`, then `kill <PID>` |
| `Bind for 0.0.0.0:5432 failed` | A local Postgres already uses 5432 | Stop it (`brew services stop postgresql`) or map `"5433:5432"` and update `DB_URL` |
| `release version 21 not supported` | Maven uses an older JDK | Point `JAVA_HOME` at JDK 21 |

**Phase 0 is complete when** all five checks pass and the code is committed (Step 2's `git init`). Next is Phase 1: the first Flyway migration, the `Expense` entity and the CRUD endpoints.

## Testing and deployment

Tests never call a real LLM. The AI is mocked in unit tests, and the database is a real Postgres in Testcontainers.

| Test type | What it covers | Tool |
| --- | --- | --- |
| Unit | SMS regex parser, validators, `SpendQuery` → query mapping, JWT | JUnit 5, Mockito |
| Repository | Monthly summary SQL, pgvector similarity, user scoping | Testcontainers (pgvector image) |
| API | Controllers, auth rules, error responses | `@SpringBootTest` + MockMvc |
| AI evaluation | 30 sample SMS/receipts with expected output; reports extraction accuracy % | A small JUnit suite run by hand against the real model |

The AI evaluation suite gives you a real number to quote in interviews, for example "regex + LLM extracts 28 of 30 SMS correctly".

**Deployment:** `docker compose up` starts backend, frontend (served by Nginx), Postgres, Redis and Ollama. GitHub Actions runs build + tests on every push. The optional cloud demo uses Claude/OpenAI instead of Ollama, because free hosts cannot run a local model.

## Interview talking points

The 30-second pitch: *"ExpenseLens is a Spring Boot app that turns bank SMS and receipt photos into a categorised ledger using an LLM, learns categories from the user's corrections through pgvector retrieval, and answers spending questions without ever letting the model write SQL."*

Questions you should be able to answer after building it:

| Likely question | Your answer in one line |
| --- | --- |
| How do you stop the LLM returning bad data? | Typed schema, a validator, one retry with the error, then "needs review" |
| Why regex before the LLM? | Most SMS follow fixed formats; regex is free, instant and deterministic |
| What is RAG here? | Similar past expenses are retrieved from pgvector and given to the model as examples |
| Why not text-to-SQL? | Injection and data-leak risk; the LLM fills an intent object, Java builds a parameterised query |
| What if the AI provider is down? | Circuit breaker opens, manual entry still works, extraction is retried later |
| How do you control cost? | Regex first, Redis cache, per-user rate limit, small model for categorising |
| How do you know it works? | An evaluation set of 30 samples with a measured accuracy |
| Why `BigDecimal`? | `double` cannot represent money exactly |
| How is one user's data protected? | JWT identity, and every query filters by `user_id` |
