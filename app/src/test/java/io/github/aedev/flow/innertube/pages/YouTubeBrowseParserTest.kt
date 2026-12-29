package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.PlaylistItem
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.response.BrowseResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class YouTubeBrowseParserTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Test
    fun `fromBrowseResponse parses two-row songs, responsive song carousels, and list shelves`() {
        val raw =
            """
            {
              "responseContext": {},
              "header": {
                "musicHeaderRenderer": {
                  "title": { "runs": [{ "text": "Chill" }] }
                }
              },
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [{ "text": "Trending chill songs" }] }
                                    }
                                  },
                                  "itemSize": "COLLECTION_STYLE_ITEM_SIZE_LARGE",
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "flexColumns": [
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": { "runs": [{ "text": "Midnight Rain" }] }
                                            }
                                          },
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {
                                                "runs": [
                                                  {
                                                    "text": "Lo-Fi Wave",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": { "browseId": "UClofi1" }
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
                                                { "url": "https://lh3.googleusercontent.com/s1=w120-h120", "width": 120, "height": 120 }
                                              ]
                                            }
                                          }
                                        },
                                        "playlistItemData": { "videoId": "song_resp_1" }
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "gridRenderer": {
                                  "header": {
                                    "gridHeaderRenderer": {
                                      "title": { "runs": [{ "text": "Featured tracks & playlists" }] }
                                    }
                                  },
                                  "items": [
                                    {
                                      "musicTwoRowItemRenderer": {
                                        "title": { "runs": [{ "text": "Ocean Breeze" }] },
                                        "subtitle": {
                                          "runs": [
                                            {
                                              "text": "Calm Trio",
                                              "navigationEndpoint": {
                                                "browseEndpoint": { "browseId": "UCcalm2" }
                                              }
                                            }
                                          ]
                                        },
                                        "navigationEndpoint": {
                                          "watchEndpoint": {
                                            "videoId": "song_tworow_2",
                                            "watchEndpointMusicSupportedConfigs": {
                                              "watchEndpointMusicConfig": {
                                                "musicVideoType": "MUSIC_VIDEO_TYPE_ATV"
                                              }
                                            }
                                          }
                                        },
                                        "thumbnailRenderer": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {
                                              "thumbnails": [
                                                { "url": "https://lh3.googleusercontent.com/s2=w226-h226", "width": 226, "height": 226 }
                                              ]
                                            }
                                          }
                                        }
                                      }
                                    },
                                    {
                                      "musicTwoRowItemRenderer": {
                                        "title": { "runs": [{ "text": "Late Night Mix" }] },
                                        "subtitle": { "runs": [{ "text": "YouTube Music" }] },
                                        "navigationEndpoint": {
                                          "browseEndpoint": {
                                            "browseId": "VLRDCLAK5uy_chill",
                                            "browseEndpointContextSupportedConfigs": {
                                              "browseEndpointContextMusicConfig": {
                                                "pageType": "MUSIC_PAGE_TYPE_PLAYLIST"
                                              }
                                            }
                                          }
                                        },
                                        "thumbnailRenderer": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {
                                              "thumbnails": [
                                                { "url": "https://lh3.googleusercontent.com/pl=w226-h226", "width": 226, "height": 226 }
                                              ]
                                            }
                                          }
                                        }
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "musicShelfRenderer": {
                                  "title": { "runs": [{ "text": "Top list picks" }] },
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "flexColumns": [
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": { "runs": [{ "text": "Soft Horizon" }] }
                                            }
                                          },
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {
                                                "runs": [
                                                  {
                                                    "text": "Ambient Lab",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": { "browseId": "UCamb3" }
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
                                                { "url": "https://lh3.googleusercontent.com/s3=w120-h120", "width": 120, "height": 120 }
                                              ]
                                            }
                                          }
                                        },
                                        "playlistItemData": { "videoId": "song_shelf_3" }
                                      }
                                    }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent()

        val response = json.decodeFromString(BrowseResponse.serializer(), raw)
        val result = BrowseResult.fromBrowseResponse(response)

        assertThat(result.title).isEqualTo("Chill")
        assertThat(result.items).hasSize(3)

        val carouselSongs = result.items[0]
        assertThat(carouselSongs.title).isEqualTo("Trending chill songs")
        assertThat(carouselSongs.items).hasSize(1)
        assertThat((carouselSongs.items.first() as SongItem).id).isEqualTo("song_resp_1")

        val gridSection = result.items[1]
        assertThat(gridSection.title).isEqualTo("Featured tracks & playlists")
        assertThat(gridSection.items).hasSize(2)
        assertThat((gridSection.items[0] as SongItem).id).isEqualTo("song_tworow_2")
        assertThat((gridSection.items[1] as PlaylistItem).id).isEqualTo("RDCLAK5uy_chill")

        val listShelf = result.items[2]
        assertThat(listShelf.title).isEqualTo("Top list picks")
        assertThat(listShelf.items).hasSize(1)
        assertThat((listShelf.items.first() as SongItem).id).isEqualTo("song_shelf_3")
    }

    @Test
    fun `fromBrowseResponse handles missing contents without throwing`() {
        val response = json.decodeFromString(BrowseResponse.serializer(), """{"responseContext":{}}""")
        val result = BrowseResult.fromBrowseResponse(response)

        assertThat(result.title).isNull()
        assertThat(result.items).isEmpty()
    }

    @Test
    fun `parseLibraryResponse handles tabIndex equal to tabs size and negative indices without throwing`() {
        val raw =
            """
            {
              "responseContext": {},
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": []
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent()

        val response = json.decodeFromString(BrowseResponse.serializer(), raw)

        val atBoundary = YouTube.parseLibraryResponse(response, tabIndex = 1)
        val negative = YouTube.parseLibraryResponse(response, tabIndex = -1)
        val emptyFirst = YouTube.parseLibraryResponse(response, tabIndex = 0)

        assertThat(atBoundary.items).isEmpty()
        assertThat(atBoundary.continuation).isNull()
        assertThat(negative.items).isEmpty()
        assertThat(emptyFirst.items).isEmpty()
    }
}
