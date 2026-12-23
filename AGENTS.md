# ANALO — Contributor and Coding Agent Instructions

## Mission and source of truth

ANALO is a family-friendly, local-first IPTV player: "Today's technology. Yesterday's simplicity." Build an original, accessible television experience that adapts to people.

Before implementation, read these documents in full:

1. [README.md](README.md) — project vision and status.
2. [Product Requirements Document](docs/PRD.md) — scope, priorities and acceptance criteria.
3. [Architecture](docs/ARCHITECTURE.md) — proposed stack, system boundaries and technical constraints.
4. [Design Guidelines](docs/DESIGN.md) — presentation modes, interaction and shared design tokens.
5. [Interaction Specification](docs/INTERACTION.md) — remote button mappings, input priority, focus restoration, gestures and interaction acceptance tests.
6. [Development Workflow](docs/DEVELOPMENT.md) — branches, CI, emulator and release checks.

Treat these as baseline requirements, not proof that a feature exists. Resolve contradictions with the owner; document significant deviations with rationale. User instructions take precedence. Never silently broaden product scope.

## Workflow and branches

- Start by inspecting repository status, branch, existing code, toolchain and relevant documents. Preserve unrelated work.
- For normal development, branch from up-to-date `develop` using `feature/<topic>`, `fix/<topic>`, or `docs/<topic>`. Avoid direct application-code commits to `main` or `develop`.
- Work in focused, reviewable changes. When appropriate, open a pull request into `develop`. Do not merge into `main`, publish releases, sign production packages, modify branch rules or choose a license without explicit owner authorization.
- Use `hotfix/<topic>` from `main` for urgent stable-release fixes, then propagate back to `develop` after approval. Never force-push shared branches or rewrite history without authorization.
- If the user asks only for a plan, provide one. If asked to implement, proceed to working code and tests rather than stopping at planning.
- Make source code, identifiers, comments, tests, PR descriptions, commit messages and documentation English. External-facing UI strings are localized resources, initially English and Spanish where feasible; do not hardcode interface strings.
- Keep instructions, diagrams and code synchronized with behavior; label unimplemented features as planned.

## Engineering principles

- Android TV first; Xiaomi TV Box is the target test device. Share the Android domain/data layer with future phone/tablet UI; Apple and Roku need platform-specific playback/UI.
- Validate installed, compatible stable Kotlin, Gradle, Compose, Media3, Room and related dependencies before pinning versions. Do not install unrelated tooling or pretend unavailable tools exist.
- Use modular local-first boundaries, repository interfaces, immutable UI state, coroutines/structured concurrency and explicit cancellation. Avoid premature abstraction, microservices, mandatory cloud or backend dependencies.
- Centralize authorization. Presentation mode does not grant privileges. Restricted profiles default to deny; check every content entry point and again before playback. Never bypass PIN, OS security or DRM.
- Preserve stable catalog identities, user overlays and progress through source refresh. Use transactional local persistence, isolated profile state, session-aware playback callbacks and five-second checkpoints with exit flush. Last committed position must not be erased by transient zero callbacks.
- Respect independent audio/subtitle preferences. A temporary override stays temporary unless explicitly saved. Playback capabilities and physical device support determine available tracks/formats.
- Never treat Android auto-start as guaranteed. Test boot and standby on actual hardware; gracefully restore when opened manually. No accessibility, launcher or overlay workaround without explicit authorization.
- Consume only authorized sources. No bundled commercial media, provider credentials, secret-bearing URLs, real household data or unlicensed artworks in fixtures or screenshots.
- Store secrets in platform-appropriate protected storage; sanitize diagnostics, never log tokens or passwords, and do not commit signing keys or secrets.

## UI implementation

- Read design guidelines before any UI change. Build original components using design tokens, Material/TV foundations where appropriate and platform-adaptive layouts.
- Implement the context-specific control mapping, input ownership, repeat handling and acceptance tests in `docs/INTERACTION.md`. Do not reinterpret basic analog arrow semantics or require long presses for essential actions.
- D-pad navigation is mandatory on TV, including focus restoration, predictable directional movement, visible focus and BACK behavior. Never require a mouse, number keys or long press for essential actions.
- Analog mode is full-screen content first; no persistent navigation overlays. Keep actions discoverable in a small secondary menu. Simplified mode shows curated options only; Complete mode reveals permitted advanced features.
- Implement accessible text/contrast, large touch targets, clear focus and localized content descriptions. Test English and Spanish at larger font scales.
- Design loading, empty, disabled, offline, error, retry and restricted-content states. Do not show private/restricted artwork or even metadata in placeholders.
- For each substantial screen, add Compose previews with synthetic data, and UI tests for relevant focus and states. Capture emulator screenshots for visual review when an emulator is available; label rendered mockups separately from actual builds.

## Verification / definition of done

1. Trace changes to PRD requirements; include acceptance criteria.
2. Implement minimal working code and relevant unit, integration or UI tests.
3. Run the available Gradle build, lint and tests; report exact commands/results. If emulator/SDK/accelerated virtualization is unavailable, state it explicitly and provide reproducible commands for physical or local tests.
4. Test failure paths, accessibility and authorization; ensure no regressions or leaked secrets.
5. Provide screenshots or screen recording for visual work when possible. Never claim actual runtime/device behavior from a static preview.
6. Document implementation changes and known limitations. Do not claim "production-ready" on untested physical platforms.
7. Summarize changed files, verification, outstanding risks and next step in the PR.

## Initial milestone

Follow the PRD's Android-first roadmap. Start with a runnable TV vertical slice: authorized synthetic/test playback, D-pad analog navigation, local profiles/authorization, independent audiovisual settings and robust checkpointing. Extend provider adapters, EPG, VOD and restricted content incrementally. Do not expose newly imported content to restricted profiles before default-deny enforcement is implemented.

The owner reviews release promotion to `main`. Current branch existence is not a substitute for actual CI or branch protection; do not assume those controls have been configured.

## Multiplatform

- Platform order (owner decision): **Android first, Roku second**, Apple later. Android TV, phone and tablet share the Android modules; Roku is a separate native implementation. Do not introduce a cross-platform UI framework.
- Share **specifications, contracts and fixtures**, never UI code. Native playback and native input on every platform. Kotlin does not run on Roku: its domain rules are re-implemented and proven with shared fixtures.
- Every platform follows the same [INTERACTION.md](docs/INTERACTION.md), [DESIGN.md](docs/DESIGN.md) and authorization rules (default-deny for restricted profiles, checked at every entry point and before playback). A platform adapts them to its remote and OS limits and reports conflicts; it never redefines them or claims a feature Android has not shipped.
- Read [docs/MULTIPLATFORM.md](docs/MULTIPLATFORM.md) before touching shared structure, and the platform document ([docs/ROKU.md](docs/ROKU.md)) before touching that platform.
- Portable contracts are reverse-documented from the Android code in MULTIPLATFORM.md section 4; when `shared/contracts` and `shared/fixtures` exist, they are the pointer for conformance tests. Android owns design tokens, strings and the logo mark; derive shared copies by export, never by hand.
- Do not scaffold empty platform folders. Use branches named `feature/<topic>` (for example `feature/roku-<topic>`), not nested platform prefixes.
