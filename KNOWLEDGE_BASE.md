# SuperTube Project Knowledge Base & Architecture Reference

> [!IMPORTANT]
> **To any AI Assistant in a new conversation:**
> Read this document first. It preserves all critical architectural decisions, constraints, fixed regressions, signing details, and development/release workflows for **SuperTube** (`saimway/SuperTube`).

---

## 1. Project Overview & Environment Rules

* **Project:** SuperTube (formerly Flow) — An Android video & music player with Netflix-style movies, YouTube client, local media, lyrics, sync, and hybrid client-side recommendation engine (`FlowNeuroEngine` + `MusicBrainEngine`).
* **Flavors:** `github` (in-app updater enabled) and `foss` (no updater).
* **Package Name / Application ID:** `io.github.aedev.flow` / `com.supertube`
* **Current Version:** `4.5` (`versionCode = 36`, `versionName = "4.5"`)
* **Repository:** `saimway/SuperTube` (`origin/main`)

### Build & Verification Environments (Termux vs. Linux VM / CI)
* **On-device Termux (Android):** Do **not** run `./gradlew` builds locally on low-RAM Termux devices to avoid OOM freezes. Use Termux strictly for code edits, `git`, and downloading CI artifacts with `gh`.
* **Linux Dev VM / Cloud Sandbox (JDK 21 + Android SDK) & GitHub Actions CI:** Run flavor-prefixed Gradle checks directly before pushing whenever the SDK & toolchain are available:
  * `./gradlew ktlintCheck` (Spotless Kotlin/Gradle formatting ratchet; run `./gradlew spotlessApply` if needed)
  * `./gradlew :app:testGithubDebugUnitTest` (includes all recommendation & Shorts benchmarks)
  * `./gradlew :app:compileGithubDebugKotlin :app:compileFossDebugKotlin`
* **Never run bare `assembleDebug` or `testDebugUnitTest`** — always use flavor-prefixed tasks (`Github` or `Foss`).

### Git Push Rule: Always Use `git` CLI
* **DO NOT use GitHub MCP (`push_files` / `create_or_update_file`)** to push large files or multi-file changes.
* **NEVER split source files** (e.g., `HomeViewModel.kt`, `FlowNeuroEngine.kt`) purely to fit tool payload limits.
* **Push all changes together in a single clean commit via `git` CLI** (`git commit` + `git push origin main`).

### Code Quality & Design Standards (Material 3 Expressive + Anti-Slop)
* **Zero Slop UI Rules:** No gradients (`Brush.linearGradient`, etc.), no `Modifier.blur`/glassmorphism, no fake drop shadows/glows, no colored card borders (neutral `outline`/`outlineVariant` only), and no arbitrary `Color(0xFF...)` hex literals at UI call sites (use `MaterialTheme.colorScheme` / `ui/theme/` tokens only).
* **Localization:** All user-facing strings MUST live in `app/src/main/res/values/strings.xml` and be accessed via `stringResource(...)` / `context.getString(...)`. Never edit non-English locale `strings.xml` files.
* **Frame Discipline:** Gate continuous animations on visibility (`isActive && isPlaying`), read animated fractions only in layout/draw phases (`graphicsLayer { ... }`), keep `WhileSubscribed(5_000)` on ViewModel state flows, and avoid touching Room schemas without migrations.
* **Kotlin Init-Order Safety:** Always declare ALL member properties (`MutableStateFlow`, `StateFlow`, `SharedFlow`, caches, counters, `Job?`, `@Volatile` flags) **above `init {}`** and **above any property initializer that references them**. Coroutines launched in `init {}` on background dispatchers (`Dispatchers.Default` / `IO` / `networkIO`) can otherwise observe `null` references and throw `NullPointerException` (e.g., the v4.3 `MusicViewModel` `combine(..., ytListenAgainCache)` crash fixed in v4.3.1).

---

## 2. Release Signing & Keystore Architecture

* **Keystore Location:** `supertube.keystore` in repository root.
* **Credentials:**
  * Store Password: `supertube`
  * Key Alias: `supertube`
  * Key Password: `supertube`
  * Certificate Owner: `CN=SuperTube, OU=SuperTube, O=SuperTube, C=US`
  * SHA-256 Fingerprint: `B4:F6:B2:60:BE:AE:66:D8:41:C6:8B:B2:AB:3E:CB:30:66:6C:73:07:D3:A2:C0:82:F6:7E:5C:E1:7D:76:82:76`
* **Signing Scheme:** v1, v2, and v3 schemes are active in `app/build.gradle.kts`, and CI verifies the signed APK against `EXPECTED_SIGNER_SHA256` (`b4f6b260beae66d841c68bb2ab3ecb30666c7307d3a2c082f67e5ce17d768276`).
* **Base App Status:** All future builds sharing this keystore upgrade in-place on-device with zero signature mismatches.

---

## 3. Play Protect & Updater Fixes

1. **Eliminated High-Risk Permission:** Removed `<uses-permission android:name="android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION" />` from `app/src/github/AndroidManifest.xml`.
2. **Disabled Silent Auto-Updates:** Removed `setRequireUserAction(USER_ACTION_NOT_REQUIRED)` from `AppUpdateInstaller.kt` so Android always presents the standard `[Cancel]` / `[Update]` dialog.
3. **Preserved Storage Access:** Retained `android.permission.MANAGE_EXTERNAL_STORAGE` in `app/src/main/AndroidManifest.xml` and original prompt logic in `DownloadLauncher.kt`.
4. **Purged External GitHub Links:** Removed external repository URLs and "All releases on GitHub" buttons from UI views (`ChangelogSheet.kt`, `AboutScreen.kt`, `AboutIndex.kt`, `ReleaseNotes.kt`, `CrashSummary.kt`).

---

## 4. Movie Player Hardened Anti-Pop-Ad Engine

Located in `MoviePlayerScreen.kt`:
* **Strict Navigation Lockdown:** Confines WebViews to verified streaming provider domains; external ad redirects are dropped.
* **Defused Popup APIs:** Injected JS neutralizes `window.open`, popunders, `alert`, `confirm`, `prompt`, and simulated clicks.
* **Click-Trap MutationObserver:** Continuously removes floating ad banners, transparent overlay traps (`z-index >= 1000`), and hijacked pointer events.
* **60+ Streaming Ad Network Blocklist:** Network interceptor blocks known tracking and ad domains.
* **Seek & Resume Memory:** Pure black canvas avoids white flashes on seek, persisting playback position per title.

---

## 5. CI/CD & Automatic Release Flow (`.github/workflows/build.yml`)

> [!NOTE]
> Contrary to older versions of this doc, **pushing to `main` after bumping `versionName` in `app/build.gradle.kts` AUTOMATICALLY tags and publishes a public GitHub Release** — no manual `git tag` push is required.

```mermaid
flowchart TD
    A["Edit code, bump versionCode/versionName, update release-notes.md & changelog"] --> B["Verify ktlintCheck, unit tests & compiles (VM/CI)"]
    B --> C["Single git commit & git push origin main"]
    C --> D["GitHub Actions runs :app:testGithubDebugUnitTest"]
    D --> E["Builds & signs :app:assembleGithubRelease (verifies EXPECTED_SIGNER_SHA256)"]
    E --> F["Uploads supertube-release-apk artifact"]
    F --> G{"Tag v<versionName> exists on origin?"}
    G -- No --> H["CI auto-tags v<versionName> & publishes GitHub Release with release-notes.md"]
    G -- Yes --> I["Artifact-only build (no new public release)"]
```

### Quick Reference Commands
* **Check Recent CI Runs / Watch Live Build:**
  ```bash
  gh run list --limit 5
  gh run watch <RUN_ID> --exit-status
  ```
* **Download Built Release APK Artifact:**
  ```bash
  gh run download <RUN_ID> -n supertube-release-apk -D /tmp/supertube_build
  ```
* **Example Release Bump (v4.3):**
  1. Update `versionCode = 33` and `versionName = "4.3"` in `app/build.gradle.kts`.
  2. Add `app/src/main/assets/changelog/v4.3.txt` and update `release-notes.md`.
  3. Commit and push to `origin main`; CI tests, signs, tags `v4.3`, and publishes the release automatically.

---

## 6. v4.3 Architecture Highlights

### High-Resolution Music Artwork Pipeline
* `ThumbnailUrlResolver.resolveMusicThumbnailCandidates(videoId, rawUrl, size)` normalizes protocol-relative URLs (`//...`), leaves device URIs untouched, upgrades Google CDN (`googleusercontent.com` / `ggpht.com`) URLs to `w{size}-h{size}` with raw fallback, and strips `?sqp=...` on `i.ytimg.com` video songs with ordered fallback (`hq720.jpg → sddefault.jpg → hqdefault.jpg → raw`).
* Size constants: `MUSIC_THUMBNAIL_LIST_SIZE = 256`, `MUSIC_THUMBNAIL_CARD_SIZE = 544`, `MUSIC_THUMBNAIL_HERO_SIZE = 1080`.
* `MusicTrack.cardThumbnailUrl` / `MusicPlaylist.cardThumbnailUrl` feed `MusicTrackCardShelf` (*Listen Again*, On Repeat, Rotation, Rediscover, Deep Cuts, Recommended, New Releases, etc.), `MusicCollectionShelf`, and `MusicArtistShelf`.
* Reusable `MusicArtworkImage` (in `MusicThumbnail.kt`) performs automatic `onError` candidate stepping across `MusicCollectionCard`, `MusicTrackItem`, `MusicHeroCard`, `MusicMosaicThumbnail`, `MusicThumbnail`, and `SpeedDialSection`.

### Adaptive Recommendation Engine (Home, Shorts & Music)
* **`FlowNeuroEngine.adaptationVersion: StateFlow<Long>`** increments on meaningful signals (`WATCHED`, `LIKED`, `SAVED`, `DISLIKED`, `SKIPPED`, `markNotInterested`, `onSearchQuery`, `onChannelSubscriptionChanged`, `onShortDwell`, block/unblock, `resetBrain`).
* **`NeuroVectorMath.SHORTS`** (`saturation = 4.0`, `halfLife = 35.0`, `maxTopics = 80`) prevents Shorts learning wipeout while keeping `SHORTS_LEARNING_PENALTY` on long-form `globalVector`/`recentVector` intact (`NeuroLearningBenchmarkTest`).
* **Responsive Session Craving & Discovery (`NeuroDiscovery.kt`):**
  * `getSessionIntent()` evaluates `sessionTopicHistory.takeLast(6)` and lifts back-to-back repeats to `>= 0.55f`; `LIKED`/`SAVED` set explicit craving for 20 min and clear overlapping `staleQueries`.
  * `addRecentInterestQueries` surfaces confirmed `recentVector` topics (`positiveSignals >= 1`, `positiveScore >= 0.55`, never leaking half-watched traces or phrase-superseded single words).
  * `freshnessWords(currentYear)` computes years dynamically (no hardcoded `"2025"`).
  * `forShorts` queries use `shortsVector` threshold `0.05`, up to `4` queries, confidence `0.65..0.96`.
* **Home Feed Freshness (`HomeFeedCache`, `HomeDiscoveryParamsPolicy`, `HomeFeedAssembly`, `HomeViewModel`):**
  * `HomeFeedCache` TTL is `10 min`, tracks `adaptationVersion`, and exposes `updateInPlace()` so watched-history removals and tail appends never self-extend TTL.
  * `HomeSearchPages` TTL is `15 min`.
  * `HomeDiscoveryParamsPolicy` rotates 4 distinct slices (`THIS_MONTH`, `THIS_WEEK`, `THIS_MONTH + VIEW_COUNT`, `TODAY`).
  * `buildHomeFeedLanes` prioritizes unshown items per lane; `assembleHomeFeed` always prefers non-`onScreenIds` before thin-feed bottom backfill.
  * `HomeViewModel` observes `adaptationVersion` to re-rank below-viewport tail items and stage fresh adapted feeds silently into `pendingFeed` ("New videos" pill).
* **Shorts Live Adaptation (`ShortsViewModel`, `ShortsFeedPager`, `ShortsFeedRepository`):**
  * `toggleLike` passes `signalVideo = video.copy(isShort = true)` (deduped against `wantMoreLikeThis`) and pivots immediately.
  * `adaptInRealTime(..., aggressivePivot)` resets `discoveryExhausted`/`discoveryDepth`, re-ranks all 4 lanes, and trims stale non-explicit chains/buffers on 3+ rapid skips.
  * `ShortsFeedRepository` observes `adaptationVersion` on `openFeed`/`nextPage`.
* **Music Adaptation:** `MusicViewModel.shelfAutoRefreshCooldownMs` lowered from `15 min` to `8 min`.

---

## 7. v4.4 Architecture & Reliability Standards

### Mood/Vibe Subsections & InnerTube Home Parsing
* **`HomePage.Section.fromMusicCarouselShelfRenderer`** parses **both** `musicTwoRowItemRenderer` and `musicResponsiveListItemRenderer` (via `RelatedPage.fromMusicResponsiveListItemRenderer`). Previously ignoring `musicResponsiveListItemRenderer` silently dropped YouTube Music's `"Quick picks"`, `"Song mixes"`, and mood-filtered song carousels.
* **`HomePage.Section.fromMusicShelfRenderer`** parses list-style mood shelves returned on InnerTube mood pages.
* **`YouTube.home(..., browseId = "FEmusic_home")`** supports custom `browseId`, eliminates the `sectionListRender?.contents!!` NPE crash bomb, and parses both carousel and list shelf renderers in `home()` and `homeContinuation()`.
* **`MusicRecommendationAlgorithm.getMoodChipFeed(chip)`** tries `youTube.home(params, browseId)` first, supplements playlist-only mood results with mood song searches, and falls back to parallel song + community playlist searches (`getMoodFallbackSections`) when `endpoint == null` or InnerTube returns empty. `defaultMoodChips()` ensures the top mood row renders immediately on cold start.
* **`MusicViewModel.setHomeChip(chip)`** cancels in-flight `chipFilterJob`, serves a 10-minute `chipSectionCache`, taste-ranks songs via `musicBrain.rankTracks(..., "quick_picks")`, populates dedicated `chipSections` / `isChipLoading` / `chipError` state (wired into `withHiddenArtists` & `withUniqueLazyContent`), and restores Main Music Home instantly on deselect without reloading.
* **`MusicHomeFeed`** renders a dedicated mood-filtered view (3×3 mood grid + 4-row Song mixes + remaining mood shelves without `isDuplicateOfADedicatedShelf()` stripping) whenever `selectedHomeChip != null`.

### Material 3 Expressive Music Home, Slow-Drift Suggestions & 3×3 Speed Dial
* **Main Music Home order** (below top mood chips): **Song mixes** (4-row snapping `MusicTrackShelf` with `Play all` + per-row overflow `⋮` menu) → **Speed dial** (original M3 Expressive **3×3 paged visual artwork grid**, up to 27 tiles / 3 pages, animated pill page indicators, header **Shuffle** button, solid `artworkScrim(0.68f)` bottom caption strip — zero gradients/blur/colored borders) → Your Library → Listen Again → On Repeat → Rotation → Rediscover → Deep Cuts → Artists For You → `sectionOrder` (skipping `HomeSectionType.QUICK_PICKS` to avoid duplicate emission).
* **Slow-Drift Suggestions (`MusicHomeShelvesPolicy.evolveSuggestionsSlowly`):** Automatic refreshes run on a calm cadence (`18 min` cooldown or `3+` counted listens via `listensSinceSuggestionsEvolve`), keep Page 1 (slots `0..3`) anchored, immediately prune skipped/disliked/hidden tracks and backfill gaps, and rotate at most `25%` of tail slots (max `4` slots per cycle). Cold start (`existing.size < 8`) or manual pull-to-refresh runs a full rebuild.
* **`MusicBrainRanker` Retention Upgrades:**
  * `relatedGraphScore` & `adjacencyScore` incorporate YouTube's cached `brain.artistRelated` ("fans also like") edges into both candidate scoring and `isTasteAdjacent(...)` discovery classification.
  * Gentle intra-session satiety (`0.82x` for tracks played within `25 min` when `brain.totalPlays >= 5`) runs **only** on `SURFACE_QUICK_PICKS`, leaving `SURFACE_HEAVY_ROTATION` / On Repeat undamped.

### Codebase Efficiency & Safety Fixes
* **No per-call `OkHttpClient` leaks:** `SponsorBlockRepository` and `PoTokenWebView` reuse `ProxyAwareClient`.
* **Thread-safe date formatting:** `FlowCrashReportFormatter` and `PlayerDiagnostics` use immutable `java.time.format.DateTimeFormatter` instead of shared `SimpleDateFormat` instances.
* **Lifecycle-aware UI collection:** `EnhancedMusicScreen`, `ArtistRoute`, `ArtistItemsScreen`, `MoodsAndGenresScreen`, `MusicSearchScreen`, `MusicSearchBody`, and `YouTubeBrowseScreen` use `collectAsStateWithLifecycle()`.
* **Coroutine cancellation hygiene:** `MusicRecommendationAlgorithm` and `SponsorBlockRepository` rethrow `CancellationException` and log warnings via `Log.w` instead of `e.printStackTrace()`.
* **Precompiled regexes & null safety:** Hot-path regexes in `LyricsUtils` and `LyricsMatching` are hoisted to `private val` constants; `!!` crash bombs removed from `YouTube.home`, `ChannelMemory`, `ShortsFeedOrdering`, `HomeFeedMixer`, and `HomeSearchPages`.

---

## 8. v4.5 Architecture, Features & Stability Updates

### Movies & TV Shows — Persistent "My List" & Pull-to-Refresh
* **`MoviePlaybackManager` Watchlist Persistence (Zero Room Schema Changes):** Added `SavedMediaItem`, reactive `watchlistMoviesFlow` / `watchlistTvFlow` `StateFlow`s, synchronized `init()`, and `isInWatchlist`, `toggleWatchlist`, `removeFromWatchlist`, `clearMovieWatchlist`, and `clearTvWatchlist` backed by `SharedPreferences` JSON (`watchlist_movies_json`, `watchlist_tv_json`, capped at 100 items newest-first).
* **M3 Expressive UI (`WatchlistShelfRow.kt`, `MoviesScreen.kt`, `MovieDetailScreen.kt`, `TvDetailScreen.kt`):**
  * `WatchlistShelfRow` renders a 2:3 poster shelf with count pill, rating chip, one-tap removal, and clear-all confirmation on both the Movies and TV Shows tabs.
  * `MovieDetailScreen` and `TvDetailScreen` include tactile **My List / In My List** toggle buttons with haptic feedback, safe null-handling (no `detail!!` / `savedRecord!!`), and localized resume strings.
  * `MoviesScreen` wraps both Movies and TV Shows feeds in `FlowPullToRefreshBox`.

### Moods & Genres Browse Restoration + Instant Music Cold Start
* **`BrowseResult.fromBrowseResponse`** (in `innertube/pages/BrowseResult.kt`) parses `gridRenderer` items (including `isSong` via `HomePage.Section.fromMusicTwoRowItemRenderer` and playlist fallback), `musicCarouselShelfRenderer` (both `musicTwoRowItemRenderer` and `musicResponsiveListItemRenderer`), and `musicShelfRenderer` list shelves.
* **`YouTubeBrowseScreen`** (and mobile/TV routes in `MusicNavigation.kt` & `TvMusicRoutes.kt`) wires `LocalMusicMenus` for song/collection overflow & long-press menus and adds `MusicSectionAction.PlayAll` on song-only shelves. `YouTubeBrowseViewModel` rethrows `CancellationException`.
* **`EnhancedMusicScreen`** checks `forYouTracks`, `speedDialTracks`, and `listenAgain` in `isInitialLoading` so locally available shelves render immediately on cold start without blocking on network shimmer.

### Deep Efficiency, Thread-Safety & Crash Hardening
* **`YouTube.kt`:** Fixed off-by-one `IndexOutOfBoundsException` in `library()` (`tabs.size >= tabIndex` → `tabs?.getOrNull(tabIndex)` via unit-testable `parseLibraryResponse`) and eliminated remaining `!!` crash bombs across `album`, `albumSongs`, `artistItemsContinuation`, `playlist`, `moodAndGenres`, `library`, `libraryContinuation`, `libraryRecentActivity`, `uploadCustomThumbnailLink`, `next`, `transcript`, and `accountInfo`.
* **Hoisted `Json` Serializers:** Eliminated per-call `Json { ... }` allocations in `NeuroStorage`, `NeuroContentStore`, `NeuroCoWatchStore`, `NeuroCategoryStore`, `NeuroNeighbourStore`, `BlockedChannelNameStore`, and `DismissedVideoStore`.
* **LAN Sync `OkHttpClient` Reuse:** Shared lazy `OkHttpClient` instances in `sync2/linking/Pipes.kt` and `sync2/lan/LanSync.kt`.
* **Date & Regex Hygiene:** Migrated `FormatUtils` and `YouTubeRepository` off per-call `SimpleDateFormat` & inline `Regex` to immutable `DateTimeFormatter` and precompiled `RELATIVE_TIME_REGEX`.
* **Lifecycle, Cancellation & Init-Order:** Switched `ShortsScreen`, `ShortsReelPage`, `ShortsReelPageState`, and `ShortsReelEffects` to `collectAsStateWithLifecycle()`; removed `!!` in `LyricsHelper` and `LrcRedLyricsProvider`; replaced `e.printStackTrace()` with `Log.w` (and `CancellationException` rethrow / interrupt restoration) in `InnertubeMusicService`, `TTMLParser`, `EnhancedMusicPlayerManager`, and `PictureInPictureHelper`; moved post-`init` properties above `init {}` in `DownloadSettingsViewModel` and `QuickActionsViewModel`.

