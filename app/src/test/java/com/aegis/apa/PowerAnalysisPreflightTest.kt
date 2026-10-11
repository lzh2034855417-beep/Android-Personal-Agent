package com.aegis.apa

import com.aegis.apa.agent.PowerAnalysisPreflight
import com.aegis.apa.agent.PowerQuestionIntent
import com.aegis.apa.agent.PowerQuestionSignals
import com.aegis.apa.localization.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerAnalysisPreflightTest {
    @Test
    fun swellingQuestionsUseHealthEvidenceWithoutRequiringDrainReports() {
        listOf("电池鼓包了吗", "电池没有鼓包，需要换吗", "How can I tell whether my battery is swollen?", "My battery is not swollen").forEach { question ->
            assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify(question))
            assertNull(PowerAnalysisPreflight.blockingMessage(question, false, false))
        }
        assertEquals(PowerQuestionIntent.OTHER, PowerAnalysisPreflight.classify("My finger is swollen"))
    }

    @Test
    fun classifiesEnglishBatteryQuestionsAndReturnsEnglishPreflightCopy() {
        assertEquals(
            PowerQuestionIntent.BATTERY_HEALTH,
            PowerAnalysisPreflight.classify("Is my battery health bad?")
        )
        assertEquals(
            PowerQuestionIntent.DRAIN_RATE,
            PowerAnalysisPreflight.classify("Is my battery draining too fast?")
        )
        assertEquals(
            PowerQuestionIntent.ATTRIBUTION,
            PowerAnalysisPreflight.classify("Which app is draining my battery in the background?")
        )

        val message = PowerAnalysisPreflight.blockingMessage(
            question = "Is my battery draining too fast?",
            diagnosticAvailable = false,
            diagnosticSelected = false,
            language = AppLanguage.EN
        ).orEmpty()

        assertTrue(message.contains("battery observation"))
        assertTrue(message.contains("30 minutes"))
        assertFalse(message.any { it in '\u4E00'..'\u9FFF' })
    }

    @Test
    fun classifiesRateAttributionAndOrdinaryBatteryQuestionsSeparately() {
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("电池是否该换？"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("电池老化了吗"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("电池健康度怎么样"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("循环次数多少"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("满充容量衰减多少"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("电池容量正常吗"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("电池健康状况怎么样"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("电池损耗程度高吗"))
        assertEquals(PowerQuestionIntent.BATTERY_HEALTH, PowerAnalysisPreflight.classify("这块电池还耐用吗"))
        assertEquals(PowerQuestionIntent.DRAIN_RATE, PowerAnalysisPreflight.classify("今天耗电快吗"))
        assertEquals(PowerQuestionIntent.ATTRIBUTION, PowerAnalysisPreflight.classify("哪个应用在后台耗电"))
        assertEquals(PowerQuestionIntent.ATTRIBUTION, PowerAnalysisPreflight.classify("为什么今天耗电这么快"))
        assertEquals(PowerQuestionIntent.DRAIN_RATE, PowerAnalysisPreflight.classify("电量一小时掉了 5%，正常吗"))
        assertEquals(PowerQuestionIntent.ATTRIBUTION, PowerAnalysisPreflight.classify("哪个软件最费电"))
        assertEquals(PowerQuestionIntent.ATTRIBUTION, PowerAnalysisPreflight.classify("电量损耗是谁造成的"))
        assertEquals(PowerQuestionIntent.OTHER, PowerAnalysisPreflight.classify("电池温度正常吗"))
    }

    @Test
    fun detectionRequiresBatteryContextAndKeepsMixedIntents() {
        assertEquals(PowerQuestionSignals(), PowerAnalysisPreflight.detect("哪个软件占内存最多"))
        assertEquals(PowerQuestionSignals(), PowerAnalysisPreflight.detect("游戏帧率掉了"))
        assertEquals(PowerQuestionSignals(), PowerAnalysisPreflight.detect("为什么电池温度高"))
        assertEquals(PowerQuestionSignals(), PowerAnalysisPreflight.detect("下载速度一小时掉了 5%"))
        assertEquals(
            PowerQuestionSignals(asksDrainRate = true),
            PowerAnalysisPreflight.detect("电池掉得很快")
        )
        assertEquals(
            PowerQuestionSignals(asksDrainRate = true),
            PowerAnalysisPreflight.detect("手机太费电了")
        )
        assertEquals(
            PowerQuestionSignals(asksDrainRate = true, asksAttribution = true),
            PowerAnalysisPreflight.detect("为什么今天耗电这么快")
        )
        assertEquals(
            PowerQuestionSignals(asksAttribution = true),
            PowerAnalysisPreflight.detect("这个应用很耗电吗")
        )
        assertEquals(
            PowerQuestionSignals(asksDrainRate = true, asksAttribution = true),
            PowerAnalysisPreflight.detect("哪个应用导致耗电快")
        )
        assertEquals(
            PowerQuestionSignals(asksDrainRate = true, asksAttribution = true),
            PowerAnalysisPreflight.detect("电量每小时掉 5%，哪个应用造成的")
        )
    }

    @Test
    fun blocksDrainQuestionsUntilARealObservationExists() {
        val message = PowerAnalysisPreflight.blockingMessage(
            question = "今天续航怎么样",
            diagnosticAvailable = false,
            diagnosticSelected = false
        )

        assertTrue(message.orEmpty().contains("开始续航观察"))
        assertTrue(message.orEmpty().contains("至少 30 分钟"))
        assertFalse(message.orEmpty().contains("Scene 报告"))
    }

    @Test
    fun explainsWhenImportedReportWasManuallyExcluded() {
        val message = PowerAnalysisPreflight.blockingMessage(
            question = "谁在后台耗电",
            diagnosticAvailable = true,
            diagnosticSelected = false
        )

        assertTrue(message.orEmpty().contains("已经导入"))
        assertTrue(message.orEmpty().contains("没有附加"))
    }

    @Test
    fun allowsSelectedDiagnosticAndUnrelatedBatteryQuestions() {
        assertNull(PowerAnalysisPreflight.blockingMessage("为什么耗电", true, true, false))
        assertNull(PowerAnalysisPreflight.blockingMessage("电池温度正常吗", false, false, false))
    }

    @Test
    fun validObservationAnswersDrainRateButNotAppAttribution() {
        assertNull(
            PowerAnalysisPreflight.blockingMessage(
                question = "今天耗电快吗",
                diagnosticAvailable = false,
                diagnosticSelected = false,
                observationAvailable = true
            )
        )
        val attribution = PowerAnalysisPreflight.blockingMessage(
            question = "哪个应用在后台耗电",
            diagnosticAvailable = false,
            diagnosticSelected = false,
            observationAvailable = true
        )
        assertTrue(attribution.orEmpty().contains("系统报告"))
    }

    @Test
    fun selectedDiagnosticAllowsModelToExplainEvidenceWithoutObservation() {
        val selected = PowerAnalysisPreflight.blockingMessage(
            question = "今天耗电快吗",
            diagnosticAvailable = true,
            diagnosticSelected = true,
            observationAvailable = false
        )
        val excluded = PowerAnalysisPreflight.blockingMessage(
            question = "今天耗电快吗",
            diagnosticAvailable = true,
            diagnosticSelected = false,
            observationAvailable = false
        )

        assertNull(selected)
        assertTrue(excluded.orEmpty().contains("开始续航观察"))
    }

    @Test
    fun mixedQuestionIsNeverSilentlyReducedToOneAnswer() {
        val message = PowerAnalysisPreflight.blockingMessage(
            question = "为什么今天耗电这么快",
            diagnosticAvailable = true,
            diagnosticSelected = true,
            observationAvailable = true
        )

        assertTrue(message.orEmpty().contains("两个问题"))
        assertTrue(message.orEmpty().contains("掉电速度"))
        assertTrue(message.orEmpty().contains("具体应用"))
    }

    @Test
    fun healthQuestionIsNotBlockedByDrainEvidencePreflight() {
        val message = PowerAnalysisPreflight.blockingMessage(
            question = "电池老化会导致耗电快吗",
            diagnosticAvailable = false,
            diagnosticSelected = false,
            observationAvailable = false
        )

        assertNull(message)
    }
}
