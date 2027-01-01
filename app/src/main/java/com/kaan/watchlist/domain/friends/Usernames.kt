package com.kaan.watchlist.domain.friends

import java.text.Normalizer
import java.util.Locale

/** Kullanıcı adı biçimi; aynı kural database.rules.json içinde de doğrulanır. */
object Usernames {
    const val MIN = 3
    const val MAX = 20
    private const val CHANGE_WAIT_MS = 30L * 24 * 60 * 60 * 1000
    private val VALID = Regex("[a-z][a-z0-9_]{2,19}")
    private val INVITE = Regex("watchlist://davet/([a-z][a-z0-9_]{2,19})/?")

    fun isValid(name: String): Boolean = VALID.matches(name)

    /** Yazılanı izin verilen harflere çevirir: "@Çağrı K" -> "cagri_k". Yarım yazılmış ad da olabilir. */
    fun clean(text: String): String = Normalizer.normalize(text.trimStart().lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFD)
        .map { if (it == ' ' || it == '-' || it == '.') '_' else it }
        .filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
        .joinToString("").take(MAX)

    /** Görünen addan öneri; uygun bir şey çıkmazsa veya ad yerine e-posta varsa boş. */
    fun suggest(displayName: String): String {
        if ('@' in displayName) return ""
        val name = clean(displayName.trim()).replace(Regex("_+"), "_").trimStart { it !in 'a'..'z' }.trimEnd('_')
        return if (name.isEmpty()) "" else name.padEnd(MIN, '1')
    }

    /** Arkadaşların gördüğü ad: e-posta hiçbir durumda yazılmaz, yerine kullanıcı adı geçer. */
    fun displayName(name: String?, username: String): String =
        name.orEmpty().takeIf { '@' !in it }.orEmpty().trim().take(40).trim().ifEmpty { username }

    /** Davet bağlantısındaki ad; biçimi bozuksa null. */
    fun fromInvite(link: String?): String? = link?.let { INVITE.matchEntire(it)?.groupValues?.get(1) }

    /** Ad yeniden değiştirilebilene kadar kalan gün; değiştirilebiliyorsa 0. */
    fun daysUntilChange(changedAt: Long?, now: Long): Int {
        val left = (changedAt ?: return 0) + CHANGE_WAIT_MS - now
        return if (left <= 0) 0 else ((left + DAY_MS - 1) / DAY_MS).toInt()
    }
}

internal const val DAY_MS = 24L * 60 * 60 * 1000
