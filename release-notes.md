# SuperTube v3.9

SuperTube v3.9 delivers a major adaptive upgrade to the Music Speed Dial, Radio, Quick Picks, Home Video, and Shorts recommendation engines, eliminating click distortion and single-creator saturation while keeping real-time adaptation fast and responsive.

## Highlights

- **Listening-Gated Music Learning & Speed Dial Diversity**:
  - Clicking a song in Speed Dial or Quick Picks no longer writes 0-ms history or instantly distorts your recommendations.
  - `Media3MusicService` now records verified Music history and taste signals only after genuine listening time, while early exits (`2.5s` to `<25%`) log abandon cooldowns without rewarding the track or creator.
  - `MusicTrack.artistIdentityKeys()` bridges channel/browse IDs, credited artists, and featured collaborations (`feat.` / `ft.`) so artist caps and spacing apply consistently across every music source.
  - Speed Dial prioritizes one track per creator before repeats and adapts smoothly from verified listening, time-of-day patterns, favorites, and heavy rotation.
- **Similar-Creator Music Radio & Quick Picks**:
  - Starting Music playback or Radio counts the seed song against `MAX_TRACKS_PER_ARTIST`, enforces lead-slot artist cooldowns, filters avoided languages, and pulls in related recommendations from different creators when a seed mix is too narrow.
  - Quick Picks reacts to verified `MusicBrainEngine.tasteVersion` updates instead of rewriting shelves on every tap, placing diverse similar-artist lanes ahead of same-artist repetition.
- **Home Video Feed & Search Immunity (`FlowNeuroEngine`)**:
  - Expanded utility test query detection (`bitrate`, `buffering`, `benchmark`, `sound`, `audio`, `check`, `refresh`, `rate`) and honored Search History toggles so technical test searches never hijack Home or Shorts.
  - Video clicks (`CLICK`) no longer write topic evidence or mutate channel affinity before actual watch depth accrues, and rejection/avoidance penalties are applied after momentum/exploration boosts.
  - Deepened Home history seed reads for real watches, enforced minimum progress thresholds on Watch Again (`>=20%`) and New To You (`>=15%`), preserved years on Trending queries, and paused impression dwell timers while the player sheet is expanded.
- **Real-Time Shorts Adaptation**:
  - Fixed stale state capture inside `ShortsReelEffects` so swipe progress, abandon, and dwell signals always apply to the active Short.
  - Wired Shorts-specific consecutive skip tracking (`shortsConsecutiveSkips >= 3`) into the Fatigue Dial, omitted long-form format modifiers from Shorts discovery queries (`forShorts = true`), removed disliked Shorts from chain seeds, and enforced avoided-language filtering in `ShortsFeedAssembly`.
