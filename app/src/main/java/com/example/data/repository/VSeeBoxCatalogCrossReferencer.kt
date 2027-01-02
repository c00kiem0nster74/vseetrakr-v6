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
        val byTitle = LinkedHashMap<String, MutableList<EmberCard>>(catalogCards.size * 2)

        catalogCards.forEach { card ->
            byKey.putIfAbsent(card.key.lowercase(Locale.US), card)
            val imdb = card.imdbId?.trim()?.lowercase(Locale.US).orEmpty()
            if (imdb.startsWith("tt")) {
                byImdb.putIfAbsent(imdb, card)
            }
            normalizeTitleVariants(card.title, card.isShow).forEach { titleKey ->
                byTitle.getOrPut(titleKey) { mutableListOf() }.add(card)
            }
        }
        return CatalogIndex(byKey = byKey, byImdbId = byImdb, byTitleKey = byTitle)
    }

    fun findMatchByTitle(
        title: String,
        isShow: Boolean,
        year: Int? = null,
        index: CatalogIndex
    ): EmberCard? {
        val variants = normalizeTitleVariants(title, isShow)
        for (variantKey in variants) {
            val candidates = index.byTitleKey[variantKey].orEmpty()
            if (candidates.isNotEmpty()) {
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

    fun findMatch(card: EmberCard, index: CatalogIndex): EmberCard? {
        index.byKey[card.key.lowercase(Locale.US)]?.let { return it }
        val imdb = card.imdbId?.trim()?.lowercase(Locale.US).orEmpty()
        if (imdb.startsWith("tt")) {
            index.byImdbId[imdb]?.let { return it }
        }
        return findMatchByTitle(
            title = card.title,
            isShow = card.isShow,
            year = card.year,
            index = index
        )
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
        val mergedTitle = EmberCard.preferResolvedTitle(
            primary = card.title,
            secondary = matched?.title,
            isShow = card.isShow
        )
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
            title = mergedTitle,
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

    const val HEAT_VOD_PACKAGE = "com.google.heatvod"
    const val VOD_ULTRA_PACKAGE = "com.google.heatvodultra"
    const val LEGACY_HEAT_VOD_PACKAGE = "com.heat.vod"
    const val LEGACY_VOD_ULTRA_PACKAGE = "com.vod.ultra"

    /**
     * Normalizes legacy vSeeBox package aliases before writing or querying Room:
     * - `com.heat.vod` -> `com.google.heatvod`
     * - `com.vod.ultra` -> `com.google.heatvodultra`
     */
    fun normalizeVodPackageName(raw: String): String =
        com.example.model.VodAvailabilityHelper.normalizePackageName(raw)

    fun normalizeVodPackages(rawApps: Collection<String>): List<String> =
        com.example.model.VodAvailabilityHelper.normalizePackageNames(rawApps)

    fun isHeatOrUltraVodApp(raw: String): Boolean {
        val norm = normalizeVodPackageName(raw).lowercase(Locale.US)
        if (norm.isBlank()) return false
        return norm == HEAT_VOD_PACKAGE ||
            norm == VOD_ULTRA_PACKAGE ||
            norm.contains("heatvod") ||
            norm.contains("heat vod") ||
            norm == "heat" ||
            norm.contains("vodultra") ||
            norm.contains("vod ultra") ||
            norm == "ultra"
    }

    /**
     * Reactive Room availability record indexed strictly by composite `(tmdbId, isTvShow)` key
     * so movies and TV shows sharing a numeric TMDB ID never collide.
     */
    data class RoomVodAvailability(
        val tmdbId: Int,
        val isTvShow: Boolean,
        val normalizedPackages: Set<String>,
        val hasHeatVod: Boolean,
        val hasVodUltra: Boolean
    ) {
        val isStreamingNow: Boolean get() = hasHeatVod || hasVodUltra
    }

    fun buildRoomAvailabilityIndex(
        cachedMedia: Collection<com.example.data.local.CachedMediaEntity>
    ): Map<Pair<Int, Boolean>, RoomVodAvailability> {
        if (cachedMedia.isEmpty()) return emptyMap()
        val map = LinkedHashMap<Pair<Int, Boolean>, RoomVodAvailability>(cachedMedia.size)
        cachedMedia.forEach { entity ->
            if (entity.tmdbId <= 0) return@forEach
            val isTvShow = entity.mediaType.equals("show", ignoreCase = true) ||
                entity.mediaType.equals("tv", ignoreCase = true) ||
                entity.mediaKey.startsWith("tv_", ignoreCase = true) ||
                entity.mediaKey.startsWith("show/", ignoreCase = true)
            val normalizedApps = normalizeVodPackages(
                entity.vodAppsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            )
            var hasHeat = false
            var hasUltra = false
            val canonicalPackages = LinkedHashSet<String>()
            normalizedApps.forEach { entry ->
                val lower = entry.lowercase(Locale.US)
                when {
                    lower == VOD_ULTRA_PACKAGE || lower.contains("vodultra") || lower.contains("vod ultra") || lower == "ultra" -> {
                        hasUltra = true
                        canonicalPackages += VOD_ULTRA_PACKAGE
                    }
                    lower == HEAT_VOD_PACKAGE || lower.contains("heatvod") || lower.contains("heat vod") || lower == "heat" -> {
                        hasHeat = true
                        canonicalPackages += HEAT_VOD_PACKAGE
                    }
                }
            }
            val deepLinkLower = entity.deepLinkUrl?.lowercase(Locale.US).orEmpty()
            if (deepLinkLower.contains("vodultra") || deepLinkLower.contains(LEGACY_VOD_ULTRA_PACKAGE)) {
                hasUltra = true
                canonicalPackages += VOD_ULTRA_PACKAGE
            }
            if (deepLinkLower.contains("heatvod") || deepLinkLower.contains(LEGACY_HEAT_VOD_PACKAGE)) {
                hasHeat = true
                canonicalPackages += HEAT_VOD_PACKAGE
            }
            if (!hasHeat && !hasUltra) return@forEach

            val compositeKey = entity.tmdbId to isTvShow
            val existing = map[compositeKey]
            map[compositeKey] = if (existing == null) {
                RoomVodAvailability(
                    tmdbId = entity.tmdbId,
                    isTvShow = isTvShow,
                    normalizedPackages = canonicalPackages,
                    hasHeatVod = hasHeat,
                    hasVodUltra = hasUltra
                )
            } else {
                existing.copy(
                    normalizedPackages = existing.normalizedPackages + canonicalPackages,
                    hasHeatVod = existing.hasHeatVod || hasHeat,
                    hasVodUltra = existing.hasVodUltra || hasUltra
                )
            }
        }
        return map
    }

    /**
     * Reactively joins Room VOD availability onto paged TMDB catalog cards using composite
     * `(tmdbId, isTvShow)` keys without removing non-streaming items from the paged catalog list.
     */
    fun joinRoomAvailability(
        cards: List<EmberCard>,
        availabilityIndex: Map<Pair<Int, Boolean>, RoomVodAvailability>,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<EmberCard> {
        if (cards.isEmpty() || availabilityIndex.isEmpty()) return cards
        return cards.map { card ->
            val tmdbId = card.tmdbId
            if (tmdbId <= 0) return@map card
            val avail = availabilityIndex[tmdbId to card.isShow] ?: return@map card
            if (!avail.isStreamingNow) return@map card
            val status = computeDynamicStatus(
                availableOnVseeBox = true,
                releaseDateIso = card.releaseDate,
                year = card.year,
                todayIso = todayIso
            )
            card.copy(
                availableOnVseeBox = true,
                catalogStatus = status
            )
        }
    }

    /**
     * Builds a unified local catalog index combining live vSeeBox catalog cards and Room-cached
     * local Heat VOD (`com.google.heatvod`) / VOD Ultra (`com.google.heatvodultra`) entries.
     */
    fun buildLocalVodCatalogIndex(
        catalogCards: Collection<EmberCard>,
        cachedMedia: Collection<com.example.data.local.CachedMediaEntity> = emptyList()
    ): CatalogIndex {
        if (cachedMedia.isEmpty()) return buildIndex(catalogCards)
        val combined = ArrayList<EmberCard>(catalogCards.size + cachedMedia.size)
        combined.addAll(catalogCards)
        cachedMedia.forEach { entity ->
            val apps = normalizeVodPackages(
                entity.vodAppsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            )
            val hasHeatOrUltra = apps.any { isHeatOrUltraVodApp(it) } ||
                entity.deepLinkUrl?.lowercase(Locale.US)?.let { url ->
                    url.contains("heatvod") || url.contains("vodultra") || url.contains("vseebox") ||
                        url.contains(LEGACY_HEAT_VOD_PACKAGE) || url.contains(LEGACY_VOD_ULTRA_PACKAGE)
                } == true
            if (hasHeatOrUltra) {
                val isShow = entity.mediaType.equals("show", ignoreCase = true) ||
                    entity.mediaType.equals("tv", ignoreCase = true) ||
                    entity.mediaKey.startsWith("tv_", ignoreCase = true) ||
                    entity.mediaKey.startsWith("show/", ignoreCase = true)
                val normalizedKey = when {
                    entity.tmdbId > 0 -> "${if (isShow) "show" else "movie"}/${entity.tmdbId}"
                    entity.mediaKey.startsWith("tv_") -> "show/${entity.mediaKey.removePrefix("tv_")}"
                    entity.mediaKey.startsWith("movie_") -> "movie/${entity.mediaKey.removePrefix("movie_")}"
                    else -> entity.mediaKey
                }
                combined.add(
                    EmberCard(
                        key = normalizedKey,
                        type = if (isShow) "show" else "movie",
                        title = entity.title,
                        year = entity.releaseYear.takeIf { it > 1900 },
                        poster = entity.posterUrl,
                        imdb = entity.imdbRating.takeIf { it > 0.0 },
                        imdbId = entity.imdbId.takeIf { it.isNotBlank() },
                        genres = entity.genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                        isCam = entity.isCam,
                        releaseDate = entity.releaseDate.takeIf { it.isNotBlank() },
                        availableOnVseeBox = true,
                        catalogStatus = STATUS_STREAMING_NOW
                    )
                )
            }
        }
        return buildIndex(combined)
    }

    fun isPresentInCatalog(card: EmberCard, index: CatalogIndex): Boolean =
        findMatch(card, index) != null

    /**
     * Returns true when [card] is already released/available on or before [todayIso]
     * (or marked Streaming Now / available on vSeeBox).
     */
    fun isReleasedOrAvailable(
        card: EmberCard,
        releaseDateIso: String? = card.releaseDate,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): Boolean {
        if (card.availableOnVseeBox) return true
        if (card.catalogStatus.equals(STATUS_STREAMING_NOW, ignoreCase = true)) return true
        val cleanDate = WatchProgressRepository.normalizeValidIsoDate(releaseDateIso ?: card.releaseDate)
        if (cleanDate != null) {
            return cleanDate <= todayIso
        }
        val todayYear = todayIso.take(4).toIntOrNull()
        val cardYear = card.year
        if (cardYear != null && todayYear != null) {
            return cardYear <= todayYear
        }
        return true
    }

    /**
     * TMDB v3 `/discover/tv` `with_status` filter keeping only active/upcoming TV series:
     * 0 = Returning Series, 1 = Planned, 2 = In Production, 5 = Pilot (excludes 3 = Ended, 4 = Canceled).
     */
    const val TMDB_COMING_SOON_ACTIVE_TV_STATUS = "0|1|2|5"

    /**
     * Returns true when a TMDB/Trakt TV series status indicates the show has ended or been canceled
     * and therefore must never appear in Coming Soon rails or Discover -> Coming Soon.
     */
    fun isEndedOrCanceledShowStatus(status: String?): Boolean {
        val normalized = status?.trim()?.lowercase(Locale.US).orEmpty()
        if (normalized.isBlank()) return false
        return normalized == "ended" ||
            normalized == "canceled" ||
            normalized == "cancelled" ||
            normalized.startsWith("ended ") ||
            normalized.startsWith("canceled ") ||
            normalized.startsWith("cancelled ")
    }

    /**
     * Coming Soon window eligibility predicate:
     * returns true when the item has a release/air date within `today..today+60d` (or future year)
     * and — for TV shows — is NOT Ended or Canceled, bypassing VOD availability checks so upcoming
     * titles are never zeroed out.
     */
    fun isEligibleForComingSoon(
        card: EmberCard,
        index: CatalogIndex?,
        releaseDateIso: String? = card.releaseDate,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        showStatus: String? = card.showStatus
    ): Boolean {
        if (card.isShow && isEndedOrCanceledShowStatus(showStatus ?: card.showStatus)) {
            return false
        }
        val window = CuratedDateWindowPolicy.comingSoonWindow(todayIso)
        val cleanDate = WatchProgressRepository.normalizeValidIsoDate(releaseDateIso ?: card.releaseDate)
        if (cleanDate != null) {
            return cleanDate in window.startIso..window.endIso
        }
        val todayYear = todayIso.take(4).toIntOrNull()
        val cardYear = card.year
        return cardYear != null && todayYear != null && cardYear >= todayYear
    }

    fun filterComingSoonCards(
        cards: List<EmberCard>,
        index: CatalogIndex?,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<EmberCard> = cards.filter { card ->
        isEligibleForComingSoon(
            card = card,
            index = index,
            releaseDateIso = card.releaseDate,
            todayIso = todayIso,
            showStatus = card.showStatus
        )
    }.map { card ->
        card.copy(availableOnVseeBox = false, catalogStatus = STATUS_COMING_SOON)
    }

    fun filterComingSoonItems(
        items: List<CuratedDiscoverItem>,
        index: CatalogIndex?,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<CuratedDiscoverItem> = items.filter { item ->
        val dateIso = item.releaseDate.takeIf { it.isNotBlank() } ?: item.card.releaseDate
        val resolvedStatus = item.showStatus.takeIf { it.isNotBlank() } ?: item.card.showStatus
        isEligibleForComingSoon(
            card = item.card,
            index = index,
            releaseDateIso = dateIso,
            todayIso = todayIso,
            showStatus = resolvedStatus
        )
    }.map { item ->
        val dateIso = item.releaseDate.takeIf { it.isNotBlank() } ?: item.card.releaseDate.orEmpty()
        val resolvedStatus = item.showStatus.takeIf { it.isNotBlank() } ?: item.card.showStatus.orEmpty()
        item.copy(
            showStatus = resolvedStatus,
            card = item.card.copy(
                releaseDate = dateIso.takeIf { it.isNotBlank() },
                availableOnVseeBox = false,
                catalogStatus = STATUS_COMING_SOON,
                showStatus = resolvedStatus.takeIf { it.isNotBlank() } ?: item.card.showStatus
            )
        )
    }

    /**
     * Returns true when a built-in curated rail represents an Upcoming, Coming Soon,
     * In Theatre, or Trailer release window that is exempt from the Heat VOD / VOD Ultra
     * availability gate (retaining full TMDB metadata).
     */
    fun isVodGateExemptRail(railId: String): Boolean {
        val normalized = railId.trim().lowercase(Locale.US)
        return normalized == HomeRailConfigItem.BUILTIN_COMING_SOON ||
            normalized == HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES ||
            normalized == HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS ||
            normalized == HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW ||
            normalized == HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS
    }

    /**
     * Returns true when a Discover category represents an Upcoming, Coming Soon, or
     * In Theatre release window that is exempt from the Heat VOD / VOD Ultra availability gate.
     */
    fun isVodGateExemptCategory(category: DiscoverCategory): Boolean =
        category == DiscoverCategory.COMING_SOON || category == DiscoverCategory.IN_THEATRES_NOW

    /**
     * Returns true when [card] is matched on Heat VOD (`com.google.heatvod`) or
     * VOD Ultra (`com.google.heatvodultra`) via explicit availability flag, local VOD index,
     * or Room composite availability table.
     */
    fun isMatchedOnVseeVod(
        card: EmberCard,
        index: CatalogIndex? = null,
        roomAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet()
    ): Boolean {
        if (card.availableOnVseeBox) return true
        if (card.tmdbId > 0 && (card.tmdbId to card.isShow) in roomAvailabilityKeys) return true
        if (index != null && isPresentInCatalog(card, index)) return true
        return false
    }

    /**
     * Browse/Discovery VOD availability gate:
     * - When [isExemptWindow] is true (Upcoming / Coming Soon / In Theatre), returns all [cards]
     *   intact with full TMDB metadata.
     * - Otherwise excludes titles not matched on Heat VOD or VOD Ultra.
     * Never apply this gate to user-saved Watchlists or Continue Watching / History.
     */
    fun applyBrowseVodAvailabilityGate(
        cards: List<EmberCard>,
        index: CatalogIndex? = null,
        roomAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet(),
        isExemptWindow: Boolean = false,
        preserveUnmatchedWhenSparse: Boolean = false,
        minMatchedThreshold: Int = 4
    ): List<EmberCard> {
        if (cards.isEmpty() || isExemptWindow) return cards
        val matched = ArrayList<EmberCard>(cards.size)
        val unmatched = ArrayList<EmberCard>()
        cards.forEach { card ->
            val matchedCard = index?.let { findMatch(card, it) }
            val matchedRoom = card.tmdbId > 0 && (card.tmdbId to card.isShow) in roomAvailabilityKeys
            if (card.availableOnVseeBox || matchedCard != null || matchedRoom) {
                matched.add(
                    card.copy(
                        availableOnVseeBox = true,
                        catalogStatus = STATUS_STREAMING_NOW,
                        poster = card.poster?.takeIf { it.isNotBlank() } ?: matchedCard?.poster,
                        imdb = card.imdb ?: matchedCard?.imdb,
                        imdbId = card.imdbId?.takeIf { it.isNotBlank() } ?: matchedCard?.imdbId
                    )
                )
            } else {
                unmatched.add(card)
            }
        }
        val threshold = minMatchedThreshold.coerceAtLeast(1)
        return if (preserveUnmatchedWhenSparse && matched.size < threshold && unmatched.isNotEmpty()) {
            matched + unmatched
        } else {
            matched
        }
    }

    /**
     * Verifies curated [cards] against the local Room catalog index using normalized
     * `(tmdbId, isTvShow)` composite keys and returns titles available on Heat VOD OR VOD Ultra
     * (union, NOT intersection).
     *
     * **Bypass Exception:** When [isExemptWindow] is true (Coming Soon, In Theatres Now),
     * returns [cards] intact without filtering so upcoming/theatrical titles are never zeroed out.
     */
    fun verifyCuratedVodAvailability(
        cards: List<EmberCard>,
        roomAvailabilityIndex: Map<Pair<Int, Boolean>, RoomVodAvailability>,
        index: CatalogIndex? = null,
        isExemptWindow: Boolean = false,
        preserveUnmatchedWhenSparse: Boolean = false,
        minMatchedThreshold: Int = 4
    ): List<EmberCard> {
        if (cards.isEmpty() || isExemptWindow) return cards
        val unionRoomKeys = roomAvailabilityIndex.entries
            .filter { (_, avail) -> avail.hasHeatVod || avail.hasVodUltra }
            .map { it.key }
            .toSet()
        return applyBrowseVodAvailabilityGate(
            cards = cards,
            index = index,
            roomAvailabilityKeys = unionRoomKeys,
            isExemptWindow = false,
            preserveUnmatchedWhenSparse = preserveUnmatchedWhenSparse,
            minMatchedThreshold = minMatchedThreshold
        )
    }

    /**
     * Discover-item overload of [verifyCuratedVodAvailability] enforcing Heat VOD OR VOD Ultra
     * union verification with mandatory bypass for Coming Soon & In Theatres Now.
     */
    fun verifyCuratedVodAvailabilityItems(
        items: List<CuratedDiscoverItem>,
        roomAvailabilityIndex: Map<Pair<Int, Boolean>, RoomVodAvailability>,
        index: CatalogIndex? = null,
        category: DiscoverCategory? = null,
        isExemptWindow: Boolean = category?.let { isVodGateExemptCategory(it) } ?: false,
        preserveUnmatchedWhenSparse: Boolean = false,
        minMatchedThreshold: Int = 4
    ): List<CuratedDiscoverItem> {
        if (items.isEmpty() || isExemptWindow) return items
        val unionRoomKeys = roomAvailabilityIndex.entries
            .filter { (_, avail) -> avail.hasHeatVod || avail.hasVodUltra }
            .map { it.key }
            .toSet()
        return applyBrowseVodAvailabilityGateItems(
            items = items,
            index = index,
            roomAvailabilityKeys = unionRoomKeys,
            isExemptWindow = false,
            preserveUnmatchedWhenSparse = preserveUnmatchedWhenSparse,
            minMatchedThreshold = minMatchedThreshold
        )
    }

    /**
     * Discover-item overload of [applyBrowseVodAvailabilityGate].
     */
    fun applyBrowseVodAvailabilityGateItems(
        items: List<CuratedDiscoverItem>,
        index: CatalogIndex? = null,
        roomAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet(),
        isExemptWindow: Boolean = false,
        preserveUnmatchedWhenSparse: Boolean = false,
        minMatchedThreshold: Int = 4
    ): List<CuratedDiscoverItem> {
        if (items.isEmpty() || isExemptWindow) return items
        val matched = ArrayList<CuratedDiscoverItem>(items.size)
        val unmatched = ArrayList<CuratedDiscoverItem>()
        items.forEach { item ->
            val matchedCard = index?.let { findMatch(item.card, it) }
            val matchedRoom = item.card.tmdbId > 0 && (item.card.tmdbId to item.card.isShow) in roomAvailabilityKeys
            if (item.card.availableOnVseeBox || matchedCard != null || matchedRoom) {
                matched.add(
                    item.copy(
                        card = item.card.copy(
                            availableOnVseeBox = true,
                            catalogStatus = STATUS_STREAMING_NOW,
                            poster = item.card.poster?.takeIf { it.isNotBlank() } ?: matchedCard?.poster,
                            imdb = item.card.imdb ?: matchedCard?.imdb,
                            imdbId = item.card.imdbId?.takeIf { it.isNotBlank() } ?: matchedCard?.imdbId
                        )
                    )
                )
            } else {
                unmatched.add(item)
            }
        }
        val threshold = minMatchedThreshold.coerceAtLeast(1)
        return if (preserveUnmatchedWhenSparse && matched.size < threshold && unmatched.isNotEmpty()) {
            matched + unmatched
        } else {
            matched
        }
    }

    /**
     * Produces normalized title lookup keys covering camelCase splitting ("BinnelAnders" -> "binnel anders" &
     * "binnelanders"), diacritics (NFD), "&" <-> "and", stripped parentheticals, and stripped leading articles.
     */
    fun normalizeTitleVariants(title: String, isShow: Boolean): List<String> {
        val raw = title.trim()
        if (raw.isBlank()) return emptyList()
        val prefix = if (isShow) "show" else "movie"
        val folded = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        val camelSplit = folded.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        val noParens = camelSplit.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]\\s*"), " ")

        val rawForms = linkedSetOf(
            folded,
            camelSplit,
            noParens,
            camelSplit.replace("&", " and "),
            camelSplit.replace(Regex("\\band\\b", RegexOption.IGNORE_CASE), "&"),
            noParens.replace("&", " and ")
        )

        val keys = LinkedHashSet<String>()
        rawForms.forEach { form ->
            val lower = form.lowercase(Locale.US)
            val compact = lower.replace(Regex("[^a-z0-9]"), "").trim()
            if (compact.isNotBlank()) {
                keys.add("$prefix:$compact")
            }
            val words = lower.replace(Regex("[^a-z0-9\\s]"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")
            if (words.isNotBlank()) {
                keys.add("$prefix:w:$words")
                val withoutArticle = words
                    .removePrefix("the ")
                    .removePrefix("a ")
                    .removePrefix("an ")
                    .trim()
                if (withoutArticle.isNotBlank() && withoutArticle != words) {
                    keys.add("$prefix:${withoutArticle.replace(" ", "")}")
                    keys.add("$prefix:w:$withoutArticle")
                }
            }
        }
        return keys.toList()
    }

    private fun normalizeTitleKey(title: String, isShow: Boolean): String {
        val norm = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
        if (norm.isBlank()) return ""
        return "${if (isShow) "show" else "movie"}:$norm"
    }
}
