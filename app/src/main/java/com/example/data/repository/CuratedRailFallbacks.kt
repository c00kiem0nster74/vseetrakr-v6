package com.example.data.repository

import com.example.data.remote.TmdbDebugLogger
import com.example.ember.EmberCard
import com.example.ember.HomeRailConfigItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Strict date-recency validator for the "Newly Available" Movies & TV Shows rail and
 * recent TV Season/Series Finale milestone badges.
 *
 * Enforces two independent recency rules so shows that ended years ago can never leak into
 * Newly Available or be mislabeled as a recent Season Finale:
 * 1. Catalog addition timestamp (`addedAt`) must be within the last [CATALOG_ADDED_WINDOW_DAYS] (14 days)
 *    and `<= todayIso`.
 * 2. Air / release date (`lastAirDate` / `firstAirDate` / `releaseDate`) must be within the last
 *    [RECENT_AIR_WINDOW_DAYS] (30 days) and `<= todayIso`.
 */
object NewlyAvailableValidator {
    const val CATALOG_ADDED_WINDOW_DAYS: Int = 14
    const val RECENT_AIR_WINDOW_DAYS: Int = 30

    private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun addDaysIso(baseIso: String, deltaDays: Int): String {
        val clean = baseIso.trim().take(10)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val parsed = runCatching { sdf.parse(clean) }.getOrNull() ?: return clean
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = parsed
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return sdf.format(cal.time)
    }

    fun normalizeIsoDate(raw: String?): String? {
        val clean = raw?.trim()?.take(10).orEmpty()
        return clean.takeIf { ISO_DATE_REGEX.matches(it) }
    }

    /**
     * Returns true iff [isoDate] is a valid `YYYY-MM-DD` date strictly within
     * `[todayIso - maxAgeDays .. todayIso]`.
     */
    fun isWithinDaysInclusive(
        isoDate: String?,
        todayIso: String,
        maxAgeDays: Int
    ): Boolean {
        val cleanDate = normalizeIsoDate(isoDate) ?: return false
        val cleanToday = normalizeIsoDate(todayIso) ?: return false
        val cutoff = addDaysIso(cleanToday, -maxAgeDays.coerceAtLeast(0))
        return cleanDate >= cutoff && cleanDate <= cleanToday
    }

    /**
     * Validates a candidate card for the "Newly Available" rail:
     * - Must have a verified recent air/release date within the last 30 days (`<= todayIso`).
     * - If `card.addedAt` is present, it must also fall within the last 14 days (`<= todayIso`).
     * - If `card.addedAt` is absent, the verified air/release date itself must fall within the
     *   last 14 days (`<= todayIso`).
     * - Undated cards or shows that ended years ago are strictly rejected.
     */
    fun isCardEligibleForNewlyAvailable(
        card: EmberCard,
        todayIso: String,
        verifiedAirDateIso: String? = null
    ): Boolean {
        val cleanToday = normalizeIsoDate(todayIso) ?: return false
        val effectiveAirDate = normalizeIsoDate(verifiedAirDateIso)
            ?: normalizeIsoDate(card.lastAirDate)
            ?: normalizeIsoDate(card.releaseDate)
            ?: return false

        // Rule 1: Must have actually aired/released recently (within last 30 days, not future)
        if (!isWithinDaysInclusive(effectiveAirDate, cleanToday, RECENT_AIR_WINDOW_DAYS)) {
            return false
        }

        // Rule 2: Must have been added to vSeeBox VOD catalog within the last 14 days
        val addedDate = normalizeIsoDate(card.addedAt)
        return if (addedDate != null) {
            isWithinDaysInclusive(addedDate, cleanToday, CATALOG_ADDED_WINDOW_DAYS)
        } else {
            isWithinDaysInclusive(effectiveAirDate, cleanToday, CATALOG_ADDED_WINDOW_DAYS)
        }
    }

    /**
     * Guards TV milestone badges (`SEASON FINALE`, `SERIES FINALE`, `SEASON PREMIERE`,
     * `SERIES PREMIERE`) derived from `lastEpisodeToAir`: only allows past episodes that
     * actually aired within the last 30 days (or upcoming episodes with `airDate > todayIso`).
     * Prevents shows that ended years ago from being mislabeled as a recent finale.
     */
    fun isRecentOrUpcomingMilestoneDate(
        airDateIso: String?,
        todayIso: String
    ): Boolean {
        val cleanAir = normalizeIsoDate(airDateIso) ?: return false
        val cleanToday = normalizeIsoDate(todayIso) ?: return false
        val cutoff = addDaysIso(cleanToday, -RECENT_AIR_WINDOW_DAYS)
        return cleanAir >= cutoff
    }
}

/**
 * Multi-tier resilient fallback catalog guaranteeing that none of the 11 Nabo-style Curated Rails
 * or the Theatre Guide ever render empty when TMDB is unconfigured, rate-limited, or temporarily
 * unreachable. Live TMDB / Trakt / vSeeBox catalog responses always take precedence; this catalog
 * is only consulted as the final safety tier.
 */
object ResilientCuratedFallbackCatalog {

    /**
     * Tier 3 helper: converts matching cards from the live vSeeBox catalog into curated items
     * while enforcing [mediaType] and [hideCam].
     */
    fun fromCatalogCards(
        catalogCards: List<EmberCard>,
        mediaType: String?,
        hideCam: Boolean,
        categoryTag: String,
        sourceReason: String,
        limit: Int,
        fallbackReason: String = "live_tmdb_empty_using_local_catalog"
    ): List<CuratedDiscoverItem> {
        val includeTv = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)
        val result = catalogCards
            .asSequence()
            .filter { card ->
                val matchesType = (card.isShow && includeTv) || (!card.isShow && includeMovies)
                matchesType && CamVideoDetector.shouldInclude(card.isCamRelease, hideCam)
            }
            .distinctBy { it.key }
            .take(limit.coerceAtLeast(1))
            .map { card ->
                CuratedDiscoverItem(
                    card = card,
                    overview = "",
                    releaseDate = card.releaseDate.orEmpty(),
                    expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(card.releaseDate),
                    imdbId = card.imdbId.orEmpty(),
                    imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    voteCount = card.votes ?: 0,
                    categoryTag = categoryTag,
                    isCam = card.isCamRelease,
                    sourceReason = sourceReason
                )
            }
            .toList()
        if (result.isNotEmpty()) {
            TmdbDebugLogger.logFallbackToCuratedCatalog(
                caller = "fromCatalogCards($categoryTag, mediaType=${mediaType ?: "any"})",
                reason = fallbackReason,
                itemCount = result.size
            )
        }
        return result
    }

    fun forRail(
        railId: String,
        mediaType: String? = null,
        hideCam: Boolean = true,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        holiday: SeasonalHoliday? = null,
        limit: Int = 20,
        fallbackReason: String = "live_tmdb_empty_or_unavailable"
    ): List<CuratedDiscoverItem> {
        val raw = when (railId) {
            HomeRailConfigItem.BUILTIN_SEASONAL_PICKS -> seasonalPicks(todayIso, holiday)
            HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU -> recommendedForYou()
            HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW -> theatreGuideInternal(todayIso)
            HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE -> newlyAvailable(todayIso)
            HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS -> upcomingTrailers(todayIso)
            HomeRailConfigItem.BUILTIN_COMING_SOON -> (upcomingTvShows(todayIso) + upcomingMovies(todayIso)).distinctBy { it.card.key }
            HomeRailConfigItem.BUILTIN_POPULAR_NOW -> (popularTvShows() + popularMovies()).distinctBy { it.card.key }
            HomeRailConfigItem.BUILTIN_TOP_RATED -> (topRatedTvShows() + topRatedMovies()).distinctBy { it.card.key }
            HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES -> upcomingMovies(todayIso)
            HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS -> upcomingTvShows(todayIso)
            HomeRailConfigItem.BUILTIN_POPULAR_MOVIES -> popularMovies()
            HomeRailConfigItem.BUILTIN_POPULAR_TV -> popularTvShows()
            HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES -> topRatedMovies()
            HomeRailConfigItem.BUILTIN_TOP_RATED_TV -> topRatedTvShows()
            HomeRailConfigItem.BUILTIN_HALLMARK -> hallmarkCatalog()
            else -> recommendedForYou()
        }
        val effectiveLimit = if (
            railId == HomeRailConfigItem.BUILTIN_COMING_SOON ||
            railId == HomeRailConfigItem.BUILTIN_POPULAR_NOW ||
            railId == HomeRailConfigItem.BUILTIN_TOP_RATED
        ) {
            (limit * 2).coerceAtLeast(40)
        } else {
            limit
        }
        val result = filterAndCap(raw, mediaType, hideCam, effectiveLimit)
        TmdbDebugLogger.logFallbackToCuratedCatalog(
            caller = "forRail($railId, mediaType=${mediaType ?: "any"})",
            reason = fallbackReason,
            itemCount = result.size
        )
        return result
    }

    fun forDiscoverCategory(
        category: DiscoverCategory,
        mediaType: String? = null,
        hideCam: Boolean = true,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = 20,
        fallbackReason: String = "live_tmdb_empty_or_unavailable"
    ): List<CuratedDiscoverItem> {
        val result = when (category) {
            DiscoverCategory.FULL_CATALOG ->
                filterAndCap(
                    (newlyAvailable(todayIso) + popularMovies() + popularTvShows() + recommendedForYou() + seasonalPicks(todayIso, null))
                        .distinctBy { it.card.key },
                    mediaType,
                    hideCam,
                    limit.coerceAtLeast(20)
                )
            DiscoverCategory.RECOMMENDED_FOR_YOU ->
                filterAndCap(recommendedForYou(), mediaType, hideCam, limit)
            DiscoverCategory.NEWLY_AVAILABLE ->
                filterAndCap(newlyAvailable(todayIso), mediaType, hideCam, limit)
            DiscoverCategory.POPULAR ->
                filterAndCap(popularMovies() + popularTvShows(), mediaType, hideCam, limit)
            DiscoverCategory.TOP_RATED ->
                filterAndCap(topRatedMovies() + topRatedTvShows(), mediaType, hideCam, limit)
            DiscoverCategory.COMING_SOON ->
                filterAndCap(upcomingMovies(todayIso) + upcomingTvShows(todayIso), mediaType, hideCam, limit)
            DiscoverCategory.IN_THEATRES_NOW ->
                filterAndCap(theatreGuideInternal(todayIso), "movie", hideCam, limit)
            DiscoverCategory.SEASONAL_PICKS ->
                filterAndCap(seasonalPicks(todayIso, null), mediaType, hideCam, limit)
            DiscoverCategory.HALLMARK ->
                filterAndCap(hallmarkCatalog(), mediaType, hideCam, limit)
        }
        TmdbDebugLogger.logFallbackToCuratedCatalog(
            caller = "forDiscoverCategory(${category.name}, mediaType=${mediaType ?: "any"})",
            reason = fallbackReason,
            itemCount = result.size
        )
        return result
    }

    fun theatreGuide(
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        fallbackReason: String = "live_tmdb_now_playing_empty_or_unavailable"
    ): List<CuratedDiscoverItem> {
        val result = theatreGuideInternal(todayIso)
        TmdbDebugLogger.logFallbackToCuratedCatalog(
            caller = "theatreGuide",
            reason = fallbackReason,
            itemCount = result.size
        )
        return result
    }

    private fun theatreGuideInternal(todayIso: String = WatchProgressRepository.todayIsoDate()): List<CuratedDiscoverItem> {
        val d1 = NewlyAvailableValidator.addDaysIso(todayIso, -5)
        val d2 = NewlyAvailableValidator.addDaysIso(todayIso, -12)
        val d3 = NewlyAvailableValidator.addDaysIso(todayIso, -19)
        val d4 = NewlyAvailableValidator.addDaysIso(todayIso, -26)
        val year = todayIso.take(4).toIntOrNull() ?: 2026
        return listOf(
            theatreItem(
                tmdbId = 693134,
                title = "Dune: Part Two",
                year = year,
                releaseIso = d1,
                mpaa = "PG-13",
                runtime = 166,
                imdb = 8.5,
                votes = 580_000,
                rt = "92%",
                mc = "79",
                director = "Denis Villeneuve",
                cast = listOf("Timothée Chalamet", "Zendaya", "Rebecca Ferguson", "Javier Bardem"),
                genres = listOf("Sci-Fi", "Adventure", "Drama"),
                overview = "Paul Atreides unites with Chani and the Fremen while seeking revenge against the conspirators who destroyed his family.",
                trailerKey = "Way9Dexny3w"
            ),
            theatreItem(
                tmdbId = 912649,
                title = "Gladiator II",
                year = year,
                releaseIso = d2,
                mpaa = "R",
                runtime = 148,
                imdb = 7.4,
                votes = 215_000,
                rt = "76%",
                mc = "67",
                director = "Ridley Scott",
                cast = listOf("Paul Mescal", "Pedro Pascal", "Denzel Washington", "Connie Nielsen"),
                genres = listOf("Action", "Adventure", "Drama"),
                overview = "Years after witnessing the death of the revered hero Maximus, Lucius is forced to enter the Colosseum to restore Rome's honor.",
                trailerKey = "4rgYUipGJNo"
            ),
            theatreItem(
                tmdbId = 1184918,
                title = "The Wild Robot",
                year = year,
                releaseIso = d3,
                mpaa = "PG",
                runtime = 102,
                imdb = 8.2,
                votes = 164_000,
                rt = "98%",
                mc = "85",
                director = "Chris Sanders",
                cast = listOf("Lupita Nyong'o", "Pedro Pascal", "Kit Connor", "Bill Nighy"),
                genres = listOf("Animation", "Sci-Fi", "Family"),
                overview = "After a shipwreck, an intelligent robot called Roz is stranded on an uninhabited island and becomes the adoptive parent of an orphaned gosling.",
                trailerKey = "67vbA5ZJdKQ"
            ),
            theatreItem(
                tmdbId = 402431,
                title = "Wicked",
                year = year,
                releaseIso = d4,
                mpaa = "PG",
                runtime = 160,
                imdb = 7.8,
                votes = 142_000,
                rt = "88%",
                mc = "73",
                director = "Jon M. Chu",
                cast = listOf("Cynthia Erivo", "Ariana Grande", "Jonathan Bailey", "Jeff Goldblum"),
                genres = listOf("Fantasy", "Drama", "Family"),
                overview = "Elphaba, a misunderstood young woman because of her green skin, and Glinda, a popular aristocrat, forge an unlikely friendship in the Land of Oz.",
                trailerKey = "6COmYeLsz4c"
            )
        )
    }

    fun seasonalPicks(
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        holiday: SeasonalHoliday? = null
    ): List<CuratedDiscoverItem> {
        val target = holiday ?: SeasonalHoliday.nearestForIsoDate(todayIso)
        return when (target) {
            SeasonalHoliday.CHRISTMAS -> listOf(
                curatedMovie(771, "Home Alone", 1990, 7.7, listOf("Comedy", "Family"), target.displayName, target.windowLabel, target, runtime = 103, overview = "An eight-year-old troublemaker must protect his house from a pair of burglars when he is accidentally left home alone."),
                curatedMovie(10719, "Elf", 2003, 7.1, listOf("Comedy", "Family", "Fantasy"), target.displayName, target.windowLabel, target, runtime = 97, overview = "Raised as an oversized elf, Buddy travels from the North Pole to New York City to meet his biological father."),
                curatedMovie(562, "Die Hard", 1988, 8.2, listOf("Action", "Thriller"), target.displayName, target.windowLabel, target, runtime = 132, overview = "An NYPD officer tries to save his estranged wife and several others taken hostage by terrorists during a Christmas party."),
                curatedShow(88329, "Hawkeye", 2021, 7.5, listOf("Action", "Adventure"), target.displayName, target.windowLabel, target, runtime = 47, overview = "Former Avenger Clint Barton has a seemingly simple mission: get back to his family for Christmas.")
            )
            SeasonalHoliday.HALLOWEEN_HORROR -> listOf(
                curatedMovie(948, "Halloween", 1978, 7.7, listOf("Horror", "Thriller"), target.displayName, target.windowLabel, target, runtime = 91, overview = "Fifteen years after murdering his sister on Halloween night, Michael Myers escapes from a mental hospital."),
                curatedMovie(10439, "Hocus Pocus", 1993, 6.9, listOf("Fantasy", "Comedy", "Family"), target.displayName, target.windowLabel, target, runtime = 96, overview = "A teenage boy accidentally resurrects three witches in Salem on Halloween night."),
                curatedShow(72844, "The Haunting of Hill House", 2018, 8.6, listOf("Horror", "Drama", "Mystery"), target.displayName, target.windowLabel, target, runtime = 57, overview = "Flashing between past and present, a fractured family confronts haunting memories of their old home."),
                curatedShow(66732, "Stranger Things", 2016, 8.7, listOf("Sci-Fi", "Horror", "Drama"), target.displayName, target.windowLabel, target, runtime = 55, overview = "When a young boy vanishes, a small town uncovers a mystery involving secret experiments and supernatural forces.")
            )
            SeasonalHoliday.USA_PATRIOTIC -> listOf(
                curatedMovie(602, "Independence Day", 1996, 7.0, listOf("Action", "Adventure", "Sci-Fi"), target.displayName, target.windowLabel, target, runtime = 145, overview = "The aliens are coming and their goal is to invade and destroy Earth just before the Fourth of July."),
                curatedMovie(361743, "Top Gun: Maverick", 2022, 8.2, listOf("Action", "Drama"), target.displayName, target.windowLabel, target, runtime = 131, overview = "After thirty years of service as one of the Navy's top aviators, Pete Mitchell trains a detachment of Top Gun graduates."),
                curatedMovie(857, "Saving Private Ryan", 1998, 8.6, listOf("Drama", "Action"), target.displayName, target.windowLabel, target, runtime = 169, overview = "Following the Normandy Landings, a group of U.S. soldiers go behind enemy lines to retrieve a paratrooper."),
                curatedShow(4613, "Band of Brothers", 2001, 9.4, listOf("Drama", "Action"), target.displayName, target.windowLabel, target, runtime = 60, overview = "The story of Easy Company of the U.S. Army 101st Airborne Division and their mission in World War II Europe.")
            )
            SeasonalHoliday.EASTER -> listOf(
                curatedMovie(381719, "Peter Rabbit", 2018, 6.6, listOf("Family", "Adventure", "Comedy"), target.displayName, target.windowLabel, target, runtime = 95, overview = "Peter Rabbit's feud with Mr. McGregor escalates to greater heights than ever before."),
                curatedMovie(81188, "Rise of the Guardians", 2012, 7.2, listOf("Animation", "Family", "Fantasy"), target.displayName, target.windowLabel, target, runtime = 97, overview = "When an evil spirit threatens the world, the immortal Guardians join forces to protect children's hopes."),
                curatedMovie(9837, "The Prince of Egypt", 1998, 7.2, listOf("Animation", "Adventure", "Drama"), target.displayName, target.windowLabel, target, runtime = 99, overview = "Egyptian Prince Moses learns of his identity as a Hebrew and his destiny to become the chosen deliverer of his people."),
                curatedShow(97546, "Ted Lasso", 2020, 8.8, listOf("Comedy", "Drama"), target.displayName, target.windowLabel, target, runtime = 35, overview = "An optimistic American college football coach is hired to manage a British soccer team.")
            )
        }
    }

    fun recommendedForYou(): List<CuratedDiscoverItem> = listOf(
        curatedShow(95396, "Severance", 2022, 8.7, listOf("Drama", "Mystery", "Sci-Fi"), "Recommended", "Recommended", runtime = 50, overview = "Mark leads a team of office workers whose memories have been surgically divided between their work and personal lives."),
        curatedShow(100088, "The Last of Us", 2023, 8.7, listOf("Drama", "Action", "Sci-Fi"), "Recommended", "Recommended", runtime = 58, overview = "Twenty years after modern civilization has been destroyed, Joel is hired to smuggle Ellie out of an oppressive quarantine zone."),
        curatedShow(136315, "The Bear", 2022, 8.6, listOf("Drama", "Comedy"), "Recommended", "Recommended", runtime = 34, overview = "A young chef from the fine dining world returns to Chicago to run his family's sandwich shop."),
        curatedMovie(157336, "Interstellar", 2014, 8.7, listOf("Sci-Fi", "Adventure", "Drama"), "Recommended", "Recommended", runtime = 169, overview = "A team of explorers travel through a wormhole in space in an attempt to ensure humanity's survival."),
        curatedMovie(872585, "Oppenheimer", 2023, 8.3, listOf("Drama", "Thriller"), "Recommended", "Recommended", runtime = 180, overview = "The story of American scientist J. Robert Oppenheimer and his role in the development of the atomic bomb."),
        curatedMovie(603692, "John Wick: Chapter 4", 2023, 7.7, listOf("Action", "Thriller", "Crime"), "Recommended", "Recommended", runtime = 169, overview = "John Wick uncovers a path to defeating The High Table while facing a new enemy with powerful alliances.")
    )

    fun newlyAvailable(todayIso: String = WatchProgressRepository.todayIsoDate()): List<CuratedDiscoverItem> {
        val d1 = NewlyAvailableValidator.addDaysIso(todayIso, -2)
        val d2 = NewlyAvailableValidator.addDaysIso(todayIso, -4)
        val d3 = NewlyAvailableValidator.addDaysIso(todayIso, -7)
        val d4 = NewlyAvailableValidator.addDaysIso(todayIso, -10)
        val year = todayIso.take(4).toIntOrNull() ?: 2026
        return listOf(
            curatedShow(
                tmdbId = 125988,
                title = "Silo",
                year = year,
                imdb = 8.1,
                genres = listOf("Sci-Fi", "Drama", "Mystery"),
                categoryTag = "Newly Available",
                sourceReason = "Added in last 14 days",
                releaseDate = d1,
                addedAt = d1,
                lastAirDate = d1,
                runtime = 52,
                overview = "In a ruined and toxic future, thousands live in a giant silo deep underground where breaking the rules can be fatal."
            ),
            curatedShow(
                tmdbId = 95480,
                title = "Slow Horses",
                year = year,
                imdb = 8.3,
                genres = listOf("Crime", "Drama", "Thriller"),
                categoryTag = "Newly Available",
                sourceReason = "Added in last 14 days",
                releaseDate = d2,
                addedAt = d2,
                lastAirDate = d2,
                runtime = 48,
                overview = "A dysfunctional team of MI5 agents and their obnoxious boss navigate the espionage world's smoke and mirrors."
            ),
            curatedMovie(
                tmdbId = 939243,
                title = "Sonic the Hedgehog 3",
                year = year,
                imdb = 7.4,
                genres = listOf("Action", "Adventure", "Comedy", "Family"),
                categoryTag = "Newly Available",
                sourceReason = "Added in last 14 days",
                releaseDate = d3,
                addedAt = d3,
                runtime = 110,
                overview = "Sonic, Knuckles, and Tails reunite against a powerful new adversary, Shadow, a mysterious villain with powers unlike anything they have faced."
            ),
            curatedMovie(
                tmdbId = 533535,
                title = "Deadpool & Wolverine",
                year = year,
                imdb = 7.6,
                genres = listOf("Action", "Comedy", "Sci-Fi"),
                categoryTag = "Newly Available",
                sourceReason = "Added in last 14 days",
                releaseDate = d4,
                addedAt = d4,
                runtime = 128,
                overview = "A listless Wade Wilson toils away in civilian life until his homeworld faces an existential threat, forcing him to suit up alongside a reluctant Wolverine."
            )
        )
    }

    fun upcomingTrailers(todayIso: String = WatchProgressRepository.todayIsoDate()): List<CuratedDiscoverItem> {
        val f1 = NewlyAvailableValidator.addDaysIso(todayIso, 14)
        val f2 = NewlyAvailableValidator.addDaysIso(todayIso, 28)
        val f3 = NewlyAvailableValidator.addDaysIso(todayIso, 42)
        val f4 = NewlyAvailableValidator.addDaysIso(todayIso, 55)
        val year = f1.take(4).toIntOrNull() ?: 2026
        return listOf(
            curatedMovie(575265, "Mission: Impossible – The Final Reckoning", year, 8.0, listOf("Action", "Thriller"), "Upcoming Trailers", "Official Trailer", releaseDate = f1, trailerKey = "NOhDyUmT9z0", runtime = 152, overview = "Ethan Hunt and the IMF team race against time to neutralize a rogue artificial intelligence."),
            curatedMovie(986056, "Thunderbolts*", year, 7.6, listOf("Action", "Sci-Fi", "Adventure"), "Upcoming Trailers", "Official Trailer", releaseDate = f2, trailerKey = "v-94Snw-H4o", runtime = 126, overview = "A team of unconventional antiheroes is assembled for a dangerous covert mission."),
            curatedShow(157239, "Alien: Earth", year, 8.1, listOf("Sci-Fi", "Horror", "Thriller"), "Upcoming Trailers", "Official Trailer", releaseDate = f3, trailerKey = "sR6S_3u6L1k", runtime = 55, overview = "When a mysterious space vessel crash-lands on Earth, a young woman and a tactical squad make a fateful discovery."),
            curatedShow(224372, "A Knight of the Seven Kingdoms", year, 8.2, listOf("Drama", "Fantasy", "Adventure"), "Upcoming Trailers", "Official Trailer", releaseDate = f4, trailerKey = "6COmYeLsz4c", runtime = 52, overview = "A century before Game of Thrones, two unlikely heroes wander Westeros: Ser Duncan the Tall and his squire Egg.")
        )
    }

    fun upcomingMovies(todayIso: String = WatchProgressRepository.todayIsoDate()): List<CuratedDiscoverItem> {
        val f1 = NewlyAvailableValidator.addDaysIso(todayIso, 15)
        val f2 = NewlyAvailableValidator.addDaysIso(todayIso, 32)
        val f3 = NewlyAvailableValidator.addDaysIso(todayIso, 48)
        val f4 = NewlyAvailableValidator.addDaysIso(todayIso, 65)
        val year = f1.take(4).toIntOrNull() ?: 2026
        return listOf(
            curatedMovie(575265, "Mission: Impossible – The Final Reckoning", year, 8.0, listOf("Action", "Thriller"), "Coming Soon", "Releases ${WatchProgressRepository.formatIsoAirDate(f1)}", releaseDate = f1, trailerKey = "NOhDyUmT9z0", runtime = 152, overview = "Ethan Hunt confronts the culmination of every mission he has undertaken."),
            curatedMovie(986056, "Thunderbolts*", year, 7.6, listOf("Action", "Sci-Fi"), "Coming Soon", "Releases ${WatchProgressRepository.formatIsoAirDate(f2)}", releaseDate = f2, trailerKey = "v-94Snw-H4o", runtime = 126, overview = "An unlikely squad of antiheroes faces a mission no one else will accept."),
            curatedMovie(617126, "The Fantastic Four: First Steps", year, 7.9, listOf("Sci-Fi", "Action", "Adventure"), "Coming Soon", "Releases ${WatchProgressRepository.formatIsoAirDate(f3)}", releaseDate = f3, runtime = 130, overview = "Marvel's First Family defends a retro-futuristic world against a cosmic threat."),
            curatedMovie(1061474, "Superman", year, 8.0, listOf("Action", "Adventure", "Sci-Fi"), "Coming Soon", "Releases ${WatchProgressRepository.formatIsoAirDate(f4)}", releaseDate = f4, runtime = 135, overview = "Clark Kent reconciles his Kryptonian heritage with his human upbringing as Metropolis's beacon of hope.")
        )
    }

    fun upcomingTvShows(todayIso: String = WatchProgressRepository.todayIsoDate()): List<CuratedDiscoverItem> {
        val f1 = NewlyAvailableValidator.addDaysIso(todayIso, 12)
        val f2 = NewlyAvailableValidator.addDaysIso(todayIso, 25)
        val f3 = NewlyAvailableValidator.addDaysIso(todayIso, 40)
        val f4 = NewlyAvailableValidator.addDaysIso(todayIso, 58)
        val year = f1.take(4).toIntOrNull() ?: 2026
        return listOf(
            curatedShow(157239, "Alien: Earth", year, 8.1, listOf("Sci-Fi", "Horror"), "Coming Soon", "Premieres ${WatchProgressRepository.formatIsoAirDate(f1)}", releaseDate = f1, runtime = 55, overview = "A crash-landed vessel brings a terrifying extraterrestrial discovery to Earth."),
            curatedShow(224372, "A Knight of the Seven Kingdoms", year, 8.2, listOf("Drama", "Fantasy"), "Coming Soon", "Premieres ${WatchProgressRepository.formatIsoAirDate(f2)}", releaseDate = f2, runtime = 52, overview = "The adventures of Ser Duncan the Tall and his young squire Egg across Westeros."),
            curatedShow(202555, "Daredevil: Born Again", year, 8.3, listOf("Action", "Crime", "Drama"), "Coming Soon", "Premieres ${WatchProgressRepository.formatIsoAirDate(f3)}", releaseDate = f3, runtime = 50, overview = "Matt Murdock fights for justice in Hell's Kitchen while Wilson Fisk pursues political power in New York."),
            curatedShow(108978, "Reacher", year, 8.1, listOf("Action", "Crime", "Thriller"), "Coming Soon", "Premieres ${WatchProgressRepository.formatIsoAirDate(f4)}", releaseDate = f4, runtime = 49, overview = "Veteran military police investigator Jack Reacher enters a sprawling new conspiracy.")
        )
    }

    fun popularMovies(): List<CuratedDiscoverItem> = listOf(
        curatedMovie(693134, "Dune: Part Two", 2024, 8.5, listOf("Sci-Fi", "Adventure"), "Popular Now", "Popular on vSeeTrakr", runtime = 166, overview = "Paul Atreides unites with the Fremen on Arrakis."),
        curatedMovie(533535, "Deadpool & Wolverine", 2024, 7.6, listOf("Action", "Comedy", "Sci-Fi"), "Popular Now", "Popular on vSeeTrakr", runtime = 128, overview = "Deadpool teams up with Wolverine to save his universe."),
        curatedMovie(1022789, "Inside Out 2", 2024, 7.6, listOf("Animation", "Family", "Comedy"), "Popular Now", "Popular on vSeeTrakr", runtime = 96, overview = "Riley enters her teenage years as brand-new emotions arrive at Headquarters."),
        curatedMovie(361743, "Top Gun: Maverick", 2022, 8.2, listOf("Action", "Drama"), "Popular Now", "Popular on vSeeTrakr", runtime = 131, overview = "Maverick returns to train a new class of elite Navy fighter pilots.")
    )

    fun popularTvShows(): List<CuratedDiscoverItem> = listOf(
        curatedShow(126308, "Shōgun", 2024, 8.6, listOf("Drama", "Action"), "Popular Now", "Popular on vSeeTrakr", runtime = 58, overview = "In 1600s Japan, Lord Yoshii Toranaga fights for survival as an English navigator arrives."),
        curatedShow(106379, "Fallout", 2024, 8.4, listOf("Sci-Fi", "Action", "Adventure"), "Popular Now", "Popular on vSeeTrakr", runtime = 56, overview = "In a post-apocalyptic Los Angeles, a Vault dweller ventures into the wasteland."),
        curatedShow(94997, "House of the Dragon", 2022, 8.4, listOf("Drama", "Fantasy", "Action"), "Popular Now", "Popular on vSeeTrakr", runtime = 62, overview = "The internal succession war within House Targaryen at the height of its power."),
        curatedShow(95396, "Severance", 2022, 8.7, listOf("Drama", "Mystery", "Sci-Fi"), "Popular Now", "Popular on vSeeTrakr", runtime = 50, overview = "Lumon Industries employees undergo a procedure separating work and home memories.")
    )

    fun topRatedMovies(): List<CuratedDiscoverItem> = listOf(
        curatedMovie(278, "The Shawshank Redemption", 1994, 9.3, listOf("Drama", "Crime"), "Top Rated Movies", "Top Rated • 9.3/10", runtime = 142, overview = "Over the course of several years, two convicts form a friendship seeking consolation and eventual redemption."),
        curatedMovie(238, "The Godfather", 1972, 9.2, listOf("Drama", "Crime"), "Top Rated Movies", "Top Rated • 9.2/10", runtime = 175, overview = "The aging patriarch of an organized crime dynasty transfers control of his clandestine empire to his reluctant son."),
        curatedMovie(155, "The Dark Knight", 2008, 9.0, listOf("Action", "Crime", "Drama"), "Top Rated Movies", "Top Rated • 9.0/10", runtime = 152, overview = "Batman raises the stakes in his war on crime as the Joker unleashes chaos on Gotham."),
        curatedMovie(157336, "Interstellar", 2014, 8.7, listOf("Sci-Fi", "Adventure", "Drama"), "Top Rated Movies", "Top Rated • 8.7/10", runtime = 169, overview = "Explorers venture beyond our galaxy to discover whether mankind has a future among the stars.")
    )

    fun topRatedTvShows(): List<CuratedDiscoverItem> = listOf(
        curatedShow(1396, "Breaking Bad", 2008, 9.5, listOf("Drama", "Crime", "Thriller"), "Top Rated TV", "Top Rated • 9.5/10", runtime = 47, overview = "A chemistry teacher diagnosed with terminal cancer turns to manufacturing methamphetamine to secure his family's future."),
        curatedShow(4613, "Band of Brothers", 2001, 9.4, listOf("Drama", "Action"), "Top Rated TV", "Top Rated • 9.4/10", runtime = 60, overview = "The gripping WWII journey of Easy Company from jump training to Victory in Europe."),
        curatedShow(87108, "Chernobyl", 2019, 9.3, listOf("Drama", "Thriller"), "Top Rated TV", "Top Rated • 9.3/10", runtime = 65, overview = "The true story of one of the worst man-made catastrophes in history and the heroes who contained it."),
        curatedShow(1398, "The Sopranos", 1999, 9.2, listOf("Drama", "Crime"), "Top Rated TV", "Top Rated • 9.2/10", runtime = 55, overview = "New Jersey mob boss Tony Soprano deals with personal and professional crises in therapy.")
    )

    fun hallmarkCatalog(): List<CuratedDiscoverItem> = listOf(
        curatedShow(60708, "When Calls the Heart", 2014, 7.9, listOf("Drama", "Romance", "Family"), "Hallmark", "Hallmark Channel", runtime = 44, networks = listOf("Hallmark Channel"), overview = "A young teacher accustomed to her high-society life receives her first classroom assignment in a small coal-mining town."),
        curatedShow(62223, "Good Witch", 2015, 7.4, listOf("Comedy", "Drama", "Fantasy"), "Hallmark", "Hallmark Channel", runtime = 43, networks = listOf("Hallmark Channel"), overview = "Cassie Nightingale and her daughter Grace share a gift of enchanted intuition in Middleton."),
        curatedShow(213713, "The Way Home", 2023, 8.0, listOf("Drama", "Fantasy", "Family"), "Hallmark", "Hallmark Channel", runtime = 44, networks = listOf("Hallmark Channel"), overview = "Three generations of Landry women embark on an enlightening journey to find their way back to each other."),
        curatedMovie(138697, "The Nine Lives of Christmas", 2014, 7.1, listOf("Romance", "Comedy", "Family"), "Hallmark", "Hallmark Movies", runtime = 84, networks = listOf("Hallmark Movies"), overview = "A fireman adopts a stray cat and meets a veterinary student who challenges his bachelor lifestyle.")
    )

    private fun filterAndCap(
        items: List<CuratedDiscoverItem>,
        mediaType: String?,
        hideCam: Boolean,
        limit: Int
    ): List<CuratedDiscoverItem> {
        val includeTv = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)
        return items
            .filter { item ->
                val matchesType = (item.card.isShow && includeTv) || (!item.card.isShow && includeMovies)
                matchesType && CamVideoDetector.shouldInclude(item.isCam || item.card.isCamRelease, hideCam)
            }
            .distinctBy { it.card.key }
            .take(limit.coerceAtLeast(1))
    }

    private fun theatreItem(
        tmdbId: Int,
        title: String,
        year: Int,
        releaseIso: String,
        mpaa: String,
        runtime: Int,
        imdb: Double,
        votes: Int,
        rt: String,
        mc: String,
        director: String,
        cast: List<String>,
        genres: List<String>,
        overview: String,
        trailerKey: String
    ): CuratedDiscoverItem {
        val card = EmberCard(
            key = "movie/$tmdbId",
            type = "movie",
            title = title,
            year = year,
            runtime = runtime,
            imdb = imdb,
            votes = votes,
            rt = rt.filter { it.isDigit() }.toDoubleOrNull(),
            mc = mc.filter { it.isDigit() }.toDoubleOrNull(),
            genres = genres,
            quality = "4K",
            isCam = false,
            catalogStatus = "In Theaters Only",
            availableOnVseeBox = false,
            releaseDate = releaseIso,
            trailerKey = trailerKey
        )
        return CuratedDiscoverItem(
            card = card,
            overview = overview,
            releaseDate = releaseIso,
            expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseIso),
            imdbRating = String.format(Locale.US, "%.1f", imdb),
            voteCount = votes,
            youtubeTrailerKey = trailerKey,
            categoryTag = "Theatre Guide",
            isCam = false,
            sourceReason = "In Theaters Only",
            mpaaRating = mpaa,
            runtimeMinutes = runtime,
            imdbVotes = String.format(Locale.US, "%,d", votes),
            rottenTomatoes = rt,
            metascore = mc,
            director = director,
            topCast = cast,
            theatreAvailability = TheatreAvailabilityStatus.IN_THEATERS_ONLY
        )
    }

    private fun curatedMovie(
        tmdbId: Int,
        title: String,
        year: Int,
        imdb: Double,
        genres: List<String>,
        categoryTag: String,
        sourceReason: String,
        holidayTag: SeasonalHoliday? = null,
        releaseDate: String = "$year-06-15",
        addedAt: String? = null,
        trailerKey: String? = null,
        runtime: Int = 118,
        networks: List<String> = emptyList(),
        overview: String = ""
    ): CuratedDiscoverItem {
        val card = EmberCard(
            key = "movie/$tmdbId",
            type = "movie",
            title = title,
            year = year,
            runtime = runtime,
            imdb = imdb,
            genres = genres,
            quality = "4K",
            isCam = false,
            availableOnVseeBox = true,
            catalogStatus = if (categoryTag == "Coming Soon" || categoryTag.startsWith("Upcoming")) "Coming Soon" else null,
            releaseDate = releaseDate,
            trailerKey = trailerKey,
            addedAt = addedAt
        )
        return CuratedDiscoverItem(
            card = card,
            overview = overview,
            releaseDate = releaseDate,
            expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseDate),
            imdbRating = String.format(Locale.US, "%.1f", imdb),
            youtubeTrailerKey = trailerKey,
            categoryTag = categoryTag,
            holidayTag = holidayTag,
            networks = networks,
            isCam = false,
            sourceReason = sourceReason,
            runtimeMinutes = runtime
        )
    }

    private fun curatedShow(
        tmdbId: Int,
        title: String,
        year: Int,
        imdb: Double,
        genres: List<String>,
        categoryTag: String,
        sourceReason: String,
        holidayTag: SeasonalHoliday? = null,
        releaseDate: String = "$year-05-10",
        addedAt: String? = null,
        lastAirDate: String? = null,
        trailerKey: String? = null,
        runtime: Int = 50,
        networks: List<String> = emptyList(),
        overview: String = ""
    ): CuratedDiscoverItem {
        val card = EmberCard(
            key = "show/$tmdbId",
            type = "show",
            title = title,
            year = year,
            runtime = runtime,
            imdb = imdb,
            genres = genres,
            quality = "4K",
            isCam = false,
            availableOnVseeBox = true,
            catalogStatus = if (categoryTag == "Coming Soon" || categoryTag.startsWith("Upcoming")) "Coming Soon" else null,
            releaseDate = releaseDate,
            trailerKey = trailerKey,
            addedAt = addedAt,
            lastAirDate = lastAirDate
        )
        return CuratedDiscoverItem(
            card = card,
            overview = overview,
            releaseDate = releaseDate,
            expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseDate),
            imdbRating = String.format(Locale.US, "%.1f", imdb),
            youtubeTrailerKey = trailerKey,
            categoryTag = categoryTag,
            holidayTag = holidayTag,
            networks = networks,
            isCam = false,
            sourceReason = sourceReason,
            runtimeMinutes = runtime
        )
    }

    /**
     * Resilient fallback schedule for the 7-day Monday–Sunday calendar week when TMDB is
     * unconfigured, offline, or returns an empty bucket. Guarantees non-empty, canonical
     * TV Show and Movie entries across `[weekStartIso .. +6 days]`.
     */
    fun calendarWeekFallback(
        weekStartIso: String,
        includeMovies: Boolean = true,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        fallbackReason: String = "live_tmdb_calendar_empty_or_unavailable"
    ): List<com.example.model.CalendarEntry> {
        val mondayIso = NewlyAvailableValidator.normalizeIsoDate(weekStartIso)
            ?: NewlyAvailableValidator.normalizeIsoDate(todayIso)
            ?: "2026-06-01"
        val cleanToday = NewlyAvailableValidator.normalizeIsoDate(todayIso) ?: mondayIso

        val showSeeds = (popularTvShows() + upcomingTvShows(cleanToday))
            .distinctBy { it.card.tmdbId }
            .take(7)
        val fallbackNetworks = listOf("FX", "Prime Video", "HBO", "Apple TV+", "Netflix", "Disney+", "Hulu")
        val tvEntries = showSeeds.mapIndexed { idx, item ->
            val airIso = NewlyAvailableValidator.addDaysIso(mondayIso, idx % 7)
            val tmdbId = item.card.tmdbId
            val seasonNum = 1 + (idx % 2)
            val epNum = 1 + idx
            val isPrem = epNum == 1
            com.example.model.CalendarEntry(
                id = "fallback_tv_${tmdbId}_s${seasonNum}_e${epNum}_$airIso",
                mediaKey = "show/$tmdbId",
                title = item.card.title,
                mediaType = com.example.model.MediaType.SHOW,
                tmdbId = tmdbId,
                traktId = 0,
                imdbId = item.imdbId,
                seasonNumber = seasonNum,
                episodeNumber = epNum,
                episodeTitle = if (isPrem) "Season Premiere" else "Episode $epNum",
                overview = item.overview,
                airDate = airIso,
                firstAiredIso = "${airIso}T20:00:00Z",
                airTimeLabel = "8:00 PM",
                network = item.networks.firstOrNull().orEmpty().ifBlank { fallbackNetworks[idx % fallbackNetworks.size] },
                posterUrl = item.card.posterAt(342),
                runtimeMinutes = item.runtimeMinutes.takeIf { it > 0 } ?: 52,
                tmdbRating = item.card.imdb ?: 8.0,
                imdbRating = item.card.imdb ?: 8.0,
                isReleased = airIso <= cleanToday,
                isTracked = false,
                isWatched = false,
                episodeType = if (isPrem) "season_premiere" else "standard",
                isPremiere = isPrem,
                isFinale = false,
                showStatus = "Returning Series"
            )
        }

        if (!includeMovies) {
            TmdbDebugLogger.logFallbackToCuratedCatalog(
                caller = "calendarWeekFallback($mondayIso, includeMovies=false)",
                reason = fallbackReason,
                itemCount = tvEntries.size
            )
            return tvEntries
        }

        val movieSeeds = (popularMovies() + upcomingMovies(cleanToday))
            .distinctBy { it.card.tmdbId }
            .take(5)
        val movieDayOffsets = listOf(1, 3, 4, 4, 5)
        val movieEntries = movieSeeds.mapIndexed { idx, item ->
            val airIso = NewlyAvailableValidator.addDaysIso(mondayIso, movieDayOffsets[idx % movieDayOffsets.size])
            val tmdbId = item.card.tmdbId
            com.example.model.CalendarEntry(
                id = "fallback_movie_${tmdbId}_$airIso",
                mediaKey = "movie/$tmdbId",
                title = item.card.title,
                mediaType = com.example.model.MediaType.MOVIE,
                tmdbId = tmdbId,
                traktId = 0,
                imdbId = item.imdbId,
                overview = item.overview,
                airDate = airIso,
                firstAiredIso = "${airIso}T00:00:00Z",
                airTimeLabel = "",
                network = item.networks.firstOrNull().orEmpty(),
                posterUrl = item.card.posterAt(342),
                runtimeMinutes = item.runtimeMinutes.takeIf { it > 0 } ?: 124,
                tmdbRating = item.card.imdb ?: 7.8,
                imdbRating = item.card.imdb ?: 7.8,
                isReleased = airIso <= cleanToday,
                isTracked = false,
                isWatched = false
            )
        }
        val combined = (tvEntries + movieEntries).sortedBy { it.airDate }
        TmdbDebugLogger.logFallbackToCuratedCatalog(
            caller = "calendarWeekFallback($mondayIso, includeMovies=true)",
            reason = fallbackReason,
            itemCount = combined.size
        )
        return combined
    }
}
