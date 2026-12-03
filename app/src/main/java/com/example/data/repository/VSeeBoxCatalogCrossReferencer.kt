package com.example.data.repository

import com.example.ember.EmberCard
import com.example.ember.HomeRailConfigItem
import java.util.Locale

/**
 * Maps TMDB integer genre IDs to canonical genre display names so curated TMDB rail cards
 * participate seamlessly in Genre and Search filtering on the Home screen.
 */
object TmdbGenreCatalog {
    private val GENRE_MAP: Map<Int, String> = mapOf(
        12 to "Adventure",
        14 to "Fantasy",
        16 to "Animation",
        18 to "Drama",
        27 to "Horror",
        28 to "Action",
        35 to "Comedy",
        36 to "History",
        37 to "Western",
        53 to "Thriller",
        80 to "Crime",
        99 to "Documentary",
        878 to "Sci-Fi",
        9648 to "Mystery",
        10402 to "Music",
        10749 to "Romance",
        10751 to "Family",
        10752 to "War",
        10759 to "Action & Adventure",
        10762 to "Kids",
        10763 to "News",
        10764 to "Reality",
        10765 to "Sci-Fi & Fantasy",
        10766 to "Soap",
        10767 to "Talk",
        10768 to "War & Politics",
        10770 to "TV Movie"
    )

    fun mapIds(ids: Collection<Int>): List<String> =
        ids.mapNotNull { GENRE_MAP[it] }.distinct()
}

/**
 * Cross-references curated Home rail items against the vSeeBox Heat VOD / VOD Ultra catalog state
 * and assigns dynamic availability badges ("Streaming Now" vs "Coming Soon") plus CAM release flags.
 */
object VSeeBoxCatalogCrossReferencer {
    const val STATUS_STREAMING_NOW = "Streaming Now"
    const val STATUS_COMING_SOON = "Coming Soon"

    data class CatalogIndex(
        val byKey: Map<String, EmberCard>,
        val byImdbId: Map<String, EmberCard>,
        val byTitleKey: Map<String, List<EmberCard>>
    )

    fun buildIndex(catalogCards: Collection<EmberCard>): CatalogIndex {
        val byKey = LinkedHashMap<String, EmberCard>(catalogCards.size)
        val byImdb = LinkedHashMap<String, EmberCard>(catalogCards.size)
        val byTitle = LinkedHashMap<String, MutableList<EmberCard>>(catalogCards.size)

        catalogCards.forEach { card ->
            byKey.putIfAbsent(card.key.lowercase(Locale.US), card)
            val imdb = card.imdbId?.trim()?.lowercase(Locale.US).orEmpty()
            if (imdb.startsWith("tt")) {
                byImdb.putIfAbsent(imdb, card)
            }
            val titleKey = normalizeTitleKey(card.title, card.isShow)
            if (titleKey.isNotBlank()) {
                byTitle.getOrPut(titleKey) { mutableListOf() }.add(card)
            }
        }
        return CatalogIndex(byKey = byKey, byImdbId = byImdb, byTitleKey = byTitle)
    }

    fun findMatch(card: EmberCard, index: CatalogIndex): EmberCard? {
        index.byKey[card.key.lowercase(Locale.US)]?.let { return it }
        val imdb = card.imdbId?.trim()?.lowercase(Locale.US).orEmpty()
        if (imdb.startsWith("tt")) {
            index.byImdbId[imdb]?.let { return it }
        }
        val titleKey = normalizeTitleKey(card.title, card.isShow)
        if (titleKey.isNotBlank()) {
            val candidates = index.byTitleKey[titleKey].orEmpty()
            if (candidates.isNotEmpty()) {
                val year = card.year
                if (year != null && year > 1900) {
                    candidates.firstOrNull { c ->
                        val cy = c.year
                        cy == null || kotlin.math.abs(cy - year) <= 1
                    }?.let { return it }
                } else {
                    return candidates.first()
                }
            }
        }
        return null
    }

    /**
     * Cross-references [card] against vSeeBox Heat VOD / VOD Ultra catalog [index] and computes:
     * - `availableOnVseeBox` (true when matched in Heat VOD / VOD Ultra catalog)
     * - `catalogStatus` ("Streaming Now" vs "Coming Soon")
     * - `isCam` (propagates CAM flag from either card metadata or matched vSeeBox catalog rip)
     * - enriched `quality`, `genres`, `poster`, `imdb`, and `imdbId`
     */
    fun crossReferenceCard(
        card: EmberCard,
        index: CatalogIndex,
        railId: String? = null,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): EmberCard {
        val matched = findMatch(card, index)
        val isOnVseeBox = matched != null || card.availableOnVseeBox
        val mergedQuality = matched?.quality?.takeIf { it.isNotBlank() } ?: card.quality
        val mergedIsCam = card.isCamRelease || (matched?.isCamRelease == true)
        val mergedPoster = card.poster?.takeIf { it.isNotBlank() } ?: matched?.poster
        val mergedImdb = card.imdb?.takeIf { it > 0.0 } ?: matched?.imdb
        val mergedImdbId = card.imdbId?.takeIf { it.isNotBlank() } ?: matched?.imdbId
        val mergedGenres = (card.genres + matched?.genres.orEmpty()).distinct()
        val mergedVotes = card.votes ?: matched?.votes
        val mergedRt = card.rt ?: matched?.rt
        val mergedMc = card.mc ?: matched?.mc

        val status = computeDynamicStatus(
            availableOnVseeBox = isOnVseeBox,
            releaseDateIso = card.releaseDate,
            year = card.year,
            railId = railId,
            todayIso = todayIso
        )

        return card.copy(
            poster = mergedPoster,
            imdb = mergedImdb,
            votes = mergedVotes,
            rt = mergedRt,
            mc = mergedMc,
            imdbId = mergedImdbId,
            genres = mergedGenres,
            quality = mergedQuality,
            isCam = mergedIsCam,
            availableOnVseeBox = isOnVseeBox,
            catalogStatus = status
        )
    }

    fun crossReferenceRail(
        cards: List<EmberCard>,
        index: CatalogIndex,
        railId: String? = null,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<EmberCard> = cards.map { card ->
        crossReferenceCard(card = card, index = index, railId = railId, todayIso = todayIso)
    }

    fun computeDynamicStatus(
        availableOnVseeBox: Boolean,
        releaseDateIso: String?,
        year: Int?,
        railId: String? = null,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): String {
        val cleanDate = releaseDateIso?.trim()?.take(10).orEmpty()
        val isFutureDate = cleanDate.length == 10 && cleanDate > todayIso
        val todayYear = todayIso.take(4).toIntOrNull()
        val isFutureYear = cleanDate.isBlank() && year != null && todayYear != null && year > todayYear

        // If verified in Heat VOD / VOD Ultra catalog (and already released or carrying a stream), it's Streaming Now!
        if (availableOnVseeBox && !isFutureDate) {
            return STATUS_STREAMING_NOW
        }

        // Future release date or unreleased upcoming rail not yet in catalog -> Coming Soon
        if (isFutureDate || isFutureYear) {
            return STATUS_COMING_SOON
        }

        val spec = railId?.let { HomeRailConfigItem.curatedRailSpec(it) }
        if (spec?.isUpcomingByDefault == true && !availableOnVseeBox) {
            return STATUS_COMING_SOON
        }

        return STATUS_STREAMING_NOW
    }

    private fun normalizeTitleKey(title: String, isShow: Boolean): String {
        val norm = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
        if (norm.isBlank()) return ""
        return "${if (isShow) "show" else "movie"}:$norm"
    }
}
