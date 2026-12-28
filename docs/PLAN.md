# Recipe App: Project Plan

Status: planning. Last updated 2026-12-13. Decisions below were made in conversation; "Open" items are not yet decided.

## 1. Goals

- Portfolio full-stack app: **Spring Boot / React / PostgreSQL**, deployed on **AWS** but kept **deployment-agnostic** (no AWS-only lock-in such as Cognito).
- Recipe site with anonymous browsing, accounts, social features, and **AI natural language search**.

## 2. Tech stack

| Layer | Choice |
|---|---|
| Language / runtime | Java 21 (LTS), latest Spring Boot. Maven `<release>21</release>`; Homebrew `mvn` and the installed Zulu 21 JDK work as-is, no Maven wrapper |
| Backend | Spring Boot REST API, Spring Security, Spring AMQP, Spring AI, Flyway |
| Frontend | React SPA |
| Database | PostgreSQL + **pgvector** (RDS supports it) |
| Messaging | RabbitMQ |
| Object storage | S3 behind an abstraction (SeaweedFS locally; the `minio/minio` Docker Hub image returned 404 in Dec 2026) |
| Email | SMTP via `JavaMailSender` (SES in prod, Mailpit locally) behind an `EmailSender` interface |
| SMS (optional) | `SmsSender` interface; SNS / End User Messaging or Twilio. Needs sender registration, so low priority |
| Local dev | Docker Compose: Postgres+pgvector, RabbitMQ, SeaweedFS (S3-compatible), Mailpit |
| CI/CD | GitHub Actions |
| IaC | Terraform or CDK (open) |

Repo layout: `backend/` (Maven project), `docs/`, `dev/` (local-dev config), `docker-compose.yml` at the root. To add: `frontend/`, `infra/`.

## 3. Features

### Anonymous (no login)
- Browse: popular, new, all-time most viewed, by cuisine, by tag / diet.
- Recipe detail pages, with comments readable.
- Natural language search (rate-limited).
- **Popular** = time-decayed score of recent views, bookmarks and ratings, computed by a scheduled job. AI-generated recipes are excluded from rankings by default.
- **View counts:** never increment a row per page load. Buffer in memory or a queue and flush in batches. The flush upserts into `recipe_daily_views` (recipe, UTC day, views) and bumps the all-time `recipes.view_count` in the same transaction.
- **Popular windows:** today / last 7 days / last 30 days / last year / all time. Each window is a sum over `recipe_daily_views` for the date range (all time uses `view_count`). Cache the top-N per window for a few minutes (Caffeine), or precompute with the scheduled job. Count views sensibly: skip bots, dedupe repeat views from the same session/IP in a short period, and don't count the author's own views. Possible later: roll old days up into months.
- Keyset pagination, not offset. Caching with Spring cache (Caffeine first) and CloudFront for static assets.

### Logged in
- Bookmarks, collections (user-owned, many-to-many), create/edit/delete own recipes (private or public).
- Image upload via S3 presigned URLs.
- Comments (decide: flat vs threaded via `parent_id`; soft delete).
- Follow authors; notifications when a followed author publishes.
- Later: ratings, meal plans, "similar recipes" (free from embeddings), URL import into a private collection.

### Ads (see section 9)

## 4. Recipe data sourcing

Legal note (not legal advice): ingredient lists and basic steps are generally not copyrightable; prose, photos and compiled databases are. Many sites forbid scraping in their ToS. **No bulk scraping.**

1. **TheMealDB**: one-off import into our own DB (not a runtime dependency). Map its "area" values onto our cuisine codes (including broader regions, e.g. Moroccan -> moroccan + mediterranean + african) with an explicit mapping table in the importer; "Unknown" areas get no cuisine. Idempotent via `source='THEMEALDB'` + `source_id`. Map `strIngredient1..20` / `strMeasure1..20` into normalized rows. See **TheMealDB terms** below before making the site public.
2. **AI-generated recipes**: structured output against the same schema, re-runnable script. `source = AI_GENERATED`. Visible **"AI-generated demo recipe, not tested"** badge plus a disclaimer on the detail page. Review for food-safety problems (e.g. poultry temperatures).
3. **User-submitted recipes**: the long-term source.
4. **Schema.org JSON-LD URL import** into a user's private collection, storing link and attribution. Not for public republishing.

`recipes.source` enum: `USER`, `THEMEALDB`, `AI_GENERATED`.

### 4a. TheMealDB terms (read 2026-12-13; not legal advice; summarized from their pages, terms last updated 01/07/2025)

- **Allowed:** "You can scrape, copy and modify any content returned from the API, as long as you use the official end points. Please do not scrape our website." So a one-time import through the API is fine; scraping the website is not.
- **Free key `1`** is for "development of your app or for educational use". You "must become a supporter if releasing publicly on an appstore." Their `AGENTS.md` says public/production services "should obtain the appropriate production or Premium access". Premium is **$10 lifetime**, one-off. The pages do not clearly say whether a public *website* needs it; treat a public launch as needing premium or written OK.
- **Attribution (required):** mention TheMealDB as the source of the data, link back where appropriate, do not remove copyright/trademark notices. Suggested text: "Recipe data and imagery: TheMealDB (https://www.themealdb.com/)". Show it on every imported recipe page and in the footer.
- **Per-item metadata to keep:** most artwork is user-created; items may carry `strCreativeCommonsConfirmed`. Store it (and the original `strSource` / image source fields) when importing instead of discarding. Needs a `V3` migration (V1/V2 are frozen).
- **Not addressed by their pages:** ads, charging users (our premium ad-free tier), image hotlinking vs copying images to our own storage, numeric rate limits, bulk-download limits. Do not assume these are permitted. Reselling the *API* is prohibited; we are not doing that.
- **Free key limits:** full-database listing is limited to 100 items for non-supporters; the importer should page through the free search endpoints instead (e.g. by first letter) and report how many recipes it actually got.
- **Decision (importer):** image URLs are stored as given (hotlinked from TheMealDB), not copied into our own storage, because their pages do not say whether copying images is allowed. `source_url` is always the TheMealDB page for attribution; `original_url` is the recipe's own website.
- **Operator:** TheDataDB Ltd; contact thedatadb@gmail.com (on their API page). DMCA requests are honoured within 24h, so keep a way to remove a recipe by `source_id`.

### 4b. The importer (built)

- **Run it:** `cd backend && mvn -q package -DskipTests && java -jar target/recipe-backend-0.0.1-SNAPSHOT.jar --import.source=themealdb --spring.main.web-application-type=none`. It does nothing unless `--import.source` is given, and exits with code 1 if any recipe failed. Needs the Compose Postgres running (`docker compose up -d`).
- **Shape:** one adapter per source (`RecipeSource`) converts that source's data into a common `SourceRecipe`; a shared pipeline (`RecipeImportService`) writes it. Adding a source = one adapter class + its mapping files + (for a new `recipes.source` value) a migration to widen the CHECK constraint. Code: `backend/src/main/java/com/douglas/riggs/importer/`.
- **Re-runnable:** a recipe is identified by `(source, source_id)`. A re-run updates instead of duplicating, keeps slugs stable, and replaces only what the importer owns (ingredients, tags, cuisines, proteins). It never removes diet or allergen links added elsewhere. `updated_at` changes on every re-run.
- **Each recipe is its own transaction**, so one bad recipe is reported and rolled back without stopping the rest.
- **Completeness:** TheMealDB's free key can't list everything, so it searches by first letter, then cross-checks the per-category lists and fetches any meal the letter search missed (it found 790 by letter; 793 exist).
- **Mappings** live in plain files you can edit: `backend/src/main/resources/import/themealdb/countries.map` (country -> cuisine codes, including regions) and `categories.map` (category -> protein / diet / tag). Cuisine comes from `strCountry` (always present); `strArea` is patchy. Anything unmapped is listed in the report.
- **Ingredients:** names are normalized ("free-range egg, beaten" becomes "Free-range egg" + note "beaten"). A singular/plural variant is reused only if it already exists, and merges are listed in the report (a few are debatable, e.g. "Clove" / "Cloves" can mean garlic or the spice). Imported ingredients are `APPROVED` with unknown gluten/allergen data (NULL).
- **Measures:** parsed into `quantity` + canonical `unit` where possible ("1 1/2 cups" = 1.5 cup; "Pinch" = 1 pinch). The original text is always kept. Texts like "to taste" or "juice of 1" stay unparsed (about 7% of lines).
- **First real run (2026-12-13):** 793 recipes, 939 ingredients, 8,179 ingredient lines, 84 tags, 0 failures, nothing unmapped; a second run changed nothing.
- **Known limits:** diets come only from the source's own categories (Vegetarian / Vegan = declared, not verified); no allergens or nutrition yet (needs ingredient data); no servings or timings (the source has none).
- **Tests:** unit tests (measure parser, ingredient names, slugs, mapper) plus an integration test that runs the real pipeline and migrations on a real PostgreSQL 17 via Testcontainers. With Colima, run tests with `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock mvn test`.
- **Migrations V1 to V3 are applied to the local Docker database and are frozen.** Further changes go in V4+, or `docker compose down -v` to reset local data.

### 4c. Public read API and view tracking (built)

- **Endpoints (no login):** `GET /api/recipes` (newest first, keyset pagination via `nextCursor`; filters `cuisine`, `protein`, `diet`, `tag`; cuisine/protein/tag match any, diet matches all), `GET /api/recipes/{slug}`, `GET /api/lookups` (filter options with counts), `GET /api/popular-recipes?window=today|week|month|year|all`, `POST /api/recipes/{slug}/views`.
- **Reads use `JdbcClient` and plain SQL**, not JPA. JPA entities will be added later only for write features (bookmarks, collections, user recipes). Only PUBLIC recipes and APPROVED lookup values are ever returned.
- **Allergens:** an empty list means "nothing recorded", never "allergen-free". The UI must say so.
- **Views:** the page calls the POST once when a recipe opens. Views go into an in-memory buffer; a job flushes every 10 seconds (and on shutdown) with an upsert into `recipe_daily_views` plus `recipes.view_count`, in one transaction. A failed flush puts the counts back and retries. Bots (by User-Agent) and repeat views from the same IP for the same recipe within 30 minutes are not counted. Days are UTC.
- **Popular:** sums `recipe_daily_views` over the window (today = 1 day, week = 7, month = 30, year = 365, including today); `all` uses `view_count`. AI-generated and private recipes are excluded. Recipes with no views in the window are not listed.
- **Known limits:** the dedupe memory resets on restart and is per instance. Behind a load balancer the client IP must come from the forwarded header (configure `server.forward-headers-strategy` when deploying), or every visitor looks like the balancer. Author's own views are not excluded yet (needs auth). No caching of popular lists yet; add a short cache if load requires.

### 4d. Frontend (built, first version)

- **Stack:** React 19, TypeScript, Vite, React Router, TanStack Query (data fetching and caching). Tested with Vitest and Testing Library. Needs Node 22.12 or newer (Vite 8 / Vitest 5).
- **Run it:** start the backend (`java -jar backend/target/recipe-backend-*.jar`, or `mvn spring-boot:run` in `backend/`), then `cd frontend && npm install && npm run dev` and open http://localhost:5173. Vite forwards `/api` to `localhost:8080`, so there is no CORS setup. `npm test` runs the tests, `npm run build` makes the static files in `frontend/dist`.
- **Pages:** home (popular this week + newest), browse (diet / protein / cuisine filters kept in the URL so views can be shared, "Load more" using the backend cursor), recipe detail (ingredients, method, attribution, video, original link).
- **Safety rules built into the UI:** the allergen notice always appears and an empty list reads "No allergen information recorded", never "allergen-free"; AI-generated recipes get a badge on cards and a disclaimer on the page; TheMealDB credit and link show on every imported recipe.
- **Views:** the detail page calls `POST /api/recipes/{slug}/views` once on open; a failure there is ignored.
- **Not built yet:** search box (natural-language search is a later step), ad slot, login, bookmarks. Deployment will serve `frontend/dist` as static files; production needs `/api` routed to the backend (reverse proxy or CDN rule).
- **Optional second client:** an Angular client against the same API was discussed. Build it only after the React one is complete, and keep it small (browse, search, detail).

## 5. Tags, diets, allergens, nutrition

- **Free-form tags**: `tags`, `recipe_tags`.
- **Controlled vocabularies** (so filters are reliable) live in **two generic lookup tables**: `lookup_categories` (cuisine, protein, diet, allergen) and `lookup_values` (`code` unique per category, since "eggs" is both a protein and an allergen). Recipes and ingredients link through `recipe_values` / `ingredient_values`. The category is found by joining `lookup_values`; the link tables hold only plain FKs. The database does not restrict which categories apply to an ingredient (in practice allergens); the application enforces that. A recipe can have any number of values in any category (fusion cuisines, multiple proteins). New categories (e.g. course) are a data insert, not a migration. Values, tags and ingredients carry `author_id` / `created_at` / `updated_at` and a moderation `status` (`PENDING` default, `APPROVED`, `REJECTED`) so users can propose new ones; only approved rows appear in filters, and pending ingredients are merged into existing ones or approved by an admin. New ingredients have unknown (NULL) gluten/allergen data, never assumed safe.
  - Diets: vegetarian, vegan, gluten-free, dairy-free, keto, halal...; allergens: milk, eggs, fish, shellfish, tree nuts, peanuts, wheat, soy, sesame.
- Allergens stored as **"contains X"** (a missing flag means unknown, not safe). Show a disclaimer: verify against ingredients and packaging.
- **Diet and allergen labels come from three sources, depending on the label:**
  - *Derived from ingredients* (`contains_gluten`, `is_animal_product`, `ingredient_values` allergens): vegetarian, vegan, pescatarian, gluten-free, dairy-free, nut-free, and every allergen.
  - *Derived from nutrition numbers*: keto, low-carb (thresholds on carbs per serving).
  - *Author-declared only*: halal, kosher. They depend on sourcing and process, so ingredients cannot prove them; label them as declared, never as verified.
  - For imported / AI recipes an LLM may propose labels, and a rule check verifies the derivable ones against ingredients. Unknown ingredient data (NULL) blocks a "free from" claim.
- **Nutrition, per serving**: calories, protein, carbs, fat (+ saturated), fiber, sugar, sodium; `servings` on the recipe. Macro ratios are computed from grams (4/4/9 kcal per g), not stored.
- `recipe_nutrition.source`: `COMPUTED`, `ESTIMATED_AI`, `AUTHOR_PROVIDED`. TheMealDB has no nutrition data. Start with LLM estimates (clearly labelled), later compute from **USDA FoodData Central** (ingredient to food match, unit to grams conversion, sum, divide by servings).
- **Nutrition is estimated from ingredients, not entered by authors** (uploaders can't be expected to know it). Idea: compute it lazily, when a recipe page is first loaded with no `recipe_nutrition` row (and again after its ingredients change), then **store the result** with its `source` and cache it. Never recompute on every page load. The page returns immediately without numbers (or shows "calculating") and the estimate is produced asynchronously (RabbitMQ worker, same path as `recipe.saved`), so a slow LLM / USDA lookup never blocks a request. Author-entered values, if given, win (`AUTHOR_PROVIDED`). Prerequisite: parse `measure_text` into `quantity` + `unit` and convert to grams.
- Open: confirm "rations" meant macro **ratios**.

## 6. Natural language search

1. **Query understanding**: LLM converts the query to a strict-schema structured output (diets, max minutes, exclude ingredients, calorie/protein bounds, plus a leftover semantic phrase). Validate against the controlled vocabularies before it touches SQL; never build SQL from LLM text.
2. **Retrieval**: SQL `WHERE` filters, then rank by pgvector cosine similarity. Optionally blend Postgres full-text search (hybrid).
3. **Safeguards**: rate-limit anonymous search (every query costs an LLM call), fall back to keyword search on LLM failure/timeout, cache repeated queries.
4. Embeddings generated asynchronously (worker consuming `recipe.saved`).
5. Indexes: calories, protein (already in `V1`); `recipe_values (value_id, recipe_id)` for diet/allergen/cuisine filters (already in `V1`); a vector index (HNSW or IVFFlat) added with the embedding column.

## 7. Auth (self-managed, portable)

- Spring Security: email + password (BCrypt) and Google via `spring-boot-starter-oauth2-client`.
- Own JWTs: short-lived access token (about 15 min) + rotating refresh token in an `HttpOnly` cookie.
- Email verification and password reset (emails sent via the queue).
- Rate limiting and lockout on login.
- **2FA**: prefer **TOTP** (authenticator app). Code verification is synchronous. SMS 2FA optional and weaker (SIM swap).
- **System accounts** (decided): in the auth migration, `users.id` is `GENERATED ALWAYS AS IDENTITY (START WITH 1000)`; IDs 1-999 are reserved for system accounts, inserted explicitly with `OVERRIDING SYSTEM VALUE` (1 = system, 2 = TheMealDB importer, 3 = AI generator; exact set TBD). Same migration adds the FKs on `author_id` (recipes, lookup_values, tags, ingredients) and makes it `NOT NULL`, backfilling existing NULL seed rows to the system user. System accounts must have no credentials / a `disabled` flag, never be able to log in, and be excluded from follower lists and "top authors". Use a reserved `.invalid` email domain. Code refers to them via constants. (Unknown *facts* like gluten/allergens/nutrition stay NULL on purpose; only missing owners get a sentinel.)
- Considered and rejected: Cognito (lock-in). Keycloak is the fallback if self-managed becomes too heavy.

## 8. Messaging and notifications (RabbitMQ)

Events and consumers:
- `recipe.saved` -> embedding generation, nutrition estimation.
- `recipe.published` -> notify followers.
- `comment.created` -> notify recipe author / parent commenter; moderation consumer (LLM or moderation API).
- View-count aggregation; weekly digest emails.

Design:
- Topic exchange for domain events, then per-channel queues (`notify.email`, `notify.sms`, `notify.push`) with a worker each. In-app notification rows created by the notification consumer.
- **Fan-out**: batch follower IDs per message for authors with many followers; consider digests.
- `notification_preferences` (per user, event type, channel) and an unsubscribe link in every email.
- **Idempotency** key per (event, recipient, channel); retries with backoff; dead-letter queue.
- **Transactional outbox** for atomic DB write + publish.
- Synchronous (not queued): 2FA verification. Password reset / verification emails are queued.
- Prod: RabbitMQ container on ECS or Amazon MQ for RabbitMQ (still plain AMQP).

## 9. Ads

- **Phase 1 (build now): `AdSlot` React component** with named placements (e.g. `header-banner`, `sidebar`, `in-feed`), rendering a clearly labelled **house/demo ad**. Reserve fixed dimensions to avoid layout shift.
- **Toggle**: server-side feature flag (`ads.enabled`, exposed through a `/api/config` endpoint) plus a user-visible **"Show demo ads"** switch (localStorage, later saved in user settings). This demonstrates the integration end to end.
- **Decision (2026-12-05): stick to the demo ad system for now**; plug in real ads later only if it makes sense.
- **Phase 2 (optional, deferred): real ad network.** Google AdSense is the easiest: add a script tag and `<ins>` slots, so the `AdSlot` component just swaps its renderer. Caveats: the site needs a real domain and enough original content to be approved (tiny or mostly AI-generated sites are often rejected); `ads.txt`; privacy policy; **cookie consent banner (GDPR/CCPA)** before loading ad scripts; never click your own ads or show real ads in dev. At under 10 users, revenue will be about zero. Alternatives: Carbon Ads (developer audiences, curated), Ezoic, Media.net.
- **Premium tier (ad-free)**: paid subscription removes ads. Payments via **Stripe** (Checkout + Customer Portal, test mode only until real launch). Backend stores `subscriptions` (status, plan, current period end) updated **only from verified Stripe webhooks** (idempotent handlers), never from the client redirect. Local webhook testing with the Stripe CLI. Never handle raw card data; Stripe hosts the payment form. Plan step: after auth.

## 10. Data model (first pass)

`users`, `recipes` (`source`, `source_id`, `source_url`, `author_id`, `visibility`, `servings`, `embedding vector` added later), `ingredients` (+ gluten/animal flags, optional `usda_fdc_id`), `ingredient_values`, `recipe_ingredients`, `tags`, `recipe_tags`, `lookup_categories`, `lookup_values`, `recipe_values`, `recipe_nutrition`, `bookmarks`, `collections`, `collection_recipes`, `comments`, `follows`, `notifications`, `notification_preferences`, `subscriptions`, `recipe_daily_views`, `refresh_tokens`, outbox table.

## 11. AWS deployment and cost

- Frontend: S3 + CloudFront. Backend: ECS Fargate behind an **ALB** (Application Load Balancer; HTTPS and stable address). DB: RDS Postgres + pgvector, single-AZ. Secrets: Secrets Manager. Email: SES (needs domain verification and sandbox exit). Logs: CloudWatch.
- **Estimated cost** (us-east-1, approximate; verify with the Pricing Calculator): about $110-135/month typical, about $70-90 lean (merge API + worker, RabbitMQ as a small container), about $20-30 on a single EC2 with Docker Compose.
- Skip the **NAT Gateway** (about $33/month): app tasks in public subnets locked down by security groups (only the ALB can reach them), DB in a private subnet.
- Set an **AWS Budgets** alarm ($20 / $50) before deploying anything. Credits for new accounts are roughly $100-200 (check the billing page).
- Open: Terraform vs CDK; ECS Fargate vs App Runner.

### 11a. Designing for more than one app (decided 2026-12-28)

The goal is to be able to add a second, fully separate app later (another web app, or the backend for a mobile app) on the same AWS account, cluster and database server, without redoing the first deploy. Nothing here is built yet; it shapes how we write the Terraform in step 3.

- **Terraform in two parts.**
  - **Shared base** (written once): network, ECS cluster, ALB with a wildcard HTTPS certificate, the RDS instance, budget alarms.
  - **Per-app module** (called once per app): ECS service and task, ALB routing rule by hostname, its own database and database user on the shared instance, its own S3 bucket and CloudFront distribution, its own secrets.
  Adding an app should then be one more module call.
- **Separate databases, not shared tables.** Each app gets its own database and user on the one instance, and runs its own Flyway migrations. Separate user tables per app: no single sign-on across apps (that would be a much bigger job).
- **Everything deployment-specific comes from environment variables** (database URL and credentials, ports, bucket names, hostnames, secrets). The local defaults in `application.yml` are for development only.
- **Keep connection pools small** (a small RDS instance has a limited number of connections shared by every app).
- **Local development:** make ports configurable, or give each app different ports, so two apps can run together. One Compose stack can serve both; use a separate RabbitMQ virtual host per app and create a second database with an init script.
- **Cost:** the ALB and the database instance are the biggest fixed costs and are shared, so a second app adds mainly another Fargate task plus a little S3 and CloudFront. One app's heavy queries can slow the other, which is acceptable at portfolio traffic. Re-check prices before relying on any number.
- **Mobile app (if built later) is a separate project**, with its own backend as one more service on this shared base. It needs its own versioned API (`/api/v1`, because installed apps do not update when you deploy), token login with refresh tokens, push notifications (Firebase and Apple's service, usually via SNS) if wanted, and app-store or test-channel builds (Apple $99/year, Google $25 once; not needed for a demo). This recipe app does **not** need API versioning, because no mobile client will use it.

## 12. Build order

1. Scaffold: pom moved to `backend/`, Java 21, Docker Compose, Flyway baseline migration (including vocabularies). (**done and verified**)
2. TheMealDB import (**done**), public read endpoints and view tracking (**done**), React browse pages (**done**, first version).
3. **First AWS deploy** (lean), budget alarms. Write the Terraform as a shared base plus a per-app module (section 11a).
4. `AdSlot` component + toggle (cheap, visible early).
5. Auth (email/password, Google, TOTP), then premium subscriptions via Stripe test mode (ad-free).
6. Bookmarks, collections, recipe creation, image upload.
7. RabbitMQ: embeddings + nutrition estimation workers, then natural language search.
8. Follows, comments, notifications, moderation consumers.
9. AI-generated seed recipes with demo badge.
10. Polish: rate limiting, observability, README and architecture diagram, optional real ads and USDA nutrition.

## 13. Open questions

- Terraform vs CDK; Fargate vs App Runner.
- "Rations" = macro ratios?
- Comments: flat or threaded.
- LLM provider for query parsing / embeddings (Claude API for parsing; an embedding model is needed separately).
- TheMealDB: decide before public launch whether to buy premium ($10 lifetime) and/or email the operator for written clarification (see section 4a).
- Whether SMS is in scope at all.

## 14. Future separate project: trip planner (idea, added 2026-12-28)

**Not part of the recipe app.** A separate project, built later on the shared AWS base (section 11a), as its own repo, its own backend service and its own database on the shared instance.

**The idea (the user's words, tidied):** a trip planning site/app that works like a calendar. The user plans out a trip day by day, and the plan is then shown in a clear, easy-to-read way. The user could not find a free app that does this.

**Core (the easy part):** trips, days, and itinerary items (flight, hotel, activity, meal, note) with a title, start and end time, place and notes. A calendar view to build the plan, and a clean read-only "trip view" to look at it.

**Things that look small but are the real work (decide before starting):**
- **Time zones.** A flight leaves one zone and lands in another, and a day's items can span zones. Store each item's time with its zone (or as a UTC instant plus a zone name), not as bare local times.
- **Sharing and display.** A read-only link, a printable page or PDF, and an `.ics` export so the plan can be added to a phone calendar.
- **Phone use.** The plan is mostly read while travelling with poor signal, so it needs to work offline (an installable web app / PWA is the cheapest route; a native mobile app would be a further step, see section 11a).
- **Maps and places.** Showing places on a map and looking up addresses. Google Maps charges beyond a free allowance; OpenStreetMap-based options are free but less polished. Choose early because it affects the data model (store coordinates and place IDs).
- **Collaboration.** Several people editing one trip is much harder than one person planning. Start single-user, with sharing read-only.
- **Accounts.** Needed if plans are saved per user. Separate user table from the recipe app (no single sign-on, section 11a).

**Open questions:** single-user first or collaborative from the start? Web only, PWA, or native mobile app? Which map provider? Is a free product with no ads the goal, or is this also a portfolio piece (likely the latter, so a second frontend such as Angular could be a fit here instead of the recipe app)?

