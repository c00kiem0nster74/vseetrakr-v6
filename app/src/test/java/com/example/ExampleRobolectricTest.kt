package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.OmdbApi
import com.example.data.remote.UpdateCheckResult
import com.example.data.remote.WatchlistImporter
import com.example.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("vSeeTrakr", appName)
    assertEquals("Home", context.getString(R.string.nav_home))
    assertEquals("Discover", context.getString(R.string.tab_discover))
  }

  @Test
  fun `parseUpdateResponse detects newer GitHub APK release`() {
    val json = """
      {
        "tag_name": "v1.2.0",
        "body": "Added calendar auto-scroll to Today.",
        "html_url": "https://github.com/owner/vseetrakr/releases/tag/v1.2.0",
        "assets": [
          {
            "name": "vSeeTrakr-v1.2.0.apk",
            "browser_download_url": "https://github.com/owner/vseetrakr/releases/download/v1.2.0/vSeeTrakr-v1.2.0.apk"
          }
        ]
      }
    """.trimIndent()

    val res = AppUpdateChecker.parseUpdateResponse(
      jsonBody = json,
      fallbackSourceUrl = "https://api.github.com/repos/owner/vseetrakr/releases/latest",
      currentVersionCode = 1,
      currentVersionName = "1.0"
    )
    assertTrue(res is UpdateCheckResult.Available)
    val available = res as UpdateCheckResult.Available
    assertEquals("v1.2.0", available.info.latestVersionName)
    assertEquals(
      "https://github.com/owner/vseetrakr/releases/download/v1.2.0/vSeeTrakr-v1.2.0.apk",
      available.info.downloadUrl
    )
  }

  @Test
  fun `parseUpdateResponse reports up to date for custom manifest`() {
    val json = """
      {
        "versionCode": 1,
        "versionName": "1.0",
        "downloadUrl": "https://example.com/app.apk",
        "releaseNotes": "Initial build"
      }
    """.trimIndent()

    val res = AppUpdateChecker.parseUpdateResponse(
      jsonBody = json,
      fallbackSourceUrl = "https://example.com/version.json",
      currentVersionCode = 1,
      currentVersionName = "1.0"
    )
    assertTrue(res is UpdateCheckResult.UpToDate)
  }

  @Test
  fun `parseNaboExport parses multi-list JSON export`() {
    val json = """
      {
        "watchlists": [
          {
            "name": "Weekend Picks",
            "items": [
              {"title": "Dune: Part Two", "type": "movie", "year": 2024, "imdb_id": "tt15239678", "tmdb_id": 693134},
              {"title": "Shogun", "type": "show", "year": 2024, "imdb_id": "tt2788316"}
            ]
          }
        ]
      }
    """.trimIndent()

    val batches = WatchlistImporter.parseNaboExport(json, "nabo_backup.json")
    assertEquals(1, batches.size)
    assertEquals("Weekend Picks", batches[0].listName)
    assertEquals(2, batches[0].items.size)
    assertEquals(MediaType.MOVIE, batches[0].items[0].mediaType)
    assertEquals(MediaType.SHOW, batches[0].items[1].mediaType)
  }

  @Test
  fun `parseOmdbResponse extracts IMDb rating and Rotten Tomatoes score`() {
    val omdbJson = """
      {
        "Response": "True",
        "imdbID": "tt0903747",
        "imdbRating": "9.5",
        "Ratings": [
          {"Source": "Internet Movie Database", "Value": "9.5/10"},
          {"Source": "Rotten Tomatoes", "Value": "96%"}
        ]
      }
    """.trimIndent()

    val parsed = OmdbApi.parseOmdbResponse(omdbJson)
    assertNotNull(parsed)
    assertEquals("tt0903747", parsed!!.imdbId)
    assertEquals(9.5, parsed.imdbRating, 0.01)
    assertEquals(96, parsed.rtScore)
  }
}

