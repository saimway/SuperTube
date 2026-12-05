# SuperTube v4.0

SuperTube v4.0 introduces end-to-end **HDR10 & HLG video playback**, major refinements to the **Home, Shorts, and Music recommendation engines**, and sweeping **CPU, memory, database, and battery optimizations** across the player and feed pipelines.

## Highlights

- **End-to-End HDR10 & HLG Support**:
  - **Automatic HDR on Supported Displays**: Detects hardware HDR display and 10-bit VP9/AV1/HEVC decoder capabilities to enable HDR automatically (`Auto`), with manual `Always` and `Off` overrides in **Settings → Quality → Video → HDR playback**.
  - **True HDR Output Pipeline**: Preserves InnerTube `ColorInfo` (BT.2020, ST.2084 PQ & ARIB STD-B67 HLG, 10-bit) into Media3 DASH manifests and SABR streams, and routes HDR playback through Hardware Composer `SurfaceView` on API 26+.
  - **Distinct HDR Quality Selection & Badges**: Keeps SDR and HDR streams cleanly separated in quality selectors, adaptive ladders, and ABR switching with dedicated **HDR** pills in both the quality menu and player overlay.
- **Refined Recommendation & Ranking Algorithms**:
  - Fixed double-counted craving/topic-stopping boosts and removed redundant triple rejection-pattern evaluations per scored candidate in `NeuroScoring`, with bounded LRU `videoChannelLookup` tracking and O(N) smart diversity reranking.
  - Hardened `FlowNeuroEngine` thread safety (`sessionTopicHistory`), channel-profile-aware feature caching, O(N) watch-history bootstrap aggregation, and single-pass language detection.
  - Sanitized contextual, channel, and exploration discovery queries in `NeuroDiscovery` so domain tags (`:programming`, `:gaming`) and blocked/rejected terms never leak into search queries.
  - Improved `MusicRecommendationAlgorithm` to draw from cached Home Quick Picks first and rank/deduplicate fallback mixes rather than blindly shuffling, migrated `MusicTimeBucket` to `java.time`, and eliminated O(N²) overhead in `dedupeCanonicalSongs` and `spreadArtists`.
- **Runtime, Database, & UI Efficiency Fixes**:
  - Eliminated 5-second idle wakeup loops while paused in both video (`PlaybackTracker`) and music (`EnhancedMusicPlayerManager`) playback, plus O(N²) ExoPlayer queue shuffle scans.
  - Removed per-frame native `Path` allocations in `SquigglySlider`, stopped 4 Hz coroutine churn in `PlayerProgressSlider`, moved `QueuePullUpSheet` sheet drag state out of composition, and gated off-screen lyrics buffering spinners.
  - Upgraded `HomeFeedCacheRepository` to targeted SQL `IN (...)` metadata queries inside atomic `@Transaction` writes, removed redundant subscription and disliked-ID database queries on Home & Chip loads, synchronized `ShortsFeedPager` state, and added fast in-memory Deep Flow state caching.
