# ANALO — Roku Release Pack (assets, certification, store text, beta)

| Field | Value |
| --- | --- |
| Version | 0.1 (draft) |
| Date | 2026-12-22 |
| Scope | Channel images, certification checklist, store listing and privacy drafts, screenshot list, beta steps |
| Status | Draft for owner review. No Roku submission has been made. Nothing here is legal advice. |

**Labels.** **Verified** = read on the cited Roku page on 2026-12-22 (wording can change; re-check before submitting). **Assumption** = believed, not confirmed. Statements without a label are about the ANALO repository. Roku's documentation site rejects some automated fetchers; pages were read as served HTML, and the criterion text below is quoted or closely paraphrased from it.

Sources: [Manifest file](https://developer.roku.com/dev/docs/channel-manifest), [App publishing](https://developer.roku.com/dev/docs/channel-publishing-guide), [Certification](https://developer.roku.com/dev/docs/certification), [Packaging](https://developer.roku.com/dev/docs/packaging-channels), [Legal](https://developer.roku.com/dev/docs/legal).

## 1. Channel images

### 1.1 Requirements (Verified, [Manifest file](https://developer.roku.com/dev/docs/channel-manifest), [App publishing](https://developer.roku.com/dev/docs/channel-publishing-guide))

| Manifest key / store field | Size | Notes |
| --- | --- | --- |
| `mm_icon_focus_hd` | 290x218 | Required: "The app will not appear on devices or be accessible after publication without this attribute pointing to a valid image." File name and file type must match the manifest entry. |
| `mm_icon_focus_fhd` | 540x405 | Same rule. |
| `splash_screen_hd` | 1280x720 | Manifest example is `.jpg`; PNG is allowed if name and extension match the manifest. |
| `splash_screen_fhd` | 1920x1080 | "scaled down for HD display mode but this attribute can be used to specify a resolution-specific splash screen." |
| `splash_color` | hex color | Background when the splash image is not full screen. |
| `splash_min_time` | milliseconds | Default 1600 when absent; 0 removes the minimum. |
| Store: app poster | 540x405 JPEG or PNG | Shown in the on-device and online Streaming Store listing; localizable. |
| Store: screenshots | up to six, 1920x1080 JPEG or PNG | Localizable. |
| Store: app name | at most 30 characters | Must not contain "Roku". |
| Store: short / long description | 300 / 1,500 characters | On-device / channelstore.roku.com. |

Certification criterion 6.4 (Verified): "The Roku Streaming Store artwork and splash screen must clearly represent the name or identity of the app using only broadcast-safe colors with proper sizing." Whether Midnight `#0B111B` and Ivory `#F5F1E7` count as broadcast-safe is an **Assumption** (they are not pure black or white, and broadcast-safe is not defined numerically on the pages read). `mm_icon_side_*` keys exist but are not required by the pages read; not generated.

### 1.2 What was generated

`node tools/roku-assets.mjs` (Node 22, no dependencies; `--check` fails on drift) writes `apps/roku/images/`:

| File | Size | Use |
| --- | --- | --- |
| `channel-icon_HD.png` | 290x218 | `mm_icon_focus_hd` |
| `channel-icon_FHD.png` | 540x405 | `mm_icon_focus_fhd` |
| `splash-screen_HD.png` | 1280x720 | `splash_screen_hd` |
| `splash-screen_FHD.png` | 1920x1080 | `splash_screen_fhd` |
| `store-poster_540x405.png` | 540x405 | Store poster (upload in the dashboard; not packaged) |

All five total about 29 KB. The channel package (`apps/roku/build/analo-roku.zip`) is about 74 KB against the 4 MB limit (certification criterion 3.7, Verified).

Source: the Android vector `apps/android/src/main/res/drawable/analo_logo_mark.xml` (the TV-set mark, Ivory `#F5F1E7`) on Midnight `#0B111B` (`ic_launcher_background.xml`). The script reproduces that geometry (rounded rectangles and circles) and rasterizes it with 4x4 supersampling; it does not copy any third-party asset.

**Limits, stated plainly.**
- **Mark only; no wordmark and no tagline.** The `analo.` wordmark and the serif tagline need fonts the repository does not bundle (open question 4 in [ROKU.md](ROKU.md)). Rasterizing them with a substitute font would be inventing a typeface, so the images carry the mark alone. Once the owner supplies the wordmark font or vector, extend the script and regenerate.
- The geometry in the script is a hand copy of the vector's path data; if the Android vector changes, update the constants (the `--check` run will not notice an Android change).
- No monochrome variant (not required by the pages read).
- Not yet viewed on a real TV; scaling and the focus-tile crop on a Roku home screen are unverified.

### 1.3 Manifest

`apps/roku/manifest` now sets `title=analo.`, version `0.1.1`, `mm_icon_focus_hd/fhd`, `splash_screen_hd/fhd`, `splash_color=#0B111B` and `splash_min_time=1800` (matches the 1.8 s welcome screen in UI_REDESIGN slice 4; the Roku splash is the OS-level image shown while the channel loads, then the in-app welcome follows, so the user may see the mark for longer than 1.8 s; revisit on device). `ui_resolutions=fhd` is unchanged.

`supports_etc_seek` and `supports_etc_next` (Verified keys: they enable the "seek"/"start over" and "next" voice commands, and "if this flag is not enabled, an error message is displayed") are **not set**: they must only be enabled once playback handles those commands (Phase 4+). Version: criterion 6.1 says "non-zero version number"; `0.1.1` is non-zero as a whole (Assumption that the check is on the whole version, not on `major_version`). If the dashboard or static analysis rejects it, use `major_version=1` for the first beta.

## 2. Certification checklist

Criteria as listed on [Certification](https://developer.roku.com/dev/docs/certification) (Verified, 2026-12-22). Status: Not started / Partial / Done. Evidence is a repository path or "device test needed". **Nothing is Done on device**: the channel is a scaffold (welcome screen, domain rules, providers, store), and runtime behavior has never been measured on a Roku.

| # | Criterion (short) | ANALO status | Evidence / note |
| --- | --- | --- | --- |
| 1.1 | Apps with video ads follow Roku ad requirements | Done (not applicable) | ANALO shows no ads. |
| 2.1 | Transactional content uses Roku Pay | Done (not applicable) | No purchases. |
| 2.2 | Integrate on-device authentication | Not started | Applies to apps that need sign-in to a service; ANALO's optional ANALO account sync and user-supplied sources may count. **Assumption:** confirm with Roku what applies to a player with no content service. |
| 2.3 | SVOD at 10M hours/month: Instant Signup | Done (not applicable) | Not an SVOD. |
| 2.4 | No nested apps, browser content, deep links to other apps | Partial | No such features planned; verify nothing in the app opens external pages. |
| 2.5 | Disclose non-Roku SDKs / monetary or external-web features | Partial | No SDKs, no payments. Account sync talks to Firebase over HTTPS REST (disclose in the submission). |
| 3.2 | Home screen fully rendered within 15 s | Not started | Device measurement needed. |
| 3.3 | Scene-to-scene transitions within 3 s | Not started | Device measurement. |
| 3.4 | Loading indicator for anything over 3 s | Not started | Catalog import and parsing will need one; not built. |
| 3.5 | Remote presses and tile navigation within 250 ms | Not started | Device measurement; low-end Roku risk (see [ROKU.md](ROKU.md) section 3). |
| 3.6 | Content starts within 8 s | Not started | Depends on the user's source. |
| 3.7 | Package 4 MB or less | Done | `build/analo-roku.zip` is about 74 KB (`cd apps/roku && npm run build`). Re-check each release. |
| 4.1 | Updates must not force re-login and must persist saved data | Not started | Registry schema versioning not defined. |
| 4.2 | Automatic Account Link above 1M hours/month | Done (not applicable) | Far below the threshold. |
| 4.3 | Event Dispatcher for authentication status | Not started | Only if criterion 2.2 applies. |
| 4.4 | Options (`*`) reserved during video playback | Not started | Playback not built; INTERACTION.md uses other keys in analog mode. |
| 4.5 | Do not interfere with the system screensaver | Partial | No override in code; confirm on device. |
| 4.6 | BACK returns the user to the previous screen/state | Partial | The page read says "directly return the user to the previous screen and/or state". ROKU.md section 5 cites an older reading (BACK on the home screen exits). Analog mode uses BACK to open the quick menu (decided: option A in ROKU.md section 5); **needs a certification check**, this is the largest known risk. |
| 4.7 | Trick-play thumbnails for VOD over 15 min | Not started | Needs BIF/thumbnail data that user sources rarely provide; **Assumption** that Roku accepts the app without them for user sources; ask Roku. |
| 4.8 | Accessibility laws and global accessibility settings | Not started | Text scale and contrast follow DESIGN.md; Roku screen reader and captions settings not wired. |
| 4.9 | Instant replay rewinds 10 to 25 s | Not started | Playback not built. |
| 4.10 | Bookmark VOD longer than 15 min | Partial | Domain rules exist (`source/domain`, shared fixtures); ANALO's 15 s threshold differs (ROKU.md section 7); bounded Registry table not built. |
| 4.11 | Voice controls above 5M hours/month | Done (not applicable) | Below threshold. |
| 4.12 | Use Roku keyboards for email, PIN, password | Not started | Source entry and PIN screens not built; must use the Roku `StandardKeyboardDialog` / PIN pad family. |
| 5.1 | Deep linking for all media types | Not started | Not planned; user-supplied sources have no public catalog. **Assumption** this is waivable; ask Roku. |
| 5.2 | Direct to Play | Not started | Same as 5.1. |
| 5.3 | No deep links into other apps or exits to purchase | Done | None exist. |
| 6.1 | Non-zero version number | Done | `manifest` 0.1.1 (see 1.3). |
| 6.2 | Kids & Family category only for child-appropriate content | Partial | ANALO supplies no content; do not choose the Kids category (profiles for children exist inside the app). |
| 6.3 | No pornographic content | Partial | ANALO supplies none; restricted-profile controls exist; description must not promote adult content. |
| 6.4 | Artwork and splash represent the app, broadcast-safe colors, proper sizing | Partial | Sizes done (section 1); mark only, no name on the images; color safety is an Assumption. Consider adding the wordmark once the font is supplied. |
| 6.5 | Pre-checked apps must be CVAA compliant | Done (not applicable) | ANALO will not be pre-installed. |

Also required by the publishing flow (Verified, [App publishing](https://developer.roku.com/dev/docs/channel-publishing-guide)): static analysis must pass; privacy policy and terms URLs; the "Made for kids?" answer (answer **No**, since ANALO is a general player; Assumption on how Roku treats family-oriented apps); "Do customers sign in to your app?" (ANALO has no required sign-in: answer to be confirmed against the dashboard wording).

**Content rights (Verified, [Legal](https://developer.roku.com/dev/docs/legal)):** the publisher is responsible for the rights to what the app delivers and Roku can remove apps for rights issues. ANALO provides no content; review stance toward user-supplied IPTV is unconfirmed (**Risk**, see ROKU.md section 9). Consider asking Roku before investing further.

## 3. Store description drafts

Keep it plain: ANALO is a player and supplies no content. Do not name any provider, channel or brand. Do not promise features Roku has not shipped (today: welcome screen only). Update before submission to match the build.

### English (short, at most 300 characters)

> ANALO is a simple, family-friendly player for your own TV sources. It does not provide any channels, movies or shows. You add a source you are authorized to use; ANALO keeps profiles, favorites and progress on your device.

### English (long, at most 1,500 characters)

> ANALO is a player, not a content service. It does not provide, sell or recommend any channels, movies or series. To watch anything you must add your own source (for example a playlist or service from a provider you are authorized to use). You are responsible for having the right to view what you add.
>
> Today's technology. Yesterday's simplicity. ANALO turns your sources into a calm, television-style experience you can use with the remote alone: switch channels like on an old set, or browse a guide when you want more.
>
> Made for households: create profiles for each person, keep favorites, and pick up where you left off. Parents can restrict what a profile can open, protected by a PIN. Nothing is available to a restricted profile unless an adult allows it.
>
> Private by design: your sources, profiles, favorites and progress stay on your device. ANALO has no ads and no tracking. An optional ANALO account can sync profiles, favorites and progress between your devices.
>
> Available in English and Spanish.

### Spanish (corta, máximo 300 caracteres)

> ANALO es un reproductor sencillo y familiar para tus propias fuentes de TV. No ofrece canales, películas ni series. Tú agregas una fuente que tengas derecho a usar; ANALO guarda perfiles, favoritos y avance en tu dispositivo.

### Spanish (larga, máximo 1.500 caracteres)

> ANALO es un reproductor, no un servicio de contenido. No ofrece, vende ni recomienda canales, películas ni series. Para ver algo debes agregar tu propia fuente (por ejemplo una lista o un servicio de un proveedor que estés autorizado a usar). Tú eres responsable de tener derecho a ver lo que agregues.
>
> La tecnología de hoy. La sencillez de ayer. ANALO convierte tus fuentes en una experiencia tranquila, al estilo de la televisión, que se maneja solo con el control remoto: cambia de canal como en un televisor antiguo o abre una guía cuando quieras más.
>
> Pensado para el hogar: crea un perfil para cada persona, guarda favoritos y continúa donde lo dejaste. Los adultos pueden restringir lo que un perfil puede abrir, con protección por PIN. Un perfil restringido no accede a nada que un adulto no haya permitido.
>
> Privado por diseño: tus fuentes, perfiles, favoritos y avance se quedan en tu dispositivo. ANALO no tiene anuncios ni rastreo. Una cuenta ANALO opcional puede sincronizar perfiles, favoritos y avance entre tus dispositivos.
>
> Disponible en español e inglés.

Count check: run `node -e` on the text before submitting; lengths were not measured here. The Spanish tagline in the app is "Del ayer al hoy."; the line above uses the product slogan "Today's technology. Yesterday's simplicity." from AGENTS.md, translated; confirm the Spanish wording with the owner.

Claims to confirm against the build before submission: "switch channels like on an old set", "browse a guide", PIN restrictions and sync are **planned on Roku**, not shipped. Per ROKU.md, Roku never claims a feature before Android has shipped it, and the store text must not claim a feature Roku has not shipped.

## 4. Privacy policy (draft)

Draft for the owner and a lawyer. The legal owner of the service and a contact address are **open** (see ACCOUNTS_AND_SYNC.md section 10, item 3). Placeholders are in `[brackets]`.

> **ANALO Privacy Policy** (Roku) — Effective `[date]`. Publisher: `[legal name]`. Contact: `[email]`.
>
> **What ANALO is.** ANALO is a media player. It does not provide content. You choose the sources you add.
>
> **What stays on your device.** Your content source details (such as a playlist address, server address, username and password), profiles, favorites, playback progress, language and layout choices, and parental PIN settings are stored on your Roku device. ANALO does not send them to us unless you turn on account sync, and it does not sell or share them.
>
> **No tracking.** ANALO contains no advertising, no analytics and no third-party tracking tools. It does not build a profile of what you watch.
>
> **Your sources.** When you play something, your Roku connects directly to the source you added. That provider has its own privacy practices; ANALO does not control them. ANALO does not route your video through our servers.
>
> **Optional account sync.** If you create an ANALO account, we store your email address (for sign-in) and the data you choose to sync: profiles (name and role), parental policy, favorites, playback position, and audio and subtitle preferences. This data is stored as readable records on our servers; it is protected in transit by HTTPS but is not end-to-end encrypted. **Your source credentials are not synced by default.** You can sign out at any time, which removes the sign-in from the device. You can delete your account in the app, which removes your server records; `[export-on-request process]`.
>
> **Children.** ANALO is a general-audience player. Parents can create restricted profiles and set a PIN. We do not knowingly collect personal information from children beyond the profile name an adult enters.
>
> **Security.** ANALO stores data in your device's app storage, which cannot offer the same protection as a hardware-backed key store. Anyone who can access your device's app data may be able to read your source details. Do not share your device.
>
> **Changes and contact.** We will post changes here. Contact `[email]`.

Matches the repository: local-first storage and "no analytics or third-party SDKs" ([ACCOUNTS_AND_SYNC.md](ACCOUNTS_AND_SYNC.md) sections 3 and 7), readable JSON records and credentials not synced by default ([ROKU.md](ROKU.md) section 11), and the honest Registry limits (ROKU.md section 8). Re-check against actual behavior once sync ships on Roku; **today the Roku app has no sync and no source entry**, so the account paragraph describes planned behavior. The policy URL must be a public page (Roku asks for a privacy and a terms URL, Verified); none exists yet.

## 5. Screenshot shot list

Roku store screenshots: up to six, 1920x1080 JPEG or PNG (Verified). Use **only synthetic or authorized content** (AGENTS.md): no real provider logos, channel names, artwork or household data. Capture from a real device or the Roku emulator-equivalent, and label mockups separately from real builds. English set first, then Spanish.

| # | Screen | Shows | Status |
| --- | --- | --- | --- |
| 1 | Welcome | Mark, `analo.`, tagline "From yesterday to today." | Buildable now (WelcomeScreen) |
| 2 | Profile picker | Several profiles, one focus ring | After Phase 2 |
| 3 | Analog live | Full-screen synthetic test stream, channel banner, no chrome | After playback |
| 4 | Quick menu | Small secondary menu over playback | After quick menu |
| 5 | Guide / browse | Categories and channels (synthetic names) | After guide |
| 6 | Continue watching | Rows with progress bars (synthetic) | After VOD |

Capture notes: 1920x1080, safe area respected, focus ring visible, no debug overlays, no personal data in profile names (use "Family", "Kids"), Spanish set mirrors the English one.

## 6. Beta channel steps

Verified ([App publishing](https://developer.roku.com/dev/docs/channel-publishing-guide), [Packaging](https://developer.roku.com/dev/docs/packaging-channels)): a beta app is shareable for QA without certification; up to 20 beta users per beta app; a beta app exists for 120 days after creation, then is deleted and disabled for installed users; up to 10 beta apps per developer account; beta apps are not in the Streaming Store or Roku Search; updating the package keeps testers' access without a new code; deleting and recreating the app needs a new access code.

1. Create or sign in to a Roku developer account at developer.roku.com (enrollment steps and fees: **not confirmed**, see ROKU.md section 9).
2. Enable developer mode on a Roku and note the device password ([Developer setup](https://developer.roku.com/dev/docs/developer-setup)).
3. Generate a signing key on the device with `genkey` and **keep the key, developer ID and password safe**: every re-package must use the same key (Verified, Packaging). Never commit it (AGENTS.md).
4. Build: `cd apps/roku && npm ci && npm run build`. Package and sign the zip as described in Packaging.
5. In the Developer Dashboard, open Beta apps, Add app, choose **Beta**, upload the signed package, and copy the six-character access code.
6. Share the access code with up to 20 testers; each links the code to their own Roku account and installs it from the link ([App publishing](https://developer.roku.com/dev/docs/channel-publishing-guide)).
7. Collect feedback with the beta checklist (ROKU.md Phase 9). Re-upload new packages to the same beta app; note the expiry (120 days from creation) and plan a replacement app before then.
8. Use the self-check tools Roku provides (static analysis; most certification tests are available to beta apps, Verified) before applying for a public app.

Beta apps cannot be published publicly; the public path needs a new public app and passing certification (Verified).

## 7. Open questions for the owner

1. The wordmark font or vector, to add `analo.` and the tagline to the splash and poster.
2. Legal publisher name, contact email and a public URL for the privacy policy and terms.
3. Whether to ask Roku about user-supplied IPTV, BACK handling (4.6), deep linking (5.1, 5.2) and trick-play thumbnails (4.7) before building further.
4. Version policy for the first beta (`0.1.1` vs `1.0.0`).
5. Spanish wording of the product slogan in the store text.
