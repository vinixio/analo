# ANALO — Interface Design Guidelines

| Field | Value |
| --- | --- |
| Version | 0.1 |
| Status | Proposed design baseline; refine through usability testing |
| Date | 2026-12-18 |
| Design intent | Minimal, analog-inspired, contemporary and adaptable |

## 1. Design philosophy

"Today's technology. Yesterday's simplicity."

ANALO is not a catalog-first app. It is a personal television experience with more capability only when the viewer wants it. Simplicity is behavioral, not just decorative; the most common action should have the fewest steps.

- Content occupies the screen, not chrome.
- Reveal controls progressively; never force a viewer through dense menus.
- Keep navigation predictable. Avoid rearranging established channels after source updates.
- Respect independent profiles and device settings. Presentation density is a preference, not an access privilege.
- Use original design and assets; familiar conventions are fine, exact copies of existing IPTV interfaces are not.
- Avoid gratuitous gradients, glowing ornaments, badges, carousels, numbering, labels and animations that do not communicate actionable information.

## 2. Visual identity (proposal, not final brand)

The wordmark is "analo." in a simple, slightly rounded lowercase sans serif, paired with an optional abstract dial/TV symbol. Avoid faux CRT scan lines, heavy skeuomorphism and stylized retro text that compromises readability. The splash/launch screen should be short and optional when restoring a session.

Default theme: warm charcoal, soft off-white type and a restrained sage accent. A light theme may be optional for mobile; dark first for TV. These exact tokens are proposed, not final brand approval.

| Semantic token | Dark value | Use |
| --- | --- | --- |
| background | #111512 | App background |
| surface | #1B211D | Panels and sheets |
| surfaceElevated | #26312A | Elevated controls |
| textPrimary | #F1F3EE | Titles, channel labels |
| textSecondary | #BAC5BB | Metadata, descriptions |
| textMuted | #9AA79E | Low-priority labels (validate contrast) |
| accent | #B8CDA8 | Primary action, focus, progress |
| onAccent | #172219 | Text on accent |
| outline | #49584E | Nonessential borders and separators |
| focusRing | #D8EBC8 | Visible TV focus |
| success | #A6DBB0 | Successful state |
| warning | #F2C57C | Recoverable issue |
| error | #FFB4AB | Failed action; pair with icon/text |

Derive semantic light tokens later. Never use the outline token as the only UI indicator of focus or validation. Verify contrast against actual backgrounds, including video. Aim for WCAG AA (4.5:1 body text, 3:1 large text and interactive visual boundaries); confirm accessibility on real displays.

### Typography and spacing

- Use native/system sans-serif typography initially (Roboto on Android); reserve brand font for logo if licensed.
- Proposed TV text scale: display 36–42sp, screen title 28–32sp, section title 22–26sp, body 18–22sp, metadata 14–16sp. No tiny text for essential information.
- Proposed mobile scale: screen title 24–28sp, body 16sp, metadata 12–14sp; support OS font scaling without clipping.
- Spacing rhythm: 4/8/12/16/24/32/48dp. TV screen padding start at 32–48dp depending on safe area, touch 16–24dp; verify overscan and actual layout size. Use responsive constraints rather than fixed pixel dimensions.
- Cards and overlays: restrained 8–16dp corner radii; consistent alignment. Use a 2–3dp high-contrast outline plus restrained scale (up to 1.04x) to distinguish focused TV cards. Focus must not rely on scale/color alone or be confused with selection.
- Artwork should serve discovery, not fill screens unnecessarily. Use 2:3 portrait movie posters and 16:9 landscape program art only where appropriate. Plain placeholders when unavailable; no real titles/artwork in demo fixtures without rights.

## 3. Presentation modes

### Analog Mode (primary product differentiator)

Full-screen live video. No persistent header, rail, catalog menu, advertising or floating navigation. The temporary overlay conveys channel, category and optionally current program; choose concise metadata. Suggested overlay auto-dismiss: 3 seconds, configurable; pressing OK toggles it. During overlay display, video remains visible. Text needs a solid or sufficiently opaque scrim over video.

```text
+-------------------------------------------------------------+
|                                                             |
|                       LIVE VIDEO                            |
|                                                             |
|                                             +-------------+ |
|                                             |  CB  07     | |
|                                             |  News       | |
|                                             |  Evening    | |
|                                             +-------------+ |
+-------------------------------------------------------------+
```

Overlay is illustrative; final placement and size are adjustable. Show category on left/right category changes and channel on up/down; avoid requiring an extra OK to tune. Retain last authorized channel per category, skip empty/denied categories, provide wraparound option. No persistent UI when idle. BACK opens a compact menu: Live, Movies, Series, Guide, Profiles (authorized), Settings (authorized). Long OK can open channel actions, but a regular reachable menu alternative is mandatory.

### Simplified Mode

A short list of curated destinations and, if non-empty, a Continue Watching shelf. Keep primary destinations obvious: Live TV, Movies, Series, Guide. Avoid full-catalog discovery shelves by default. Show only profile-visible categories and favorites. Keep administration behind a protected and deliberate entry.

### Complete Mode

Provide a clear sidebar/header navigation, permitted catalog views, search, advanced filters, channel editor and settings. Dense screens are opt-in, not default. Preserve context and focus when returning to content details or TV. Prefer list/grid toggles and progressive filters rather than filling the home screen with every category.

## 4. Input and navigation

| Context | Up/down | Left/right | OK / primary | Back |
| --- | --- | --- | --- | --- |
| Analog live | Previous/next channel | Previous/next category | Toggle info | Compact menu |
| Catalog / shelves | Move among rows or lists | Move within row | Open selected item | Previous screen and focus |
| Full player VOD, controls hidden | Reveal controls where appropriate | Reveal/seek only with clear feedback | Play/pause or controls | Close controls, then previous screen |
| Modal/PIN | Move logical focus | Move logical focus | Confirm/select | Dismiss safely, never bypass |
| Settings | Navigate items | Adjust when indicated | Select/save | Return, prompt if unsaved changes |

On TV every essential action has a D-pad path. Restore focus on return and preserve focus during catalog refresh; if an item disappears, move to nearest authorized item. Prevent focus from leaving a modal unexpectedly. Distinguish focused from selected/playing; ensure focused item is fully visible and not clipped. Never hijack BACK to silently exit/advance privileged screens. Test repeated key presses and rapid zapping.

On touch devices use tap/swipe, responsive portrait/landscape layouts and drag-to-reorder with buttons as an accessible alternative. Target at least 48dp touch targets with sufficient spacing. Use a persistent bottom navigation only where it helps. Do not transpose a TV grid directly to a small phone; select adaptive columns based on available width.

## 5. Screen specifications

| Screen | Essential visible content | Behavior |
| --- | --- | --- |
| Startup | Minimal brand only while loading | Resume last approved channel; do not reveal protected content before auth |
| Profile selector | Profile avatar/name; lock indicator only when relevant | Clear focus, PIN when protected; use safe default |
| Analog live | Video and optional transient info | Arrow mapping above; no permanent rails |
| Simplified home | Curated destinations, continue watching, favorites if present | Direct start and predictable navigation |
| Complete home | Permitted sections and search | Context and focus restoration |
| Live catalog | Category list, channel name/logo and now/next when available | Preview optional; no autoplay of unauthorized item |
| Guide | Time scale, channel rows, programs and current-time marker | Horizontal time, vertical channel; readable local times |
| Movies/series | Poster and title; relevant metadata only | Filter and search; single series entry in recents |
| Title detail | Title, description, progress, resume/play and start over | Resume primary when valid; explicit reset |
| VOD player | Video, time, seek bar, play/pause, tracks via secondary menu | Restore exact authorized state; optional autoplay next |
| Channel/category editor | Lists, selected item, order, hide, rename, membership | Drag or move up/down; undo where safe; explicit delete |
| Profile settings | Mode, sound/subtitles, accessibility, startup | Per-profile vs per-device scope clearly labeled |
| Parental admin | Policy summary, allowed items, review queue, locks | Reauthenticate edits; never disclose restricted metadata to child |
| Source settings | Source name/status, add/edit/test/refresh | Redact tokens; distinguish failures from empty data |

## 6. Audiovisual and progress patterns

Show a simple progress bar under partially watched titles, plus "Resume from 01:48:00" in details. Provide Start over, Mark watched, and Remove from Continue Watching as secondary actions, not hidden accidental resets. Do not imply resume works for non-seekable content; explain limitation briefly. Movies and episodes use individual state; series shelf groups to the next/current episode.

Audio/subtitles settings choices distinguish inherited profile preference from "Only for this playback" and explicit "Save as profile preference". A track unavailable fallback is explained once without changing the stored preference. For subtitles-off users never show controls repeatedly or silently change another profile. Burned-in captions cannot be hidden.

## 7. Security and state design

Restricted items are absent from discovery surfaces, search, thumbnails, counts, suggestions and progress rows. A denied deep link displays generic "This content is unavailable in this profile" without title/artwork. Never reveal blocked titles while a PIN dialog is displayed. Use PIN entry with masked digits and nonrevealing errors, rate-limited attempts and a clear cancel route. Adult profiles, restrictions and source changes require authorization as defined in PRD.

Design each screen for loading, empty, offline/cached, network error, retry, denied access, expired auth, focused, selected and disabled states. Loading uses quiet placeholders; errors use short human-readable copy plus an available recovery action. Avoid auto-retry loops, toast-only errors that disappear before being read and skeletons exposing restricted metadata.

## 8. Motion, accessibility and localization

- Default animation short and subtle (roughly 120–200 ms), honor reduced motion where possible. Never delay playback for an animation.
- Keep focus contrast high, no flashing effects, no color-only status indicators. Labels/descriptions for accessible controls and meaningful icons; support TalkBack as practical per platform.
- Test English/Spanish with expanded strings and system font scale; use placeholders and pluralization resources, locale-aware dates and time. No hardcoded UI strings.
- Target stable UI after focus changes, a usable guide from viewing distance and no clipped headings at larger font settings. Test using TV remote from sofa distance, not only desktop screenshots.

## 9. Preview and validation requirements

Every major composable should include isolated previews with synthetic deterministic state for TV dimensions, phone and tablet where applicable. Include both English/Spanish, normal and large text, focused and error states, with a light theme preview where implemented.

Suggested review matrix: TV 16:9 (1080p and 4K output profiles; layout in dp), phone portrait/landscape, tablet landscape and portrait. Capture actual emulator/runtime screenshots and list target/branch/commit; static previews are not proof of D-pad behavior or playback. Verify focused items, overlays with bright/dark content, contrast, clipping, modal/back behavior and restricted state. Use a small fixture of imaginary channels and titles with generated/licensed artwork or placeholders.

Usability acceptance: a person unfamiliar with ANALO can turn on the TV, reach an authorized channel, move between curated categories and leave/return without navigating the complete catalog. A parent can configure safe content without exposing it to a restricted profile. Iterate with actual household feedback; no usability claims before testing.

## 10. Open design decisions

- Final logo, brand clearance and typography.
- Validate token palette, focus treatment, overlay size/placement and timing on Xiaomi.
- Decide initial mode and light-theme priority, exact navigation for movies/series in analog mode, and accessibility variations.
- Validate phone/tablet patterns before finalizing layout breakpoints.

This is a starting guide, not a locked brand specification. Propose and document changes through review. See [PRD](PRD.md), [Architecture](ARCHITECTURE.md), and [Development Workflow](DEVELOPMENT.md).
