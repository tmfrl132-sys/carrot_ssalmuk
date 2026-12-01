package com.ssalmuk.card.domain

import com.ssalmuk.card.model.Caveat
import com.ssalmuk.card.model.CaveatStage
import com.ssalmuk.card.model.DEFAULT_ISSUERS
import com.ssalmuk.card.model.EVENT_TYPES
import com.ssalmuk.card.model.QuizQuestion
import kotlinx.serialization.Serializable

/** 원문 분석 결과. 사용자가 확인·수정한 뒤 이벤트로 저장. */
@Serializable
data class ParsedEvent(
    val issuer: String = "",
    val cardName: String = "",
    val type: String = "신규발급",
    val channel: String = "",
    val reward: Long? = null,
    val target: Long? = null,
    val payMethod: String = "",
    val annualFee: Long? = null,
    val eventStart: String? = null,
    val eventEnd: String? = null,
    val spendEnd: String? = null,
    val payoutExpected: String? = null,
    val keepMonths: Int? = null,
    val keepFromPayout: Boolean = false,
    val quotes: Map<String, String> = emptyMap(),
    val caveats: List<Caveat> = emptyList(),
    val quiz: List<QuizQuestion> = emptyList(),
    val method: String = "",
)

/** API 키가 없을 때 쓰는 키워드 추출. 금액·날짜는 사용자가 확인해서 채워야 함. */
object KeywordParser {
    private val stageRules = listOf(
        CaveatStage.KEEP to Regex("해지|환수|청구|탈회 시|유지되|유지해"),
        CaveatStage.PAYOUT to Regex("지급|제공 ?일정|캐시백 ?일"),
        CaveatStage.ELIGIBILITY to Regex("직전|이력|최초|신규 회원|탈회 후|대상에서 제외|신용"),
        CaveatStage.APPLY to Regex("응모|동의"),
        CaveatStage.ISSUE to Regex("발급|ARS|가족카드|교체|분실|갱신"),
        CaveatStage.SPEND to Regex("이용|결제|실적|합산|제외"),
    )
    private val risky = Regex("제외|불가|해지|환수|청구|취소|지급되지|동의|유지|이력|영향")
    private val highRisk = Regex("환수|청구|지급되지|리볼빙|카드론|해지|출금")
    private val datePattern = Regex("(20\\d\\d)\\s*[.\\-년]\\s*(\\d{1,2})\\s*[.\\-월]\\s*(\\d{1,2})")
    private val payPattern = Regex("(슈퍼SOL|SOL페이|신한 ?SOL|카카오페이|네이버페이|토스페이|삼성페이|KB ?Pay|페이코|현대카드 ?앱)")
    private val keepPattern = Regex("(\\d{1,2})\\s*개월\\s*(이내|내|이전)[^.]{0,30}(해지|탈회)")

    fun splitSentences(text: String): List<String> = text.replace("\r", "")
        .split(Regex("\n|※|(?<=니다\\.)\\s+|(?<=요\\.)\\s+|(?<=다\\.)\\s+"))
        .map { it.trim().trimStart('-', '•', '·', '*', ' ') }
        .filter { it.length in 8..220 }

    fun parse(text: String): ParsedEvent {
        val seen = HashSet<String>()
        val caveats = splitSentences(text).filter { risky.containsMatchIn(it) && seen.add(it) }.take(18)
            .mapIndexed { i, s ->
                Caveat(
                    id = "k$i", text = s,
                    stage = stageRules.firstOrNull { it.second.containsMatchIn(s) }?.first ?: CaveatStage.SPEND,
                    highRisk = highRisk.containsMatchIn(s), quote = s,
                )
            }
        val dates = datePattern.findAll(text).map { m ->
            "%s-%02d-%02d".format(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }.toList()
        val issuer = DEFAULT_ISSUERS.firstOrNull { text.contains(it.removeSuffix("카드").removeSuffix("은행")) } ?: ""
        val keep = keepPattern.find(text)?.groupValues?.get(1)?.toIntOrNull()
        return ParsedEvent(
            issuer = issuer,
            type = if (text.contains("연회비") && text.contains("캐시백")) "연회비 캐시백" else "신규발급",
            payMethod = payPattern.find(text)?.value ?: "",
            eventStart = dates.getOrNull(0), eventEnd = dates.getOrNull(1),
            keepMonths = keep,
            caveats = caveats,
            method = "키워드 추출 · 금액과 날짜는 원문을 보고 직접 채워",
        )
    }
}

/** 분석 결과 값 정리 (모델 답변을 그대로 믿지 않음) */
fun ParsedEvent.sanitized(): ParsedEvent {
    val iso = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    fun d(s: String?) = s?.takeIf { iso.matches(it) }
    return copy(
        type = type.takeIf { it in EVENT_TYPES } ?: "신규발급",
        reward = reward?.takeIf { it in 0..100_000_000 },
        target = target?.takeIf { it in 0..1_000_000_000 },
        annualFee = annualFee?.takeIf { it in 0..10_000_000 },
        eventStart = d(eventStart), eventEnd = d(eventEnd), spendEnd = d(spendEnd), payoutExpected = d(payoutExpected),
        keepMonths = keepMonths?.takeIf { it in 0..60 },
        caveats = caveats.filter { it.text.isNotBlank() }.take(20).mapIndexed { i, c -> c.copy(id = "c$i", acknowledged = false) },
        quiz = quiz.filter { it.options.size in 2..5 && it.answer in it.options.indices && it.question.isNotBlank() }.take(6),
    )
}
