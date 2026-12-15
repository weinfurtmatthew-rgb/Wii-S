# Seventy-Five: PWA and iPhone notes

## 1. Install flow (iOS 26 and later)

- iOS has no install prompt API (`beforeinstallprompt` doesn't exist). The app explains the steps itself on the Install screen.
- Steps in iOS 26 Safari (compact layout):
  1. Tap ••• next to the address bar, then Share.
  2. Scroll down and tap Add to Home Screen.
  3. Keep "Open as Web App" on, then tap Add.
- Show the Install screen only in iOS/iPadOS Safari when not installed:
  `const standalone = matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;`
  Desktop and other browsers run the app normally, which is handy for development.
- An installed Home Screen web app keeps its own data, separate from Safari. Anything entered in a Safari tab won't show up in the installed app. That's why the Install screen comes first.

## 2. `index.html` head

```html
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>Seventy-Five</title>
<meta name="description" content="A 75-day habit tracker.">
<meta name="theme-color" content="#F3EEE6">
<meta name="color-scheme" content="light">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-title" content="Seventy-Five">
<meta name="apple-mobile-web-app-status-bar-style" content="default">
<link rel="apple-touch-icon" href="/icons/apple-touch-icon.png">
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="icon" href="/icons/favicon-32.png" sizes="32x32" type="image/png">
<link rel="preload" href="/fonts/jost-latin-400-normal.woff2" as="font" type="font/woff2" crossorigin>
<link rel="preload" href="/fonts/cormorant-garamond-latin-500-normal.woff2" as="font" type="font/woff2" crossorigin>
```

vite-plugin-pwa adds the manifest link, so don't add a second one.

**Status bar:** keep `default` (dark text) and give `html` and `body` the linen background. Check on a real iPhone. If the status bar strip renders a slightly different light shade, accept it. Don't switch to `black-translucent`: it turns the status bar text white, which can't be read on linen.

## 3. Manifest

Use the fields in `assets/manifest.webmanifest`:
- name and short_name "Seventy-Five"
- `display: standalone`, portrait
- linen for both `background_color` and `theme_color`
- three icons

If the app is deployed under a sub-path (for example a GitHub Pages project site), set Vite's `base` to that path. Then make the manifest's `id`, `start_url`, `scope` and icon `src` values match it.

## 4. Icons

These are in `assets/icons`. Copy them to `app/public/icons/`, and copy `favicon.svg` to `app/public/`.

| File | Use |
|---|---|
| `icon.svg` | Master artwork; the glyphs are outlines, so no font is needed |
| `apple-touch-icon.png` | 180 × 180, opaque. The iPhone Home Screen icon |
| `icon-192.png`, `icon-512.png` | Manifest icons, `purpose: any` |
| `icon-maskable-512.png` | `purpose: maskable` (artwork kept inside the safe zone) |
| `favicon.svg`, `favicon-32.png` | Browser tabs |

Launch images (`apple-touch-startup-image`, one per device size) are optional. Only add them if the launch flash bothers the owner. A generator such as `pwa-asset-generator` can make them (background `#F3EEE6`, icon centered).

## 5. Service worker (vite-plugin-pwa)

```ts
VitePWA({
  registerType: 'autoUpdate',
  includeAssets: ['favicon.svg', 'icons/*.png', 'fonts/*.woff2'],
  manifest: { /* fields from assets/manifest.webmanifest */ },
  workbox: {
    globPatterns: ['**/*.{js,css,html,svg,png,woff2,webmanifest}'],
    navigateFallback: 'index.html',
    cleanupOutdatedCaches: true,
  },
})
```

- Precache everything, so the app never needs the network after it's installed. There are no runtime API calls.
- With `autoUpdate`, a new version takes over on the next launch. There's no update banner (the owner asked for no messages).
- To test: run `npm run build && npm run preview`, check DevTools → Application → Service Workers, then reload while offline.

## 6. Layout on iPhone

- `html, body, #root { height: 100%; }` and `body { margin: 0; background: #F3EEE6; overscroll-behavior: none; -webkit-text-size-adjust: 100%; }`.
- Safe areas: pad the top with `env(safe-area-inset-top)`. The floating tab bar sits at `var(--tabbar-bottom)`. Sheets pad their bottom with `env(safe-area-inset-bottom)`.
- Use `100dvh` instead of `100vh` for anything full height.
- Pressables: `touch-action: manipulation; -webkit-tap-highlight-color: transparent;` plus a visible `:active` state.
- Inputs are 16px or larger, which stops iOS zooming on focus. The weight input is `inputmode="decimal"`; the habit name uses `autocapitalize="sentences"`.
- Keyboard over sheets: keep the Save/Add button reachable. Listen to `visualViewport` resize and lift the sheet, or let the sheet scroll.
- The app is portrait only, but landscape must not break.

## 7. Storage

- IndexedDB through Dexie. After the first Start, call `navigator.storage?.persist?.()` (feature-detect it).
- The data lives only in the installed app on this phone. Removing the app from the Home Screen removes the data. That's why Settings has "Back up data" and "Restore from backup".
- Saving files:
  - Build a `File` and use `navigator.share({ files: [file] })` when `navigator.canShare?.({ files: [file] })` is true. On iPhone this opens the share sheet, which includes "Save to Files".
  - Otherwise use an `<a download>` link.

## 8. Dates while the app is open

- iOS often resumes a web app instead of relaunching it. Recompute "today" and run the weigh-in check on `visibilitychange`, not only on load.
- Set a timer for the next local midnight so an open app rolls over to the new day.
- Use local `YYYY-MM-DD` keys only (see `SPEC.md` §6.1).

## 9. Don't build these (iOS doesn't support them, or the owner said no)

Install prompts, vibration and haptics, background sync, and push notifications.

## 10. Testing on a real iPhone

- Service workers need HTTPS. `npm run dev -- --host` over Wi-Fi is fine for checking layout, but the PWA won't install from it.
  - For full PWA tests, use a deploy preview (Netlify, Vercel or Cloudflare Pages) or an HTTPS tunnel (cloudflared or ngrok).
- On the phone, check:
  - It installs with the steps above, and opens full screen with the right icon and name.
  - It launches in airplane mode with all data.
  - Data survives a force quit and relaunch.
  - The day rolls over correctly. Change the date in iPhone Settings → General → Date & Time, or use `?today=` in a dev build.
  - The keyboard doesn't cover the Save buttons.
  - Safe areas look right on a Face ID iPhone and on an SE-size screen.

## 11. Deploy

Ask the owner which host they want. All of these are free for an app this size and serve HTTPS:
- **Netlify**: build, then `npx netlify deploy --prod --dir=dist` from `app/` (or drag `app/dist` onto the Netlify dashboard).
- **Vercel**: `npx vercel --prod` from `app/`.
- **Cloudflare Pages**: `npx wrangler pages deploy dist` from `app/`, or connect the repo.
- **GitHub Pages**: set `base: '/<repo>/'` in the Vite config, match the manifest paths, and deploy `dist` with the official Pages workflow.

Finish by giving the owner the HTTPS URL and the three install steps.
