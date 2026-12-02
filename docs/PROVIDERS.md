# Provider integration research and status

_Last reviewed: 2 December 2026._

This document records what each provider actually supports for a third-party Android app, what this
repository implements, and why. The rule for the whole project is simple: **no private endpoints, no
scraping, no accessibility automation, no credential collection, and no invented prices.**

## Summary

| Provider | Documented third-party fare API? | What this app does | Handoff |
| --- | --- | --- | --- |
| Grab | **Yes** — Public Partner API (PPA), partner onboarding required | Calls a backend proxy (recommended) or `POST /transport/partner/v1/rides/estimate` directly when credentials are configured; otherwise shows “unavailable — partner API required” | Launcher intent for `com.grabtaxi.passenger`; Play Store fallback |
| Gojek | **No** | Shows “unavailable — no public fare API”, with a link to the integration explanation | Launcher intent for `com.gojek.app`; Play Store fallback |
| TADA | **No public docs** — APIs offered through a commercial tech-integrator partnership | Shows “unavailable — partner API only” | Launcher intent for `io.mvlchain.tada`; Play Store fallback |
| CDG Zig | **No** | Shows “unavailable — no public fare API” | Launcher intent for `com.codigo.comfort`; Play Store fallback |

We found no documented consumer deep link that accepts a pickup/destination and opens a pre-filled
booking flow for any of the four providers. Known `grab://` and `gojek://` schemes are documented for
payment/wallet redirects, not trip prefill. The app therefore never fabricates a `scheme://` URL; it
opens the provider's normal launcher activity and states that the trip may need to be entered there.

## Grab — implemented (requires partner credentials)

**Source:** Grab Developer Docs, *Public Partner API (PPA) Integration Guide*
<https://developer.grab.com/docs/transport-partner-api/>

Documented endpoints used:

| Purpose | Method and path | Notes |
| --- | --- | --- |
| Partner token | `POST /grabid/v1/oauth2/token` | `client_credentials`, `scope=transport.rides poi-partner poi.get_places`; token lifetime is 7 days by default |
| Fare estimate | `POST /transport/partner/v1/rides/estimate` | Returns available services with `fare.low_estimate` / `fare.high_estimate` and `currency.exponent` |

Documented production host: `https://partner-api.grab.com`. Staging: `https://partner-api.stg-myteksi.com`.
The Grab docs also show a gateway host (`partner-gateway.stg-myteksi.com`) in the sample; the
implementation uses the documented production host and allows overriding both URLs in
`local.properties`.

**Credential handling requirement.** Grab's GrabID documentation states that client IDs/secrets must be
used "strictly only in the backend" and that server-to-server calls must never be made from the
end-user's app. The production-safe option is therefore a backend proxy (implemented below). The
build-time direct-credential mode exists only for local prototyping and is not suitable for
distribution.

Documented request shape (two itineraries, pickup first), implemented in
[`GrabApiClient`](../app/src/main/java/sg/tehhanlin/ridecompare/data/providers/grab/GrabApiClient.kt):

```json
{
  "icon_size": "xxhdpi",
  "itineraries": [
    { "coordinates": { "latitude": 1.352100, "longitude": 103.819800 } },
    { "coordinates": { "latitude": 1.364400, "longitude": 103.991500 } }
  ]
}
```

The docs require 6–8 decimal places for coordinates, so the client formats them with exactly six
decimals.

Response mapping:

- `estimation_id` and `expires_at` are carried into the quote.
- `estimations[].service.name` becomes the ride type (e.g. `GrabCar`).
- `fare.low_estimate` / `fare.high_estimate` are **minor units**; the client applies
  `currency.exponent` (e.g. 1225 with exponent 2 → `S$12.25`).
- Only `SGD` quotes are eligible for the comparison (the app is Singapore-only).
- Empty `estimations` is treated as “no quote”, not an error, matching the documented contract.

Error handling:

- `401` → refresh the partner token once and retry, then report rejected credentials.
- `403` → treated as "not approved / forbidden action" (the docs only say the request "was not
  accepted, probably due to a forbidden action"), non-retryable.
- `5xx` and network I/O → retryable messages. `429` is not in the PPA Transport error table (Grab
  documents rate limiting for other products), so it is handled defensively as retryable.
- Malformed JSON → explicit “unexpected response” error.
- Credentials never appear in logs or messages.

### Proxy mode (recommended)

When `grab.proxyUrl` (or `GRAB_PROXY_URL`) is set, the app does not call Grab directly and does not
hold a secret. Contract:

```
POST {grab.proxyUrl}
Content-Type: application/json
Accept: application/json

<exact documented Grab Get Estimates request body>
```

The proxy authenticates the app, obtains/caches the Grab partner token, forwards the body to
`https://partner-api.grab.com/transport/partner/v1/rides/estimate` with
`Authorization: Bearer <token>`, and returns the documented Grab response body unchanged. The app
then parses it with the same `parseEstimate` code path as direct mode. Proxy HTTP errors are mapped to
"fare proxy" messages instead of "Grab credentials" messages.

The sample app deliberately sends **no** authentication header to the proxy. Do not expose an
unauthenticated proxy: protect it with app attestation, a short-lived app token issued by your own
backend, or another mechanism appropriate to your deployment.

**What is required to make Grab live:** a GrabTransport partner account (or a partner-backed proxy)
and either a deployed proxy URL or, for local development only, OAuth client credentials. See the
README for setup. Without either the adapter returns `Unavailable(partnerApiRequired = true)` and no
price is shown.

**Verification status:** both direct and proxy paths are covered by `MockWebServer` tests (token
caching, 401 refresh, 403/429 mapping, malformed JSON, empty/invalid estimates, six-decimal
coordinates, proxy without token). Neither path has been exercised against a live Grab partner
account in this environment, because no credentials/onboarding/proxy are available here.

## Gojek — unavailable

- Package: `com.gojek.app` (also confirmed by the Play Store listing and Exodus Privacy reports).
- As of the review date, no publicly documented fare-estimate API for third-party ride-hailing apps
  is published. Gojek's public developer integrations are oriented around payments and food
  delivery, not ride price estimates.
- The app therefore shows “Gojek doesn't publish a fare API for third-party apps” and opens Gojek.

## TADA — unavailable without a commercial partnership

- Package: `io.mvlchain.tada` (TADA is operated by MVL/TADA Mobility; the Play Store package and
  Exodus Privacy reports agree).
- TADA's partner page (<https://www.tada.global/partners>) markets APIs to “tech integrators” who
  want to “build on top of the MVL protocol”. It does not publish endpoint documentation, pricing,
  or self-serve credentials. Access is a commercial partnership, not an open API.
- The app therefore reports “partner API only” and opens TADA. A future adapter can be added behind
  `RideProvider` if a partnership and documentation become available.

## CDG Zig — unavailable

- Package: `com.codigo.comfort` (confirmed by the Play Store listing and Exodus Privacy reports).
- No publicly documented fare-estimate API for third-party apps was found.
- The app reports “no public fare API” and opens CDG Zig.

## Why the handoff uses launcher intents

The app opens each provider with
`PackageManager.getLaunchIntentForPackage(packageName)` and `startActivity`, falling back to a
`MAIN`/`LAUNCHER` activity query on OEM builds that return no launch intent. Store fallback tries the
Play Store package, then the `market://` URI, then the HTTPS listing. Advantages:

- it is a documented Android mechanism;
- it works with any version of the provider app;
- it cannot silently book, misrepresent a booking, or redirect to another provider;
- if the app is not installed, `market://details?id=…` (with an HTTPS Play Store fallback) is offered
  for that **same** provider.

A well-known URI scheme existing (`gojek://`, for example) is not enough: a scheme without a
documented trip-prefill contract is not a supported ride handoff. The app does not guess URI
parameters, because a failed or wrong deep link would be worse than an honest “enter the trip in the
app” message.

## Rejected approaches

These were intentionally **not** used:

- private or reverse-engineered endpoints from provider apps;
- screen scraping or WebView automation of provider pages;
- accessibility-service tap automation;
- collecting provider account credentials or session tokens;
- estimating prices from published fare cards and presenting them as provider quotes;
- placeholder/demo prices that could be mistaken for live fares.

## Adding a legitimate provider integration later

1. Obtain documented, authorised access and confirm the provider's terms allow a third-party fare
   quote.
2. Add an adapter implementing
   [`RideProvider`](../app/src/main/java/sg/tehhanlin/ridecompare/domain/Models.kt) that returns
   `ProviderResult.Quoted` / `NoQuote` / `Unavailable` / `Failed`.
3. Register it in [`AppContainer`](../app/src/main/java/sg/tehhanlin/ridecompare/di/AppContainer.kt)
   and update `ProviderCatalog`.
4. Add the provider's package to the `<queries>` block in `AndroidManifest.xml` so install detection
   works on Android 11+.
5. Map its currency exponent correctly and only compare SGD quotes.
6. Add `MockWebServer` tests for the response/error contract and ViewModel tests for the status.
7. Update this document with the source and verification status.

## Sources

- Grab Public Partner API integration guide: <https://developer.grab.com/docs/transport-partner-api/>
- Grab partner application/console: <https://developer.grab.com/>
- TADA partners: <https://www.tada.global/partners>
- CDG Zig Play Store listing: <https://play.google.com/store/apps/details?id=com.codigo.comfort>
- Gojek Play Store listing: <https://play.google.com/store/apps/details?id=com.gojek.app>
- TADA Play Store listing: <https://play.google.com/store/apps/details?id=io.mvlchain.tada>
- Grab Play Store listing: <https://play.google.com/store/apps/details?id=com.grabtaxi.passenger>
- Exodus Privacy package reports (package name corroboration):
  <https://reports.exodus-privacy.eu.org/en/reports/707997/> (TADA) and
  <https://reports.exodus-privacy.eu.org/en/reports/689944/> (Gojek)
