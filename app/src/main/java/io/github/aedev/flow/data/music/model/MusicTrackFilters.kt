package io.github.aedev.flow.data.music.model

private val ArtistCreditSeparator =
    Regex("""\s*(?:,|•|\bfeat\.?|\bft\.?|\bfeaturing)\s*""", RegexOption.IGNORE_CASE)

/** A song the audio player can play as music: not a video, an album row, or a clip too short or long. */
fun MusicTrack.isAudioMusicCandidate(): Boolean {
    val usableDuration = duration == 0 || duration in 30..1200
    return itemType == MusicItemType.SONG && !isVideoSong && videoId.isNotBlank() && usableDuration
}

fun List<MusicTrack>.audioMusicOnly(): List<MusicTrack> = filter { it.isAudioMusicCandidate() }.distinctBy { it.videoId }

/**
 * All canonical keys identifying this track's creators (browseIds plus case/accent/"- Topic"-folded
 * display names), so ID-keyed tracks match name-only tracks from Search/Room/DataStore.
 */
fun MusicTrack.artistIdentityKeys(): Set<String> {
    val keys = LinkedHashSet<String>()
    channelId.trim().takeIf { it.isNotEmpty() }?.let(keys::add)
    for (credit in artists) {
        credit.id?.trim()?.takeIf { it.isNotEmpty() }?.let(keys::add)
        musicArtistKey(credit.name).takeIf { it.isNotEmpty() }?.let(keys::add)
    }
    val rawArtist = artist.trim()
    if (rawArtist.isNotEmpty()) {
        musicArtistKey(rawArtist).takeIf { it.isNotEmpty() }?.let(keys::add)
        rawArtist.split(ArtistCreditSeparator).forEach { part ->
            musicArtistKey(part).takeIf { it.isNotEmpty() }?.let(keys::add)
        }
    }
    return keys
}

/** True when both tracks share any browseId or normalized artist identity key. */
fun MusicTrack.sharesArtistWith(other: MusicTrack): Boolean {
    val otherKeys = other.artistIdentityKeys()
    if (otherKeys.isEmpty()) return false
    return artistIdentityKeys().any { it in otherKeys }
}

/**
 * Reorders [this] so every distinct creator places one top track before any creator gets a second
 * slot, preserving relative order within both waves.
 */
fun List<MusicTrack>.prioritizeDistinctArtists(): List<MusicTrack> {
    if (size <= 1) return this
    val seenArtists = HashSet<String>()
    val primary = ArrayList<MusicTrack>(size)
    val secondary = ArrayList<MusicTrack>()
    for (track in this) {
        val keys = track.artistIdentityKeys()
        if (keys.isEmpty() || keys.none { it in seenArtists }) {
            seenArtists.addAll(keys)
            primary.add(track)
        } else {
            secondary.add(track)
        }
    }
    if (secondary.isEmpty()) return primary
    primary.addAll(secondary)
    return primary
}
