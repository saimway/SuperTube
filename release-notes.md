# SuperTube v4.3.1 — New Year Update (Music Crash Hotfix)

SuperTube v4.3.1 fixes a critical crash when opening the **Music** section in v4.3 (`NullPointerException` inside `combine()` due to Kotlin property initialization order) and hardens 6 additional ViewModel and dispatcher init-order hazards across the app. It includes everything from the v4.3 New Year Update.

## Critical Fix (v4.3.1)

- **Fixed Music Tab Crash (`MusicViewModel` Init-Order Race)**:
  - Opening the Music tab on v4.3 could crash on `DefaultDispatcher-worker-*` with `NullPointerException: Attempt to invoke interface method 'Flow.collect(...)' on a null object reference` because `ytListenAgainCache` (and 15 other flows, caches, counters, and flags) were declared after `init {}`.
  - Moved `ListenAgainInputs`, `SessionFetchCache`, `ytListenAgainCache`, `artistDetailsCache`, `relatedCache`, `relatedFromGraph`, `relatedFromNetwork`, `contentLoadJob`, and all state flags above `init {}`.
- **Codebase-Wide Kotlin Init-Order Hardening**:
  - `DownloadsViewModel` (`deleteConsent`, `_recovered`, `recovered`), `HomeViewModel` (`cachedKnown*`), `ShortsViewModel` (`adaptedPositiveShortIds`), `MusicPlayerViewModel` (`favoriteJob`), `SearchViewModel` (`watchedVideos`), and `PerformanceDispatcher` (`networkThreadCounter`, `MEDIA_RETRIEVER_PARALLELISM`) now declare every referenced field strictly before `init {}` or dependent property initializers.
- **Regression Test Added**: Added `MusicViewModelInitOrderTest` to catch `init {}` background-collector NPE races and verify `PerformanceDispatcher.networkIO`.

## Highlights (from v4.3)

- **Adaptive, YouTube-Like Algorithm (Home & Shorts)**:
  - **Live Cross-Tab Adaptation (`FlowNeuroEngine.adaptationVersion`)**: Home and Shorts now react in real time when you watch, like, save, skip, dislike, search, subscribe, or mark *Not interested*. Returning to Home re-ranks below-viewport cards silently and surfaces a high-contrast **New videos** pill without jumping your scroll position.
  - **Fixed Shorts Learning Wipeout & Like Pivoting**: Added a dedicated `NeuroVectorMath.SHORTS` horizon (`saturation = 4.0`, `halfLife = 35.0`, `maxTopics = 80`) with topic planting on strong Short watches/likes/saves/dwells, while preserving long-form `globalVector`/`recentVector` stability. Liking or saving a Short now teaches the engine and triggers immediate chain pivoting (deduped against *More like this*), and 3+ rapid skips trigger an aggressive pivot that trims stale buffers, resets discovery exhaustion, and re-ranks all 4 Shorts lanes.
  - **Fresh, Non-Repetitive Discovery**: Added confirmed `recentVector` discovery queries (without leaking half-watched traces or phrase-covered words), lowered Shorts query thresholds (`0.05`, up to 4 queries), switched freshness words dynamically to `currentYear` (no more stale `"2025"`), unlocked `staleQueries` when you re-engage a topic, and tightened session craving (`takeLast(6)` + back-to-back intensity boost + explicit craving on likes/saves).
  - **No More Stuck Home Feed**: Stopped `HomeFeedCache` TTL self-extension via `updateInPlace()` on watched-video filtering and tail appends, lowered TTL to `10 min` (`15 min` for `HomeSearchPages`), rotated `HomeDiscoveryParamsPolicy` across **4 distinct YouTube search slices** (`THIS_MONTH`, `THIS_WEEK`, `THIS_MONTH + VIEW_COUNT`, `TODAY`), prioritized unseen items per lane, and always placed non-`onScreenIds` ahead of thin-feed backfill.
  - **Snappier Music Adaptation**: Lowered `MusicViewModel` shelf auto-refresh cooldown from `15 min` to `8 min` so Quick Picks and Speed Dial adapt faster during active sessions.

- **Crisp High-Resolution Music "Listen Again" & Artwork**:
  - Added `ThumbnailUrlResolver.resolveMusicThumbnailCandidates` with protocol-relative URL normalization, device URI preservation, Google CDN `w544-h544` upgrading (with raw fallback), and `i.ytimg.com` `?sqp` stripping with `hq720.jpg → sddefault.jpg → hqdefault.jpg → raw` fallback.
  - Added `MusicTrack.cardThumbnailUrl` / `MusicPlaylist.cardThumbnailUrl` (`544px`) and the reusable `MusicArtworkImage` composable with automatic `onError` fallback across **Listen Again**, On Repeat, Rotation, Rediscover, Deep Cuts, Recommended, New Releases, Speed Dial, Hero, Collection, Artist, Mosaic, and Track Row artwork.

- **Premium New Year UI & Retention Polish (Material 3 Expressive)**:
  - **Music Home**: Added a crisp subtitle and one-tap **Play all** action to *Listen Again*, plus tactile `pressScale` feedback, `surfaceContainerHigh` backing, and subtle neutral hairline framing on Music cards and Speed Dial tiles.
  - **Home Feed**: Upgraded *Continue Watching* and *Shorts* shelf headers with circular icon badges, `titleMediumEmphasized` typography, and explicit **See all** / **View all** affordances; added `"%1$s left"` remaining-time badges, neutral hairline card framing, channel + views metadata on Shorts cards, and a high-contrast primary **New videos** pill with haptic feedback.
  - **Shorts Player Chrome**: Upgraded `ShortsActionRail` to Material `48dp` touch targets, a `40dp` sound disc, and clear `primaryContainer`/`onPrimaryContainer` active Like/Save toggle pills, plus a crisp rounded pill container around the live sound waveform in `ShortsMetadataOverlay`.
