# SuperTube v4.1

SuperTube v4.1 delivers targeted **recommendation accuracy fixes**, **Music and Shorts personalization upgrades**, and **concurrency, database, and Compose rendering optimizations** across the Home, Shorts, and Music pipelines.

## Highlights

- **Neuro Engine & Discovery Accuracy**:
  - **Clean Rejection & Deep Flow Guards**: Prunes rejected and disliked topics from active session history and cravings on `markNotInterested` / `DISLIKED`, enforces Deep Flow learning pauses in `onShortDwell`, tracks true idle timeouts without dropping active sessions, and resets caches/avoided languages properly on brain import.
  - **Whole-Token Craving & Discovery Filtering**: Prevents raw substring false positives (such as `"art"` matching `"cartoon"`) in craving/topic-stopping boosts, precomputes category topic sets in `NeuroDiscovery`, excludes blocked/suppressed/low-score channels from niche queries, validates craving sanitization against active rejections, and enforces `maxQueries` caps across all selection phases.
  - **Home Taste & Ranking Accuracy**: Parses pipe-joined `topicAffinities` and established interests accurately in `HomeFeedRanking.feedTasteProfile`, preserves pinned craving queries across `forceRefresh`, and filters cold-start Home fallbacks through `FeedExclusions`.
- **Music & Shorts Personalization Fixes**:
  - **Music Mixes, Heavy Rotation & Deduplication**: Fixed `MusicTitleKey` after-dash canonical matching (`dashB == keyB`), reused prepared canonical matchers across `MusicQuickPicks` and `MusicRadioPlanner`, applied dislike/skip cooldown filtering to `MusicBrainMixes` and `MusicBrainRanker.heavyRotation`, and ranked uncomposed Quick Picks sections in `MusicViewModel`.
- **Performance, SQLite & Compose Efficiency**:
  - **Eliminated O(N²) & Lock Contention**: Replaced O(N²) queue shifting in `spaceByChannel`, `spaceShortsByChannel`, `MusicBrainRanker.spreadArtists`, and fallback mixes; removed redundant per-seed `DELETE` writes from parallel `HomeFeedCacheRepository.loadRelated` lookups; and eliminated repeated folding/tokenization in `NeuroLanguages`.
  - **UI & Coroutine Hardening**: Moved `ShortsActionRail` disc rotation into `Modifier.graphicsLayer` to prevent 60–120 Hz recomposition, synchronized `ShortsFeedPager` refill pool checks, serialized overlapping `MusicViewModel` refreshes, evicted cancelled `SessionFetchCache` futures, and ensured `CancellationException` propagates cleanly instead of being swallowed.
