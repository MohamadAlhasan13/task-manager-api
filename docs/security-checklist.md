# Production security checklist

- **Team lead review, Phase 2:** "Implement rate limiting and strengthen production security before deployment."
- **Team lead review, Phase 3:** "Document the remaining Production Security concerns and address them before Deployment."

This page lists what the API already does, every security concern that is still open, and when each one gets fixed. The frontend's own list is in [task-manager-web/docs/security.md](https://github.com/MohamadAlhasan13/task-manager-web/blob/develop/docs/security.md).

**Rule:** nothing is deployed (Phase 6) until every item in [Before deployment](#2-before-deployment-phase-6) is ticked. The [accepted risks](#3-accepted-for-v1-revisit-later) are tracked, not forgotten.

Last updated: 2026-12-12.

## 1. Done in the code

| Area | What | Where |
|---|---|---|
| Authentication | Stateless JWT (HS256), 60-minute tokens, issuer checked, startup fails on a missing or short `JWT_SECRET` | `JwtConfig`, D-15 |
| Passwords | BCrypt; same 401 for unknown email and wrong password; dummy hash check against timing attacks | `AuthService` |
| Authorization | Every project, task and comment call checks membership and role in the service layer (404 → 409 → 403) | `ProjectAccess` |
| Lost updates | Every change to a task or project must send the `version` it last saw; a stale one gets 409, a missing one 400 | D-43, **D-44** |
| Rate limiting | 20 register/login and 300 other requests per client IP per minute; 429 with `Retry-After` | `RateLimitFilter`, D-41 |
| Client IP behind the proxy | Taken from the right of `X-Forwarded-For` (the address the proxy added), and only when the request comes from an internal proxy, so faking the header doesn't get around the rate limit | `application-prod.yml`, **D-46** |
| Security headers | CSP `default-src 'none'`, `Referrer-Policy: no-referrer`, `nosniff`, `X-Frame-Options: DENY`, `Cache-Control: no-store`, HSTS on HTTPS | `SecurityConfig`, D-42 |
| CORS | Only `FRONTEND_ORIGIN`; `*` refused at startup; only the methods and headers the frontend uses. Exposes `Retry-After`, `X-RateLimit-*` and `Location`; the rate limiter's 429 gets CORS headers for that origin only | `SecurityConfig`, `RateLimitFilter`, **D-45** |
| Errors | No stack traces or exception messages in responses; 500 says only "Unexpected error" | `GlobalExceptionHandler` |
| Configuration | `prod` takes every secret from required environment variables with no defaults | `application-prod.yml` |
| Database | Supabase Data API roles have no table access; RLS on with no policies; SSL required | V5, D-14, D-39 |
| Test isolation | Tests can't reach the production database | `TestDatabaseGuard`, D-40 |
| Dependencies | Dependabot opens weekly PRs for Maven and GitHub Actions updates | `.github/dependabot.yml` |
| CI | A one-off download failure no longer turns `develop` red (cached and retried Maven download) | `ci.yml` |

## 2. Before deployment (Phase 6)
These depend on the hosting platform and its settings, so they can't be done in the code. Each says how to check it once deployed.

| # | Concern | What to do | How to check |
|---|---|---|---|
| D1 | Tokens and passwords sent in clear text | Serve the API **only over HTTPS**; let the platform redirect HTTP to HTTPS | `curl -I http://<api>/api/health` redirects; the HTTPS response has `Strict-Transport-Security` |
| D2 | Rate limit counted on the proxy's IP, or a faked one | Confirm the platform's proxy connects from a private address, which is trusted by default. If not, set `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` to its address range (D-46) | Send 21 logins with a different made-up `X-Forwarded-For` each: the 21st gets 429 |
| D3 | Forged tokens with a known key | Generate a **new `JWT_SECRET`** (`openssl rand -base64 48`) and keep it only in the platform's secret store. Never reuse the development key | The deployed app starts (a short or missing secret stops it); a token from a local run is refused with 401 |
| D4 | Test data or test users in production | Use a **separate Supabase project** for test and production, with different passwords | Production's `users` table has no Postman or test accounts |
| D5 | The password used during development is known on this machine | **Reset the Supabase database password** used during development; remove the Postman test data | Old password no longer connects |
| D6 | Other sites calling the API with users' tokens | Set `FRONTEND_ORIGIN` to the deployed frontend's exact HTTPS address | A request with `Origin: https://example.com` gets no `Access-Control-Allow-Origin` |
| D7 | The app's database login can do anything (`postgres`) | Connect with a **dedicated database role** that owns only the app's tables | `DB_USERNAME` is not `postgres` |
| D8 | Known vulnerable dependencies | Turn on **Dependabot alerts, secret scanning and push protection** in both repositories' settings (owner only); fix high-severity findings | Settings > Code security shows them on; no open high alerts |
| D9 | One rate limit per instance | If more than one API instance runs, move rate limiting to a shared store (Redis) or the platform's limiter (D-41) | Platform shows 1 instance, or the shared limiter is configured |
| D10 | Password guessing spread over many IPs | Add a **per-account** login throttle (for example, slow down after 5 failed logins for one email in 15 minutes), because the current limit is per IP only | Test: 6 wrong passwords from 6 IPs for one email; the 6th is slowed or refused |
| D11 | Attacks nobody notices | Turn on the platform's logs and an alert for spikes of 401 and 429 responses; turn on Supabase backups (point-in-time recovery if the plan allows) | An alert fires in a test; a backup exists |
| D12 | Frontend hosted without security headers | Configure the frontend host's headers (CSP, HSTS, `nosniff`, `frame-ancestors`), as listed in the frontend's security notes | Header check on the deployed frontend |

## 3. Accepted for V1 (revisit later)
Known limits that are acceptable for the first version, with the reason. Each has a suggested fix for a later version.

| Concern | Why it's acceptable now | Later fix |
|---|---|---|
| **No token revocation:** logging out only drops the token in the browser; a stolen token keeps working until it expires | Tokens live 60 minutes and are kept in memory only (never in `localStorage`), which limits both the window and the ways to steal one | Short access tokens plus refresh tokens with a server-side revocation list |
| **Password policy** is length only (8–72 characters) | Meets the requirements; BCrypt slows offline guessing | Check new passwords against a breached-password list |
| **No email verification:** anyone can register any address | V1 has no email sending; an unverified account can only see projects someone added it to | Verification email before the first login |
| Rate limit counters reset when the API restarts | One instance; a restart takes longer than the one-minute window it would reset | Shared store (same as D9) |
| HS256 with one shared secret | One service signs and checks the tokens, so there is no one else to give a public key to | Asymmetric keys (RS256) if another service ever needs to check tokens |
