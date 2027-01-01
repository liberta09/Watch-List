package com.kaan.watchlist.domain.model

import com.google.gson.JsonParser

/** Zorunlu güncelleme kararı. Okunamayan dosya (null) hiçbir şeyi değiştirmez; uygulama onun yüzünden kilitlenmez. */
object UpdateRules {
    private const val CHECK_INTERVAL = 6 * 60 * 60 * 1000L

    /** update.json içindeki minVersionCode; dosya bozuksa, alan yoksa veya tam sayı değilse null. */
    fun minVersionCode(json: String): Int? = runCatching {
        JsonParser.parseString(json).asJsonObject.getAsJsonPrimitive("minVersionCode").takeIf { it.isNumber }?.asBigDecimal?.intValueExact()
    }.getOrNull()

    fun isRequired(current: Boolean, versionCode: Int, minVersionCode: Int?): Boolean =
        if (minVersionCode == null) current else versionCode < minVersionCode

    /** [last]: son başarılı okuma. Cihazın saati geri alındıysa beklenmez. */
    fun isCheckDue(last: Long?, now: Long): Boolean = last == null || now < last || now - last >= CHECK_INTERVAL
}
