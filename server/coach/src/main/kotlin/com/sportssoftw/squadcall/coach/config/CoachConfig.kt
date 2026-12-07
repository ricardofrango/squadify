package com.sportssoftw.squadcall.coach.config

import java.io.File

/**
 * The coach server's settings, from its Railway service's environment (TECHNICAL_DECISIONS §72). Same
 * variable names as the clubs server, set on its own service: on staging and production
 * (`APP_ENV=staging` or `production`) the database host and password and the JWT secret must be set, or
 * it refuses to start; locally everything
 * defaults to docker-compose's Postgres and a database of its own, `squadcall_coach_dev`.
 */
object CoachConfig {

    /** Other servers an age group may be imported from (IMPORT_SOURCES, comma-separated addresses; TECHNICAL_DECISIONS §81). */
    val importSources: Set<String> = (System.getenv("IMPORT_SOURCES") ?: "").split(',')
        .map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }.toSet()

    /** Of those, the ones in another environment: imports from them are for platform admins only. */
    val crossEnvironmentImportSources: Set<String> = (System.getenv("IMPORT_SOURCES_CROSS_ENVIRONMENT") ?: "").split(',')
        .map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }.toSet()

    /** The feature flags apps read at startup: on with FEATURE_AGE_GROUP_IMPORT=true (TECHNICAL_DECISIONS §82). */
    val featureAgeGroupImport: Boolean = System.getenv("FEATURE_AGE_GROUP_IMPORT")?.trim()?.lowercase() == "true"

    /**
     * Plans and ads (REQUIREMENTS §5c). Off by default: every space is Pro and shows ads, plan requests and store
     * purchases are refused, and the app hides the plan UI. Only PLANS_ENABLED=true turns them on; the stored plans
     * are kept meanwhile, so a space falls back to its stored plan then.
     */
    val plansEnabled: Boolean = System.getenv("PLANS_ENABLED")?.trim()?.lowercase() == "true"

    /**
     * The Free plan's banner ad unit on Android, served with the feature flags so the app picks it up without a
     * release. Unset: the app keeps its build's unit. The AdMob app id stays in the APK (the ads SDK reads it at start).
     */
    val adBannerUnitIdAndroid: String? = env("AD_BANNER_UNIT_ID_ANDROID")

    /**
     * The coach web app's Free-plan banner: an AdSense slot id (AD_BANNER_UNIT_ID_WEB), served with the feature
     * flags so the web app picks it up without a redeploy. Unset: no banner on the web. The publisher id is the web
     * app's own setting (AD_CLIENT_WEB on its service), not the server's.
     */
    val adBannerUnitIdWeb: String? = env("AD_BANNER_UNIT_ID_WEB")

    /**
     * The coach web app's address, the exact origin (no trailing slash): the one origin the browser may call the
     * API from (CORS, as the clubs server's WEBAPP_BASE_URL). Locally every localhost origin is allowed too.
     */
    val webAppBaseUrl: String = env("WEBAPP_BASE_URL") ?: "http://localhost:8082"

    /** The oldest Android build the app may use (MIN_ANDROID_BUILD, the CI run number; TECHNICAL_DECISIONS §85). 0: no minimum. */
    val minimumAndroidBuild: Int = System.getenv("MIN_ANDROID_BUILD")?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** The oldest iOS build the app may use (MIN_IOS_BUILD, CFBundleVersion; §85). 0: no minimum. */
    val minimumIosBuild: Int = System.getenv("MIN_IOS_BUILD")?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** How long the apps keep general reads, in seconds; 0 (the default, or any invalid value) turns client caching off (§83). */
    val clientCacheSeconds: Int = System.getenv("CLIENT_CACHE_SECONDS")?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** How long the apps keep reads of a game's status or results, in seconds; 0 turns it off (§83). */
    val clientMatchCacheSeconds: Int = System.getenv("CLIENT_MATCH_CACHE_SECONDS")?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    private val appEnv = System.getenv("APP_ENV")?.trim()?.lowercase()
    val production: Boolean = appEnv in setOf("production", "prod")

    /**
     * On Railway (staging or production): the database, its password and the secret must be given,
     * and the database is never created here. Locally neither, so the server runs with no setup.
     */
    val deployed: Boolean = production || appEnv == "staging"

    val port: Int = System.getenv("SERVER_PORT")?.toIntOrNull() ?: 8090

    val databaseHost: String = env("DATABASE_HOST") ?: required("DATABASE_HOST") ?: "localhost"
    val databasePort: Int = System.getenv("DATABASE_PORT")?.trim()?.toIntOrNull() ?: 5432
    val databaseUser: String = env("DATABASE_USER") ?: "postgres"
    val databasePassword: String = env("DATABASE_PASSWORD") ?: required("DATABASE_PASSWORD") ?: "postgres"
    val databaseName: String = env("DATABASE_NAME") ?: if (production) "squadcall_coach_production" else "squadcall_coach_dev"

    /** Its own secret, never the clubs server's: a token from one product is refused by the other. */
    val jwtSecret: String = env("JWT_SECRET") ?: required("JWT_SECRET") ?: "dev-only-insecure-coach-secret-do-not-use-in-production"

    /**
     * Resend, for the account's emails (password reset and email change codes). Not required: without a
     * key the server logs and skips each email, as the clubs server does.
     */
    val resendApiKey: String = env("RESEND_API_KEY") ?: ""

    /** The sender: the clubs server's address with the name "Squadcall Coach" (the developer, 2026-10-30). */
    val emailFromAddress: String = env("RESEND_FROM_ADDRESS") ?: "Squadcall Coach <onboarding@resend.dev>"

    /**
     * Accounts that are platform admins (they set a space's plan, REQUIREMENTS §5c), besides any marked
     * so in the database: their emails, comma-separated. None by default.
     */
    val platformAdminEmails: Set<String> = env("PLATFORM_ADMIN_EMAILS")
        ?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.toSet()
        .orEmpty()

    /**
     * Google Play (TECHNICAL_DECISIONS §72, payments): the app's package, and a service account with
     * access to it in Play Console (raw JSON), to check subscriptions bought in the app. Without the
     * account the server can't check purchases, so the app asks for plans instead (`PlanChange.REQUEST`).
     * Staging sells through its own Play Console app, the staging build's package (`.stg`).
     */
    val googlePlayPackageName: String = env("GOOGLE_PLAY_PACKAGE_NAME")
        ?: if (appEnv == "staging") "com.sportssoftw.squadcall.coach.stg" else "com.sportssoftw.squadcall.coach"
    val googlePlayServiceAccountJson: String = env("GOOGLE_PLAY_SERVICE_ACCOUNT_JSON") ?: ""

    /**
     * The secret in the URL Google's Pub/Sub push subscription calls with the store's notifications
     * (`/v1/store/google/notifications?token=`). Without it the endpoint refuses every call.
     */
    val googlePlayNotificationsToken: String = env("GOOGLE_PLAY_NOTIFICATIONS_TOKEN") ?: ""

    /**
     * Which purchases count: on staging only test ones (license testers, nothing charged), on production
     * only real ones; locally both.
     */
    val acceptsTestPurchases: Boolean = !production
    val acceptsRealPurchases: Boolean = !deployed || production

    /**
     * The coach's own Firebase project's service account (the coach's own Firebase project), as raw JSON, for its
     * pushes. Not required: without it each push is logged and skipped, as on the clubs server. Locally,
     * `firebase-coach-service-account.json` (gitignored) in the repo root or any folder above the server's.
     */
    val firebaseServiceAccountJson: String = env("FIREBASE_SERVICE_ACCOUNT_JSON")
        ?: generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "firebase-coach-service-account.json") }
            .firstOrNull { it.isFile }
            ?.readText()
            ?.takeIf { it.isNotBlank() }
        ?: ""

    /**
     * Images (TECHNICAL_DECISIONS §57, §72): the coach server's own Railway Storage Bucket (never the
     * clubs server's), its keys under `coach/`. The same variables as the clubs server, mapped on this
     * service from its bucket's reference variables (`STORAGE_BUCKET=${{Bucket.BUCKET}}` and so on). Without a bucket, images go
     * on disk under [localImageDir] locally, and deployed uploads are refused (a container's disk is
     * wiped on every deploy).
     */
    val storageBucket: String? = env("STORAGE_BUCKET")
    val storageEndpoint: String = env("STORAGE_ENDPOINT") ?: "https://storage.railway.app"
    val storageRegion: String = env("STORAGE_REGION") ?: "auto"
    val storageAccessKeyId: String = env("STORAGE_ACCESS_KEY_ID") ?: ""
    val storageSecretAccessKey: String = env("STORAGE_SECRET_ACCESS_KEY") ?: ""

    /** Where images are kept locally without a bucket (relative to where the server runs). */
    val localImageDir: String = env("LOCAL_IMAGE_DIR") ?: "uploads"

    /**
     * This server's own address (no trailing slash), for a push's picture (the space's logo, an
     * opponent's, a scorer's photo), which the phone downloads without signing in: `PUBLIC_BASE_URL`,
     * else Railway's `RAILWAY_PUBLIC_DOMAIN` over https, else locally this machine's LAN address (the
     * dev app's devHost), as on the clubs server.
     */
    val publicBaseUrl: String? = env("PUBLIC_BASE_URL")?.trim()?.trimEnd('/')
        ?: env("RAILWAY_PUBLIC_DOMAIN")?.trim()?.let { "https://$it" }
        ?: lanAddress()?.takeIf { !deployed }?.let { "http://$it:$port" }

    private fun lanAddress(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.asSequence() }
            .filterIsInstance<java.net.Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

    /** Null locally, so the caller's dev default applies; deployed, refuses to start. */
    private fun required(name: String): String? =
        if (deployed) throw IllegalStateException("$name environment variable must be set when APP_ENV=$appEnv.") else null
}
