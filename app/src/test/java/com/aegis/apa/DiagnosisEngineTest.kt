package com.aegis.apa

import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.agent.LocalPowerAnswerBuilder
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosisEngineTest {
    private fun sample(apps:List<AppPowerEvidence> = listOf(
        AppPowerEvidence(10001,listOf("com.fixture.video"),listOf("Video"),60.0,backgroundPowerMah=2.0),
        AppPowerEvidence(10002,listOf("com.fixture.chat"),listOf("Chat"),40.0,backgroundPowerMah=31.7))) =
        PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),apps,SystemPowerEvidence(
            batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true,120.0)),emptyList())

    @Test fun multiQuestionKeepsRateBackgroundAndActionSeparate() {
        val request=DiagnosisEngine.prepare(sample(),"今天耗电快不快，后台哪个最费电，要不要处理？",AppLanguage.ZH_CN)
        assertEquals(setOf(DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.BACKGROUND_CONSUMPTION,DiagnosisTopic.ACTION),
            request.plan.questions.map { it.topic }.toSet())
        val answer=request.renderLocal()
        assertTrue(answer.contains("50.0–60.0"))
        assertTrue(answer.contains("31.7 mAh"))
        assertTrue(answer.contains("10002"))
        assertTrue(answer.contains("不等于异常"))
        assertFalse(answer.contains("冻结"))
    }
    @Test fun backgroundRankingAnswersConsumptionEvenWithoutAnomalySuspects() {
        for ((question,language) in listOf("后台哪个应用耗电最多，是不是异常" to AppLanguage.ZH_CN,
            "Which app uses the most battery in the background? Is it abnormal?" to AppLanguage.EN)) {
            val answer=LocalPowerAnswerBuilder.build(sample(),question,language)
            assertTrue(answer.contains("31.7 mAh"))
            assertTrue(answer.contains("10002"))
            assertFalse(answer.contains("60.0 mAh"))
        }
    }
    @Test fun negatedSwellingDoesNotSuppressDrainQuestionAndPositiveSwellingKeepsSafety() {
        val negative=DiagnosisEngine.prepare(sample(),"没有鼓包，就是掉电快",AppLanguage.ZH_CN)
        assertTrue(negative.renderLocal().contains("50.0–60.0"))
        assertFalse(negative.renderLocal().contains("停止充电"))
        val positive=DiagnosisEngine.prepare(sample(),"电池鼓包了，而且掉电快",AppLanguage.ZH_CN)
        assertTrue(positive.renderLocal().contains("停止充电"))
    }
    @Test fun continuousVideoCannotUseMixedFullBatteryProjectionAsRemainingTime() {
        val request=DiagnosisEngine.prepare(sample(),"能连续看视频多久，还有多少续航？",AppLanguage.ZH_CN)
        assertTrue(request.renderLocal().contains("不能"))
        assertTrue(request.renderLocal().contains("连续"))
        assertFalse(request.renderLocal().contains("100.0 小时"))
    }
    @Test fun backgroundRankingKeepsClonesAndExcludesGroupsConflictsAndCountsOnly() {
        val s=sample(listOf(
            AppPowerEvidence(10292,listOf("com.tencent.mobileqq"),listOf("QQ"),44.0,backgroundPowerMah=4.0),
            AppPowerEvidence(99910292,listOf("com.tencent.mobileqq"),listOf("QQ"),27.5,backgroundPowerMah=24.7),
            AppPowerEvidence(1000,listOf("android","com.other"),estimatedPowerMah=100.0,backgroundPowerMah=90.0,sharedUid=true),
            AppPowerEvidence(10003,listOf("com.bad"),estimatedPowerMah=10.0,backgroundPowerMah=99.0),
            AppPowerEvidence(10004,listOf("com.counts"),wakeupCount=100000)))
        val answer=DiagnosisEngine.prepare(s,"后台谁最费电",AppLanguage.ZH_CN).renderLocal()
        assertTrue(answer.contains("99910292"));assertTrue(answer.contains("24.7"))
        assertFalse(answer.contains("28.7 mAh"));assertFalse(answer.contains("90.0 mAh"))
        assertTrue(answer.contains("口径"))
    }
    @Test fun unsupportedResourceDomainDoesNotReceiveBatteryConclusion() {
        val answer=DiagnosisEngine.prepare(sample(),"内存为什么占用这么高",AppLanguage.ZH_CN).renderLocal()
        assertFalse(answer.contains("50.0–60.0"))
        assertTrue(answer.contains("内存"))
    }
    @Test fun everyClaimReferencesCurrentFactsAndRequiresItsLimitations() {
        val r=DiagnosisEngine.prepare(sample(),"今天耗电快吗，哪个最费电",AppLanguage.ZH_CN)
        assertEquals(2,r.claims.size)
        assertTrue(r.claims.all { c->c.factIds.all { id->r.evidence.facts.any { it.id==id } } })
        assertTrue(r.claims.all { it.requiredCaveatIds.isNotEmpty() })
        assertEquals(r.evidence.revision,r.bundleRevision)
    }
    @Test fun combinedTotalAndBackgroundDoNotSuppressEachOther() {
        for(question in listOf("哪个应用最费电，后台谁耗电最多？","Which app uses the most battery, and which has the highest background battery usage?")) {
            val plan=QuestionPlanner.plan(question)
            assertTrue(plan.questions.any { it.topic==DiagnosisTopic.TOTAL_CONSUMPTION })
            assertTrue(plan.questions.any { it.topic==DiagnosisTopic.BACKGROUND_CONSUMPTION })
        }
    }
    @Test fun singleBackgroundQuestionDoesNotInventTotalRankingQuestion() {
        for(question in listOf("后台哪个应用耗电最多？", "Which app uses the most battery in the background?")) {
            assertEquals(listOf(DiagnosisTopic.BACKGROUND_CONSUMPTION), QuestionPlanner.plan(question).questions.map { it.topic })
        }
    }
    @Test fun reportedZeroBackgroundIsNotMissingEvidenceOrProofOfNoActivity() {
        val answer=DiagnosisEngine.prepare(sample(listOf(AppPowerEvidence(10001,listOf("com.fixture"),
            estimatedPowerMah=10.0,backgroundPowerMah=0.0))),"后台谁最费电",AppLanguage.ZH_CN).renderLocal()
        assertTrue(answer.contains("0.0 mAh"))
        assertFalse(answer.contains("暂无"))
        assertTrue(answer.contains("不代表"))
    }
}
