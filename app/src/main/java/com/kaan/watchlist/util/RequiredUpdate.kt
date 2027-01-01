package com.kaan.watchlist.util

import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.domain.model.UpdateRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Bu sürüm artık kullanılamıyor mu? Depodaki update.json'dan okunur; sonuç uygulama açık kaldıkça bellekte durur. */
object RequiredUpdate {
    private val _required = MutableStateFlow(false)
    val required: StateFlow<Boolean> = _required.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy { OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build() }
    private var job: Job? = null
    @Volatile private var lastRead: Long? = null

    /** Uygulama açılınca ve öne gelince ana iş parçacığından çağrılır; bekletmez. */
    fun check() {
        if (job?.isActive == true || !UpdateRules.isCheckDue(lastRead, System.currentTimeMillis())) return
        job = scope.launch {
            val minVersionCode = read()
            if (minVersionCode != null) lastRead = System.currentTimeMillis()
            _required.value = UpdateRules.isRequired(_required.value, BuildConfig.VERSION_CODE, minVersionCode)
        }
    }

    private fun read(): Int? = runCatching {
        client.newCall(Request.Builder().url(BuildConfig.UPDATE_INFO_URL).build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string()?.let(UpdateRules::minVersionCode) else null
        }
    }.getOrNull()
}
