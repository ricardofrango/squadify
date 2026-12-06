# Store subscriptions: stop plan requests once Google Play is on, and expire lapsed subscriptions

## Context
The coach server sells plans through Google Play (REQUIREMENTS §5c, TECHNICAL_DECISIONS §72). Two gaps stop the subscribe-and-renew flow from being right:

1. **Admins get emailed on subscribe.** `RequestPlanUseCase` (`server/coach/.../domain/SpaceUseCases.kt` ~L390-429) still records a plan request and emails `PLATFORM_ADMIN_EMAILS` whenever `atOnce` is false. The app also falls back to `POST /plans/request` when `changeBy == STORE` but billing isn't available (`app/coach/.../presentation/ui/plans/PlansRoute.kt` L110-118). Both run even when the server already sells through Google.
2. **Lapsed subscriptions can keep their paid plan.** `entitled` is written only in `GoogleSubscriptions.apply` (`StoreUseCases.kt` L41). If an expiry or failure notification is lost, nothing re-checks `expiresAt`, so the space keeps Pro. The coach server has no scheduled job.

Intended outcome: on a server with Google configured, a subscribe never emails admins; a lapsed or failed subscription drops the space to Free even when no notification arrives.

## Decisions taken
- **iOS while Google is configured:** the server refuses plan requests (no admin email); the app shows "Subscriptions aren't available on iPhone yet" instead of asking. The request flow survives only where Google isn't configured.
- **Expiry: daily sweep at 00:00 Europe/Lisbon, in-process**, plus one run at startup. Chosen over a job per subscription. The coach service has serverless/sleep off on Railway (confirmed by the developer), so an in-process timer fires. The sweep makes no Google API calls, only one database query, so there's no extra cost. Not a Railway cron (billed per run).
- **Gating:** the sweep starts only when `CoachConfig.plansEnabled` is on and `GooglePlayApi.configured` is true. With plans off, or no store, nothing is scheduled.

## Fix 1: no admin email when the store is on
**Server**
- `CoachModule.kt` L286-301: derive `changeBy` and the request rule from one value, `storeOn = GooglePlayApi.configured` (`changeBy = STORE` when on, as at L292). Pass `storeOn` into `RequestPlanUseCase` (L301) alongside `atOnce`.
- `RequestPlanUseCase.invoke` (SpaceUseCases.kt ~L409-422): when `storeOn` and not `atOnce`, throw `ValidationException("Plans are bought in the store")` before `plans.requestPlan`, so no row and no email. Reuse `ValidationException`; no new error type.
- The mailer call (L426) stays on the request branch only.

**App** (`app/coach/.../PlansRoute.kt` L110-118)
- When `response.changeBy == PlanChange.STORE` and `billing.available` is false: don't call `requestPlan`. Show the new string (`composeResources` values and values-pt): "Subscriptions aren't available on iPhone yet." / PT equivalent.
- `requestPlan` only for `changeBy == REQUEST`.

**Tests**
- `PlanRequestsTest.kt`: "with the store on, a request is refused and no admin is emailed" (strict mockk mailer proves no email).
- `app/coach` commonTest: the STORE-without-billing branch calls no request.

## Fix 2: expire lapsed subscriptions
**Shared logic (extract, don't duplicate)**
- Move the plan recompute from `GoogleSubscriptions.apply` L50-51 into one function, e.g. `recomputeSpacePlan(clubId, now)`: highest entitled subscription's plan for the space, else `PlanLimits.FREE`; `setPlan` only when it differs. `apply` and the sweep both call it.

**Expiry sweep**
- `StoreSubscriptionRepository` (`data/StoreSubscriptionRepository.kt`): add `expiredEntitled(now): List<StoredSubscription>` (entitled and `expiresAt < now`) and `markNotEntitled(purchaseToken, at)`.
- `ExpireLapsedSubscriptionsUseCase` in `domain/StoreUseCases.kt`: in one transaction per space, mark each expired row not entitled, then `recomputeSpacePlan`. Takes a `Clock` (tests use a fixed clock, as `GooglePurchasesTest` does).
- Scheduler, in `Application.module()` after Koin is set up (`Application.kt` ~L43-57):
  - Gate on `CoachConfig.plansEnabled` and `googlePlayApi.configured` (from Koin).
  - Run once at startup, then every day at 00:00 Europe/Lisbon. Compute the delay to the next midnight with kotlinx-datetime (the same zone `CoachEmailService` uses).
  - Launch in an application-scoped coroutine, cancelled on `ApplicationStopped` (the same hook that closes Koin, L52-57). Catch and log exceptions per run so one failure doesn't stop the loop.
  - Idempotent, so several instances are safe.
- Migration `V<next>__store_subscriptions_expiry_index.sql`: index on `store_subscriptions (entitled, expires_at)`. Declare it in `CoachTables.kt` (L63-81) too.

**Tests**
- `GooglePurchasesTest.kt` / a new `ExpireLapsedSubscriptionsTest`: an expired entitled row drops the space to the next entitled plan or Free; an unexpired one is untouched; running twice changes nothing.
- The scheduler's delay calculation: a unit test for next-midnight-Lisbon from a fixed instant (including across a DST change).
- Scheduler gating: not started when plans are off or Google isn't configured.

## Docs (same change, per CLAUDE.md)
- `PROCESS_FLOWS.md` ~L3150: plan request refused when the store is on; add the expiry sweep flow.
- `REQUIREMENTS.md` L131: "On staging and production, until payments, it sends a request" becomes "where the store isn't on". Tick the expiry item once Fix 2 lands.
- `TECHNICAL_DECISIONS.md` §72: store-on rule, daily sweep, startup run, gating.
- Coach-only change, so no clubs-app flag.

## Verification
- `./gradlew :server:coach:test`: PlanRequestsTest, GooglePurchasesTest, CoachPlansTest, plus the new tests.
- `./gradlew :app:coach:jvmTest` (or the module's test task) for the STORE-without-billing branch.
- Local server with a fake Google: subscribe, move the fixed clock past expiry, run the sweep, check `GET /v1/plans` shows Free.
- Staging: a test purchase, then confirm a plan request is refused and no admin email is sent. Check the sweep's startup log line.

## Critical files
- `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/domain/SpaceUseCases.kt` (RequestPlanUseCase)
- `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/domain/StoreUseCases.kt` (GoogleSubscriptions.apply, recompute, expiry use case)
- `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/di/CoachModule.kt` (L286-301 wiring)
- `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/Application.kt` (scheduler start and stop)
- `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/data/StoreSubscriptionRepository.kt`, `CoachTables.kt`
- `app/coach/src/commonMain/kotlin/com/sportssoftw/squadcall/coach/presentation/ui/plans/PlansRoute.kt`
- Tests: `PlanRequestsTest.kt`, `GooglePurchasesTest.kt`, `CoachPlansTest.kt`, new expiry and scheduler tests
