package com.ssalmuk.card.data

import android.content.Context
import com.ssalmuk.card.model.AppData
import com.ssalmuk.card.model.CardEvent
import com.ssalmuk.card.model.IssuerRecord
import com.ssalmuk.card.model.Settings
import com.ssalmuk.card.model.Stage
import com.ssalmuk.card.model.iso
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** 앱 데이터 전체를 기기 내부 JSON 파일 하나에 저장. 이벤트 수가 적어서 이걸로 충분. */
class Repository private constructor(private val file: File) {

    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data

    private fun load(): AppData = runCatching {
        if (file.exists()) json.decodeFromString<AppData>(file.readText()) else AppData()
    }.getOrElse {
        // 깨진 파일은 지우지 않고 옆에 보관
        runCatching { file.copyTo(File(file.parentFile, "data-broken-${System.currentTimeMillis()}.json")) }
        AppData()
    }

    @Synchronized
    fun update(block: (AppData) -> AppData) {
        val next = block(_data.value)
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(AppData.serializer(), next))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        _data.value = next
    }

    fun upsertEvent(e: CardEvent) = update { d ->
        val exists = d.events.any { it.id == e.id }
        d.copy(events = if (exists) d.events.map { if (it.id == e.id) e else it } else listOf(e) + d.events)
    }

    fun deleteEvent(id: String) = update { d -> d.copy(events = d.events.filterNot { it.id == id }) }

    fun editEvent(id: String, block: (CardEvent) -> CardEvent) = update { d ->
        d.copy(events = d.events.map { if (it.id == id) block(it) else it })
    }

    /** 카드 해지 기록: 이벤트에 해지일을 남기고 카드사 탈회일(=재참여 기준)도 갱신. */
    fun recordCancel(id: String, date: LocalDate, closedWholeIssuer: Boolean) = update { d ->
        val ev = d.events.find { it.id == id } ?: return@update d
        val events = d.events.map { if (it.id == id) it.copy(cancelledOn = date.iso(), stage = Stage.DONE) else it }
        val issuers = if (closedWholeIssuer) d.issuers.map { if (it.name == ev.issuer) it.copy(closedOn = date.iso()) else it } else d.issuers
        d.copy(events = events, issuers = issuers)
    }

    fun setIssuer(rec: IssuerRecord) = update { d ->
        val has = d.issuers.any { it.name == rec.name }
        d.copy(issuers = if (has) d.issuers.map { if (it.name == rec.name) rec else it } else d.issuers + rec)
    }

    fun setSettings(s: Settings) = update { it.copy(settings = s) }

    fun markNotified(keys: Collection<String>) = update { d ->
        // 오래된 키가 무한히 쌓이지 않게 최근 500개만 유지
        d.copy(notified = (d.notified + keys).distinct().takeLast(500))
    }

    /** 백업 내보내기 (API 키는 빼고) */
    fun exportJson(): String = json.encodeToString(AppData.serializer(), _data.value.copy(settings = _data.value.settings.copy(apiKey = "")))

    fun importJson(text: String) {
        val incoming = json.decodeFromString<AppData>(text)
        update { cur -> incoming.copy(settings = incoming.settings.copy(apiKey = cur.settings.apiKey)) }
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(File(context.applicationContext.filesDir, "data.json")).also { instance = it }
        }
    }
}
