package com.ssalmuk.card.domain

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.ssalmuk.card.model.Caveat
import com.ssalmuk.card.model.CaveatStage
import com.ssalmuk.card.model.EVENT_TYPES
import com.ssalmuk.card.model.QuizQuestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

class ParseFailure(message: String) : Exception(message)

/** 원문 텍스트를 Claude Messages API로 보내 구조화된 조건을 받음. */
object ClaudeParser {

    @Serializable
    private data class Out(
        val issuer: String? = null,
        @SerialName("card_name") val cardName: String? = null,
        val type: String? = null,
        val channel: String? = null,
        val reward: Long? = null,
        val target: Long? = null,
        @SerialName("pay_method") val payMethod: String? = null,
        @SerialName("annual_fee") val annualFee: Long? = null,
        @SerialName("event_start") val eventStart: String? = null,
        @SerialName("event_end") val eventEnd: String? = null,
        @SerialName("spend_end") val spendEnd: String? = null,
        @SerialName("payout_expected") val payoutExpected: String? = null,
        @SerialName("keep_months") val keepMonths: Int? = null,
        @SerialName("keep_from_payout") val keepFromPayout: Boolean? = null,
        val quotes: List<QuoteOut> = emptyList(),
        val caveats: List<CaveatOut> = emptyList(),
        val quiz: List<QuizOut> = emptyList(),
    )
    @Serializable private data class QuoteOut(val field: String, val quote: String)
    @Serializable private data class CaveatOut(val text: String, val stage: String, @SerialName("high_risk") val highRisk: Boolean, val quote: String)
    @Serializable private data class QuizOut(val question: String, val options: List<String>, val answer: Int, val quote: String)

    private val json = Json { ignoreUnknownKeys = true }

    private fun str() = mapOf("anyOf" to listOf(mapOf("type" to "string"), mapOf("type" to "null")))
    private fun int() = mapOf("anyOf" to listOf(mapOf("type" to "integer"), mapOf("type" to "null")))
    private fun obj(props: Map<String, Any>) = mapOf(
        "type" to "object", "properties" to props, "required" to props.keys.toList(), "additionalProperties" to false,
    )

    private val schema: Map<String, Any> = obj(
        linkedMapOf(
            "issuer" to str(), "card_name" to str(),
            "type" to mapOf("type" to "string", "enum" to EVENT_TYPES),
            "channel" to str(), "reward" to int(), "target" to int(), "pay_method" to str(), "annual_fee" to int(),
            "event_start" to str(), "event_end" to str(), "spend_end" to str(), "payout_expected" to str(),
            "keep_months" to int(), "keep_from_payout" to mapOf("type" to "boolean"),
            "quotes" to mapOf("type" to "array", "items" to obj(linkedMapOf("field" to mapOf("type" to "string"), "quote" to mapOf("type" to "string")))),
            "caveats" to mapOf("type" to "array", "items" to obj(linkedMapOf(
                "text" to mapOf("type" to "string"),
                "stage" to mapOf("type" to "string", "enum" to CaveatStage.entries.map { it.name }),
                "high_risk" to mapOf("type" to "boolean"),
                "quote" to mapOf("type" to "string"),
            ))),
            "quiz" to mapOf("type" to "array", "items" to obj(linkedMapOf(
                "question" to mapOf("type" to "string"),
                "options" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "answer" to mapOf("type" to "integer"),
                "quote" to mapOf("type" to "string"),
            ))),
        )
    )

    private fun prompt(text: String, today: LocalDate) = """
        아래는 한국 신용카드 이벤트 페이지의 원문이야. 이 원문만 근거로 이벤트 조건을 정리해.
        원문에 없는 값은 null로 두고 절대 추측하지 마. 오늘은 $today 이고, 연도가 빠진 날짜는 원문 맥락으로만 판단해(불확실하면 null).

        필드 규칙:
        - reward: 받을 수 있는 최대 캐시백(원), target: 캐시백에 필요한 이용금액(원), annual_fee: 대상 카드 연회비(원, 여러 개면 최댓값)
        - pay_method: 실적으로 인정되는 지정 결제수단(예: 신한 SOL페이). 제한 없으면 null
        - spend_end: 실적 마감일. "신청한 달의 다음달 말일"처럼 상대 기준이면 행사 종료일로 신청했다고 보고 계산
        - payout_expected: 지급 예정일(월만 있으면 그 달 1일)
        - keep_months: "N개월 내 해지 시 환수/청구"처럼 유지 의무가 있으면 N, 없으면 null. keep_from_payout: 그 기간이 지급일 기준이면 true, 발급일 기준이면 false
        - quotes: reward, target, pay_method, spend_end, payout_expected, keep_months 근거가 된 원문 문장을 그대로 복사
        - caveats: 캐시백을 못 받거나 돈을 잃을 수 있는 조건을 빠짐없이 6~15개. text는 짧은 한 문장 요약, quote는 원문 그대로.
          stage는 ELIGIBILITY(대상 자격), APPLY(응모·동의), ISSUE(발급 경로·방식), SPEND(실적 인정), PAYOUT(지급 조건), KEEP(유지·해지·환수) 중 하나.
          high_risk는 환수·현금 청구·지급 전 해지 시 제외·리볼빙/카드론 동의·연회비 미환급처럼 직접 금전 손실이 생기는 경우만 true
        - quiz: 가장 놓치기 쉬운 조건으로 객관식 3~5문제. 보기 4개, answer는 정답 인덱스(0부터), 오답은 그럴듯하게, quote는 근거 원문

        원문:
        $text
    """.trimIndent()


    internal fun buildParams(text: String, model: String, today: LocalDate): MessageCreateParams = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .outputConfig(
                OutputConfig.builder()
                    .effort(OutputConfig.Effort.MEDIUM)
                    .format(JsonOutputFormat.builder().schema(JsonOutputFormat.Schema.builder().apply {
                        schema.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) }
                    }.build()).build())
                    .build()
            )
            // 안전 분류기가 거절하면 서버가 다른 모델로 자동 재시도
            .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .addUserMessage(prompt(text.take(80_000), today))
            .build()

    suspend fun parse(text: String, apiKey: String, model: String, today: LocalDate = LocalDate.now()): ParsedEvent =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) throw ParseFailure("설정에서 Claude API 키를 넣어야 해")
            val client = AnthropicOkHttpClient.builder().apiKey(apiKey).build()
            val params = buildParams(text, model, today)
            val response = try {
                client.messages().create(params)
            } catch (e: UnauthorizedException) {
                throw ParseFailure("API 키가 올바르지 않아")
            } catch (e: RateLimitException) {
                throw ParseFailure("요청이 많아. 잠시 뒤 다시 해줘")
            } catch (e: AnthropicServiceException) {
                throw ParseFailure("분석 요청 실패 (${e.statusCode()})")
            } catch (e: Exception) {
                throw ParseFailure("네트워크 오류: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                client.close()
            }
            val stop = response.stopReason().map { it.toString() }.orElse("")
            if (stop == "refusal") throw ParseFailure("Claude가 이 요청을 처리하지 않았어. 키워드 추출로 진행해")
            if (stop == "max_tokens") throw ParseFailure("원문이 너무 길어서 결과가 잘렸어. 유의사항 부분만 붙여넣어줘")
            val body = response.content().mapNotNull { b -> b.text().map { it.text() }.orElse(null) }.joinToString("")
            val out = runCatching { json.decodeFromString<Out>(body) }.getOrElse { throw ParseFailure("결과를 읽지 못했어. 다시 시도해줘") }
            ParsedEvent(
                issuer = out.issuer.orEmpty(), cardName = out.cardName.orEmpty(), type = out.type ?: "신규발급",
                channel = out.channel.orEmpty(), reward = out.reward, target = out.target, payMethod = out.payMethod.orEmpty(),
                annualFee = out.annualFee, eventStart = out.eventStart, eventEnd = out.eventEnd, spendEnd = out.spendEnd,
                payoutExpected = out.payoutExpected, keepMonths = out.keepMonths, keepFromPayout = out.keepFromPayout ?: false,
                quotes = out.quotes.associate { it.field to it.quote },
                caveats = out.caveats.mapIndexed { i, c ->
                    Caveat("c$i", c.text, runCatching { CaveatStage.valueOf(c.stage) }.getOrDefault(CaveatStage.SPEND), c.highRisk, c.quote)
                },
                quiz = out.quiz.map { QuizQuestion(it.question, it.options, it.answer, it.quote) },
                method = "Claude 분석 · 원문 근거와 대조해서 고쳐",
            ).sanitized()
        }
}
