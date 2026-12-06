# SuperTube v4.2

SuperTube v4.2 delivers major **YouTube Music algorithm & active-song stability fixes** and a **fast, resilient SuperTube Home feed overhaul** engineered to eliminate false *"Couldn't refresh your feed"* errors and keep both feeds feeling natural, responsive, and true to YouTube.

## Highlights

- **YouTube Music Algorithm & Active Song Retention**:
  - **No More Vanishing Active Songs**: `Media3MusicService` no longer misclassifies tapping another song (`PLAYLIST_CHANGED`) or pausing/closing early as a 48-hour track skip, and protects favorite and multi-play tracks (`>= 2` plays) from skip-banning and accidental language penalties.
  - **Session-Stable Quick Picks & Speed Dial**: Added `MusicBrainEngine.negativeFeedbackVersion` and a 15-minute session cooldown in `MusicViewModel` so suggestions stop jumping rapidly after every single song transition, while explicit dislikes, blocks, and radio skips remove only the affected items cleanly in place (and pull-to-refresh resets immediately).
  - **Active-Session Heavy Rotation Boost**: Added active-session recency boosting inside `MusicBrainRanker` for `SURFACE_HEAVY_ROTATION`, kept the active track prioritized in Speed Dial, preserved thin shelves cleanly (`>= 2` items), and relaxed Quick Picks seed exclusions.
- **SuperTube Home Feed Reliability & YouTube-Like Discovery**:
  - **Eliminated False Blank-Date & Locale Drops**: Rewrote `HomeFeedFilters.isRecentHomeSuggestion` to honor `RelativeUploadDateParser` across localized dates and fail open when `/next` related or search cards omit `publishedTimeText`, stopping mass silent drops of valid YouTube recommendations.
  - **Eliminated 4s Related-Graph Timeouts**: Added `YouTubeRepository.getRelatedCandidatesFast` (skipping blocking secondary collaborator `/next` lookups during feed assembly) and raised `RELATED_FETCH_TIMEOUT_MS` (8s) and `SEARCH_TIMEOUT_MS` (12s).
  - **Real Pull-to-Refresh & Multi-Stage Feed Recovery**: Added `HomeSearchPages.refreshPage` and passed `resetDepth = !forceRefresh` so every pull-to-refresh fetches deeper search continuations instead of repeating stale page-1 cards; promoted Wave 2 queries (`5` Wave-1 queries), added a `bypassSeenGate` + reserve fallback pass (keeping all user exclusions), and ran parallel starter recovery *before* ever emitting *"Couldn't refresh your feed"*.
