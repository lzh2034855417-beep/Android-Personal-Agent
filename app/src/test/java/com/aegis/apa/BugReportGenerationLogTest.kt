package com.aegis.apa

import com.aegis.apa.tool.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BugReportGenerationLogTest {
    private val log = "dumpstate: Adding main entry (bugreport-demo.txt) from /local/report.tmp to .zip bugreport\n" +
        "dumpstate: Final progress: 12/12 (estimated 12)\n"
    private fun zip(text: String) = ByteArrayOutputStream().also { output -> ZipOutputStream(output).use {
        it.putNextEntry(ZipEntry("bugreport-demo.txt")); it.write(text.toByteArray()); it.closeEntry()
    } }.toByteArray()

    @Test fun textAndZipContainingOnlyGenerationLogsGetAnActionableReason() {
        for (bytes in listOf(log.toByteArray(), zip(log))) {
            val result = BugReportSectionExtractor.extract(bytes.inputStream(), "bugreport.txt") as BugReportReadResult.Rejected
            assertEquals("GENERATION_LOG", result.reason.name)
        }
    }

    @Test fun realTextReportWinsEvenWhenItContainsGenerationLogLines() {
        val body = "DUMP OF SERVICE batterystats:\nEstimated power use (mAh):\n  UID u0a123: 42.0\n"
        for (text in listOf(log + body, body + log)) {
            val result = BugReportSectionExtractor.extract(text.byteInputStream(), "bugreport.txt") as BugReportReadResult.Success
            assertTrue(result.sections.any { it.source == "batterystats" && it.output.contains("42.0") })
        }
    }

    @Test fun arbitraryOrPollutedTextIsNotAuthenticatedAsAGenerationLog() {
        for (text in listOf("This dumpstate report is in a ZIP file.", log.replace("main entry", "main\u0000 entry"))) {
            val result = BugReportSectionExtractor.extract(text.byteInputStream(), "bugreport.txt") as BugReportReadResult.Rejected
            assertEquals(BugReportRejectReason.EMPTY, result.reason)
        }
    }

    @Test fun logRecognitionDoesNotBypassReadLimitsOrCancellation() {
        assertEquals(BugReportReadResult.Cancelled, BugReportSectionExtractor.extract(log.byteInputStream(), "bugreport.txt", isCancelled = { true }))
        val result = BugReportSectionExtractor.extract(log.byteInputStream(), "bugreport.txt", BugReportReadLimits(maxEntryBytes = 12))
        assertEquals(BugReportReadResult.Rejected(BugReportRejectReason.ENTRY_TOO_LARGE), result)
    }
}
