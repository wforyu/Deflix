# DeFlix

Android streaming app for Indonesian drama (Drakor/Drama Korea) scraped from DrakorIndo sites.

## Features
- Netflix-style UI with hero card carousel, auto-slide, gradient overlays
- Infinite scroll browsing
- Movie & series support with episode list from API
- Multiple quality selection (360p / 720p / 1080p)
- Auto-next episode
- Picture-in-Picture mode
- Watch history & resume playback

## Tech Stack
- Kotlin + Jetpack Compose
- Media3 ExoPlayer
- OkHttp + Jsoup (HTML scraping)
- Coil (image loading)
- WebView (token extraction)
- Navigation Compose

## Architecture
- Single-activity with Compose navigation
- ScraperClient: scrapes HTML from provider site, calls API endpoints
- StreamResolver: decrypts AES-CTR encrypted media blobs, parses abyss CDN player config
- AbyssResolver: WebView-based fallback for abyss URLs (not working)
- TokenExtractor: WebView-based JS token extraction for API auth

## Known Issues

### Streaming Does NOT Work Yet
The biggest blocker. The app can scrape, find episodes, resolve stream URLs, but **cannot play video**.

**Root cause**: Abyss/Hydrax streaming uses a custom P2P CDN (`sssrr.org`) and direct CDN nodes (`globalcdn39.one`) that ExoPlayer cannot play.

**What happens**:
1. API returns `hydrax_url` like `https://abysscdn.com/?v=SLUG`
2. Abysscdn.com is behind Cloudflare managed challenge — OkHttp gets challenge HTML, not the player page
3. StreamResolver successfully decrypts the AES-CTR media blob → gets P2P node URLs (sssrr.org)
4. StreamResolver also parses `PLAYER(atob("..."))` → gets direct CDN URLs (globalcdn39.one)
5. **ExoPlayer cannot play any of these URLs** — gets 403 or UnrecognizedInputFormatException

**Failed approaches** (6 attempts):
| # | Approach | Result |
|---|----------|--------|
| 1 | Resolve sssrr.org P2P URLs → ExoPlayer | 403 Forbidden / UnrecognizedInputFormatException |
| 2 | WebView player on abyss.to | Landing page only, ?v= param ignored by SPA |
| 3 | WebView player on abyssplayer.com | Redirects to abyss.to landing page |
| 4 | Direct ExoPlayer on abysscdn.com | Cloudflare challenge blocks OkHttp |
| 5 | AbyssResolver WebView fallback for abysscdn | Cloudflare blocks WebView too |
| 6 | ExoPlayer with Referer headers on globalcdn39.one | 403 or HTML returned instead of video |

**Technical details**:
- Abyss player JS: `iamcdn.net/players/bundle.min.js`
- Video URL format: `https://{domain}/{prefix}{id}` where prefix = "" (360p), "www" (720p), "whw" (1080p)
- Required Referer: `https://abysscdn.com/?v={SLUG}`
- P2P nodes (`sssrr.org`) do NOT serve standard HTTP video — they use custom chunked protocol
- Direct CDN nodes (`globalcdn39.one`) return non-video content when accessed via ExoPlayer

**What might work** (untried):
- Full WebView player that lets the Abyss JS handle everything (need Cloudflare bypass in WebView)
- Investigate exact headers/cookies that CDN nodes expect
- Find alternative streaming servers from the provider

## API Flow
```
1. Scrape HTML → extract tokens (movieId, cat, tag) + WebView fallback for (c, t, ver)
2. GET episode.php → episode list with epId per episode
3. GET server.php → server data (ptype, hydrax_id)
4. GET video_hydrax.php → hydrax_url (abysscdn.com/?v=SLUG)
5. Fetch abysscdn HTML → parse PLAYER(atob(...)) → domain + id + sources
6. Construct URL: https://{domain}/{prefix}{id}
7. ExoPlayer plays with Referer header ← THIS STEP FAILS
```

## Build
```bash
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
