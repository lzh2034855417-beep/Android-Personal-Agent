package com.aegis.apa

import com.aegis.apa.agent.LocalPowerAnswerBuilder
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class LocalPowerAnswerTest {
    @Test fun consumptionWithAnomalyFollowupStillAnswersBothAndMemoryDoesNotRouteToPower() {
        assertEquals(com.aegis.apa.agent.PowerQuestionIntent.OTHER,
            com.aegis.apa.agent.PowerAnalysisPreflight.classify("哪个应用消耗最多内存？"))
        val sample = snapshot(apps = listOf(AppPowerEvidence(10001, listOf("a"), listOf("A"), 44.0)))
        val zh = LocalPowerAnswerBuilder.build(sample, "哪个应用耗电最多，是不是异常？", AppLanguage.ZH_CN)
        val en = LocalPowerAnswerBuilder.build(sample, "Which app uses the most battery, and is it abnormal?", AppLanguage.EN)
        assertTrue(zh.contains("44.0 mAh"))
        assertTrue(zh.contains("不等于异常"))
        assertTrue(en.contains("44.0 mAh"))
        assertTrue(en.contains("does not prove an anomaly"))
    }
    @Test fun highestConsumptionAnswersTheRankingWithoutAccusingTheWinner() {
        val sample = snapshot(apps = listOf(
            AppPowerEvidence(10181, listOf("com.xiaomi.xmsf"), listOf("小米服务框架"), 158.0),
            AppPowerEvidence(10128, listOf("camera"), listOf("相机"), 48.7)))
        val zh = LocalPowerAnswerBuilder.build(sample, "哪个应用最费电", AppLanguage.ZH_CN)
        val en = LocalPowerAnswerBuilder.build(sample, "Which app uses the most battery?", AppLanguage.EN)
        for (answer in listOf(zh, en)) {
            assertTrue(answer.contains("158.0 mAh"))
            assertTrue(answer.contains("10181"))
        }
        assertTrue(zh.contains("小米服务框架"))
        assertTrue(zh.contains("最多"))
        assertTrue(zh.contains("不等于异常"))
        assertTrue(en.contains("highest"))
        assertFalse(zh.contains("冻结"))
    }

    @Test fun rankingKeepsClonesSeparateAndRejectsConflictsAndGroups() {
        val sample = snapshot(apps = listOf(
            AppPowerEvidence(1000, listOf("android", "camera"), estimatedPowerMah = 500.0, sharedUid = true),
            AppPowerEvidence(10181, listOf("bad"), estimatedPowerMah = 5000.0),
            AppPowerEvidence(10292, listOf("com.tencent.mobileqq"), listOf("QQ"), 44.0),
            AppPowerEvidence(99910292, listOf("com.tencent.mobileqq"), listOf("QQ"), 27.5)))
        val answer = LocalPowerAnswerBuilder.build(sample, "谁耗电最多", AppLanguage.ZH_CN)
        assertTrue(answer.contains("QQ (UID 10292)"))
        assertTrue(answer.contains("44.0 mAh"))
        assertTrue(answer.contains("统计口径待核对"))
        assertFalse(answer.contains("71.5"))
    }

    @Test fun tiedConsumptionDoesNotInventOneWinnerAndUnknownIsNotZero() {
        val sample = snapshot(apps = listOf(
            AppPowerEvidence(10001, listOf("a"), listOf("A"), 44.0),
            AppPowerEvidence(10002, listOf("b"), listOf("B"), 44.0)))
        val tied = LocalPowerAnswerBuilder.build(sample, "哪个软件最费电", AppLanguage.ZH_CN)
        assertTrue(tied.contains("并列"))
        assertTrue(tied.contains("UID 10001"))
        assertTrue(tied.contains("UID 10002"))
        val missing = LocalPowerAnswerBuilder.build(snapshot(), "Which app uses the most battery?", AppLanguage.EN)
        assertTrue(missing.contains("No usable"))
    }

    @Test fun swellingQuestionAndDenialAreNotReportedSymptoms() {
        val denial = LocalPowerAnswerBuilder.build(snapshot(), "电池没有鼓包，是否该换电池", AppLanguage.ZH_CN)
        assertFalse(denial.contains("停止充电"))
        val question = LocalPowerAnswerBuilder.build(snapshot(), "How can I tell whether my battery is swollen?", AppLanguage.EN)
        assertFalse(question.contains("You reported"))
        assertTrue(question.contains("If"))
    }
    @Test fun attributionDurationQuestionDoesNotTurnIntoBatteryRuntime() {
        val result = LocalPowerAnswerBuilder.build(snapshot(), "How long has this app been draining my battery in the background?", AppLanguage.EN)
        assertFalse(result.contains("Full-battery extrapolation"))
        assertTrue(result.contains("which app"))
    }
    @Test fun shortRateWindowKeepsItsLimitEvenWhenRuntimeWasNotAsked() {
        val sample = snapshot(BatteryDrainWindowEvidence(3_600_000, 4374.0, 30.0, true))
        assertTrue(LocalPowerAnswerBuilder.build(sample, "今天耗电快吗", AppLanguage.ZH_CN).contains("不足 2 小时"))
        assertTrue(LocalPowerAnswerBuilder.build(sample, "Is my battery drain rate normal?", AppLanguage.EN).contains("under 2 hours"))
    }
    @Test fun reportedSwellingKeepsSafetyActionWithoutClaimingItWasMeasured() {
        val zh = LocalPowerAnswerBuilder.build(snapshot(), "电池鼓包了，是不是该换电池", AppLanguage.ZH_CN)
        val en = LocalPowerAnswerBuilder.build(snapshot(), "My battery is swollen. Should I replace it?", AppLanguage.EN)
        assertTrue(zh.contains("若确有"))
        assertTrue(zh.contains("停止充电"))
        assertTrue(en.contains("If"))
        assertTrue(en.contains("Stop charging"))
    }
    @Test fun cloudAttachmentUsesTheSameAnswerAndDoesNotTrustInvalidWindow() {
        val sample = snapshot()
        val answer = LocalPowerAnswerBuilder.build(sample, "今天耗电快不快", AppLanguage.ZH_CN)
        val attachment = com.aegis.apa.agent.PowerDiagnosticReportBuilder.buildForQuestion(sample, "今天耗电快不快")
        assertTrue(attachment.contains(answer))
        assertTrue(attachment.length <= com.aegis.apa.agent.PowerDiagnosticReportBuilder.MAX_REPORT_CHARS)
        val invalid = snapshot(BatteryDrainWindowEvidence(0, 4374.0, 962.0, true))
        val badAttachment = com.aegis.apa.agent.PowerDiagnosticReportBuilder.buildForQuestion(invalid, "今天耗电快不快")
        assertFalse(badAttachment.contains("平均耗电："))
        assertFalse(badAttachment.contains("Infinity"))
    }
    @Test fun sinceLastChargeIsNotAnExplicitRuntimeRequest() {
        val result = LocalPowerAnswerBuilder.build(snapshot(), "Is the drain rate since last full charge normal?", AppLanguage.EN)
        assertFalse(result.contains("Full-battery extrapolation"))
    }
    private fun snapshot(window: BatteryDrainWindowEvidence? = BatteryDrainWindowEvidence(
        21 * 3_600_000L + 18 * 60_000L + 35_000L, 4374.0, 962.0, true, 1006.0),
        apps: List<AppPowerEvidence> = emptyList(), verdict: LocalPowerVerdict? = null) =
        PowerDiagnosticSnapshot(Instant.EPOCH, 10, emptyMap(), apps, SystemPowerEvidence(batteryDrainWindow = window),
            emptyList(), localVerdict = verdict)

    @Test fun k60RateAnswerPreservesEvidenceAndDoesNotPromoteProjection() {
        val result = LocalPowerAnswerBuilder.build(snapshot(), "今天耗电快不快", AppLanguage.ZH_CN)
        assertTrue(result.contains("45.1–47.2"))
        assertTrue(result.contains("1.0–1.1"))
        assertTrue(result.contains("21小时18分钟35秒"))
        assertTrue(result.contains("不能判断"))
        assertFalse(result.contains("96.9"))
        assertFalse(result.contains("Top 5"))
        assertFalse(result.contains("不快"))
    }
    @Test fun explicitlyAskedRuntimeRemainsAFullBatteryProjection() {
        val result = LocalPowerAnswerBuilder.build(snapshot(), "预计续航多久", AppLanguage.ZH_CN)
        assertTrue(result.contains("92.7–96.9"))
        assertTrue(result.contains("待机"))
        assertTrue(result.contains("不是剩余"))
        val short = snapshot(BatteryDrainWindowEvidence(3_600_000, 4374.0, 30.0, true))
        assertFalse(LocalPowerAnswerBuilder.build(short, "预计续航多久", AppLanguage.ZH_CN).contains("外推约"))
    }
    @Test fun missingOrInvalidWindowCannotBecomeAValidRate() {
        for (window in listOf(null, BatteryDrainWindowEvidence(0, 4374.0, 962.0, true),
            BatteryDrainWindowEvidence(7200000, 0.0, 962.0, true),
            BatteryDrainWindowEvidence(7200000, 4374.0, Double.NaN, true))) {
            val result = LocalPowerAnswerBuilder.build(snapshot(window), "今天耗电快吗", AppLanguage.EN)
            assertFalse(result.contains("mAh/hour"))
            assertTrue(result.contains("valid"))
        }
    }
    @Test fun conflictAndSharedUidCannotBeHiddenByConciseOutput() {
        val app = AppPowerEvidence(1000, listOf("android", "com.fixture"), estimatedPowerMah = 5000.0, sharedUid = true)
        val result = LocalPowerAnswerBuilder.build(snapshot(apps = listOf(app)), "哪个应用最费电", AppLanguage.ZH_CN)
        assertTrue(result.contains("口径"))
        assertTrue(result.contains("不能"))
        assertFalse(result.contains("正常"))
    }
    @Test fun backgroundRiskKeepsUidEvidenceAndDoesNotClaimConfirmedCause() {
        val candidate = RankedPowerCandidate(99910292, listOf("com.tencent.mobileqq"), listOf("QQ"),
            listOf("系统估算后台耗电 24.7 mAh，占该应用总耗电 89.8%"), DiagnosticConfidence.MEDIUM, AdviceLevel.OBSERVE, "待核查")
        val verdict = LocalPowerVerdict(PowerVerdictType.SUFFICIENT, emptyList(), listOf(candidate), null, emptyList())
        val result = LocalPowerAnswerBuilder.build(snapshot(verdict = verdict), "哪个应用后台耗电", AppLanguage.ZH_CN)
        assertTrue(result.contains("99910292"))
        assertTrue(result.contains("24.7"))
        assertTrue(result.contains("待核查"))
        assertFalse(result.contains("正常"))
        assertFalse(result.contains("冻结"))
        val en = LocalPowerAnswerBuilder.build(snapshot(verdict = verdict), "Which app causes background battery drain?", AppLanguage.EN)
        assertTrue(en.contains("24.7 mAh"))
        assertTrue(en.contains("89.8%"))
    }
    @Test fun sharedGroupIsNotAttributedToOnePackageAndHealthDoesNotUseDrain() {
        val candidate = RankedPowerCandidate(1000, listOf("android", "com.fixture"), listOf("系统", "组件"),
            listOf("系统估算后台耗电 20.0 mAh"), DiagnosticConfidence.MEDIUM, AdviceLevel.OBSERVE, "共享组待核查")
        val verdict = LocalPowerVerdict(PowerVerdictType.SUFFICIENT, emptyList(), listOf(candidate), null, emptyList())
        assertTrue(LocalPowerAnswerBuilder.build(snapshot(verdict = verdict), "哪个应用后台耗电", AppLanguage.EN).contains("shared"))
        val health = LocalPowerAnswerBuilder.build(snapshot(), "电池是否该换", AppLanguage.ZH_CN)
        assertFalse(health.contains("mAh"))
        assertTrue(health.contains("容量"))
    }
}
