package com.example.model

data class MovieSubGenre(
    val name: String,
    val parentGenre: String,
    val tmdbKeywordQuery: String,
    val extraTmdbGenreId: Int? = null,
    val localTerms: List<String> = emptyList()
)

data class MovieGenreGroup(
    val name: String,
    val tmdbGenreId: Int?,
    val aliases: List<String> = emptyList(),
    val subGenres: List<MovieSubGenre>
)

object MovieGenreCatalog {

    val groups: List<MovieGenreGroup> = listOf(
        MovieGenreGroup(
            name = "Action",
            tmdbGenreId = 28,
            aliases = listOf("Action", "Action & Adventure"),
            subGenres = listOf(
                MovieSubGenre("Disaster Movies", "Action", "disaster", null, listOf("disaster", "earthquake", "volcano", "tsunami", "catastrophe", "storm", "apocalypse")),
                MovieSubGenre("Epic Movies", "Action", "epic", 12, listOf("epic", "battle", "kingdom", "empire", "odyssey", "gladiator")),
                MovieSubGenre("Martial Arts Movies", "Action", "martial arts", null, listOf("martial arts", "kung fu", "karate", "ninja", "samurai", "fighter")),
                MovieSubGenre("Spy Movies", "Action", "spy", 53, listOf("spy", "espionage", "secret agent", "cia", "mi6", "assassin", "undercover")),
                MovieSubGenre("Superhero Movies", "Action", "superhero", null, listOf("superhero", "superpower", "vigilante", "marvel", "dc", "mutant")),
                MovieSubGenre("Thriller Movies", "Action", "action thriller", 53, listOf("thriller", "chase", "hostage", "conspiracy", "mercenary")),
                MovieSubGenre("Video Game Movies", "Action", "based on video game", null, listOf("video game", "arcade", "gamer", "level", "virtual"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Animation",
            tmdbGenreId = 16,
            aliases = listOf("Animation", "Animated"),
            subGenres = listOf(
                MovieSubGenre("Anime", "Animation", "anime", null, listOf("anime", "manga", "studio", "tokyo", "shonen")),
                MovieSubGenre("Claymation", "Animation", "claymation", null, listOf("claymation", "stop motion", "clay")),
                MovieSubGenre("Live Action/Animation Movies", "Animation", "live action and animation", null, listOf("live action", "hybrid", "cartoon", "animated")),
                MovieSubGenre("Puppet Animation", "Animation", "stop motion", null, listOf("puppet", "stop motion", "marionette")),
                MovieSubGenre("Rotoscoping", "Animation", "rotoscope", null, listOf("rotoscope", "rotoscoping", "experimental")),
                MovieSubGenre("Traditional Animation", "Animation", "2d animation", null, listOf("traditional", "hand drawn", "2d", "classic animation"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Crime",
            tmdbGenreId = 80,
            aliases = listOf("Crime"),
            subGenres = listOf(
                MovieSubGenre("Courtroom Movies / Legal Thrillers", "Crime", "courtroom", 18, listOf("courtroom", "lawyer", "attorney", "trial", "jury", "legal", "judge")),
                MovieSubGenre("Gangster Movies", "Crime", "gangster", null, listOf("gangster", "mafia", "mob", "cartel", "crime boss", "syndicate")),
                MovieSubGenre("Hardboiled Movies", "Crime", "film noir", 9648, listOf("hardboiled", "noir", "private eye", "cynical", "underworld")),
                MovieSubGenre("Whodunnit/Detective Movies", "Crime", "detective", 9648, listOf("whodunnit", "detective", "murder mystery", "investigator", "clue", "sleuth"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Fantasy",
            tmdbGenreId = 14,
            aliases = listOf("Fantasy", "Sci-Fi & Fantasy"),
            subGenres = listOf(
                MovieSubGenre("Contemporary Fantasy Movies", "Fantasy", "modern fantasy", null, listOf("contemporary", "modern world", "magic", "hidden world")),
                MovieSubGenre("Dark Fantasy Movies", "Fantasy", "dark fantasy", 27, listOf("dark fantasy", "curse", "demon", "gothic", "shadow", "witch")),
                MovieSubGenre("Epic Fantasy Movies", "Fantasy", "high fantasy", 12, listOf("epic fantasy", "realm", "dragon", "quest", "prophecy", "ring")),
                MovieSubGenre("Fairy Tale Movies", "Fantasy", "fairy tale", 10751, listOf("fairy tale", "princess", "enchanted", "spell", "fable")),
                MovieSubGenre("Heroic Fantasy Movies", "Fantasy", "heroic fantasy", 12, listOf("heroic", "champion", "warrior", "myth", "legend")),
                MovieSubGenre("Sword and Sorcery Movies", "Fantasy", "sword and sorcery", 12, listOf("sword", "sorcery", "wizard", "barbarian", "sorcerer")),
                MovieSubGenre("Urban Fantasy Movies", "Fantasy", "urban fantasy", null, listOf("urban", "city", "vampire", "supernatural", "secret society"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Historical",
            tmdbGenreId = 36,
            aliases = listOf("History", "Historical", "War"),
            subGenres = listOf(
                MovieSubGenre("Alternate History Movies", "Historical", "alternate history", 878, listOf("alternate history", "what if", "timeline", "dystopian")),
                MovieSubGenre("Biblical Movies", "Historical", "biblical", null, listOf("biblical", "bible", "moses", "jesus", "testament", "prophet")),
                MovieSubGenre("Biopic Movies", "Historical", "biography", 18, listOf("biopic", "biography", "true story", "life of", "memoir")),
                MovieSubGenre("Historical Drama Movies", "Historical", "historical drama", 18, listOf("historical", "century", "revolution", "monarch", "dynasty")),
                MovieSubGenre("Period Movies", "Historical", "period drama", 18, listOf("period", "victorian", "regency", "19th century", "18th century", "costume"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Holidays",
            tmdbGenreId = null,
            aliases = listOf("Holidays", "Family"),
            subGenres = listOf(
                MovieSubGenre("4th of July", "Holidays", "fourth of july", null, listOf("4th of july", "fourth of july", "independence day", "fireworks")),
                MovieSubGenre("Christmas", "Holidays", "christmas", 10751, listOf("christmas", "santa", "holiday", "north pole", "xmas", "eve")),
                MovieSubGenre("Easter", "Holidays", "easter", 10751, listOf("easter", "bunny", "spring", "resurrection")),
                MovieSubGenre("Halloween", "Holidays", "halloween", 27, listOf("halloween", "october", "trick or treat", "pumpkin", "haunted")),
                MovieSubGenre("New Years Eve", "Holidays", "new year's eve", null, listOf("new year", "new years eve", "midnight", "countdown")),
                MovieSubGenre("Thanksgiving", "Holidays", "thanksgiving", null, listOf("thanksgiving", "turkey", "pilgrim", "harvest"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Horror",
            tmdbGenreId = 27,
            aliases = listOf("Horror"),
            subGenres = listOf(
                MovieSubGenre("Found Footage Movies", "Horror", "found footage", null, listOf("found footage", "camcorder", "tape", "camera", "documentary")),
                MovieSubGenre("Monster Movies", "Horror", "monster", null, listOf("monster", "creature", "kaiju", "beast", "vampire", "werewolf", "zombie")),
                MovieSubGenre("Paranormal/Occult Horror Movies", "Horror", "supernatural horror", null, listOf("paranormal", "occult", "ghost", "haunted", "exorcism", "demon", "possession")),
                MovieSubGenre("Psychological Horror Movies", "Horror", "psychological horror", 53, listOf("psychological", "paranoia", "mind", "hallucination", "madness")),
                MovieSubGenre("Slasher Movies", "Horror", "slasher", null, listOf("slasher", "masked killer", "serial killer", "camp", "stalker")),
                MovieSubGenre("Splatter Movies", "Horror", "gore", null, listOf("splatter", "gore", "bloody", "grindhouse")),
                MovieSubGenre("Survival Horror", "Horror", "survival horror", 53, listOf("survival", "trapped", "isolated", "outbreak", "stranded"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Romance",
            tmdbGenreId = 10749,
            aliases = listOf("Romance"),
            subGenres = listOf(
                MovieSubGenre("Chick Flick Movies", "Romance", "chick flick", 35, listOf("chick flick", "wedding", "friendship", "makeover", "love")),
                MovieSubGenre("Rom-Com Movies", "Romance", "romantic comedy", 35, listOf("rom-com", "romantic comedy", "dating", "comedy", "love")),
                MovieSubGenre("Romantic Drama Movies", "Romance", "romantic drama", 18, listOf("romantic drama", "heartbreak", "affair", "passion", "drama")),
                MovieSubGenre("Romantic Thriller Movies", "Romance", "erotic thriller", 53, listOf("romantic thriller", "obsession", "betrayal", "seduction", "thriller"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Sci-Fi",
            tmdbGenreId = 878,
            aliases = listOf("Sci-Fi", "Science Fiction", "Sci-Fi & Fantasy"),
            subGenres = listOf(
                MovieSubGenre("Apocalyptic Sci-Fi Movies", "Sci-Fi", "post-apocalyptic", null, listOf("apocalyptic", "post-apocalyptic", "wasteland", "extinction", "end of the world")),
                MovieSubGenre("Future Noir Movies", "Sci-Fi", "cyberpunk", 53, listOf("future noir", "cyberpunk", "neo-noir", "dystopia", "replicant", "android")),
                MovieSubGenre("Hard Sci-Fi Movies", "Sci-Fi", "hard sci-fi", null, listOf("astronaut", "mars", "physics", "orbital", "mission", "nasa", "quantum")),
                MovieSubGenre("Military Science Fiction Movies", "Sci-Fi", "space war", 28, listOf("military", "trooper", "alien invasion", "fleet", "mech", "marine")),
                MovieSubGenre("Punk Sci-Fi Movies", "Sci-Fi", "steampunk", null, listOf("cyberpunk", "steampunk", "dieselpunk", "rebel", "hacker")),
                MovieSubGenre("Space Opera Movies", "Sci-Fi", "space opera", 12, listOf("space opera", "galaxy", "starship", "empire", "intergalactic", "planet")),
                MovieSubGenre("Speculative Sci-Fi Movies", "Sci-Fi", "time travel", null, listOf("speculative", "time travel", "multiverse", "simulation", "clone", "ai"))
            ).sortedBy { it.name.lowercase() }
        ),
        MovieGenreGroup(
            name = "Western",
            tmdbGenreId = 37,
            aliases = listOf("Western"),
            subGenres = listOf(
                MovieSubGenre("Empire Western Movies", "Western", "frontier", null, listOf("empire", "railroad", "ranch", "frontier", "territory", "land")),
                MovieSubGenre("Epic Western Movies", "Western", "epic western", 12, listOf("epic", "cattle drive", "wagon", "pioneer", "civil war")),
                MovieSubGenre("Marshal Western Movies", "Western", "sheriff", null, listOf("marshal", "sheriff", "lawman", "deputy", "ranger")),
                MovieSubGenre("Outlaw Western Movies", "Western", "outlaw", 80, listOf("outlaw", "bandit", "gang", "train robbery", "gunslinger", "bounty")),
                MovieSubGenre("Revenge Western Movies", "Western", "revenge", null, listOf("revenge", "vengeance", "retribution", "avenges", "hunt down")),
                MovieSubGenre("Revisionist Western Movies", "Western", "revisionist western", 18, listOf("revisionist", "anti-hero", "bleak", "twilight", "brutal")),
                MovieSubGenre("Spaghetti Western Movies", "Western", "spaghetti western", null, listOf("spaghetti western", "bounty hunter", "duel", "drifter", "fistful"))
            ).sortedBy { it.name.lowercase() }
        )
    ).sortedBy { it.name.lowercase() }

    val allSubGenres: List<MovieSubGenre> = groups.flatMap { it.subGenres }

    fun findGroup(name: String): MovieGenreGroup? =
        groups.firstOrNull { group ->
            group.name.equals(name, ignoreCase = true) ||
                group.aliases.any { it.equals(name, ignoreCase = true) }
        }

    fun findSubGenre(name: String): MovieSubGenre? =
        allSubGenres.firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun tmdbGenreIdsFor(selectedGenres: Set<String>, selectedSubGenres: Set<String>): List<Int> {
        val ids = LinkedHashSet<Int>()
        selectedGenres.forEach { g ->
            findGroup(g)?.tmdbGenreId?.let { ids.add(it) }
        }
        selectedSubGenres.forEach { subName ->
            val sub = findSubGenre(subName)
            if (sub != null) {
                findGroup(sub.parentGenre)?.tmdbGenreId?.let { ids.add(it) }
                sub.extraTmdbGenreId?.let { ids.add(it) }
            }
        }
        return ids.toList()
    }

    fun keywordQueriesFor(selectedSubGenres: Set<String>): List<String> =
        selectedSubGenres.mapNotNull { findSubGenre(it)?.tmdbKeywordQuery }.distinct()

    fun matchesLocalItem(
        item: VodTitle,
        selectedGenres: Set<String>,
        selectedSubGenres: Set<String>
    ): Boolean {
        if (selectedGenres.isEmpty() && selectedSubGenres.isEmpty()) return true
        val haystack = "${item.title} ${item.overview} ${item.genres.joinToString(" ")}".lowercase()

        val genreMatched = selectedGenres.isEmpty() || selectedGenres.any { sel ->
            val group = findGroup(sel)
            val terms = (group?.aliases ?: listOf(sel)) + sel
            item.genres.any { g ->
                terms.any { t -> g.contains(t, ignoreCase = true) || t.contains(g, ignoreCase = true) }
            } || (group?.name == "Holidays" && group.subGenres.any { sub -> sub.localTerms.any { haystack.contains(it) } })
        }

        val subMatched = selectedSubGenres.isEmpty() || selectedSubGenres.any { subName ->
            val sub = findSubGenre(subName)
            if (sub == null) {
                haystack.contains(subName.lowercase())
            } else {
                val parentGroup = findGroup(sub.parentGenre)
                val parentOk = parentGroup == null || parentGroup.tmdbGenreId == null ||
                    item.genres.isEmpty() ||
                    item.genres.any { g ->
                        parentGroup.aliases.any { a -> g.contains(a, ignoreCase = true) || a.contains(g, ignoreCase = true) }
                    }
                val termHit = sub.localTerms.any { haystack.contains(it) } ||
                    haystack.contains(sub.tmdbKeywordQuery.lowercase())
                termHit || (parentOk && item.genres.any { it.contains(sub.tmdbKeywordQuery, ignoreCase = true) })
            }
        }

        return if (selectedGenres.isNotEmpty() && selectedSubGenres.isNotEmpty()) {
            genreMatched || subMatched
        } else {
            genreMatched && subMatched
        }
    }
}
