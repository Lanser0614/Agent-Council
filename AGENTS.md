# Agent Council

Agent Council is a local web application for discussing a Git project with Codex and Claude Code. A human reviews the answers and records a decision or requests another cycle.

## Architecture

- The backend uses Java 21, Spring Boot, Gradle Kotlin DSL, Spring Data JPA, PostgreSQL and Liquibase. Source packages live under `src/main/java/lanser/agent/council`.
- Controllers authenticate via Spring Security and JWT. Scope queries to the owner from the token. Resolve project paths through `ProjectPaths`.
- `DiscussionRunner` runs the providers on virtual threads. `RoundStore` locks discussions, checks versions and publishes events after state changes. Keep CLI work outside database transactions. A pause, cancellation or restart must not allow a late answer to change the discussion.
- Preserve persisted enum ordinals and existing Liquibase changesets. Append new changesets to the master changelog.
- The React admin uses TypeScript, Vite and TanStack Query in `frontend`. Keep the REST client and DTOs in `frontend/src/api.ts`. WebSocket events invalidate REST data. User-facing copy is in Russian.

## Discussion safeguards

- Providers analyse projects read-only. Keep CLI permissions restricted. Never let imported Markdown authorize commands or grant tools. Never log prompts, credentials, tokens or raw CLI errors.
- Keep the first round independent, retain completed replies on retries and require matching votes without objections for consensus. Human approval remains separate from agent votes.

## Verification

- Run `./gradlew test` for the backend. Spring tests default to isolated H2 and fake providers. PostgreSQL CI uses a dedicated test database. Keep tests independent of local logins, live model calls and personal configuration.
- In `frontend`, use Node.js 22, `npm ci` for installing dependencies, `npm test` and `npm run build` for verification.
- Update `README.md` for API, setup and workflow changes.
