package com.example

import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.WatchlistImporter
import com.example.model.ExternalMediaLinks
import com.example.model.MediaType
import com.example.model.MovieGenreCatalog
import com.example.model.VodTitle
import com.example.worker.WatchCompletionWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun normalizeFeedUrl_supportsGitHubOwnerRepoAndRejectsInsecureHttp() {
    assertEquals(
      "https://api.github.com/repos/owner/vseetrakr/releases/latest",
      AppUpdateChecker.normalizeFeedUrl("owner/vseetrakr")
    )
    assertEquals(
      "https://api.github.com/repos/owner/vseetrakr/releases/latest",
      AppUpdateChecker.normalizeFeedUrl("https://github.com/owner/vseetrakr")
    )
    assertEquals(
      "https://example.com/updates/manifest.json",
      AppUpdateChecker.normalizeFeedUrl("https://example.com/updates/manifest.json")
    )
    assertNull(AppUpdateChecker.normalizeFeedUrl("http://example.com/manifest.json"))
  }

  @Test
  fun compareSemver_comparesSemanticVersionsCorrectly() {
    assertTrue(AppUpdateChecker.compareSemver("v1.2.0", "1.0") > 0)
    assertTrue(AppUpdateChecker.compareSemver("2.0.0", "1.9.9") > 0)
    assertEquals(0, AppUpdateChecker.compareSemver("v1.0.0", "1.0"))
  }

  @Test
  fun movieGenreCatalog_isSortedAlphabeticallyWithAll60SubGenres() {
    val groupNames = MovieGenreCatalog.groups.map { it.name }
    assertEquals(10, groupNames.size)
    assertEquals(groupNames.sortedBy { it.lowercase() }, groupNames)
    assertEquals(60, MovieGenreCatalog.allSubGenres.size)

    MovieGenreCatalog.groups.forEach { group ->
      val subNames = group.subGenres.map { it.name }
      assertEquals(
        "Sub-genres for ${group.name} must be sorted alphabetically",
        subNames.sortedBy { it.lowercase() },
        subNames
      )
    }

    val sampleMovie = VodTitle(
      mediaKey = "movie_1",
      title = "Die Hard",
      mediaType = MediaType.MOVIE,
      overview = "A Christmas eve hostage thriller in a skyscraper.",
      genres = listOf("Action", "Thriller")
    )
    assertTrue(MovieGenreCatalog.matchesLocalItem(sampleMovie, emptySet(), setOf("Christmas")))
    assertTrue(MovieGenreCatalog.matchesLocalItem(sampleMovie, setOf("Action"), emptySet()))
    assertFalse(MovieGenreCatalog.matchesLocalItem(sampleMovie, emptySet(), setOf("Spaghetti Western Movies")))
  }

  @Test
  fun watchCompletionWorker_uses90PercentThreshold() {
    assertEquals(0.90, WatchCompletionWorker.WATCHED_THRESHOLD_FRACTION, 0.0001)
    assertEquals(90.0, WatchCompletionWorker.WATCHED_THRESHOLD_PERCENT, 0.0001)
    // 100 minutes * 0.90 = 90 minutes = 5,400,000 ms
    assertEquals(90L * 60_000L, WatchCompletionWorker.calculateAutoWatchDelayMs(100))
  }

  @Test
  fun externalMediaLinks_buildsDirectImdbAndRottenTomatoesUrls() {
    assertEquals(
      "https://www.imdb.com/title/tt0133093/",
      ExternalMediaLinks.buildImdbUrl("tt0133093", "The Matrix")
    )
    assertEquals(
      "https://www.imdb.com/find/?q=Breaking+Bad",
      ExternalMediaLinks.buildImdbUrl("", "Breaking Bad")
    )
    assertEquals(
      "https://www.rottentomatoes.com/search?search=Breaking+Bad",
      ExternalMediaLinks.buildRottenTomatoesUrl("Breaking Bad")
    )
  }

  @Test
  fun watchlistImporter_parsesCsvWithQuotedCommasAndDeduplicates() {
    val csv = """
      Title,Type,Year,IMDb ID,Watchlist
      "The Good, the Bad and the Ugly",movie,1966,tt0060196,Western Classics
      "The Good, the Bad and the Ugly",movie,1966,tt0060196,Western Classics
      Severance,tv,2022,tt11280740,Sci-Fi Queue
    """.trimIndent()

    val batches = WatchlistImporter.parseCsv(csv)
    assertEquals(2, batches.size)
    assertEquals("Western Classics", batches[0].listName)
    assertEquals(1, batches[0].items.size)
    assertEquals("The Good, the Bad and the Ugly", batches[0].items[0].title)
    assertEquals(MediaType.MOVIE, batches[0].items[0].mediaType)
    assertEquals("tt0060196", batches[0].items[0].imdbId)

    assertEquals("Sci-Fi Queue", batches[1].listName)
    assertEquals(1, batches[1].items.size)
    assertEquals("Severance", batches[1].items[0].title)
    assertEquals(MediaType.SHOW, batches[1].items[0].mediaType)
  }

  @Test
  fun formatCertificateDigest_producesColonDelimitedUppercaseSha1AndSha256() {
    val sha1 = com.example.auth.formatCertificateDigest("test".toByteArray(), "SHA-1")
    val sha256 = com.example.auth.formatCertificateDigest("test".toByteArray(), "SHA-256")
    assertEquals("A9:4A:8F:E5:CC:B1:9B:A6:1C:4C:08:73:D3:91:E9:87:98:2F:BB:D3", sha1)
    assertEquals(59, sha1.length)
    assertEquals(95, sha256.length)
    assertTrue(Regex("^([0-9A-F]{2}:){31}[0-9A-F]{2}$").matches(sha256))
  }
}

