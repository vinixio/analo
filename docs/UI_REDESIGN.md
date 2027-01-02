# Complete-mode interface redesign (roadmap)

Reference: public screenshots of another IPTV player were reviewed for structure only. ANALO keeps Midnight & Ivory,
its own wordmark and original components; nothing from the reference (logo, red accent, icons, artwork) is reused.

## Patterns taken from the reference and how they map

| Reference pattern | ANALO adaptation | Status |
|---|---|---|
| Top tab bar (For you, Movies, Series, Live TV, Guide, Search, Settings, avatar) | `CompleteShell` top bar: Movies, Series, Live TV, Guide, Settings, profile | **Done (slice 1)** |
| "For you" home with shelves | Complete Home: Continue Watching, favorites, recently added | Planned |
| Poster shelves, ranked "trending" numbers | Poster cards from provider artwork; rank numbers only for a real, labeled ranking | Planned (needs an image loader and artwork URLs in the catalog) |
| Title detail hero with Play and circular actions (favorite, mark watched, queue) | Contained hero with Play/Resume and icon actions | Planned |
| Category sidebar with item counts and a floating category button | Left category list with counts on Movies and Series | Planned |
| Guide: channel list at the left, programs on a time line, "Live" badge | Time-grid guide (needs XMLTV or longer Xtream EPG) | Planned |
| Settings: profile card and a left section menu | Settings sidebar (Source, Account, Player, Live TV, Appearance) | Planned |
| Player: circular overlay controls, subtitles, lock, info | Align the VOD overlay controls | Planned |
| Search | Global search across channels, movies, series | Planned |

## Constraints that shape the work

- Analog mode (the product differentiator) is not redesigned.
- Artwork comes only from the user's authorized source at runtime; no bundled or placeholder commercial art, and restricted profiles
  never see art or metadata of items they cannot open.
- Every screen stays fully D-pad operable, with large-font and Spanish/English checks.

## Next slices

1. Image loading and artwork fields in the catalog (provider icons/covers), with a safe fallback.
2. Poster shelves and the Movies/Series category sidebar.
3. Title detail hero.
4. Complete Home.
5. Guide time grid, Settings sidebar, search.

## Slice 2 status: poster shelves (done)

- `Movie.artwork` and `Series.artwork` carry the provider's poster URL (Xtream `stream_icon` / `cover`). Only http(s) URLs are kept.
- `PosterCard` shows the poster (160x240), title and an optional subtitle (progress, next episode). With no artwork, or if loading fails, it shows a title tile.
- Images load through a small in-app loader (OkHttp, 4 MB cap, down-sampled, 24 MB memory cache). Artwork is requested only for items already allowed for the current profile, because the shelves are built from Authorization-filtered lists.
- Not done: Live channel logos, M3U `tvg-logo`, a disk cache, and category counts.

## Slice 3 status: "Who's watching?" profile picker (done)

- Profiles are shown as large avatar tiles with name, role and a lock/active marker, as a centered row. "Manage profiles" switches the same screen to management: tiles show an edit mark, an "Add profile" tile appears, and a panel creates a profile or edits one (avatar, remove with confirmation).
- Eight original built-in avatars (drawn faces that differ by color, eyes and mouth, never by color alone). No third-party character art. `Profile.avatar` is stored locally (JSON, default 0, out-of-range values fall back to 0).
- Rules are unchanged: managing profiles needs the administrator session; switching into a PIN-protected administrator still asks for the PIN; the last administrator cannot be removed; Child and Guest stay default-deny.
- Buttons across the app are rounded rectangles with opaque fills (see DESIGN.md, "Buttons"); text fields keep rounded rectangles. The top bar shows the active profile as its avatar (the name stays as the accessible label).
- Not done: rename a profile, per-profile PIN lock, custom/uploaded avatars, a profile-picker shown at app start (today it is reached from the top bar or quick menu).

## Slice 4 status: logo and welcome screen (done)

- Brand mark: a small TV set (rounded body, screen, knob, slot and stand) in Ivory, redrawn as a vector (`analo_logo_mark`) from the owner-provided image. Wordmark `analo.` (heavy sans, tight) and tagline in a serif.
- Tagline: Spanish "Del ayer al hoy." (owner text); English "From yesterday to today." is the owner-confirmed translation.
- Welcome screen shown once at app start for 1.8 s over a Midnight glow; any remote key skips it; playback starts only after it ends. Announced to screen readers as name plus tagline.
- Launcher: adaptive icon (Midnight background, mark in the safe zone) and the TV banner now use the mark.
- Open: an exact vector/SVG source of the logo from the owner, a bundled wordmark font, a monochrome (themed) icon layer.

## Slice 5 status: account sign-in and sign-up (Milestone B, first part)

- Settings > Account: create account (needs the adult-responsibility confirmation), sign in, password reset, sign out, delete account (two-step confirm).
- Firebase Authentication email/password over REST; refresh token stored encrypted with the Keystore key; passwords never stored or logged.
- Local data is untouched by signing in or out. Sync itself (profiles, favorites, progress, source) is not implemented yet.
- Build input: the public Firebase API key of `analo-dev`, as `analo.firebase.apiKey` in the git-ignored `local.properties` (or `ANALO_FIREBASE_API_KEY`). No key means "accounts not available" and a fully local app. `google-services.json` is not needed (REST, no SDK) and is git-ignored. Restrict the key in Google Cloud to the app package and certificate.
- Debug builds can point at a fake server with `analo.firebase.authBase` for offline tests; release builds ignore it.
