# RideCompare SG

A small, honest Android app for comparing rides in Singapore across **Grab**, **Gojek**, **TADA** and **CDG Zig** — one trip form, one comparison screen, and a clean handoff into the provider app where the booking actually happens.

> **Fares are never invented.** Of these four providers, only Grab publishes a documented fare-estimate API for third parties, and it requires approved partner credentials. Gojek, TADA and CDG Zig do not publish a fare API, so the app reports that plainly and opens their apps instead of showing a made-up number.

<p>
  <img src="docs/screenshots/home.png" width="260" alt="Trip form with pickup and destination fields" />
  <img src="docs/screenshots/results.png" width="260" alt="Provider cards showing unavailable live fares and app handoff buttons" />
  <img src="docs/screenshots/autocomplete.png" width="260" alt="Singapore address suggestions while typing" />
</p>

_Screenshots from an API 35 emulator. No Grab credentials or proxy are configured, so every provider
correctly reports that no live fare is available._

## What the app does

- Type a Singapore address and pick from **live Singapore suggestions** (device geocoder, Singapore-filtered), with postal code/landmark fallback and a one-shot current-location option.
- Validate missing, too-short and identical locations before any network call.
- Ask each provider integration for fares in parallel, **auto-scroll to the results**, and show a **distinct status per provider**: loading, live quote, no quote, unavailable, or error.
- Compare valid quotes in SGD, badge the lowest returned estimate, and explain ride-type, fee and freshness caveats next to the number.
- Confirm the trip, then hand off to the chosen provider's official app. If the app is missing or fails to launch, show a clear dialog and offer that provider's Play Store listing. Never silently switch providers.
- Work with screen readers, large fonts, dark mode and phone/tablet widths.

## Provider support at a glance

| Provider | Live fare in this app? | Basis / blocker | Handoff |
| --- | --- | --- | --- |
| **Grab** | Yes, **when configured with a proxy or partner credentials** | [Grab Public Partner API](https://developer.grab.com/docs/transport-partner-api/) — `POST /transport/partner/v1/rides/estimate`; requires Grab partner onboarding, `client_id` and `client_secret` | Opens Grab (`com.grabtaxi.passenger`) |
| **Gojek** | No | No public fare-estimate API is documented for third-party apps | Opens Gojek (`com.gojek.app`) |
| **TADA** | No | APIs are offered to tech integrators through a commercial partnership; no public fare API docs | Opens TADA (`io.mvlchain.tada`) |
| **CDG Zig** | No | No public fare-estimate API is documented for third-party apps | Opens CDG Zig (`com.codigo.comfort`) |

Details, sources and the exact integration contract are in [docs/PROVIDERS.md](docs/PROVIDERS.md).

## Build and sideload

### Requirements

- JDK 17 (the build targets Java 17)
- Android SDK: platform 35, build-tools 35.0.0, platform-tools
- Network access on the first build (Gradle, AGP, Compose and OkHttp artifacts)

The Gradle wrapper (8.9) is committed, so no global Gradle install is needed.

### Point Gradle at your SDK

Create `local.properties` in the repository root (it is git-ignored):

```properties
sdk.dir=/absolute/path/to/Android/sdk
# Or export ANDROID_HOME instead of using sdk.dir.
```

### Build and test

```bash
export JAVA_HOME=/path/to/jdk-17

./gradlew :app:assembleDebug        # debug APK
./gradlew :app:testDebugUnitTest    # JVM unit tests
./gradlew :app:lintDebug            # Android lint
```

The debug APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

A checked-in build of this APK is **not** committed (build outputs are git-ignored). Build it locally with the command above.

### Sideload

1. On the phone: **Settings → Apps → Special app access → Install unknown apps**, allow the app you will use to open the APK (Files, browser, or `adb`).
2. Install over USB:

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

   Or copy the APK to the phone and tap it.
3. Install and sign in to the provider apps you want to compare first.

The debug APK is signed with the standard Android debug key. It is fine for personal sideloading; for distribution you must create your own release signing configuration.

## Enabling live Grab fares

Grab's fare API is part of the **Public Partner API (PPA)** and is only callable by an approved Grab
partner. Grab's GrabID documentation also requires OAuth client secrets to be used only in a backend
("strictly only in the backend", never from the end-user's app), so there are two paths.

### Option A — backend proxy (recommended, production-safe)

Point the app at a proxy you control:

```properties
grab.proxyUrl=https://your-backend.example.com/grab/estimate
# or: export GRAB_PROXY_URL=https://your-backend.example.com/grab/estimate
```

The proxy must:

1. hold the Grab `client_id` / `client_secret` and obtain/cache the partner token;
2. accept `POST` with the documented Grab estimate body — the app sends exactly the JSON it would
   send to Grab (see [docs/PROVIDERS.md](docs/PROVIDERS.md));
3. add `Authorization: Bearer <partner token>` and forward the request to
   `https://partner-api.grab.com/transport/partner/v1/rides/estimate`;
4. return Grab's JSON response unchanged.

The app parses that response with the same code path as direct mode and never sees the secret.
Authenticate the proxy (for example with app attestation or a user token) so it is not an open relay.

### Option B — direct credentials (local development only, not for distribution)

1. Apply for GrabTransport PPA access through Grab's developer portal / your Grab representative and
   complete onboarding.
2. Create OAuth 2.0 client credentials (`client_id`, `client_secret`) in the Grab Platform Dashboard.
   Every partner token request must send the full documented scope string
   `transport.rides poi-partner poi.get_places`.
3. Put them in `local.properties` (never commit this file):

   ```properties
   grab.clientId=YOUR_CLIENT_ID
   grab.clientSecret=YOUR_CLIENT_SECRET
   # Optional overrides; defaults are the documented production endpoints.
   grab.tokenUrl=https://partner-api.grab.com/grabid/v1/oauth2/token
   grab.estimateUrl=https://partner-api.grab.com/transport/partner/v1/rides/estimate
   ```

   Environment variables `GRAB_CLIENT_ID`, `GRAB_CLIENT_SECRET`, `GRAB_TOKEN_URL` and
   `GRAB_ESTIMATE_URL` work too.
4. Rebuild:

   ```bash
   ./gradlew :app:assembleDebug
   ```

> **Security and compliance.** A `client_secret` shipped inside an APK can be extracted, and Grab's
> documentation requires secrets to stay in a backend. Option B exists only for local prototyping and
> personal testing; it is outside the documented production usage. Direct credentials are compiled
> into **debug** builds only; release builds always have empty credential fields and require
> `grab.proxyUrl`.
>
> Grab's docs are not fully consistent about the token host: the PPA "Get Partner Token" sample uses
> `https://api.stg-myteksi.com/grabid/v1/oauth2/token`, while its environment tables list
> `partner-api.grab.com`. If the default fails, read `token_endpoint` from Grab's published discovery
> document (`https://partner-api.grab.com/grabid/v1/oauth2/.well-known/openid-configuration`) and
> override `grab.tokenUrl`. Tokens are cached in memory only, never written to disk and never logged.

With no `grab.proxyUrl` and no credentials, Grab is shown as **unavailable** (partner access required),
never with a placeholder price.

## Permissions and privacy

| Permission | Why | When |
| --- | --- | --- |
| `INTERNET` | Call your fare proxy or the configured Grab API | Only when you tap **Compare fares** and Grab is configured |
| `ACCESS_COARSE_LOCATION` | Fill the pickup field with your approximate location | Only after you tap **Use my current location**, then allow |

- No analytics, ads, accounts, background location, contacts or storage permissions.
- No provider passwords are collected, and the app never automates taps inside another app.
- Trip text and quotes stay in memory; they are not persisted. `allowBackup=false`, and both cloud backup and device transfer are excluded.
- Typed addresses are resolved with Android's system `Geocoder`, which may send the address text to a network service (commonly Google). This is disclosed in the in-app About dialog.
- Coordinates are sent only to your fare proxy or the Grab PPA endpoint you configured, when comparing. The proxy receives pickup/destination coordinates and should not retain them.

## How the comparison and handoff work

1. **Validate** the trip locally. Blank, too-short and identical locations are rejected before any provider is called.
2. **Resolve addresses and query in parallel.** Suggestions come from the device geocoder as you type; selecting one stores its coordinates. If you typed without selecting, Grab resolves the text to Singapore coordinates before calling the PPA estimate endpoint. The other three adapters return an explicit “unavailable” result with the reason.
3. **Compare only valid quotes.** Expired quotes and non-SGD amounts are excluded. The lowest badge uses the lower bound of each returned range. The summary states that ride types, included fees and quote times can differ.
4. **Confirm the handoff.** A dialog shows the provider, from/to and the returned estimate (if any), and says the ride is **not booked** yet.
5. **Launch the provider app** with its normal launcher intent (with a MAIN/LAUNCHER fallback for OEMs that return no launch intent). If it is missing or fails to launch, an explicit dialog offers that provider's Play Store listing (Play Store app, then market URI, then web listing). The user may need to re-enter the trip in the provider app; no undocumented deep links are used.

## Architecture

```
app/src/main/java/sg/tehhanlin/ridecompare/
├── domain/                 # Pure Kotlin: models, validation, fare comparison
│   ├── Models.kt           # ProviderId, FareQuote, Money, ProviderResult, RideProvider
│   ├── TripValidator.kt    # Singapore trip validation
│   └── FareComparison.kt   # Lowest-valid-fare logic + caveat flags
├── data/
│   ├── providers/          # Provider adapters
│   │   ├── ProviderCatalog.kt
│   │   ├── UnavailableProviders.kt
│   │   └── grab/           # Documented Grab PPA client + DTOs + adapter
│   ├── geo/                # Singapore suggestions/geocoding + one-shot location
│   └── handoff/            # Install check, launch/store decision, Android launcher
├── ui/compare/             # Compose screen, ViewModel, dialogs
├── ui/theme/               # Material 3 theme
└── di/AppContainer.kt      # Small manual DI
```

`RideProvider` is the seam for every integration: a new provider only needs an adapter that returns `Quoted`, `NoQuote`, `Unavailable` or `Failed`. The UI renders each of those states differently, and unavailable integrations are never shown as a price.

## Tests

JVM unit tests cover:

- trip validation (blank, short, identical, case/whitespace/`Singapore` suffix)
- fare comparison (lowest across providers, ties, expired quote exclusion, SGD-only, ride-type and fee caveats)
- provider catalog (exact package names, capabilities, store URLs)
- handoff planning (installed → app, missing → that provider's store, never another provider)
- Grab API client against a `MockWebServer` (token reuse, 401 refresh, 403/429 mapping, malformed JSON, empty/invalid estimates, six-decimal coordinates, proxy mode)
- ViewModel orchestration (per-provider statuses, isolated failures, handoff outcomes and failures, location, retry, swap, expiry refresh, debounced address suggestions)

```bash
./gradlew :app:testDebugUnitTest
```

Instrumented UI tests are not included. The app was additionally smoke-tested on an API 35 arm64
emulator: launch, autocomplete suggestions, empty/identical validation, compare auto-scroll, handoff
confirmation and failure dialogs, the one-shot location flow, and launching an installed dummy provider
app were exercised manually. That smoke test is not a substitute for a committed instrumentation suite.

## Known limitations

- **No live prices for Gojek, TADA or CDG Zig.** This is a provider-API limitation, not a missing screen. The app opens their apps so you can see the fare and finish the booking.
- **Grab live fares require partner credentials.** Without onboarding, Grab is reported unavailable. The Grab client was written against the published contract, but could not be exercised against a real partner account in this environment.
- **Address suggestions come from the device geocoder.** Results are Singapore-filtered and limited to a handful of matches. If the device has no geocoder or no match, the field says so and manual entry still works for handoff; Grab will report that it can't resolve the address. There is no map picker yet.
- **Fresh location on Android 8–10.** Those versions fall back to the last known fix (rejected if older than five minutes); Android 11+ requests a fresh single fix.
- **Handoff opens the provider's home screen.** We found no documented consumer deep link that pre-fills a full trip for any of the four providers, so the app does not invent one. (Public `grab://` and `gojek://` schemes are documented for payment/wallet redirects, not trip prefill.) The trip is shown before handoff so it can be re-entered.
- **No booking inside this app**, by design. Provider terms and safety rules require the booking to happen in the provider's own app.
- Fares are estimates: surge, tolls, booking fees and availability are decided by the provider.

## License

No license file exists in this repository. Add one before distributing the app.
