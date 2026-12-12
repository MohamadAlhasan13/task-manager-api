# Production security checklist

Team lead review (Phase 2): "Implement rate limiting and strengthen production security before deployment."
This list shows what the API already does and what must be done when it is deployed (Phase 6).

## Done in the code

| Area | What | Where |
|---|---|---|
| Authentication | Stateless JWT (HS256), 60-minute tokens, issuer checked, startup fails on a missing or short `JWT_SECRET` | `JwtConfig`, D-15 |
| Passwords | BCrypt; same 401 for unknown email and wrong password; dummy hash check against timing attacks | `AuthService` |
| Authorization | Every project, task and comment call checks membership and role in the service layer (404 → 409 → 403) | `ProjectAccess` |
| Rate limiting | 20 register/login and 300 other requests per client IP per minute; 429 with `Retry-After` | `RateLimitFilter`, D-41 |
| Security headers | CSP `default-src 'none'`, `Referrer-Policy: no-referrer`, `nosniff`, `X-Frame-Options: DENY`, `Cache-Control: no-store`, HSTS on HTTPS | `SecurityConfig`, D-42 |
| CORS | Only `FRONTEND_ORIGIN`; `*` refused at startup; only the methods and headers the frontend uses. Exposes `Retry-After`, `X-RateLimit-*` and `Location`; the rate limiter's 429 gets CORS headers for that origin only | `SecurityConfig`, `RateLimitFilter`, D-45 |
| Errors | No stack traces or exception messages in responses; 500 says only "Unexpected error" | `GlobalExceptionHandler` |
| Configuration | `prod` takes every secret from required environment variables with no defaults | `application-prod.yml` |
| Database | Supabase Data API roles have no table access; RLS on with no policies; SSL required | V5, D-14, D-39 |
| Test isolation | Tests can't reach the production database | `TestDatabaseGuard`, D-40 |

## To do at deployment (Phase 6)

- [ ] Serve the API **only over HTTPS** behind the platform's proxy (`server.forward-headers-strategy: framework` is already set, so HSTS and client IPs work behind it).
- [ ] Make sure the proxy **sets** `X-Forwarded-For` itself and doesn't pass on a client's value; otherwise clients could pick their own IP for the rate limiter.
- [ ] Generate a **new `JWT_SECRET`** for the deployed environment (`openssl rand -base64 48`) and keep it only in the platform's secret store.
- [ ] Use a **separate Supabase project** (or at least a separate database) for the test environment and for production, with different passwords.
- [ ] Reset the Supabase database password that was used during development, and remove the Postman test data.
- [ ] Set `FRONTEND_ORIGIN` to the deployed frontend's exact HTTPS address.
- [ ] If more than one API instance runs, move rate limiting to a shared store or the platform's limiter (D-41).
- [ ] Turn on GitHub's Dependabot alerts for both repositories and fix high-severity findings.
- [ ] Optional: connect with a dedicated database role that owns only the app's tables instead of `postgres`.
