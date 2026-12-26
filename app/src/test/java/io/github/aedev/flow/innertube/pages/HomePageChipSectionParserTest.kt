package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.MusicCarouselShelfRenderer
import io.github.aedev.flow.innertube.models.MusicShelfRenderer
import io.github.aedev.flow.innertube.models.MusicTwoRowItemRenderer
import io.github.aedev.flow.innertube.models.PlaylistItem
import io.github.aedev.flow.innertube.models.SongItem
import kotlinx.serialization.json.Json
import org.junit.Test

class HomePageChipSectionParserTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Test
    fun `fromMusicCarouselShelfRenderer parses musicResponsiveListItemRenderer song rows`() {
        val raw =
            """
            {
              "header": {
                "musicCarouselShelfBasicHeaderRenderer": {
                  "title": { "runs": [{ "text": "Quick picks" }] },
                  "strapline": { "runs": [{ "text": "Start radio from a song" }] }
                }
              },
              "itemSize": "COLLECTION_STYLE_ITEM_SIZE_LARGE",
              "contents": [
                {
                  "musicResponsiveListItemRenderer": {
                    "flexColumns": [
                      {
                        "musicResponsiveListItemFlexColumnRenderer": {
                          "text": { "runs": [{ "text": "Night Drive" }] }
                        }
                      },
                      {
                        "musicResponsiveListItemFlexColumnRenderer": {
                          "text": {
                            "runs": [
                              {
                                "text": "Neon Echo",
                                "navigationEndpoint": {
                                  "browseEndpoint": { "browseId": "UCartist123" }
                                }
                              },
                              { "text": " • " },
                              { "text": "12M views" }
                            ]
                          }
                        }
                      }
                    ],
                    "thumbnail": {
                      "musicThumbnailRenderer": {
                        "thumbnail": {
                          "thumbnails": [
                            { "url": "https://lh3.googleusercontent.com/cover=w120-h120", "width": 120, "height": 120 }
                          ]
                        }
                      }
                    },
                    "playlistItemData": { "videoId": "vid_relax_1" }
                  }
                }
              ]
            }
            """.trimIndent()

        val renderer = json.decodeFromString<MusicCarouselShelfRenderer>(raw)
        val section = HomePage.Section.fromMusicCarouselShelfRenderer(renderer)

        assertThat(section).isNotNull()
        assertThat(section?.title).isEqualTo("Quick picks")
        assertThat(section?.items).hasSize(1)
        val song = section?.items?.first() as SongItem
        assertThat(song.id).isEqualTo("vid_relax_1")
        assertThat(song.title).isEqualTo("Night Drive")
        assertThat(song.artists.first().name).isEqualTo("Neon Echo")
        assertThat(song.artists.first().id).isEqualTo("UCartist123")
    }

    @Test
    fun `fromMusicShelfRenderer parses list-style mood shelves`() {
        val raw =
            """
            {
              "title": { "runs": [{ "text": "Relax picks" }] },
              "contents": [
                {
                  "musicResponsiveListItemRenderer": {
                    "flexColumns": [
                      {
                        "musicResponsiveListItemFlexColumnRenderer": {
                          "text": { "runs": [{ "text": "Rainy Window" }] }
                        }
                      },
                      {
                        "musicResponsiveListItemFlexColumnRenderer": {
                          "text": {
                            "runs": [
                              {
                                "text": "Calm Keys",
                                "navigationEndpoint": {
                                  "browseEndpoint": { "browseId": "UCcalm456" }
                                }
                              }
                            ]
                          }
                        }
                      }
                    ],
                    "thumbnail": {
                      "musicThumbnailRenderer": {
                        "thumbnail": {
                          "thumbnails": [
                            { "url": "https://lh3.googleusercontent.com/rain=w120-h120", "width": 120, "height": 120 }
                          ]
                        }
                      }
                    },
                    "playlistItemData": { "videoId": "vid_rain_2" }
                  }
                }
              ]
            }
            """.trimIndent()

        val renderer = json.decodeFromString<MusicShelfRenderer>(raw)
        val section = HomePage.Section.fromMusicShelfRenderer(renderer)

        assertThat(section).isNotNull()
        assertThat(section?.title).isEqualTo("Relax picks")
        assertThat(section?.items).hasSize(1)
        val song = section?.items?.first() as SongItem
        assertThat(song.id).isEqualTo("vid_rain_2")
        assertThat(song.title).isEqualTo("Rainy Window")
    }

    @Test
    fun `fromMusicTwoRowItemRenderer keeps playlists without shuffle or play overlay endpoints`() {
        val raw =
            """
            {
              "title": { "runs": [{ "text": "Late Night Vibes" }] },
              "subtitle": { "runs": [{ "text": "Community" }] },
              "thumbnailRenderer": {
                "musicThumbnailRenderer": {
                  "thumbnail": {
                    "thumbnails": [
                      { "url": "https://lh3.googleusercontent.com/playlist=w226-h226", "width": 226, "height": 226 }
                    ]
                  }
                }
              },
              "navigationEndpoint": {
                "browseEndpoint": {
                  "browseId": "VLPLmood123",
                  "browseEndpointContextSupportedConfigs": {
                    "browseEndpointContextMusicConfig": {
                      "pageType": "MUSIC_PAGE_TYPE_PLAYLIST"
                    }
                  }
                }
              }
            }
            """.trimIndent()

        val renderer = json.decodeFromString<MusicTwoRowItemRenderer>(raw)
        val item = HomePage.Section.fromMusicTwoRowItemRenderer(renderer)

        assertThat(item).isInstanceOf(PlaylistItem::class.java)
        val playlist = item as PlaylistItem
        assertThat(playlist.id).isEqualTo("PLmood123")
        assertThat(playlist.title).isEqualTo("Late Night Vibes")
        assertThat(playlist.playEndpoint).isNull()
        assertThat(playlist.shuffleEndpoint).isNull()
    }
}
