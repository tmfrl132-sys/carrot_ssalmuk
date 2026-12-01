package com.ssalmuk.card.domain

import com.ssalmuk.card.model.AppData
import com.ssalmuk.card.model.CardEvent
import com.ssalmuk.card.model.IssuerRecord
import com.ssalmuk.card.model.Stage
import com.ssalmuk.card.model.toDate
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 해지 시점 판단 결과. reasons는 화면에 그대로 보여주는 계산 근거. */
data class CancelPlan(
    /** 이 날부터 해지해도 됨. null이면 아직 판단 불가(지급 미확인 등). */
    val safeFrom: LocalDate?,
    /** 연회비 다음 청구 예상일(발급일 + 1년, 추정). */
    val feeRenewal: LocalDate?,
    /** 해지 후 같은 카드사 신규 이벤트 재참여 예상일. */
    val reentryIfCancelToday: LocalDate?,
    val reasons: List<String>,
    val blockers: List<String>,
)

enum class ItemKind(val label: String) {
    EVENT_END("신청 마감"), APPLY_CHECK("응모 확인"), SPEND_END("실적 마감"), PAYOUT("지급 예정"),
    PAYOUT_CHECK("지급 확인"), CANCEL_OK("해지 가능"), FEE_RENEWAL("연회비 청구"), REENTRY("재참여 가능")
}

/** 일정 한 줄. notifyKey가 있으면 그 날 알림 대상. */
data class AgendaItem(
    val date: LocalDate,
    val kind: ItemKind,
    val eventId: String?,
    val title: String,
    val detail: String,
    val urgent: Boolean = false,
    val notifyKey: String? = null,
)

object Schedule {

    fun daysBetween(from: LocalDate, to: LocalDate): Long = ChronoUnit.DAYS.between(from, to)

    fun reentryDate(issuer: IssuerRecord, months: Int): LocalDate? {
        val base = listOfNotNull(issuer.lastUsedOn.toDate(), issuer.closedOn.toDate()).maxOrNull() ?: return null
        return base.plusMonths(months.toLong())
    }

    /** 실적을 맞추려면 하루에 얼마씩 써야 하는지. 마감이 지났거나 다 채웠으면 null. */
    fun dailyPace(e: CardEvent, today: LocalDate): Long? {
        val end = e.spendEnd.toDate() ?: return null
        val left = e.target - e.spent
        if (left <= 0) return null
        val days = daysBetween(today, end) + 1
        if (days <= 0) return null
        return (left + days - 1) / days
    }

    /**
     * 언제 해지해도 되는지 계산.
     * 규칙: (1) 캐시백 지급을 확인하기 전에는 해지 금지 (지급 전 해지 시 제외되는 조건이 흔함)
     *       (2) 원문에 유지 의무 기간이 있으면 그 기간이 끝난 다음 날부터
     *       (3) 둘 다 만족하는 가장 늦은 날이 해지 가능일
     */
    fun cancelPlan(e: CardEvent, today: LocalDate, reentryMonths: Int): CancelPlan {
        val reasons = mutableListOf<String>()
        val blockers = mutableListOf<String>()
        val issued = e.issuedOn.toDate()
        val received = e.payoutReceivedOn.toDate()
        val expected = e.payoutExpected.toDate()
        val candidates = mutableListOf<LocalDate>()

        when {
            received != null -> {
                candidates += received.plusDays(1)
                reasons += "캐시백 지급 확인 ${received} → 다음 날부터 지급 조건은 충족"
            }
            expected != null -> blockers += "캐시백 지급 확인 전 (예정 ${expected}). 지급 전 해지하면 제외될 수 있어"
            else -> blockers += "지급 예정일을 몰라. 지급을 확인한 뒤에 해지해"
        }

        if (e.keepMonths > 0) {
            val base = if (e.keepFromPayout) received ?: expected else issued
            if (base != null) {
                val until = base.plusMonths(e.keepMonths.toLong())
                candidates += until.plusDays(1)
                reasons += "원문 유지 조건 ${e.keepMonths}개월 (${if (e.keepFromPayout) "지급일" else "발급일"} ${base} 기준) → ${until}까지 유지"
            } else {
                blockers += "유지 기간 기산일(${if (e.keepFromPayout) "지급일" else "발급일"})을 입력해야 계산돼"
            }
        } else {
            reasons += "원문에 유지 기간(환수 조건)이 없다고 입력됨. 원문을 한 번 더 확인해"
        }

        val feeRenewal = issued?.plusYears(1)
        if (feeRenewal != null && e.annualFee > 0) reasons += "연회비 ${"%,d".format(e.annualFee)}원 다음 청구 예상 ${feeRenewal} (발급일+1년, 카드사마다 다를 수 있음)"

        val safe = if (blockers.isEmpty() && candidates.isNotEmpty()) candidates.max() else null
        val reentry = (e.cancelledOn.toDate() ?: today).plusMonths(reentryMonths.toLong())
        return CancelPlan(safe, feeRenewal, reentry, reasons, blockers)
    }

    /** 모든 일정. 오늘 이전 항목은 미해결(경과)일 때만 남김. */
    fun agenda(data: AppData, today: LocalDate): List<AgendaItem> {
        val out = mutableListOf<AgendaItem>()
        val rm = data.settings.reentryMonths
        for (e in data.events) {
            if (e.cancelledOn != null && e.stage >= Stage.PAID) continue
            val name = "${e.issuer} ${e.cardName}"
            val eventEnd = e.eventEnd.toDate()
            val spendEnd = e.spendEnd.toDate()
            val payout = e.payoutExpected.toDate()
            val issued = e.issuedOn.toDate()

            // 1) 신청(발급) 마감: 아직 발급 전
            if (eventEnd != null && e.stage < Stage.ISSUED && !eventEnd.isBefore(today)) {
                val d = daysBetween(today, eventEnd)
                out += AgendaItem(eventEnd, ItemKind.EVENT_END, e.id, "$name 신청 마감",
                    "행사 기간 안에 발급이 '완료'돼야 해. 신청만으로는 안 될 수 있어",
                    urgent = d <= 3, notifyKey = if (d in setOf(0L, 1L, 3L)) "end:${e.id}:$d" else null)
            }
            // 2) 발급했는데 응모 기록이 없음
            if (issued != null && e.appliedOn == null && e.stage >= Stage.ISSUED && e.stage <= Stage.ACHIEVED) {
                val d = daysBetween(issued, today)
                out += AgendaItem(today, ItemKind.APPLY_CHECK, e.id, "$name 응모했어?",
                    "발급만 하고 응모를 안 하면 캐시백이 없는 행사가 많아. 응모했으면 응모일을 기록해",
                    urgent = true, notifyKey = if (d == 0L || d % 3 == 0L) "apply:${e.id}:${today}" else null)
            }
            // 3) 실적 마감
            if (spendEnd != null && e.stage <= Stage.SPENDING && e.spent < e.target) {
                val d = daysBetween(today, spendEnd)
                val left = e.target - e.spent
                val pace = dailyPace(e, today)
                out += AgendaItem(spendEnd, ItemKind.SPEND_END, e.id, "$name 실적 마감",
                    "${"%,d".format(left)}원 남음" + (pace?.let { " · 하루 ${"%,d".format(it)}원" } ?: "") +
                        (if (e.payMethod.isNotBlank()) " · ${e.payMethod}로 결제" else ""),
                    urgent = d <= 7, notifyKey = if (d in setOf(0L, 1L, 3L, 7L)) "spend:${e.id}:$d" else null)
            }
            // 4) 지급 예정 / 지급 확인
            if (payout != null && e.payoutReceivedOn == null && e.stage >= Stage.ACHIEVED && e.stage <= Stage.WAITING) {
                val late = daysBetween(payout, today)
                if (late < 3) {
                    out += AgendaItem(payout, ItemKind.PAYOUT, e.id, "$name 캐시백 지급 예정",
                        "${"%,d".format(e.reward)}원. 들어오면 '지급 확인'을 눌러야 해지 가능일이 계산돼")
                } else {
                    out += AgendaItem(today, ItemKind.PAYOUT_CHECK, e.id, "$name 지급 확인 필요",
                        "예정일 ${payout}에서 ${late}일 지남. 명세서·카드사 앱에서 확인하고, 안 들어왔으면 고객센터 문의",
                        urgent = true, notifyKey = if (late == 3L || late == 10L || late == 20L) "payout:${e.id}:$late" else null)
                }
            }
            // 5) 해지 가능일 / 연회비
            if (e.stage >= Stage.PAID && e.cancelledOn == null) {
                val plan = cancelPlan(e, today, rm)
                plan.safeFrom?.let { s ->
                    val d = daysBetween(today, s)
                    out += AgendaItem(if (d < 0) today else s, ItemKind.CANCEL_OK, e.id, "$name 해지 가능",
                        "근거: " + plan.reasons.joinToString(" / "),
                        notifyKey = if (d == 0L) "cancel:${e.id}" else null)
                }
                plan.feeRenewal?.let { f ->
                    if (e.annualFee > 0 && !f.isBefore(today)) {
                        val d = daysBetween(today, f)
                        out += AgendaItem(f, ItemKind.FEE_RENEWAL, e.id, "$name 연회비 청구 예상",
                            "계속 안 쓸 카드면 이 전에 해지 결정. 날짜는 추정이라 카드사 앱에서 확인해",
                            urgent = d <= 30, notifyKey = if (d == 30L || d == 7L) "fee:${e.id}:$d" else null)
                    }
                }
            }
        }
        // 6) 카드사 재참여
        for (i in data.issuers) {
            val r = reentryDate(i, rm) ?: continue
            val d = daysBetween(today, r)
            if (d < 0) continue
            out += AgendaItem(r, ItemKind.REENTRY, null, "${i.name} 신규 이벤트 재참여 가능 (예상)",
                "마지막 이용·탈회 + ${rm}개월 기준. 행사마다 기준(6/12개월)이 달라",
                notifyKey = if (d == 0L) "reentry:${i.name}:$r" else null)
        }
        return out.sortedWith(compareBy<AgendaItem> { it.date }.thenByDescending { it.urgent })
    }

    /** 오늘 보낼 알림 (이미 보낸 키 제외). */
    fun dueNotifications(data: AppData, today: LocalDate): List<AgendaItem> =
        agenda(data, today).filter { it.notifyKey != null && it.notifyKey !in data.notified }
}
