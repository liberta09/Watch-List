package com.kaan.watchlist.domain.model

/** Detaydaki oyuncu satırında bir kişi. */
data class CastPerson(val id: Int, val name: String, val role: String, val photo: String?)

/** Kişinin TMDB'deki tek bir rol kaydı; aynı yapımda birden çok olabilir. */
data class PersonCredit(
    val id: Int,
    val type: MediaType,
    val title: String,
    val role: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    /** "yyyy-MM-dd"; açıklanmamışsa null. */
    val date: String? = null,
    val overview: String = "",
    val voteAverage: Double? = null,
    val votes: Int = 0,
    val popularity: Double = 0.0,
    val adult: Boolean = false,
    val genreIds: List<Int> = emptyList()
) {
    val key: MediaKey get() = id to type
    val year: String get() = date?.take(4).orEmpty()

    fun toMediaItem() = MediaItem(
        id = id, title = title, posterPath = posterPath, backdropPath = backdropPath, year = year, overview = overview, type = type, voteAverage = voteAverage,
        releaseDate = date.takeIf { type == MediaType.MOVIE }
    )
}

data class PersonInfo(
    val id: Int,
    val name: String,
    val photo: String?,
    val birthday: String?,
    val deathday: String?,
    /** [PersonRules.titles] sonucu. */
    val titles: List<PersonCredit>
)

enum class PersonSort { KNOWN, NEWEST }

/** Oyuncu sayfasının kuralları. */
object PersonRules {
    const val CAST_MAX = 12
    private const val NEWS = 10763
    private const val TALK = 10767
    private val SELF = Regex("""^(self|himself|herself|themselves|kendisi)(?=$|[\s(,:])""", RegexOption.IGNORE_CASE)

    fun cast(people: List<CastPerson>): List<CastPerson> = people.filter { it.name.isNotBlank() }.distinctBy { it.id }.take(CAST_MAX)

    /** "Self - Host" veya "Himself / Narrator (voice)" gibi bir rolün ilk parçası kendisiyse kişi oynamamıştır. */
    fun isSelf(role: String): Boolean = SELF.containsMatchIn(role.trim())

    fun counts(credit: PersonCredit): Boolean =
        !credit.adult && NEWS !in credit.genreIds && TALK !in credit.genreIds && !isSelf(credit.role) && credit.title.isNotBlank()

    /** Sayılmayanlar çıkarılır, aynı yapımdaki roller tek kayıtta toplanır. */
    fun titles(credits: List<PersonCredit>): List<PersonCredit> = credits.filter(::counts).groupBy { it.key }.values.map { same ->
        same.first().copy(role = same.map { it.role.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "))
    }

    /** En yenide tarihi olmayan yapımlar en üsttedir. */
    fun sorted(titles: List<PersonCredit>, sort: PersonSort): List<PersonCredit> {
        val known = compareByDescending<PersonCredit> { it.votes }.thenByDescending { it.popularity }.thenBy { it.title }
        return when (sort) {
            PersonSort.KNOWN -> titles.sortedWith(known)
            PersonSort.NEWEST -> titles.sortedWith(compareBy<PersonCredit> { it.date != null }.thenByDescending { it.date }.then(known))
        }
    }

    /** İzlenmiş filmler ve en az bir bölümü izlenmiş diziler. */
    fun watched(titles: List<PersonCredit>, list: List<MediaItem>, favorites: List<MediaItem>): Set<MediaKey> {
        val seen = (list + favorites).filter { it.isWatched || (it.type == MediaType.TV && it.watchedEpisodes.isNotEmpty()) }.mapTo(mutableSetOf()) { it.mediaKey }
        return titles.mapNotNullTo(mutableSetOf()) { title -> title.key.takeIf { it in seen } }
    }

    /** Doğum tarihi bilinmiyorsa veya kişi hayatta değilse null. */
    fun age(birthday: String?, deathday: String?, today: String): Int? {
        if (!deathday.isNullOrBlank() || Days.parse(birthday) == null) return null
        val born = birthday!!.take(10)
        val years = today.take(4).toInt() - born.take(4).toInt() - if (today.substring(5) < born.substring(5)) 1 else 0
        return years.takeIf { it in 0..130 }
    }

    /** Vefat etmiş kişinin yılları: "1938–2019". */
    fun years(birthday: String?, deathday: String?): String? {
        val died = deathday?.take(4)?.takeIf { it.length == 4 } ?: return null
        val born = birthday?.take(4)?.takeIf { it.length == 4 } ?: return died
        return "$born–$died"
    }
}

/** Oyuncu alarmının bu cihazdaki geçmişi. [at]: ait olduğu alarmın kurulma anı. */
data class KnownTitles(val at: Long, val keys: Set<String>)

/** Oyuncunun yeni duyurulan yapımlarını bulur. */
object PersonAlarmRules {
    const val MAX = 30
    const val FRESH_DAYS = 30L

    /** [news]: haber verilecekler, yenisi önde. [known]: haberden sonra saklanacak bütün yapımlar. */
    data class Decision(val news: List<PersonCredit>, val known: KnownTitles)

    fun keyOf(title: PersonCredit): String = MediaAlarm.keyOf(title.type, title.id)

    fun known(titles: List<PersonCredit>, at: Long): KnownTitles = KnownTitles(at, titles.mapTo(mutableSetOf(), ::keyOf))

    /**
     * [titles]: [PersonRules.titles] sonucu, [at]: alarmın kurulma anı. Bu alarm için geçmiş yoksa hiçbir şey haber olmaz; TMDB'ye
     * sonradan eklenmiş eski yapım da sessizce bilinenlere yazılır.
     */
    fun decide(titles: List<PersonCredit>, at: Long, before: KnownTitles?, today: String): Decision {
        val now = known(titles, at)
        val old = before?.takeIf { it.at == at } ?: return Decision(emptyList(), now)
        val news = titles.filter { keyOf(it) !in old.keys && isNews(it.date, today) }
        return Decision(PersonRules.sorted(news, PersonSort.NEWEST), KnownTitles(at, old.keys + now.keys))
    }

    private fun isNews(date: String?, today: String): Boolean {
        val days = Days.until(date, today) ?: return true
        return days >= -FRESH_DAYS
    }
}
