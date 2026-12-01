package com.ssalmuk.card

import com.ssalmuk.card.domain.ItemKind
import com.ssalmuk.card.domain.KeywordParser
import com.ssalmuk.card.domain.Schedule
import com.ssalmuk.card.model.AppData
import com.ssalmuk.card.model.CardEvent
import com.ssalmuk.card.model.CaveatStage
import com.ssalmuk.card.model.IssuerRecord
import com.ssalmuk.card.model.SpendLog
import com.ssalmuk.card.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScheduleTest {
    private val today = LocalDate.of(2026, 12, 1)
    private fun ev(vararg f: Pair<String, Any?>) = CardEvent(id = "e1", issuer = "신한카드", cardName = "테스트", registeredOn = "2026-11-01", reward = 150_000, target = 300_000)

    @Test fun cancelBlockedUntilPayoutConfirmed() {
        val e = ev().copy(issuedOn = "2026-09-10", payoutExpected = "2026-12-10", stage = Stage.WAITING)
        val p = Schedule.cancelPlan(e, today, 6)
        assertNull(p.safeFrom)
        assertTrue(p.blockers.first().contains("지급 확인 전"))
    }

    @Test fun cancelAfterPayoutWithoutKeepRule() {
        val e = ev().copy(issuedOn = "2026-09-10", payoutReceivedOn = "2026-11-20", stage = Stage.PAID)
        assertEquals(LocalDate.of(2026, 11, 21), Schedule.cancelPlan(e, today, 6).safeFrom)
    }

    @Test fun keepRuleFromIssueDateWins() {
        // 13개월 내 해지 시 환수 (발급일 기준) → 2027-10-10 까지 유지, 2027-10-11부터 해지
        val e = ev().copy(issuedOn = "2026-09-10", payoutReceivedOn = "2026-11-20", keepMonths = 13, stage = Stage.PAID)
        assertEquals(LocalDate.of(2027, 10, 11), Schedule.cancelPlan(e, today, 6).safeFrom)
    }

    @Test fun keepRuleFromPayout() {
        val e = ev().copy(issuedOn = "2026-09-10", payoutReceivedOn = "2026-11-20", keepMonths = 6, keepFromPayout = true, stage = Stage.PAID)
        assertEquals(LocalDate.of(2027, 5, 21), Schedule.cancelPlan(e, today, 6).safeFrom)
    }

    @Test fun dailyPaceRoundsUp() {
        val e = ev().copy(spendEnd = "2026-12-10", spendLogs = listOf(SpendLog("2026-11-20", 100_000)))
        // 남은 200,000원 / 10일(오늘 포함) = 20,000원
        assertEquals(20_000L, Schedule.dailyPace(e, today))
    }

    @Test fun spendDeadlineNotifiesAtD7() {
        val e = ev().copy(spendEnd = "2026-12-08", stage = Stage.SPENDING, issuedOn = "2026-11-10", appliedOn = "2026-11-09")
        val due = Schedule.dueNotifications(AppData(events = listOf(e)), today)
        assertTrue(due.any { it.kind == ItemKind.SPEND_END && it.notifyKey == "spend:e1:7" })
        // 이미 보낸 알림은 다시 안 보냄
        val again = Schedule.dueNotifications(AppData(events = listOf(e), notified = listOf("spend:e1:7")), today)
        assertTrue(again.none { it.kind == ItemKind.SPEND_END })
    }

    @Test fun missingApplyIsFlagged() {
        val e = ev().copy(issuedOn = "2026-12-01", stage = Stage.ISSUED)
        assertTrue(Schedule.agenda(AppData(events = listOf(e)), today).any { it.kind == ItemKind.APPLY_CHECK && it.urgent })
    }

    @Test fun overduePayoutBecomesCheck() {
        val e = ev().copy(payoutExpected = "2026-11-25", stage = Stage.WAITING, issuedOn = "2026-09-01", appliedOn = "2026-09-01")
        val items = Schedule.agenda(AppData(events = listOf(e)), today)
        assertTrue(items.any { it.kind == ItemKind.PAYOUT_CHECK })
    }

    @Test fun reentryUsesLatestOfUseAndClose() {
        val i = IssuerRecord("삼성카드", lastUsedOn = "2026-03-01", closedOn = "2026-05-15")
        assertEquals(LocalDate.of(2026, 11, 15), Schedule.reentryDate(i, 6))
    }

    @Test fun keywordParserFindsCaveats() {
        val text = """
            행사기간 2026년 2월 1일 ~ 2026년 2월 28일
            캐시백 제공시점에 해당카드가 신한SOL페이로 전월 결제가 유지되고 있어야 캐시백 지급됩니다.
            캐시백 지급일 전 카드해지, 교체, 결제취소, 선택약관 동의 해지 시 대상에서 제외됩니다.
            행사 직전 6개월(2025.08.01~2026.01.31)동안 신한카드 탈회 이력 있는 경우 대상에서 제외됩니다.
        """.trimIndent()
        val p = KeywordParser.parse(text)
        assertEquals("신한카드", p.issuer)
        assertEquals("2026-02-01", p.eventStart)
        assertEquals("2026-02-28", p.eventEnd)
        assertTrue(p.caveats.size >= 3)
        assertTrue(p.caveats.any { it.highRisk && it.stage == CaveatStage.KEEP })
    }
}
