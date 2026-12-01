package com.ssalmuk.card.model

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** 이벤트 진행 단계. 순서가 곧 진행 순서. */
enum class Stage(val label: String) {
    INTEREST("관심"),
    APPLIED("응모"),
    ISSUED("발급"),
    SPENDING("실적 진행"),
    ACHIEVED("실적 달성"),
    WAITING("지급 대기"),
    PAID("지급 완료"),
    DONE("유지 종료");

    fun next(): Stage? = entries.getOrNull(ordinal + 1)
    fun prev(): Stage? = entries.getOrNull(ordinal - 1)
}

/** 주의사항이 걸리는 구간. 단계를 넘길 때 해당 구간 주의사항을 확인해야 함. */
enum class CaveatStage(val label: String) { ELIGIBILITY("자격"), APPLY("응모"), ISSUE("발급"), SPEND("실적"), PAYOUT("지급"), KEEP("유지") }

/** 다음 단계로 넘어가기 전에 확인해야 하는 주의사항 구간. */
fun gateFor(target: Stage): List<CaveatStage> = when (target) {
    Stage.APPLIED -> listOf(CaveatStage.ELIGIBILITY, CaveatStage.APPLY)
    Stage.ISSUED -> listOf(CaveatStage.ISSUE)
    Stage.SPENDING -> listOf(CaveatStage.SPEND)
    Stage.WAITING -> listOf(CaveatStage.PAYOUT)
    Stage.PAID -> listOf(CaveatStage.KEEP)
    else -> emptyList()
}

val EVENT_TYPES = listOf("신규발급", "연회비 캐시백", "휴면 이용유도", "제휴처 전용", "경품 응모")
val DEFAULT_ISSUERS = listOf("현대카드", "KB국민카드", "신한카드", "삼성카드", "롯데카드", "하나카드", "우리카드", "NH농협카드", "BC카드", "IBK기업은행")

@Serializable
data class Caveat(
    val id: String,
    val text: String,
    val stage: CaveatStage = CaveatStage.SPEND,
    val highRisk: Boolean = false,
    val quote: String = "",
    val acknowledged: Boolean = false,
)

@Serializable
data class QuizQuestion(
    val question: String,
    val options: List<String>,
    val answer: Int,
    val quote: String = "",
)

@Serializable
data class SpendLog(val date: String, val amount: Long, val memo: String = "")

@Serializable
data class CardEvent(
    val id: String,
    val issuer: String,
    val cardName: String,
    val type: String = "신규발급",
    val channel: String = "",
    val url: String = "",
    val sourceText: String = "",
    val registeredOn: String,
    // 금액
    val reward: Long = 0,
    val target: Long = 0,
    val payMethod: String = "",
    val annualFee: Long = 0,
    val spendLogs: List<SpendLog> = emptyList(),
    // 날짜 (ISO yyyy-MM-dd, 모르면 null)
    val eventStart: String? = null,
    val eventEnd: String? = null,
    val appliedOn: String? = null,
    val issuedOn: String? = null,
    val spendEnd: String? = null,
    val payoutExpected: String? = null,
    val payoutReceivedOn: String? = null,
    val cancelledOn: String? = null,
    /** 원문에 적힌 유지 의무 개월 수 (예: 13개월 내 해지 시 환수 → 13). 0이면 원문에 없음. */
    val keepMonths: Int = 0,
    /** 유지 의무 기산점: true면 지급일 기준, false면 발급일 기준 */
    val keepFromPayout: Boolean = false,
    val stage: Stage = Stage.INTEREST,
    val caveats: List<Caveat> = emptyList(),
    val quiz: List<QuizQuestion> = emptyList(),
    val quizPassedOn: String? = null,
    val memo: String = "",
) {
    val spent: Long get() = spendLogs.sumOf { it.amount }
    val learned: Boolean
        get() = if (quiz.isNotEmpty()) quizPassedOn != null else caveats.all { it.acknowledged }
    val highRisks: List<Caveat> get() = caveats.filter { it.highRisk }
    val active: Boolean get() = cancelledOn == null && stage != Stage.DONE
}

@Serializable
data class IssuerRecord(
    val name: String,
    val lastUsedOn: String? = null,
    val closedOn: String? = null,
)

@Serializable
data class Settings(
    val apiKey: String = "",
    val model: String = "claude-opus-5-5",
    val notifyHour: Int = 9,
    val reentryMonths: Int = 6,
)

@Serializable
data class AppData(
    val events: List<CardEvent> = emptyList(),
    val issuers: List<IssuerRecord> = DEFAULT_ISSUERS.map { IssuerRecord(it) },
    val settings: Settings = Settings(),
    /** 이미 보낸 알림 키 (중복 알림 방지) */
    val notified: List<String> = emptyList(),
)

fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
fun LocalDate.iso(): String = toString()
