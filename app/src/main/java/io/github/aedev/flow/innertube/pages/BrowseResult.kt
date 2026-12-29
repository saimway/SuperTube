package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.GridRenderer
import io.github.aedev.flow.innertube.models.MusicShelfRenderer
import io.github.aedev.flow.innertube.models.MusicTwoRowItemRenderer
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.innertube.models.filterExplicit
import io.github.aedev.flow.innertube.models.filterVideoSongs
import io.github.aedev.flow.innertube.models.response.BrowseResponse

data class BrowseResult(
    val title: String?,
    val items: List<Item>,
) {
    data class Item(
        val title: String?,
        val items: List<YTItem>,
    )

    companion object {
        fun fromBrowseResponse(response: BrowseResponse): BrowseResult {
            val sections =
                response.contents
                    ?.singleColumnBrowseResultsRenderer
                    ?.tabs
                    ?.firstOrNull()
                    ?.tabRenderer
                    ?.content
                    ?.sectionListRenderer
                    ?.contents
                    .orEmpty()
                    .mapNotNull { content ->
                        when {
                            content.gridRenderer != null -> {
                                val parsed =
                                    content.gridRenderer.items
                                        .mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                                        .mapNotNull(::parseBrowseTwoRowItem)
                                if (parsed.isEmpty()) {
                                    null
                                } else {
                                    Item(
                                        title =
                                            content.gridRenderer.header
                                                ?.gridHeaderRenderer
                                                ?.title
                                                ?.runs
                                                ?.firstOrNull()
                                                ?.text,
                                        items = parsed,
                                    )
                                }
                            }

                            content.musicCarouselShelfRenderer != null -> {
                                val parsed =
                                    content.musicCarouselShelfRenderer.contents.mapNotNull { entry ->
                                        entry.musicTwoRowItemRenderer?.let(::parseBrowseTwoRowItem)
                                            ?: entry.musicResponsiveListItemRenderer?.let(
                                                RelatedPage::fromMusicResponsiveListItemRenderer,
                                            )
                                    }
                                if (parsed.isEmpty()) {
                                    null
                                } else {
                                    Item(
                                        title =
                                            content.musicCarouselShelfRenderer.header
                                                ?.musicCarouselShelfBasicHeaderRenderer
                                                ?.title
                                                ?.runs
                                                ?.firstOrNull()
                                                ?.text,
                                        items = parsed,
                                    )
                                }
                            }

                            content.musicShelfRenderer != null -> {
                                val parsed =
                                    content.musicShelfRenderer.contents
                                        .orEmpty()
                                        .mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                                        .mapNotNull(RelatedPage::fromMusicResponsiveListItemRenderer)
                                if (parsed.isEmpty()) {
                                    null
                                } else {
                                    Item(
                                        title =
                                            content.musicShelfRenderer.title
                                                ?.runs
                                                ?.firstOrNull()
                                                ?.text,
                                        items = parsed,
                                    )
                                }
                            }

                            else -> {
                                null
                            }
                        }
                    }

            return BrowseResult(
                title =
                    response.header
                        ?.musicHeaderRenderer
                        ?.title
                        ?.runs
                        ?.firstOrNull()
                        ?.text,
                items = sections,
            )
        }

        private fun parseBrowseTwoRowItem(renderer: MusicTwoRowItemRenderer): YTItem? =
            if (renderer.isSong) {
                HomePage.Section.fromMusicTwoRowItemRenderer(renderer)
            } else {
                RelatedPage.fromMusicTwoRowItemRenderer(renderer)
                    ?: HomePage.Section.fromMusicTwoRowItemRenderer(renderer)
            }
    }

    fun filterExplicit(enabled: Boolean = true) =
        if (enabled) {
            copy(
                items =
                    items.mapNotNull {
                        it.copy(
                            items =
                                it.items
                                    .filterExplicit()
                                    .ifEmpty { return@mapNotNull null },
                        )
                    },
            )
        } else {
            this
        }

    fun filterVideoSongs(disableVideos: Boolean = false) =
        if (disableVideos) {
            copy(
                items =
                    items.mapNotNull {
                        it.copy(
                            items =
                                it.items
                                    .filterVideoSongs(true)
                                    .ifEmpty { return@mapNotNull null },
                        )
                    },
            )
        } else {
            this
        }
}
