# ANALO — Interface Design Guidelines

| Field | Value |
| --- | --- |
| Version | 0.3 |
| Status | Owner-approved visual direction; implementation and device validation pending |
| Date | 2026-12-18 |
| Design intent | Midnight & Ivory; Immersive Glass + Cinema Editorial + auteur-inspired editorial typography |

## 1. Design philosophy

"Today's technology. Yesterday's simplicity."

ANALO is not a catalog-first app. It is a personal television experience with more capability only when the viewer wants it. Simplicity is behavioral, not just decorative; the most common action should have the fewest steps.

- Content occupies the screen, not chrome.
- Reveal controls progressively; never force a viewer through dense menus.
- Keep navigation predictable. Avoid rearranging established channels after source updates.
- Respect independent profiles and device settings. Presentation density is a preference, not an access privilege.
- Use original design and assets; familiar conventions are fine, exact copies of existing IPTV interfaces are not.
- Avoid gratuitous gradients, glowing ornaments, badges, carousels, numbering, labels and animations that do not communicate actionable information.

## 2. Visual identity — Midnight + Ivory

The owner originally selected the hybrid Cinema Editorial / Immersive Glass direction (design laboratory Option 2), then approved the more refined auteur-inspired Editorial direction (Option 3). Option 3 is now the visual implementation baseline, extending rather than replacing Option 2's screen-specific treatment, navigation rules, contrast and neutral wallpaper. Option 2 remains a previous design reference, not a required second theme. The final wordmark, font selection and brand clearance remain open. Use the wordmark "analo." (lowercase, with a trailing period) in warm Ivory in a simple, slightly rounded sans serif, with an optional abstract dial/TV symbol. The experience should feel contemporary without requiring new habits. Avoid faux CRT scan lines and decorative retro typography. Keep the splash short and optional during session restoration.

### Semantic palette (dark TV default)

| Semantic token | Value | Use |
| --- | --- | --- |
| background | #0B111B | Midnight wallpaper base |
| backgroundGlowPrimary | #202E49 | Subtle upper-left cool-blue gradient |
| backgroundGlowSecondary | #182535 | Subtle lower-right blue-gray gradient |
| surface | #0E1117 | Neutral overlay tint and opaque fallback |
| surfaceElevated | #202837 | Raised opaque controls |
| textPrimary | #F5F1E7 | Ivory titles, actionable labels, channel names |
| textSecondary | #B9C3CD | Secondary details and descriptions |
| textMuted | #A4AFBC | Nonessential metadata only; validate contrast |
| accent | #F5F1E7 | Ivory primary action, selection and progress |
| onAccent | #17202D | Dark foreground ONLY on light accent fills |
| outline | #48566A | Nonessential borders and separators |
| focusRing | #F5F1E7 | High-contrast remote focus outline |
| progress | #E5383B | Watched-progress lines on posters, episode stills and detail pages |
| success | #A6DBB0 | Successful state |
| warning | #F2C57C | Recoverable issue |
| error | #FFB4AB | Failure; pair with icon/text |

Text and accent are separate semantic roles even when their default hex values match. Accent customization must never recolor primary labels or headings. Explicitly assign foreground colors to all typography and controls; do not inherit a light-theme black heading on the dark UI. For a custom accent, derive an accessible onAccent color and test focus separately. Dark text is intended on Ivory-filled controls, never on dark backgrounds.

Midnight is the approved default wallpaper for general navigation. Use two restrained, static radial gradients: primary glow at approximately 14% x, 0% y, fading to transparent by 66%; secondary glow at 100% x, 85% y, fading by 70%, over the base. A subtle dark scrim may reduce brightness in the lower/right areas. It must remain neutral and unobtrusive. No full-screen film stills, random posters, busy textures, or animated backgrounds in general navigation. A contained hero banner in Movies/Series may display artwork of its own featured, authorized title; Midnight remains the surrounding wallpaper. Other explored wallpapers (Obsidian, Warm Graphite, Matte Black) are alternatives only; user-facing theme customization is optional and not an MVP dependency. Light theme may be explored on mobile later.

### Hybrid visual language — Auteur Editorial

**Cinema Editorial:** full-bleed actual playback, minimal typographic hierarchy, subtle dark side/bottom scrims and a small amount of essential metadata. Use for the analog channel-change overlay and paused movie/episode player. Keep playback visible, avoid permanent panels, and remove every overlay when the viewer returns to idle live viewing or resumes playback. Pause: show title, elapsed/total time, seek progress, resume/play and secondary audio/subtitle actions; no competing recommendations. Channel change: show a prominent channel number/name, category and current program if available; transient rather than permanent.

**Immersive Glass:** use layered, subtly translucent dark overlays for browsing/settings. Initial overlay tint #0E1117 at 68% opacity, fine low-emphasis light border (around 13% white), and restrained blur (prototype 12 px; adapt to native density and capability). Use solid tinted fallback or increase opacity whenever blur is unsupported, slow, or compromises contrast. Do not require real-time video blur or expensive graphics on low-powered TV hardware. Maintain the same hierarchy in the fallback. Translucency is a visual treatment, not a new navigation or authorization mode.

**Auteur-inspired editorial refinement:** add carefully selected serif display titles, ample negative space, a restrained floating dark-glass navigation bar, and original cinematic imagery. Use warm Ivory for the wordmark, primary typography, line icons and primary actions; use the existing secondary color for metadata. This is a distinct ANALO visual language, not a recreation of another streaming service. Keep the analog experience unchanged and never use decorative editorial treatment to make everyday tasks harder. Use a contained editorial content feature in Movies/Series, rather than a full-screen discovery backdrop.

### Background policy

- General home, catalogs, guide, profiles, parental administration, editing, settings, and tablet navigation: the ANALO dark-blue wallpaper (`analo_background`, provided by the owner) over the Midnight base color, with artwork confined to relevant cards, a contained preview or a Movies/Series editorial hero tied to its featured authorized title. Never use a hero as the wallpaper of unrelated screens.
- When a quick menu opens over actual authorized playback, retain that current frame/video beneath a readability scrim and glass menu. If no content is playing, use Midnight.
- A selected title detail/Continue Movie view can use artwork belonging only to that authorized title, with a strong readability scrim and primary resume action. If art is missing or not authorized, use Midnight.
- Full playback and the analog channel-change overlay show actual authorized current video, not a decorative film background. Never show the previous profile's frame/art when switching profiles or authenticating. Loading/denied states remain neutral.

### Screen-specific visual direction

| Screen/state | Approved treatment | Implementation intent |
| --- | --- | --- |
| Analog live, idle | Content only | Full-screen video; no persistent chrome |
| Analog channel change | Cinema Editorial | Brief lower-screen channel number, name, category and now; dark scrim over actual video |
| Movie/episode paused | Cinema Editorial | Full-bleed video, prominent title, seek bar and essential playback actions |
| Quick menu | Immersive Glass | Compact overlay of curated destinations and profile switch where authorized |
| Simplified home | Immersive Glass + Midnight, restrained editorial typography | Clear Ivory heading, few primary destinations, prominent Continue Watching with recent cards; no hero banner or wallpaper |
| Complete live TV | Immersive Glass + Midnight | Categories, channel list and contained authorized program preview; now/next |
| Program guide | Immersive Glass + Midnight | Legible time grid, focused program, current-time marker |
| Movies and series | Auteur Editorial + Immersive Glass + Midnight | Floating navigation, contained contextual hero, panoramic Curated Selection, prominent Continue Watching; no decorative full-screen backdrop |
| Continue movie / title detail | Immersive Glass + editorial display typography | Contextual title artwork if available, scrim, primary Resume and secondary Start over |
| Profiles | Immersive Glass + Midnight | Large readable avatar/name, clear focused profile and relevant lock |
| Parental controls | Immersive Glass + Midnight | Calm clear allowlist and protected settings; no blocked art |
| Organize channels | Immersive Glass + Midnight | Category/channel lists, focus, explicit reorder/edit actions |
| Tablet | Immersive Glass + Midnight | Adaptive touch navigation; optional contained mini-player when authorized |
| Other settings, source management and neutral states | Immersive Glass + Midnight | Consistent design system, readable fields, clear feedback |

### Editorial Movies & Series discovery layout

The approved Option 3 prototype is a flat, frontal 16:9 TV composition, also adaptable to landscape tablet and larger displays. Use three clear regions in this order; D-pad focus follows the same hierarchy.

1. **Floating navigation:** a compact rounded smoked-glass header within the TV safe area; wordmark `analo.` at left, restrained links in the center and a thin-line search icon at right. The prototype labels are **Explore / Collections / My Archive** (Spanish: **Explorar / Colecciones / Mi Archivo**). Explore opens the authorized catalog, Collections groups existing categories/favorites or authorized curated groups, and My Archive provides Continue Watching, favorites and permitted history. Search is accessible by ordinary D-pad focus and has a localized accessible label. These labels are information architecture for the existing features, not a requirement for a new cloud archive, content recommendation service or standalone streaming subscription. Preserve Movies and Series as separately reachable filtered destinations from the quick menu and Simplified Home.
2. **Contained editorial hero:** a single dominant feature card with subtle rounding and a restrained border. It uses an authorized featured title's atmospheric cinematic still, soft film-like color grading and enough dark negative space for text. Overlay an Ivory serif title, short relevant metadata and one Ivory **Play** (Spanish: **Reproducir**) button with Midnight or other verified dark onAccent text. If the hero title already has valid progress, the primary action becomes Resume rather than resetting progress. Use a dark directional scrim to maintain contrast. Prefer deterministic local selection from authorized catalog data; no mandatory editorial service, carousel auto-rotation or autoplay. Omit the hero when no suitable title is authorized; show Continue Watching and safe catalog navigation instead. The featured title in the prototype is fictional; actual imagery must correspond to the displayed title and come from authorized artwork or original/licensed assets.
3. **Editorial shelf:** heading **Curated Selection** (Spanish: **Selección Curada**) in Ivory, generous spacing and a horizontal row of three to five visible panoramic artwork cards, each with a clear title, focus ring and subtle rounded corners. The count adapts to viewport and font scale. Where unfinished content exists, keep a prominent labeled **Continue Watching** entry visible near the top or alongside the curated shelf, with direct access to a recent-items shelf; users must not have to scroll past discovery to resume. In My Archive, show the per-profile recent progress shelf first. Curated titles must come from the permitted catalog; if no manual curated group exists, use a clearly labeled authorized local category/selection instead. No fabricated or restricted titles.

A visual wireframe (illustrative, not exact pixel geometry):

```text
+-------------------------------------------------------------+
|   analo.          Explore   Collections   My Archive    [Q] |
|                                                             |
|   +-----------------------------------------------------+   |
|   | Featured title               atmospheric still      |   |
|   | A large serif title          belonging to this title|   |
|   | Relevant metadata                                   |   |
|   | [ Play / Resume ]                                   |   |
|   +-----------------------------------------------------+   |
|   Curated Selection                        Continue Watching|
|   [ landscape ]   [ landscape ]   [ landscape ]   [ land ] |
|      Title            Title           Title          Title   |
+-------------------------------------------------------------+
```

The neutral background, layout and primary Ivory roles remain consistent on other screens. Apply editorial serif headings selectively to Simplified Home, title detail, profile selection and the paused player; use functional sans-serif wherever speed and clarity matter. Do not add floating navigation or hero banners to idle analog viewing, channel-change overlays, the quick menu, PIN prompts, parental controls, guide or settings. For tablet portrait and smaller screens, reorganize the content into adaptive touch layouts rather than squeezing the TV composition.

### Contrast is a release requirement

The prototype review identified a black heading on Simplified Home and weak emphasis for "Continue Watching" in Movies and Series. Do not reproduce these mistakes. Render the Simplified Home heading and all Continue Watching headings with explicit textPrimary (Ivory), full opacity, semibold/bold weight and section-title sizing; visually distinguish them from metadata. Continue Watching belongs near the top whenever authorized unfinished items exist, ordered by most recent activity. It must be easy to locate from sofa distance.

Target WCAG AA: at least 4.5:1 for ordinary text (including actionable labels), 3:1 for large text and relevant non-text boundaries; prefer more contrast for essential TV labels. Validate composited colors against the brightest underlying wallpaper/video, glass opacity, focused/selected states, and every supported accent. Increase scrim/opacity as needed. Never use outline alone as the only focus cue. Test actual device viewing distance and large fonts.

### Typography and spacing

- Use a two-family typography system: a modern, elegant serif with substantial readable strokes for principal screen headings, featured title and selected editorial section headings; a clean system sans-serif (Roboto on Android) for navigation, buttons, channel numbers, EPG, metadata, settings, PIN entry and dense functional content. The prototype used Georgia as a serif reference; select a licensed/bundled equivalent with Spanish accents, suitable numerals, consistent metrics and accessible weights on Android. Fall back to a readable platform serif or sans-serif where necessary; avoid thin hairlines and all-caps functional text.
- Editorial hierarchy does not reduce functional contrast: Continue Watching is a high-priority section heading or clearly actionable labeled destination in full-opacity Ivory and readable weight; do not style it as muted metadata. Use sans-serif for it if a serif is not sufficiently legible at TV distance. Keep title sizes/weights independent of the chosen accent.
- Proposed TV text scale: display 36–42sp, screen title 28–32sp, section title 22–26sp, body 18–22sp, metadata 14–16sp. No tiny text for essential information.
- Proposed mobile scale: screen title 24–28sp, body 16sp, metadata 12–14sp; support OS font scaling without clipping.
- Spacing rhythm: 4/8/12/16/24/32/48dp. TV screen padding start at 32–48dp depending on safe area, touch 16–24dp; verify overscan and actual layout size. Use responsive constraints rather than fixed pixel dimensions.
- Cards and overlays: restrained 8–16dp corner radii; consistent alignment. Use a 2–3dp high-contrast outline plus restrained scale (up to 1.04x) to distinguish focused TV cards. Focus must not rely on scale/color alone or be confused with selection.
- Artwork should serve discovery, not fill screens unnecessarily. Use 2:3 portrait movie posters for dense catalog grids; use 16:9 to approximately 2.2:1 panoramic thumbnails for curated editorial shelves and landscape program art. Crop intentionally (no stretched images or overlaid text baked into generated art). Use quiet placeholders when unavailable; no real titles/artwork in demo fixtures without rights.

## 3. Presentation modes

### Analog Mode (primary product differentiator)

Full-screen live video. No persistent header, rail, catalog menu, advertising or floating navigation. The temporary Cinema Editorial overlay conveys channel, category and optionally current program; choose concise metadata. Suggested overlay auto-dismiss: 3 seconds, configurable; pressing OK toggles it. During overlay display, video remains visible. Text needs a solid or sufficiently opaque scrim over video.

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

Overlay is illustrative; the approved Cinema Editorial treatment is a compact lower-screen typographic overlay, not a permanently boxed panel. Fine-tune placement and size on the target TV. Show category on left/right category changes and channel on up/down; avoid requiring an extra OK to tune. Retain last authorized channel per category, skip empty/denied categories, provide wraparound option. No persistent UI when idle. BACK opens a compact menu: Live, Movies, Series, Guide, Profiles (authorized), Settings (authorized). Long OK can open channel actions, but a regular reachable menu alternative is mandatory.

### Simplified Mode

A short list of curated destinations on the Midnight wallpaper and, if non-empty, a prominent Ivory Continue Watching shelf (full opacity, large and semibold/bold). Keep primary destinations obvious: Live TV, Movies, Series, Guide. Avoid full-catalog discovery shelves by default. Show only profile-visible categories and favorites. Keep administration behind a protected and deliberate entry.

### Complete Mode

Provide a clear sidebar/header navigation, permitted catalog views, search, advanced filters, channel editor and settings. Dense screens are opt-in, not default. Preserve context and focus when returning to content details or TV. Prefer list/grid toggles and progressive filters rather than filling the home screen with every category.

## 4. Input and navigation

See [Interaction and Remote Control Specification](INTERACTION.md) for detailed button semantics, context-specific input priority, repeat/long-press handling, focus restoration and acceptance tests. The summary below is subordinate to that specification.

| Context | Up/down | Left/right | OK / primary | Back |
| --- | --- | --- | --- | --- |
| Analog live | Previous/next channel | Previous/next category | Toggle info | Compact menu |
| Catalog / shelves | Move among rows or lists | Move within row | Open selected item | Previous screen and focus |
| Full player VOD, controls hidden | Reveal controls | Reveal controls first, no invisible seek | Toggle play/pause | Leave player and restore previous screen |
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
| Movies/series | Floating navigation, optional contextual editorial hero, Curated Selection, prominent Continue Watching and permitted poster rows | Explore/Collections/My Archive, filter and search; single series entry in recents |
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

Suggested review matrix: TV 16:9 (1080p and 4K output profiles; layout in dp), phone portrait/landscape, tablet landscape and portrait. Capture actual emulator/runtime screenshots and list target/branch/commit; static previews are not proof of D-pad behavior or playback. Verify focused items, overlays with bright/dark content, contrast, clipping, modal/back behavior and restricted state. Include explicit regression screenshots/tests for the Simplified Home heading and Continue Watching headings in both Simplified Home and Movies/Series, with Midnight and an alternate accent. Check the neutral background rule and glass fallback on older hardware. Capture Option 3 Movies/Series in normal and large type, with and without hero artwork, with valid resume progress, and with restricted/empty catalogs. Verify serif readability, Ivory labels, panoramic card focus, floating navigation D-pad paths, and preservation of the unchanged analog and simplified experiences. Use a small fixture of imaginary channels and titles with generated/licensed artwork or placeholders.

Usability acceptance: a person unfamiliar with ANALO can turn on the TV, reach an authorized channel, move between curated categories and leave/return without navigating the complete catalog. A parent can configure safe content without exposing it to a restricted profile. Iterate with actual household feedback; no usability claims before testing.

## 10. Open design decisions

- Final logo, brand clearance and exact licensed serif/sans-serif typefaces; editorial two-family typography direction is approved.
- Validate the approved Midnight/Ivory palette, composited contrast, focus treatment, overlay size/placement, glass performance and timing on Xiaomi; refine only through review.
- Decide initial mode and light-theme priority, exact navigation for movies/series in analog mode, and accessibility variations.
- Validate phone/tablet patterns before finalizing layout breakpoints.

Midnight/Ivory, the hybrid screen mapping and the Option 3 auteur-inspired editorial refinement are the approved visual direction, not proof of a native implementation or a final brand specification. Propose and document deviations through review. See [PRD](PRD.md), [Architecture](ARCHITECTURE.md), and [Development Workflow](DEVELOPMENT.md).

## Complete-mode top navigation (owner decision, 2026-12-21)

This amends the earlier rule that kept floating navigation off the guide, settings and other administration screens.

- Complete mode shows one restrained top bar on its browse and administration screens: wordmark `analo.`, destinations
  (Movies, Series, Live TV, Guide, Settings for administrators) and the active profile at the right.
- Analog live TV, the channel-change overlay, the quick menu, PIN prompts and title detail/player screens do **not** show the bar.
- The active destination is marked by an underline and weight, never by color alone. Focus uses the Ivory fill and ring.
- Labels stay on one line; the destinations scroll horizontally at large font scales.
- The palette stays Midnight & Ivory. The structure is inspired by a reference app's navigation pattern; no third-party logo, icon, artwork or color is reused.

## Buttons (owner decision, 2026-12-31)

This replaces the earlier pill-shaped buttons.

- Buttons are rounded rectangles (8 dp corners) with an opaque fill, never translucent.
- The main action of a detail page is Ivory-filled with a play mark; its focus ring stands apart from the fill. Other buttons use the raised surface and fill with Ivory while focused.
- "Add to my list" (favorites) is a round **+** button with a solid fill and border; it shows a tick once added.
