package com.aegis.apa

import com.aegis.apa.agent.LocalPowerAnswerBuilder
import com.aegis.apa.agent.PowerDiagnosticReportBuilder
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.DiagnosticInputSource
import com.aegis.apa.tool.BugReportReadResult
import com.aegis.apa.tool.BugReportSectionExtractor
import com.aegis.apa.tool.PowerDiagnosticPipeline
import java.io.File
import java.time.Instant
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Optional local acceptance; the private report is never included in the repository. */
class RealK60OutputAcceptanceTest {
    @Test fun originalK60ReportKeepsItsRangeInBothAnswerPaths() {
        val path = System.getenv("APA_K60_TEST_REPORT")
        assumeTrue("Set APA_K60_TEST_REPORT to run private K60 acceptance", !path.isNullOrBlank())
        val report = File(path!!).inputStream().use {
            BugReportSectionExtractor.extract(it, "bugreport.zip")
        }
        assertTrue(report is BugReportReadResult.Success)
        report as BugReportReadResult.Success
        val snapshot = PowerDiagnosticPipeline.analyze(report.sections, DiagnosticInputSource.BUGREPORT, Instant.EPOCH)
        val window = snapshot.system.batteryDrainWindow!!
        assertEquals(962.0, window.drainMah, 0.0)
        assertEquals(1006.0, window.drainUpperMah, 0.0)
        val evidence = com.aegis.apa.tool.evidence.PowerEvidenceAdapter.from(snapshot)
        assertEquals(com.aegis.apa.model.evidence.NumericEvidence(962.0,1006.0,com.aegis.apa.model.evidence.EvidenceUnit.MAH),
            evidence.facts.single { it.metric==com.aegis.apa.model.evidence.EvidenceMetric.WINDOW_DRAIN }.value)
        for (language in AppLanguage.entries) {
            val answer = LocalPowerAnswerBuilder.build(snapshot,
                if (language == AppLanguage.EN) "Is my battery drain rate normal?" else "今天耗电快不快", language)
            val attachment = PowerDiagnosticReportBuilder.buildForQuestion(snapshot,
                if (language == AppLanguage.EN) "Is my battery drain rate normal?" else "今天耗电快不快", language = language)
            assertTrue(answer.contains("45.1–47.2"))
            assertTrue(answer.contains("1.0–1.1"))
            assertFalse(answer.contains("92.7–96.9"))
            assertTrue(attachment.contains(answer))
            val consumption = LocalPowerAnswerBuilder.build(snapshot,
                if (language == AppLanguage.EN) "Which app uses the most battery?" else "哪个应用最费电", language)
            assertTrue(consumption.contains("158.0 mAh"))
            assertTrue(consumption.contains("10181"))
            assertFalse(consumption.contains("冻结"))
            assertFalse(consumption.contains("freeze", ignoreCase = true))
            val request=com.aegis.apa.agent.diagnosis.DiagnosisEngine.prepare(snapshot,
                if(language==AppLanguage.EN) "Is my battery drain rate normal, and which app uses the most battery in the background?"
                else "今天耗电快吗，后台哪个最费电",language)
            assertNotNull(com.aegis.apa.agent.diagnosis.DiagnosisPayload.build(request))
            assertTrue(request.renderLocal().contains("45.1–47.2"))
            assertTrue(request.renderLocal().contains("31.7 mAh"))
            assertTrue(request.renderLocal().contains("99910285"))
        }
    }
}
