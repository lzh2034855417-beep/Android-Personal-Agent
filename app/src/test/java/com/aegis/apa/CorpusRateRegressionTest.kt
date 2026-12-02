package com.aegis.apa

import com.aegis.apa.agent.AttachedReportAnswerBuilder
import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CorpusRateRegressionTest {
    private fun sample()=PowerDiagnosticSnapshot(Instant.EPOCH,0,
        mapOf("batterystats" to DiagnosticSourceResult("batterystats",DiagnosticSourceStatus.AVAILABLE)),
        emptyList(),SystemPowerEvidence(batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,false,120.0)),emptyList())
    @Test fun boundedChineseRateQuestionsUseTheAvailableWindow() {
        for(question in listOf("平均每小时掉多少？","每小时掉几格？","这个速度正常吗？","今天全天就是掉这么快吗？")) {
            val request=DiagnosisConversationContext().prepare(sample(),question,AppLanguage.ZH_CN).request
            assertEquals(question,listOf(DiagnosisTopic.DRAIN_RATE),request.plan.questions.map { it.topic })
            assertTrue(question,AttachedReportAnswerBuilder.core(request).contains("50.0–60.0"))
        }
    }
    @Test fun explicitFullBatteryQuestionGetsConditionalProjection() {
        val request=DiagnosisConversationContext().prepare(sample(),"满电按这强度能撑多久？",AppLanguage.ZH_CN).request
        assertEquals(listOf(DiagnosisTopic.RUNTIME),request.plan.questions.map { it.topic })
        assertTrue(AttachedReportAnswerBuilder.core(request).contains("83.3–100.0"))
    }
    @Test fun unknownStandbyIsNotAnObservedFactInEitherLanguage() {
        for((question,language) in listOf("满电按这强度能撑多久？" to AppLanguage.ZH_CN,
                "What full-charge runtime does this intensity imply?" to AppLanguage.EN)) {
            val answer=AttachedReportAnswerBuilder.core(DiagnosisConversationContext().prepare(sample(),question,language).request)
            assertFalse(answer.contains("包含待机"));assertFalse(answer.contains("including standby"))
            assertTrue(answer,answer.contains("待机占比未知") || answer.contains("standby share are unknown"))
        }
    }
    @Test fun nonBatterySpeedsDoNotAcquireTheColloquialBatteryRoute() {
        for(question in listOf("网络速度正常吗？","下载每小时掉多少流量？","内存掉这么快正常吗？")) {
            assertFalse(question,QuestionPlanner.plan(question).questions.any { it.topic in setOf(DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.RUNTIME) })
        }
    }
}
