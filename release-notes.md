# SuperTube v4.5 — Movies & TV My List, Moods Browse Restoration & Deep Stability Pass

SuperTube v4.5 introduces a persistent **My List** watchlist and pull-to-refresh for Movies & TV Shows, restores missing songs and full menu/Play All support on Music Moods & Genres browse pages, speeds up Music Home cold starts, and eliminates a wide sweep of crash hazards, thread-pool leaks, and per-call allocations across the codebase.

## Highlights (v4.5)

- **Movies & TV Shows — Persistent "My List" & Pull-to-Refresh**:
  - Save or remove any movie or TV series with a tactile **My List / In My List** toggle on `MovieDetailScreen` and `TvDetailScreen`.
  - Browse and manage saved titles from a dedicated Material 3 Expressive **My List** poster shelf on both the Movies and TV Shows tabs, complete with rating badges, item counts, one-tap removal, and clear-all confirmation.
  - Added `FlowPullToRefreshBox` to both Movies and TV Shows feeds so you can refresh trending and catalog shelves anytime.

- **Restored Moods & Genres Music Browse Pages + Instant Music Cold Start**:
  - Fixed `YouTube.browse` / `BrowseResult.fromBrowseResponse` so Moods & Genres pages no longer silently drop songs (`musicTwoRowItemRenderer` songs, `musicResponsiveListItemRenderer` carousels, and `musicShelfRenderer` list shelves).
  - Enabled **Play all** shelf actions and full song/collection overflow and long-press menus on `YouTubeBrowseScreen` (both mobile and TV routes).
  - `EnhancedMusicScreen` now renders locally cached Speed dial, Song mixes, and Listen Again shelves immediately on cold start instead of stalling behind full-screen shimmer until network shelves finish.

- **Crash Safety, Memory & Battery Hardening**:
  - Fixed an off-by-one `IndexOutOfBoundsException` in `YouTube.library` (`tabs.size >= tabIndex`) and removed `!!` crash bombs across `YouTube.kt`, `LyricsHelper`, `LrcRedLyricsProvider`, `YouTubeRepository`, `MovieDetailScreen`, and `TvDetailScreen`.
  - Hoisted repeated `Json { ... }` instantiations across `NeuroStorage`, `NeuroContentStore`, `NeuroCoWatchStore`, `NeuroCategoryStore`, `NeuroNeighbourStore`, `BlockedChannelNameStore`, and `DismissedVideoStore`.
  - Reused shared lazy `OkHttpClient` instances in LAN Sync (`Pipes` and `LanSync`) to eliminate per-dial connection/thread-pool leaks.
  - Migrated `FormatUtils` and `YouTubeRepository` off per-call `SimpleDateFormat` and inline `Regex` allocations to immutable `DateTimeFormatter` and precompiled patterns.
  - Switched `ShortsScreen`, `ShortsReelPage`, `ShortsReelPageState`, and `ShortsReelEffects` to lifecycle-aware `collectAsStateWithLifecycle()`.
  - Rethrew swallowed `CancellationException`s (`YouTubeBrowseViewModel`, `InnertubeMusicService`), replaced `e.printStackTrace()` with structured `Log.w` logging (`InnertubeMusicService`, `TTMLParser`, `EnhancedMusicPlayerManager`, `PictureInPictureHelper`), and hardened Kotlin `init`-order safety in `DownloadSettingsViewModel` and `QuickActionsViewModel`.

---

# SuperTube v4.4 — Music Redesign, Working Mood Tabs & Reliability Audit

SuperTube v4.4 brings a refreshed, frictionless Material 3 Expressive **Music Home** experience, fixes the top mood/vibe tabs end-to-end, upgrades the music recommendation engine with slow-drift Song mixes and taste-adjacent discovery, and hardens efficiency and crash safety across the codebase.

## Highlights (v4.4)

- **Original Material 3 Expressive Music Home**:
  - **Song mixes (Suggestions)** now leads the top of Music Home as a snapping 4-row horizontal deck with `Play all` and per-row overflow menus.
  - **Speed dial** right below Song mixes is now a crisp **3×3 paged visual artwork grid** (up to 27 frequent plays across 3 pages) with animated pill page indicators, clean scrim captions, and a header **Shuffle** button.
  - Smooth scroll-to-top transitions when switching mood tabs and instant restore of your main Music Home when deselecting a tab.

- **Working Mood & Vibe Subsections (`Relax`, `Party`, `Energize`, `Feel good`, `Workout`, etc.)**:
  - Fixed the root InnerTube parser bug that silently dropped `musicResponsiveListItemRenderer` carousels and `musicShelfRenderer` list shelves on mood pages.
  - Added resilient `getMoodChipFeed` with custom `browseId` support, safe null handling, automatic song+playlist fallbacks, 10-minute in-memory caching, rapid-tap job cancellation, and taste-ranked mood sections.
  - Switching into a mood tab now opens a dedicated mood-filtered view (3×3 visual grid + 4-row Song mixes + mood shelves) without duplicate-shelf filtering hiding results.

- **Smarter, Calmer Music Recommendations**:
  - **Slow-Drift Suggestions**: Automatic Song mixes refreshes now keep Page 1 anchored, immediately prune skipped/hidden tracks, and gently rotate at most 25% of remaining slots (max 4 tracks per cycle) on a calm cadence (18 min cooldown or 3+ listens). Manual pull-to-refresh or cold start performs a full rebuild.
  - **Fans-Also-Like Graph Adjacency**: `MusicBrainRanker` now incorporates YouTube's cached `artistRelated` edges in scoring and `isTasteAdjacent(...)` so related artists become true taste-adjacent discovery.
  - **Gentle Intra-Session Satiety**: Tracks played within the last 25 minutes are lightly damped (`0.82x`) on Quick Picks once the brain is warm — keeping Suggestions fresh while leaving Heavy Rotation / On Repeat completely undamped.

- **Codebase Reliability, Battery & Thread-Safety Fixes**:
  - Reused `ProxyAwareClient` in `SponsorBlockRepository` and `PoTokenWebView` to eliminate per-request `OkHttpClient` thread/connection pool leaks.
  - Replaced thread-unsafe shared `SimpleDateFormat` instances in `FlowCrashReportFormatter` and `PlayerDiagnostics` with immutable `DateTimeFormatter`.
  - Switched `EnhancedMusicScreen`, `ArtistRoute`, `ArtistItemsScreen`, `MoodsAndGenresScreen`, `MusicSearchScreen`, `MusicSearchBody`, and `YouTubeBrowseScreen` to lifecycle-aware `collectAsStateWithLifecycle()`.
  - Rethrew swallowed `CancellationException`s in `MusicRecommendationAlgorithm` and `SponsorBlockRepository` and replaced `e.printStackTrace()` with `Log.w`.
  - Hoisted hot-path `Regex(...)` allocations in `LyricsUtils` and `LyricsMatching` to precompiled constants.
  - Removed `!!` crash bombs in `YouTube.home`, `ChannelMemory`, `ShortsFeedOrdering`, `HomeFeedMixer`, and `HomeSearchPages`.

---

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
