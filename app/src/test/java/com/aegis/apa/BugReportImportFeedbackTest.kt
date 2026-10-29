package com.aegis.apa

import com.aegis.apa.localization.*
import com.aegis.apa.model.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class BugReportImportFeedbackTest {
    private fun sample() = PowerDiagnosticSnapshot(Instant.EPOCH, 0, emptyMap(), emptyList(), SystemPowerEvidence(), emptyList(),
        inputSource = DiagnosticInputSource.BUGREPORT)

    @Test fun completedReadWithoutPowerStatsDoesNotClaimNormalOrUsableDrain() {
        val zh = BugReportImportFeedback.completed(sample(), AppLanguage.ZH_CN)
        val en = BugReportImportFeedback.completed(sample(), AppLanguage.EN)
        assertTrue(zh.contains("没有可用的耗电统计")); assertTrue(en.contains("no usable power statistics"))
        assertFalse(zh.contains("正常")); assertFalse(en.contains("normal"))
    }

    @Test fun missingVendorsDoNotTurnValidPowerDataIntoImportFailure() {
        val snapshot = sample().copy(apps = listOf(AppPowerEvidence(10123, listOf("chat"), estimatedPowerMah = 0.0)))
        val zh = BugReportImportFeedback.completed(snapshot, AppLanguage.ZH_CN)
        val en = BugReportImportFeedback.completed(snapshot, AppLanguage.EN)
        assertTrue(zh.contains("已导入")); assertTrue(zh.contains("厂商字段"))
        assertTrue(en.contains("imported")); assertTrue(en.contains("vendor fields"))
        assertFalse(zh.contains("没有可用的耗电统计")); assertFalse(zh.contains("失败"))
    }

    @Test fun knownRamDoesNotClaimStoragePresentAndTruncationStaysVisible() {
        val snapshot = sample().copy(reportHardware = ReportHardwareEvidence("Micron", null, DiagnosticSourceStatus.TRUNCATED))
        val zh = BugReportImportFeedback.completed(snapshot, AppLanguage.ZH_CN)
        assertTrue(zh.contains("存储厂商字段")); assertFalse(zh.contains("RAM 厂商字段")); assertTrue(zh.contains("不完整"))
    }

    @Test fun failedHardwareSourcesAreNotTreatedAsMissingOrSuccessfulVendorRecognition() {
        val snapshot = sample().copy(reportHardware = ReportHardwareEvidence(null, null, DiagnosticSourceStatus.PARSE_FAILED))
        assertTrue(BugReportImportFeedback.completed(snapshot, AppLanguage.ZH_CN).contains("硬件来源未成功读取"))
    }

    @Test fun progressDoesNotInventPercentAndNegativeBytesAreClamped() {
        val negative = BugReportImportFeedback.reading(-1_048_576, AppLanguage.EN)
        assertTrue(negative.contains("0 MiB")); assertFalse(negative.contains("-")); assertFalse(negative.contains("%"))
        assertTrue(BugReportImportFeedback.reading(1_572_864, AppLanguage.ZH_CN).contains("1 MiB"))
        assertTrue(BugReportImportFeedback.parsing(AppLanguage.EN).contains("Parsing"))
    }

    @Test fun rootCollectionIsNotDescribedAsAReportImport() {
        assertEquals("", BugReportImportFeedback.completed(sample().copy(inputSource = DiagnosticInputSource.ROOT), AppLanguage.EN))
    }
}
