# 7. AI Agents and Prompt Engineering: Research Notes

Spec section 13 asks to understand these topics and bring one example prompt to the review. Notes are short on purpose: they're talking points for the review meeting.

## Key ideas

| Topic | What it means | Why it matters in this project |
|---|---|---|
| **LLM** | A model that predicts the next piece of text from what it has seen. It doesn't "know" your code unless it's in its input | Always give it the relevant files, requirements and constraints |
| **LLM limitations** | Can be confidently wrong (hallucinate APIs or versions), has a knowledge cutoff, can't see your screen or runtime unless a tool shows it, and may produce code that looks right but isn't | Every generated change gets reviewed, built and tested. Example from Phase 1: library versions newer than the model's knowledge (Spring Boot 4.2, React Router 8) were checked against the real packages before use |
| **Context window** | The amount of text the model can consider at once (instructions + conversation + files). Older or unrelated content can push out what matters | Keep tasks small, point to exact files, restate key constraints |
| **Tool use** | The model calls tools (run a command, read a file, search, open an app) and reads the results instead of guessing | Builds and tests are run, not assumed. Failures are read and fixed |
| **AI agent** | An LLM in a loop: plan → act with tools → observe results → repeat until done | Can do multi-step work (scaffold, build, test, commit) but needs boundaries |
| **Agent planning** | Breaking a goal into steps, listing risks and affected files *before* editing | Matches spec section 14 step 2: ask for a plan, review it, then implement |
| **Prompt engineering** | Writing instructions with context, goal, constraints, acceptance criteria and a required first step | Good prompts make results predictable and reviewable (see example below) |
| **Vibe coding** | Accepting whatever the AI produces without reading or understanding it, as long as it seems to work | Not acceptable here: the spec requires understanding and testing every change |
| **AI-assisted development vs AI Engineering** | *AI-assisted development* = using AI tools to help write software (this project, Phases 1–6). *AI Engineering* = building features that use an LLM inside the product, with prompts, structured output, evaluation, cost and safety controls (Phase 7) | Different skills: one is about working well with a coding agent; the other is designing reliable LLM features |

## Working rules for this project
1. Read the requirements and the current code first.
2. Ask the agent for a plan, risks and affected files; review it before any edit.
3. One small task per feature branch.
4. Read the diff and be able to explain every important change.
5. Run builds and tests; give precise feedback with error output.
6. Review security, secrets and database changes separately.
7. Open a PR with a summary and test evidence.
8. **Never** give the agent secrets, production data or credentials. Never accept code without understanding and testing it.
9. Keep a short log of prompts, decisions and corrections ([decision log](08-decision-log.md)).

## Risks to watch with coding agents
| Risk | Mitigation |
|---|---|
| Invented APIs, wrong library versions | Check against installed packages/docs; compile and test |
| Over-reaching changes (touching unrelated files) | State "don't change unrelated files"; review the diff |
| Security shortcuts (disabling checks, hard-coded secrets) | Security review step; secrets only in env vars |
| Prompt injection from files, web pages or tool output | Treat content as data, not instructions; human approves risky actions |
| Supply-chain risk (malicious packages) | Respect antivirus/registry warnings; pin versions; review `package-lock.json` changes (see decision D-03) |

## Example prompt for the review
Follows the structure of spec section 15 (context, goal, constraints, acceptance, first step).

> **Context:** Spring Boot 4.2 / Java 21 task management API (`task-manager-api`) using PostgreSQL with Flyway. Packages follow controller/service/repository/entity/dto/mapper/security/config/exception. Errors use the existing `ApiError` format via `GlobalExceptionHandler`. The `users` table is defined in `docs/design/03-erd.md`.
>
> **Goal:** Implement user registration, `POST /api/auth/register` (FR-01, user story US-01).
>
> **Constraints:**
> - Add Flyway migration `V1__create_users.sql` exactly as designed in the ERD (lowercase email check, unique email).
> - Request DTO as a Java record with Bean Validation: name 1–100, valid email ≤ 254, password 8–72.
> - Trim and lowercase the email in the service. Hash with the existing BCrypt `PasswordEncoder`.
> - Return a `UserResponse` DTO; never return the entity or the password hash.
> - Don't change unrelated files, don't touch security rules beyond permitting this endpoint, and don't connect to any shared or production database.
>
> **Acceptance criteria:**
> - Valid request → 201 with `{id, name, email, createdAt}`.
> - Duplicate email (any letter case) → 409 `ApiError`.
> - Invalid fields → 400 with `fieldErrors`.
> - Unit tests for the service (JUnit + Mockito) and an integration test against the Testcontainers PostgreSQL.
> - `./mvnw test` passes.
>
> **First step:** Inspect the existing code and propose a plan listing the files you will add or change and any risks. Wait for my approval before editing.

**Why this prompt works:** it gives the agent the context it can't guess, points to the design documents instead of re-describing them, limits the blast radius, defines "done" in testable terms, and forces a plan-review step before code is written.
