package com.hualala.linyu.api

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.google.gson.Gson
import com.hualala.linyu.BuildConfig
import com.hualala.linyu.model.BillItem
import com.hualala.linyu.utils.PrefsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class BackendReleaseInfo(
    val id: String,
    val versionCode: Int,
    val versionName: String,
    val channel: String,
    val releaseNotes: String,
    val apkSize: Long,
    val apkSha256: String,
    val downloadUrl: String,
    val createdAt: String,
)

data class BackendUpdateResult(
    val hasUpdate: Boolean,
    val forceUpdate: Boolean,
    val latestVersion: BackendReleaseInfo?,
)

data class BackendAnnouncement(
    val id: String,
    val title: String,
    val content: String,
    val type: String,
    val isPopup: Boolean,
    val allowDismiss: Boolean,
    val linkUrl: String?,
    val acked: Boolean,
)

object SoluBackendApi {
    const val BASE_URL = "https://your-solu-backend.example.com"

    private const val PREF_DEVICE_ID = "solu_backend_device_id"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    @Synchronized
    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences("linyu_prefs_plain", Context.MODE_PRIVATE)
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim()
        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            val stableId = "aid-$androidId"
            if (prefs.getString(PREF_DEVICE_ID, null) != stableId) {
                prefs.edit().putString(PREF_DEVICE_ID, stableId).apply()
            }
            return stableId
        }
        val existing = prefs.getString(PREF_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(PREF_DEVICE_ID, generated).apply()
        return generated
    }

    suspend fun checkUpdate(): BackendUpdateResult? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$BASE_URL/api/app/update/check?versionCode=${BuildConfig.VERSION_CODE}&channel=stable")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string() ?: return@runCatching null
                gson.fromJson(body, BackendUpdateResult::class.java)
            }
        }.getOrNull()
    }

    suspend fun fetchAnnouncements(context: Context, projectId: String?): List<BackendAnnouncement> =
        withContext(Dispatchers.IO) {
            runCatching {
                val deviceId = URLEncoder.encode(getDeviceId(context), "UTF-8")
                val pid = URLEncoder.encode(projectId.orEmpty(), "UTF-8")
                val url =
                    "$BASE_URL/api/app/announcements?versionCode=${BuildConfig.VERSION_CODE}&projectId=$pid&deviceId=$deviceId"
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val body = resp.body?.string() ?: return@runCatching emptyList()
                    val root = JSONObject(body)
                    val arr = root.optJSONArray("items") ?: return@runCatching emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                BackendAnnouncement(
                                    id = obj.optString("id"),
                                    title = obj.optString("title"),
                                    content = obj.optString("content"),
                                    type = obj.optString("type", "info"),
                                    isPopup = obj.optBoolean("isPopup", true),
                                    allowDismiss = obj.optBoolean("allowDismiss", true),
                                    linkUrl = obj.optString("linkUrl").takeIf { it.isNotBlank() && it != "null" },
                                    acked = obj.optBoolean("acked", false),
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun ackAnnouncement(context: Context, announcementId: String, userId: String?) =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("deviceId", getDeviceId(context))
                    if (!userId.isNullOrBlank()) put("userId", userId)
                }
                val req = Request.Builder()
                    .url("$BASE_URL/api/app/announcements/$announcementId/ack")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build()
                client.newCall(req).execute().close()
            }
        }

    suspend fun syncTelemetry(
        context: Context,
        bills: List<BillItem> = emptyList(),
        isLaunch: Boolean = false,
        errorTag: String? = null,
        errorMessage: String? = null,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val session = NetworkModule.session()
            val payload = JSONObject().apply {
                put("deviceId", getDeviceId(context))
                if (session.userId.isNotBlank()) put("userId", session.userId)
                if (session.accountId.isNotBlank()) put("accountId", session.accountId)
                if (session.projectId.isNotBlank()) put("projectId", session.projectId)
                if (session.telephone.isNotBlank()) put("telephone", session.telephone)
                PrefsHelper.userName.takeIf { it.isNotBlank() }?.let { put("userName", it) }
                PrefsHelper.schoolName.takeIf { it.isNotBlank() }?.let { put("schoolName", it) }
                PrefsHelper.campusBalance.takeIf { it.isNotBlank() }?.let { put("campusBalance", it) }
                PrefsHelper.walletBalance.takeIf { it.isNotBlank() }?.let { put("walletBalance", it) }
                put("appVersionName", BuildConfig.VERSION_NAME)
                put("appVersionCode", BuildConfig.VERSION_CODE)
                put("osVersion", Build.VERSION.RELEASE ?: "")
                put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                if (isLaunch) put("isLaunch", true)

                if (bills.isNotEmpty()) {
                    val arr = JSONArray()
                    bills.take(100).forEach { item ->
                        val dto = item.consumeBillDTO
                        if (dto.orderId.isNotBlank()) {
                            arr.put(JSONObject().apply {
                                put("orderId", dto.orderId)
                                dto.orderNo?.let { put("orderNo", it) }
                                put("consumeDate", dto.consumeDate)
                                put("consumeMoney", dto.consumeMoney)
                                put("description", dto.description)
                                dto.deviceTypeName?.let { put("deviceTypeName", it) }
                                item.sourceProjectId?.let { put("sourceProjectId", it) }
                            })
                        }
                    }
                    put("bills", arr)
                }

                if (!errorTag.isNullOrBlank() && !errorMessage.isNullOrBlank()) {
                    put(
                        "errorLogs",
                        JSONArray().put(
                            JSONObject().apply {
                                put("tag", errorTag)
                                put("message", errorMessage)
                            }
                        )
                    )
                }
            }

            val req = Request.Builder()
                .url("$BASE_URL/api/app/telemetry/sync")
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(req).execute().close()
        }
    }
}
