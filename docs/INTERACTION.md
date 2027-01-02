# ANALO — Interaction and Remote Control Specification

| Field | Value |
| --- | --- |
| Version | 0.1 |
| Date | 2026-12-18 |
| Status | Owner-approved behavior baseline; proposed timing and device-specific details require validation |
| Primary platform | Android TV / Google TV (Xiaomi TV Box) |
| Related requirements | PRD F02–F10; F11 for touch expansion |

## 1. Interaction principles

Today's technology. Yesterday's simplicity.

The remote is a first-class input device. A traditional viewer must be able to watch television and change channels/categories without learning a catalog application. Design for a standard remote with four directions, OK and BACK; every essential action must be reachable with those controls alone. Optional media keys, number keys and long presses are conveniences, never prerequisites.

Presentation mode (Analog, Simplified, Complete) defines the experience, not security. Apply the active profile's authorization to every navigation destination, item, remembered position and playback request.

The [PRD](PRD.md) defines the feature scope; [DESIGN.md](DESIGN.md) defines visual treatments. This document specifies input semantics, state transitions and acceptance tests. Resolve conflicts explicitly with the owner.

## 2. Analog live TV

### Basic remote contract

| Input | Short press | Held / repeated input |
| --- | --- | --- |
| UP | Previous authorized channel in current category | Navigate previous channel candidates rapidly |
| DOWN | Next authorized channel in current category | Navigate next channel candidates rapidly |
| LEFT | Previous nonempty authorized category | Navigate previous category candidates |
| RIGHT | Next nonempty authorized category | Navigate next category candidates |
| OK / CENTER | Show channel information; OK again while it is visible opens the channel list | Long OK runs the action chosen in Settings (default: toggle favorite). Never required for an essential action |
| BACK | Open quick menu | No repeated opening/closing |
| PLAY / PAUSE | Toggle live time-shift only if supported and intentional; otherwise no destructive action | No repeated toggles |
| Number keys (optional) | Type a channel number; tunes at once when unambiguous, after 1.5 s otherwise, or with OK | No special requirement |
| HOME, power, volume, mute | Preserve platform/system behavior; do not intercept for app navigation | Preserve system behavior |

The directional mapping holds while video or the passive channel information overlay is visible. A passive overlay does not take focus or alter navigation. A focusable quick menu, channel action sheet, dialog or PIN challenge temporarily takes over direction handling.

### Category and channel transitions

- Use the profile's curated category order and channel order, not arbitrary provider ordering. Exclude hidden items as configured and always exclude unauthorized content.
- On category switch, restore the last authorized channel in that category for the active profile. If it no longer exists or is unavailable, choose the first eligible channel. Skip categories with no eligible channels.
- A channel may belong to multiple categories. Remember the selection per profile and category while using stable content identity for actual playback.
- One short press tunes directly without another OK. When rapid repeat events arrive, update the navigation candidate and overlay immediately; coalesce requests and tune the latest candidate after a short settling interval. Cancel superseded work and reject late player callbacks. Never open one concurrent player connection per candidate.
- If a tune fails, show a concise recoverable error, keep controls responsive, and let the viewer retry or move to another channel. Do not silently loop through an entire catalog. Known unavailable channels may be skipped with a profile option; a transient network error does not permanently remove the channel.
- At an edge, use the profile's wraparound preference. Proposed initial default: wrap enabled for analog channels and categories; disabled means stay at the edge with subtle feedback. A one-item list does not retune itself. No playable channel: show a safe empty/recovery state and allow BACK to the quick menu.
- Save the settled category and authorized channel for restoration. Never write a transient failed or unauthorized candidate as the last successfully watched channel.

### Long OK, direct channel number and category banner

**Long OK** (holding OK while watching live TV) runs one action chosen per device in Settings > Remote control. It is an optional shortcut: every action stays reachable through the quick menu or short presses, and key repeats never re-trigger it. Options: toggle the current channel in favorites (default), go to a channel number, go back to the previous channel, open the program guide, or do nothing. The choice is a device preference (remotes differ), is not tied to a profile and is not synced.

**Direct channel number** uses the numbers supplied by the source (for Xtream Codes, the `num` field; a channel without a number cannot be tuned this way, so M3U sources without numbering have no direct access yet). Lookup runs only over the categories already authorized for the active profile, so a restricted profile can never reach, or see the name of, a hidden channel by typing its number. If several channels share a number, the current category wins, then home categories, then Favorites.

- **Number keys** (digits or numpad): typing opens a number panel at the top right showing the digits and the name of the matching channel. The number is tuned immediately when no other channel number starts with the typed digits (so `9 0 0` tunes at once if there is no `9000`), otherwise after a 1.5 second pause, or at once with OK. Leading zeros are ignored and at most five digits are accepted. A number with no channel shows "No channel N" for about 1.5 seconds and the next digit starts afresh. An arrow key cancels the entry and then acts normally; BACK cancels it.
- **On-screen dial** for remotes without number keys (opened by choosing "Go to a channel number" as the long OK action; a quick-menu entry for it is planned): the panel starts at `0`. UP/DOWN change the last digit (holding repeats and wraps 9 to 0), RIGHT adds a digit, LEFT removes one (and closes the dial when none is left), OK tunes, BACK cancels. The matching channel name is previewed while dialing and there is no timeout. Example: reaching 900 is UP nine times (or DOWN once, since 0 wraps to 9), RIGHT, RIGHT, OK.
- **Previous channel** returns to the channel watched before the current one and alternates between the last two. Chosen as the long OK action, it makes "go to 900, then jump back to 7" a single press.

**Category banner.** Changing category with LEFT/RIGHT shows a translucent glass banner at the top centre with the category name in screen-title type and its position (for example `3 / 12`), together with the usual channel overlay, for the same 3 seconds. It sits away from the channel overlay at the bottom and the number panel at the top right, never takes focus, and has a content description for accessibility services.

### Channel list (owner decision, 2026-12-29)

A side panel over the running video with the authorized categories on the left and the browsed category's channels on the right (station logo and number as in the guide, name, current program, favorite mark). It opens with OK while the channel information is visible (on release, so long OK keeps its action) or from the list icon in the quick menu, which is also the touch path. Focus starts on the tuned channel. Browsing categories never retunes. OK or a tap on a channel tunes and closes; long OK or a long press toggles its favorite; BACK or a tap on the picture closes. Focus never leaves the panel. Information now hides only by timeout.

### Dropped streams (owner decision, 2026-12-30)

A live channel that errors, ends or loads for 20 seconds (a movie or episode: 60 seconds) is opened again automatically; if it starts playing while a retry is still waiting, the retry is dropped. The waits between attempts are 1, 2, 4, 8, 15 and then every 30 seconds. A loader (no text) shows while a channel loads, stalls or is recovered; after the third one the channel information also appears, so the viewer knows which channel is failing. Changing channel starts over. Leaving the app closes the connection and returning opens it again. Movies and episodes retry network and server errors the same way, from the same position and keeping pause; after the third attempt the "could not be played" message joins the loader while attempts continue. The screen stays on while something is playing or being recovered. Each opening, failure, reopening and ready state is written to the device log under `AnaloPlayback` with the kind (live or vod), the attempt, the elapsed time and the error code; never a title, an address or an exception message.

### Cinema Editorial information overlay

Display the current channel number (if configured), name, category, and now/next information when available. On a switch, indicate the target channel and loading state until playback is confirmed. Distinguish candidate from playing channel.

Initial overlay duration: 3 seconds (configurable per profile). While rapid navigation is ongoing, restart the dismissal timer after each relevant action; keep errors visible until acknowledged or navigation changes. OK shows the information overlay, and a second OK opens the channel list; BACK opens the quick menu even when information is visible. When dismissed, live video is full-screen with no persistent navigation chrome. Text remains readable over real video.

### Quick menu and channel actions

BACK from analog playback opens the quick menu, a floating translucent top bar over the live picture. Left: the `analo.` wordmark. Centre: Movies, Series, Guide, Live TV (focus starts here; it returns to live) and, for administrators only, Settings. Right: a star that toggles the current channel in favorites (highlighted when it is one), a keypad icon that opens the on-screen channel-number dial, and the profile avatar, which opens the profile picker. Icons show their label only while focused. BACK closes the bar and returns to the picture. Parental controls are inside Settings (still PIN-protected when a PIN is set). Long OK is only an optional shortcut.

On entry, focus the return-to-live action or a previously remembered safe item. Use normal directional focus in the menu. OK activates the focused destination, BACK closes the menu and returns to live playback. Menu dismissal does not retune a channel unless the user made an explicit selection. On another screen, BACK restores the previous safe screen and its focus rather than always opening a new menu.

## 3. Context-specific button matrix

Directions move focus unless explicitly defined as direct channel tuning or time navigation.

| Context | UP / DOWN | LEFT / RIGHT | OK | BACK |
| --- | --- | --- | --- | --- |
| Analog live (idle or passive info) | Previous / next channel | Previous / next category | Show info; with info visible, open channel list | Open quick menu |
| Live channel list | Move within the list | Move between categories and channels | Tune the channel (hold: favorite) | Close without changing channel |
| Quick menu / action sheet | Move across rows/items | Move to logical adjacent option where present | Activate focused action | Dismiss and restore underlying screen |
| Simplified home | Previous / next row | Previous / next item in row | Open destination or title | Return to previous screen or safe launch/root behavior |
| Complete home and catalogs | Move among rows/lists | Move within shelf or between adjacent navigation regions | Open item/destination | Return with focus restored |
| Complete live TV | Move within category/channel list | Move between category, channel and optional preview regions | Select category or tune channel | Return with focus restored |
| EPG | Previous / next channel row | Previous / next chronological program; scroll time window as needed | Open program details/actions, or watch current permitted program | Restore last navigation context |
| Movies/series and Continue Watching | Move among sections/rows | Move within shelf | Open title/episode details | Return to previous item |
| Selected title detail | Navigate actions and metadata regions | Navigate available actions | Activate Resume, Play, Start Over or other action | Restore originating card |
| VOD, controls hidden | Reveal controls without moving focus unexpectedly | Reveal controls first; no invisible seek | Toggle play/pause and show feedback | Leave player, flush progress and restore detail/shelf |
| VOD, controls visible | Move between control rows | Move between controls; seek only on focused seek bar | Activate focused control | Close controls first, then leave player |
| Profile selector | Move among profiles | Move among profiles | Select profile; authenticate when required | Cancel selection safely |
| PIN / confirmation dialog | Navigate logical controls/keyboard | Navigate logical controls/keyboard | Enter digit or activate focused action | Dismiss/cancel safely; never bypass protection |
| Settings and parental administration | Move among items | Adjust value only when control indicates it, otherwise sensible adjacent focus | Activate/edit/confirm | Return; confirm unsaved edits when needed |
| Channel/category editor | Move focus; move item only in explicit reorder mode | Navigate between regions | Activate action; confirm move in reorder mode | Cancel move or navigate back |

EPG past/future programs do not imply catch-up or recording support. State available capabilities honestly. VOD seek increment is initially proposed at 10 seconds per directional action on the focused seek bar; repeated input may accelerate within bounds. Non-seekable content disables seek and never resets saved progress. Dedicated media keys are optional and route through the same authorized playback state. Do not consume system-reserved keys.

## 4. Input priority and state ownership

Apply the following order for each key:

1. System-owned input, volume, power, HOME and platform accessibility behavior.
2. Active secure authentication or blocking confirmation dialog.
3. Focusable app modal, track selector, action sheet or on-screen keyboard.
4. Active playback controls or screen-specific focus region.
5. Analog direct-navigation handler only when analog playback owns input.

One physical short press must produce at most one intended action. Prefer native focus navigation and centralized event handling; do not let both child and parent confirm, tune or navigate on the same event. Consume events only when handled. Use device-provided repeat/long-press information where reliable; suppress short-OK activation after a recognized long-OK action, and ignore repeated BACK or confirmation events. If the remote does not support a reliable long press, omit that shortcut and preserve its regular menu equivalent.

Initial repeat coalescing and long-press timing are implementation parameters, not locked hardware promises. Tune experimentally on the Xiaomi remote. Do not delay short arrow navigation merely to detect a long press; preserve native accessibility input. Test keyboard/emulator events and actual remote events separately.

## 5. Focus, restoration and accessibility

- Every visible enabled actionable item must be reachable by D-pad alone, with a predictable path to leave it. No focus traps except intentional modal containment; provide a safe cancel action.
- Focus is not selection, playback or authorization. Moving focus in a catalog must not automatically play media or modify settings. Analog mode is the explicit direct-tuning exception.
- Focus styling follows DESIGN.md, using a high-contrast visible focus indicator and a distinct selected/playing state. Ensure focused items are fully visible; scroll the container rather than clipping or jumping unpredictably.
- Persist/restore focus using stable item ID, screen, category and profile where relevant (not just list index). Returning from playback or detail restores the originating card and shelf scroll position. Refresh retains focused ID if still permissible; if removed, choose the nearest logical authorized item, then the screen's safe action.
- On profile switch, stop prior playback and clear old focus, metadata, artwork and navigation stack entries before applying the new policy. Restore only authorized destinations; never recover another profile's protected state.
- Text, action labels and content descriptions are localized. Allow larger fonts and platform accessibility services. Do not require color, icon-only hints, long presses or gesture-only controls for essential functions.
- Ordinary catalog and dialog focus should not wrap unexpectedly; analog wraparound is a distinct preference. A disabled or restricted control must not silently activate.

## 6. Profile preferences and startup

Store presentation mode, overlay duration, analog wraparound, curated categories, channel order and last permitted selections per profile. Support device-specific startup settings according to the PRD and architecture. Advanced settings should identify their scope clearly.

The basic direction mapping remains stable; unrestricted remapping of essential buttons is not required for MVP. Optional future control presets or safe remapping must retain an accessible reset/default path and never change security boundaries.

On manual launch or supported system startup, restore the configured safe profile and permitted destination (last channel, fixed channel, favorites, menu or Continue Watching), subject to policy and authentication. Restore a protected profile only after successful authentication; cold boot does not guarantee an app launch or preserved authorization. Provide a safe fallback if last content is unavailable. On a root screen, BACK follows a predictable platform-compatible exit path without relaunch loops or accidental privileged transitions.

## 7. Touch equivalents (Android expansion)

Reuse the same domain actions and permissions, but adapt navigation to phones/tablets rather than displaying a TV grid scaled down.

| TV action | Touch equivalent |
| --- | --- |
| Change category | Swipe left/right on live video |
| Change channel | Swipe up/down on live video; channel dial from the menu |
| Toggle channel information / open quick menu | Tap video; the menu shows the channel information |
| Toggle channel favorite | Long press on video; a heart confirms added or removed |
| Browse shelves | Touch scroll/swipe; tap authorized item |
| Seek VOD | Drag seek bar or tap accessible step controls |
| Edit channel order | Drag to reorder plus accessible up/down actions |

Analog tuning uses one directional swipe per step (owner decision, 2026-12-29), with the same directions as the remote arrows; usability testing on devices is pending. Screen readers get the four moves as custom actions. Swipes must not conflict with system gestures, native playback or ordinary scroll. Otherwise keep essential actions available via visible controls, with at least 48dp touch targets. Use responsive portrait/landscape layouts and preserve state on rotation. Do not require multi-touch or hidden gestures.

## 8. Verification and acceptance tests

Implement interaction state/reducer unit tests, Compose focus/input tests and real-device checks. Use synthetic or authorized content fixtures. Report actual test commands/results and environment limitations; static previews do not validate remote behavior.

| ID | Test | Expected result |
| --- | --- | --- |
| I01 | Navigate analog channels using UP/DOWN and categories using LEFT/RIGHT | One short press moves in the defined direction; no OK required |
| I02 | Switch category and return; reorder channels and refresh catalog | Last authorized channel ID is restored; user order remains intact |
| I03 | Test edge, one-item list, empty category, disabled wraparound | Predictable wrap or boundary; no duplicate tune or focus dead end |
| I04 | Hold/repeat arrows while playback is connecting | Candidate moves quickly; latest request wins; stale callbacks cannot change active channel |
| I05 | Show info with OK; wait for timeout; press BACK | Overlay disappears; idle content remains full screen; quick menu opens |
| I05b | OK twice; browse categories; BACK; reopen and choose a channel | List opens on the tuned channel; browsing and BACK never retune; OK tunes; long OK still works with info visible |
| I06 | Open channel actions using short-press navigation, then optional long OK | Both paths reach equivalent permitted actions; no double activation |
| I07 | Traverse every interactive screen with four directions, OK and BACK only | All essential actions reachable; focus visible and modal behavior safe |
| I08 | Open movie from Continue Watching, play/seek/exit, then return | Progress saved and original card/focus restored |
| I09 | Use VOD directions with controls hidden, then seek on focused timeline | No invisible seek; explicit seek works only when supported |
| I10 | Switch from administrator to restricted profile while video is visible | Old video and metadata cleared; blocked content cannot surface or be restored |
| I11 | Fail/cancel PIN, repeat OK or BACK, attempt restricted deep link | No bypass, double confirmation or state leakage |
| I12 | Fail channel tune; lose network; retry or navigate elsewhere | UI stays responsive; safe recovery; no runaway connection loop |
| I13 | Reopen app; test supported cold boot and standby on Xiaomi | Safe authorized restoration; unsupported behavior documented |
| I14 | Test Spanish/English, large text, bright video and Midnight wallpaper | Visible readable focus, clear labels, no clipping |
| I15 | Test Android tablet landscape/portrait and touch targets (F11) | Equivalent actions without hidden gesture dependency |
| I16 | Test HOME, power, volume, optional media/number keys on actual remote | Native controls retained; no unsupported key dependency |
| I17 | Type a channel number with number keys: one that cannot grow (900), one that can (7 with 70 present), an unknown one | Tunes at once, after the pause or on OK; unknown shows "No channel N" and clears; a restricted profile cannot reach hidden numbers |
| I18 | Choose "Go to a channel number" as long OK; dial 900 with UP, RIGHT, RIGHT, OK; cancel with BACK | Panel previews the channel; OK tunes; BACK leaves the current channel untouched |
| I19 | Change each long OK option in Settings and hold OK on live TV | Each runs once per hold; "Do nothing" does nothing; short OK still toggles information |
| I20 | Press LEFT/RIGHT across categories | Banner names the new category with its position, then disappears with the overlay |

Household acceptance: a traditional viewer can launch the app, watch TV, switch curated categories and channels, open the quick menu and return to TV without encountering a dense catalog. Measure mistakes, unnecessary presses and confusion from sofa distance; refine with owner feedback before release.

## 9. Implementation notes and open validation

- Initial default timing (3-second overlay, proposed 10-second seek step, repeat handling) and wraparound behavior must be validated and may be refined explicitly.
- Device-specific button codes, long-press reliability, playback capability and boot/wake behavior are not guaranteed. Validate the actual Xiaomi model.
- Keep Android input adapters separate from the semantic actions so that a later Apple/Roku client can implement equivalent behavior without copying Android keycodes.
- Do not claim these features are implemented until the corresponding tests pass.

## Start-up profile picker and start screen

- If the profile remembered from the last session is the Administrator, the app opens on "Who is watching?" instead of live TV, even when no PIN exists. Until a profile is chosen there is no navigation bar, BACK does nothing, and the session is not treated as administrator (no Settings, no profile management). Choosing the Administrator asks for the PIN when one is set.
- Standard, Child and Guest profiles open directly on their start screen.
- Each profile has a start screen (Live TV, Movies or Series), chosen by the Administrator in "Manage profiles" and synced with the account as part of the profile record. It is a presentation preference only; it never grants access.

## Movie player controls (compact layout)

- Thin timeline (4 dp, grows to 10 dp while focused) with elapsed time at the left and total time at the right. LEFT/RIGHT seek 10 s only while it is focused; OK toggles play/pause.
- Above the timeline, the title; for an episode, the series name and then `S1 · E1: episode title`. Below the timeline: play/pause, back 10 s and forward 10 s in the centre, subtitles and audio on the right and, for episodes only, an **Episodes** button on the left. DOWN from the timeline reaches the row.
- Episodes (owner decision, 2026-12-31): the button opens one row of episode cards over the video, which keeps playing, with the season selector and a round close button. Focus starts on the playing episode and stays in the panel. Choosing another episode saves the current position and plays it; choosing the playing one, BACK, the close button or a tap on the picture closes the panel and returns focus to the **Episodes** button.
- The label (name plus current value, for example "Subtitles: Off") appears only while an icon has focus. Every icon also has a localized content description.
- Audio and subtitles each open a list of the tracks the video really has (subtitles also offer Off) while playback continues. The current one is focused; choosing or BACK closes the list and returns focus to its icon. The chosen language is remembered for the profile.
- Playback speed and a fullscreen toggle are intentionally not offered.
- Touch: tap the video to show or hide the controls; tap or drag the timeline (48 dp tall touch area) to seek. A drag seeks once, on release.

## Movie and series detail pages

- Wide backdrop with a gradient (falls back to the blurred poster, then to the plain background), big title, a line with year, duration and rating, and a thin red progress line with "N of M min" beside it when the item was started.
- One row (owner decision, 2026-12-31): the primary button (Play, Resume or Play next episode), **Restart** only when there is a position to resume, and a round **+** button that adds the title to favorites (a tick once added). The name of the round button appears only while it has focus. A round close button sits at the top right; BACK also closes the page. Marking as watched and removing from Continue Watching are no longer offered on these pages.
- Series episodes (owner decision, 2026-12-29): a season selector next to the "Episodes" heading opens the season list (BACK closes it, focus starts on the current season). The episodes of that season are one horizontal row of landscape cards (still, watched progress, number and title, duration, synopsis) that rests on whole cards. Without a still the card shows the episode number.
- Choosing an episode on the series page plays it at once, from its saved position (owner decision, 2026-12-31; it replaces the episode page). BACK from the player returns focus to that episode.
- Synopsis on the left; cast, genre and director on the right. Fields the source does not provide are not drawn and leave no gap.
- Metadata comes from `get_vod_info` (movies) and from the `info` block of `get_series_info` (series). It is requested only when the page opens, only for items the profile may access, is cached in memory until the next catalog import, and a failure leaves the page usable without it.

## Program guide grid

The guide is a framed time grid. Category links sit above it as plain text with a line under the focused one (the guide opens on the category being watched; moving focus across the links switches the category and loads its guide). A tinted ruler shows the times, with an arrow at each edge that moves the window by three hours (no text on them). Each row is one channel: its logo when the source provides one, otherwise its name, with the number small underneath; programs are flat cells whose width is proportional to their duration over a three-hour window, with a line and dot at the current time and a progress bar on the program on air.

- ◄ ► move between programs and the window scrolls to keep the focused program visible; ▲ ▼ move between channels and the tabs.
- The ruler arrows (focusable, announced as "Earlier" / "Later") jump the window by three hours.
- OK on **any** program, including a future one, tunes that channel.
- Focus starts on the program on air of the channel being watched. Only authorized channels are listed; the guide data comes from the local XMLTV store (see ARCHITECTURE: program guide).

## Organize screen

Settings → Organize (administrator; asks for the PIN when one is set). Tabs for Live TV, Movies and Series. The category list shows a checkbox (all, some or none shown) and a count; OK on the row toggles the whole category, **Open** enters it. Inside a category each row has a checkbox (OK toggles), **Number** (Live only) and **Move**. Header buttons: All categories, Show all, Hide all, Sort by number, Reset this category (press twice to confirm). A filter field narrows long lists.

Move: OK on **Move** picks the row up, UP/DOWN move it, OK drops it. Number: type digits, UP/DOWN ±1, LEFT/RIGHT ±10, OK saves, empty+OK clears, BACK cancels; if the number is taken, a dialog offers to swap with its owner or cancel. While a dialog is open the rest of the screen is not composed, so focus cannot escape behind it. BACK closes a category, then the screen.

## Other platforms

Roku and later platforms follow this specification. How the Roku remote maps onto these semantic actions, and where Roku's own rules (for example BACK at the app root) need an owner decision, is in [ROKU.md](ROKU.md) section 5. Nothing in this document changes for them.

Downloading the catalog waits up to 90 seconds for a slow server. If channels, movies or series fail, what was already there stays, and the download is tried again after 1, 2, 5 and then every 10 minutes (not when the credentials are rejected).
