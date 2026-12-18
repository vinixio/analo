# ANALO

**Today's technology. Yesterday's simplicity.**

ANALO is a family-friendly, customizable IPTV player project, designed first for Android TV and Android mobile. Its goal is to adapt television to people, rather than forcing people to adapt to technology.

## Vision

- **Analog mode:** full-screen television; left/right switches categories and up/down switches channels.
- **Personal profiles:** independent interfaces, channels, audio and subtitle preferences, favorites and watch progress.
- **Parental controls:** restricted profiles with an approved catalog and protected settings.
- **Continue watching:** reliably resume movies and episodes after leaving or restarting the app.
- **Personal organization:** create, hide, rename and reorder categories and channels.
- **Smart start:** resume the last channel and launch ANALO when the device starts, where supported.

## Documentation

| Document | Purpose |
| --- | --- |
| [Product Requirements Document](docs/PRD.md) | Vision, scope, requirements, acceptance criteria and roadmap. |
| [Architecture and technology stack](docs/ARCHITECTURE.md) | Modular architecture, technology choices, playback, persistence, security and cross-platform strategy. |
| [Interface design guidelines](docs/DESIGN.md) | Visual identity, navigation, layout, accessibility and UI previews. |
| [Interaction and remote control specification](docs/INTERACTION.md) | Button mappings, input priority, focus, touch and usability acceptance tests. |
| [Development workflow](docs/DEVELOPMENT.md) | Branches, testing, emulator previews and release gates. |
| [Agent instructions](AGENTS.md) | Repository-wide implementation and verification rules. |

## Development

Use `develop` as the integration branch. Create short-lived feature/fix branches from it and submit pull requests. Promote reviewed, tested release candidates to `main`. See the development workflow for emulator and physical device testing.

## Platforms

| Platform | Plan |
| --- | --- |
| Android TV / Google TV | First release; Xiaomi TV Box is the initial test device. |
| Android phones and tablets | Touch-friendly interfaces sharing the Android core. |
| iOS / iPadOS / tvOS | Future expansion. |
| Roku | Future platform-specific implementation. |

## Status

Milestones 1-3 (Android foundation, first vertical slice, reliable playback) in progress. The repository contains a runnable Android TV debug build: analog D-pad navigation, Media3 HLS playback, a Settings screen to define an M3U playlist or Xtream Codes API source (credentials encrypted with the Android Keystore), and a default-deny authorization policy in the domain layer. Local profiles (Administrator, Standard, Child, Guest) with an administrator PIN (PBKDF2, rate-limited lockout) gate parental controls and the Administrator profile. Xtream movies (VOD) play in a full-screen player with five-second progress checkpoints, Resume / Start over, Continue Watching and per-profile audio/subtitle preferences. Parental content administration is in place; series and EPG are not implemented yet; see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for build and test commands.

ANALO is a media client. It does not supply IPTV playlists, credentials, channels, movies or series. Use only sources you own or are authorized to access.

A software license has not yet been selected by the owner. Public repository visibility does not itself grant redistribution rights.
