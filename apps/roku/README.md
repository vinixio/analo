# ANALO for Roku (scaffold)

Planning only: see [docs/ROKU.md](../../docs/ROKU.md). This folder holds a compilable skeleton; the product screens arrive
phase by phase. Roku never claims a feature before Android has shipped it.

## Build

Requires Node.js 20 or newer.

```sh
cd apps/roku
npm ci
npm run lint     # type-check without producing a package
npm run build    # writes build/analo-roku.zip
```

## Run on your own Roku (developer mode)

1. Enable developer mode on the Roku and set a password. The key sequence and setup steps are in Roku's
   [Developer setup](https://developer.roku.com/dev/docs/developer-setup) page; follow that page, it can change.
2. Note the Roku's IP address (Settings, Network, About).
3. On a computer on the same network, open `http://<roku-ip>` in a browser, sign in with the developer password,
   choose the `build/analo-roku.zip` file and press Install. The app starts right away.
4. Re-install the same way after every build. This does not need the Channel Store or certification.

For wider testing there is a beta channel (a limited number of testers, limited lifetime, never public); see ROKU.md
section 9.
