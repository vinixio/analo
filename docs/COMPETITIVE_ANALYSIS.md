# ANALO — Competitive Analysis (Roku IPTV players)

| Field | Value |
| --- | --- |
| Date | 2026-12-22 |
| Method | Public Roku Channel Store listings and third-party guides found by web search. No app was installed or tested. |
| Standard | Structure and positioning only. No interface, branding, name, text or asset is copied. |

## 1. What was and was not confirmed

**Advertised, not tested.** Everything below about other apps comes from the developers' own store descriptions (or from third-party guides, which are weaker). None of it has been independently tested, and listings change often, so verify availability in the Channel Store before relying on it.

| App (store listing) | What the listing says | Source type |
| --- | --- | --- |
| [Smart IPTV Xtream Player](https://channelstore.roku.com/details/22b24fa81527e293a69d23da49809138:0592a2e953055c816dc64c9e1979762e/smart-iptv-xtream-player) | Plays live TV, movies and series from the user's Xtream Codes login or M3U/M3U8 list; channel locks and restricted content for the family; favorites; HLS and MP4; "media player only, no content provided" | Store listing |
| [IPTV Smart Live Player](https://channelstore.roku.com/details/c20b5ad4c19fa09224f4652707a4e9f8:46283250e77d08e696557513f06bee70/iptv-smart-live-player) | M3U and Xtream Codes; the user supplies the playlist | Store listing |
| [XCIPTV Player](https://channelstore.roku.com/details/065e8157e11cb6990b20fdcf2357e08e:8d2576118cf6a335dcc83835904c31f2/xciptv-player) | Xtream Codes, M3U and more | Store listing |
| [IPTV Player, Live TV Channels](https://channelstore.roku.com/details/c094e7caef988efb98e792322040906a:26c8a78a878e05c20ada6ad4d0286ee3/iptv-player-live-tv) | Xtream Codes and M3U; EPG when the provider offers it; no content included | Store listing |
| [TVIP Player](https://channelstore.roku.com/details/30f5b48947d52a3b507af5bf11dec5a1:1c524dd338a7ab9120d7b709a513cba8/tvip-player) | Live TV, VOD and series from Xtream Codes, M3U URL or playlist; external EPG | Store listing |
| [IPTV Smart Player](https://channelstore.roku.com/details/ba55027d06c7ce8c0d10ab284a0e4c44:41137e4c4735e6d919f35cc93f070d4f/iptv-smart-player) | "Shows and runs only the content users add" | Store listing |

Also named by third-party guides (rating counts mostly thin or absent): IPTV Smarters Pro, PurPlex IPTV Player, Smart IPTV Player and GTV Player. These guides are commercial pages, so treat their feature claims as unverified.

**Not found.** The apps named in the planning prompt as examples (Aliplayer, Antena Play, TellyFox, QwertyPlayer, TellyPort, TF Player, RCVR) did not appear in the Channel Store searches done for this document. That does not prove they do not exist; their availability is **unconfirmed**. The set above is what could be confirmed.

## 2. What the category looks like

- Almost all listings are "bring your own playlist" players supporting Xtream Codes and M3U, with similar names and few ratings.
- Common advertised features: live, movies and series; favorites; sometimes EPG; occasionally channel locks or a parental PIN.
- Common weaknesses that the listings and guides themselves hint at (still unverified): entering long server addresses by remote, little attention to profiles, and no clear continue-watching story.
- Every listing repeats a "we provide no content" statement. ANALO uses the same honest position.

## 3. ANALO differentiators

These are product intentions from the PRD and the Android implementation, not claims about other apps' failures.

| Differentiator | In ANALO |
| --- | --- |
| Analog navigation | Full-screen TV; up and down change channel, left and right change category; BACK opens a small menu. Implemented on Android. |
| Low cognitive load | Curated categories, hide/reorder/renumber for the whole household (Organize), a start screen per profile. Implemented on Android. |
| Accessibility | Visible focus ring, large type, English and Spanish, large font scale testing. Partly verified on an emulator; device validation is open. |
| Per-profile personalization | Roles, favorites, audio and subtitle preferences, start screen per profile. Implemented on Android. |
| Reliable continuation | Five-second checkpoints, flush on exit, a transient zero never overwrites valid progress, per profile. Implemented on Android. |
| Family use | Default-deny profiles for children and guests, administrator PIN with lockout, review queue for new content. Implemented on Android. |
| Privacy and local-first | No account required; credentials encrypted on the device (Android Keystore); the optional sync is readable JSON and says so. Roku has a weaker storage guarantee ([ROKU.md](ROKU.md) section 6). |

## 4. Implications for Roku

- Pairing or an easy way to enter the source is probably the biggest usability gap in the category ([ROKU.md](ROKU.md) section 8).
- Other IPTV apps being in the store does not mean ANALO will be approved; certification and rights risk are tracked in [ROKU.md](ROKU.md) section 9.
- ANALO should say what it is on the store page in the same plain terms: a media client that supplies no content.

## 5. Re-validation

Before any public claim of comparison, re-check each listing, install the apps on a real Roku and record what was tested. Until then, keep this document as a map of advertised features only.
