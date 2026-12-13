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

1. **TheMealDB**: one-off import into our own DB (not a runtime dependency). Map its "area" values onto our cuisine codes (including broader regions, e.g. Moroccan -> moroccan + mediterranean + african) with an explicit mapping table in the importer; "Unknown" areas get no cuisine. Idempotent via `source='THEMEALDB'` + `source_id`. Map `strIngredient1..20` / `strMeasure1..20` into normalized rows. Check their terms and attribution requirements before making the site public.
2. **AI-generated recipes**: structured output against the same schema, re-runnable script. `source = AI_GENERATED`. Visible **"AI-generated demo recipe, not tested"** badge plus a disclaimer on the detail page. Review for food-safety problems (e.g. poultry temperatures).
3. **User-submitted recipes**: the long-term source.
4. **Schema.org JSON-LD URL import** into a user's private collection, storing link and attribution. Not for public republishing.

`recipes.source` enum: `USER`, `THEMEALDB`, `AI_GENERATED`.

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

## 12. Build order

1. Scaffold: pom moved to `backend/`, Java 21, Docker Compose, Flyway baseline migration (including vocabularies).
2. TheMealDB import, public read endpoints, React browse pages.
3. **First AWS deploy** (lean), budget alarms.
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
- TheMealDB licensing and attribution check before public launch.
- Whether SMS is in scope at all.
