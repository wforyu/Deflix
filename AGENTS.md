# DeFlix - Development Notes

## Current State (July 25, 2026)
APK builds and installs successfully. Core UI works (home, detail, episodes). Streaming is the main blocker.

## What Works
- Netflix-style hero card carousel with auto-slide, gradient overlays, dot indicators
- Infinite scroll in AllScreen
- Player UI layout (Column-based), immersive mode, fixed overlapping controls
- Episode/duration/rating extraction via `classifyCardText()` helper
- Movie vs series detection (`mediaType` from raw `<h1>` title)
- Episode list display with API fallback (`a.btn-svx` fallback → replaced by real API episodes)
- API token extraction via WebView (`c`, `t`, `ver` from drakorindo site)
- Episode loading from API (2 episodes found for "Spooky in Love")
- StreamResolver AES-CTR decryption working (ISO_8859_1 encoding fix)
- `PLAYER(atob("..."))` parsing from abysscdn HTML → extracts `domain`, `id`, `sources`
- Direct CDN URL construction: `https://{domain}/{prefix}{id}` (360p/`www`720p/`whw`1080p)

## What's Broken - Streaming (MAIN BLOCKER)

### Problem Chain
1. Provider API returns `hydrax_url`: `https://abysscdn.com/?v=SLUG`
2. abysscdn.com is protected by Cloudflare managed challenge — OkHttp can't bypass it
3. StreamResolver can parse abysscdn HTML (when fetched via WebView) and decrypt the `datas` blob
4. Decrypted blob gives `sssrr.org` P2P node URLs — **NOT playable via ExoPlayer** (returns 403 or non-video HTML)
5. New approach: `PLAYER(atob("..."))` gives direct CDN URLs on `globalcdn39.one` etc.
6. These CDN URLs need `Referer: https://abysscdn.com/?v=SLUG` header — **ExoPlayer gets 403 or UnrecognizedInputFormatException**

### Current Approach (in progress)
- `StreamResolver.resolveAllQualities()` parses `PLAYER(atob("..."))` from abysscdn HTML
- Returns direct CDN URLs with referer info
- ExoPlayer configured with `Referer: https://abysscdn.com/` and User-Agent headers
- **Result**: Still fails — ExoPlayer can't read the stream (UnrecognizedInputFormatException)

### Failed Approaches
1. **Resolve sssrr.org URLs** → 403 Forbidden / UnrecognizedInputFormatException (P2P nodes, not HTTP servers)
2. **WebView player on abyss.to** → Landing page only, ?v= param ignored by SPA
3. **WebView player on abyssplayer.com** → Still redirects to abyss.to landing
4. **Direct ExoPlayer on abysscdn.com** → Cloudflare challenge blocks OkHttp
5. **AbyssResolver WebView fallback** → Never resolves (Cloudflare blocks WebView too)
6. **ExoPlayer with Referer headers on CDN URLs** → 403 or HTML instead of video data

### Key Technical Details
- Provider website: `https://drakorindo69.kita.baby`
- API: `https://api.nonton.bid/c_api`
- Abyss CDN: `abysscdn.com` → Cloudflare-protected
- Video CDN nodes: `sssrr.org` (P2P, not direct HTTP), `globalcdn39.one` (direct CDN)
- Abyss player JS: `iamcdn.net/players/bundle.min.js`
- Video URL format: `https://{domain}/{prefix}{id}` where prefix = "" (360p), "www" (720p), "whw" (1080p)
- Referer required: `https://abysscdn.com/?v={SLUG}`

## Next Steps
1. Investigate why ExoPlayer fails on globalcdn39.one URLs — maybe need different headers, or maybe these URLs also need specific authentication
2. Try fetching a CDN URL via PowerShell/curl with proper Referer to see what it actually returns
3. If CDN URLs truly can't work with ExoPlayer, consider loading abysscdn player in a full-screen WebView with JavaScript injection to extract the video blob and pipe to ExoPlayer
4. Alternative: load the entire abysscdn player page in WebView and let the JS player handle everything (need to bypass Cloudflare in WebView)

## Key Files
- `ScraperClient.kt` — `parseDetail()`, `getStreamUrlViaApi()`, `resolveAbyssUrl()`
- `StreamResolver.kt` — `resolveAllQualities()`, `resolveStreamUrlSync()`, `decryptMedia()`
- `AbyssResolver.kt` — WebView-based abyss URL resolver (not working, Cloudflare blocks)
- `PlayerScreen.kt` — Player with ExoPlayer + WebView fallback for abyss URLs
- `DetailScreen.kt` — Episode list with API fallback
- `Models.kt` — `StreamSource` now has `referer` field

## Build & Install
```
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## ADB Commands
```
adb shell am force-stop com.deflix.app
adb logcat -c
adb shell am start -n com.deflix.app/.ui.MainActivity
adb logcat -d | Select-String "StreamResolver|ScraperClient|PlayerScreen|AbyssResolver|AbyssWebView" | Select-Object -Last 80
```
