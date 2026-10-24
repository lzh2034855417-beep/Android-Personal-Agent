package com.aegis.apa

import com.aegis.apa.agent.AppPowerRanking
import com.aegis.apa.agent.GuidedWireJson
import com.aegis.apa.agent.LocalPowerAnswerBuilder
import com.aegis.apa.agent.PowerAnalysisPreflight
import com.aegis.apa.agent.PowerQuestionIntent
import com.aegis.apa.agent.diagnosis.DiagnosisConversationContext
import com.aegis.apa.agent.diagnosis.DiagnosisEngine
import com.aegis.apa.agent.diagnosis.DiagnosisPayload
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.DiagnosticInputSource
import com.aegis.apa.model.DiagnosticSourceStatus
import com.aegis.apa.tool.*
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit private samples; generic test runs skip, but the batch runner rejects skips. */
class RealOemReportAcceptanceTest {
    @Test fun k60() = verify("k60", "22127RK46C", 962.0, 1006.0, null, "美光 (Micron)", "Samsung")
    @Test fun xiaomi15() = verify("xiaomi15", "24129PN74C", 1426.0, 1426.0, 7_361_185L, "海力士 (SK hynix)", "Micron")
    @Test fun iqoo() = verify("iqoo", "V2425A", 1096.0, 1096.0, 61_137_458L, null, null)

    private fun verify(id: String, model: String, lower: Double, upper: Double,
                       duration: Long?, ram: String?, storage: String?) {
        val runId = System.getenv("APA_OEM_ACCEPTANCE_RUN_ID")
        assumeTrue("Use scripts/oem_acceptance.py for private OEM acceptance", !runId.isNullOrBlank())
        val file = File(requireNotNull(System.getenv("APA_OEM_${id.uppercase()}_REPORT")))
        assertTrue("Missing explicit report: $id", file.isFile)
        val hash = file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        val result = file.inputStream().use { BugReportSectionExtractor.extract(it, "bugreport.zip") }
        assertTrue("$id must import: $result", result is BugReportReadResult.Success)
        result as BugReportReadResult.Success
        assertEquals("Report identity", model, result.verificationHeaderFields["ro.product.model"])
        val snapshot = PowerDiagnosticPipeline.analyze(result.sections, DiagnosticInputSource.BUGREPORT, Instant.EPOCH)
        val window = requireNotNull(snapshot.system.batteryDrainWindow) { "Missing drain window: $id" }
        assertEquals(lower, window.drainMah, 0.0)
        assertEquals(upper, window.drainUpperMah, 0.0)
        assertTrue(window.usesActualDrain)
        if (duration != null) assertEquals(duration, window.durationMillis)
        assertTrue("Missing app consumption", snapshot.apps.any { it.estimatedPowerMah != null })
        assertTrue("Missing UID package mapping", snapshot.apps.any { it.packageNames.isNotEmpty() })
        assertEquals(DiagnosticSourceStatus.AVAILABLE, result.sections.single { it.source == "batterystats" }.status)
        if (id == "iqoo") assertEquals(DiagnosticSourceStatus.TRUNCATED,
            result.sections.single { it.source == "packages" }.status)
        if (id == "xiaomi15") assertEquals(DiagnosticSourceStatus.AVAILABLE,
            result.sections.single { it.source == "packages" }.status)
        val hardware = result.sections.firstOrNull { it.source == "hardware" }?.let {
            DeviceProfileParser.parse(it.output, DeviceProfileAccess.STANDARD).hardwareSupplyInfo
        }
        assertEquals(ram, hardware?.ramVendor)
        assertEquals(storage, hardware?.storageVendor)
        if (hardware != null) assertEquals("UFS 4.0", hardware.storageSpec)
        val questions = listOf(
            "今天耗电快吗" to "Is my battery draining fast?",
            "哪个应用最费电" to "Which app uses the most battery?",
            "后台哪个应用耗电最多" to "Which app uses the most battery in the background?",
            "QQ后台耗电是不是异常" to "Is QQ background battery drain abnormal?",
            "为什么发热" to "Why is my phone hot?",
            "电池是不是锁容了" to "Is my battery capacity artificially limited?",
            "RAM是什么厂商" to "Who is the RAM manufacturer?",
            "能连续看视频多久" to "How long can I watch continuous video?")
        val answers = questions.flatMapIndexed { index, pair -> AppLanguage.entries.map { language ->
            val question = if (language == AppLanguage.EN) pair.second else pair.first
            // Mirror the current attached-report branch in MainActivity. No history or sensor refresh.
            val request = DiagnosisConversationContext().prepare(snapshot, question, language).request
            if (index == 7) {
                assertTrue("A runtime question must not create a user scene declaration", request.declarations.isEmpty())
                assertFalse(request.renderLocal().contains("用户口述场景"))
                assertFalse(request.renderLocal().contains("User-declared scene"))
            }
            val structured = DiagnosisEngine.supportsStructured(request)
            val core = if (structured) request.renderLocal() else LocalPowerAnswerBuilder.build(snapshot, question, language)
            val displayed = core + if (PowerAnalysisPreflight.classify(question) != PowerQuestionIntent.BATTERY_HEALTH)
                "\n\n" + AppPowerRanking.build(snapshot, language) else ""
            assertTrue(displayed.isNotBlank())
            val used = request.claims.flatMap { it.factIds }.toSet()
            assertTrue("Missing referenced facts", used.all { factId -> request.evidence.facts.any { it.id == factId } })
            val facts = request.evidence.facts.filter { it.id in used }.map { fact -> linkedMapOf(
                "id" to fact.id, "metric" to fact.metric.name, "uid" to fact.subject.uid,
                "packages" to fact.subject.packages, "lower" to fact.value?.lower,
                "upper" to fact.value?.upper, "unit" to fact.value?.unit?.name, "windowId" to fact.windowId) }
            linkedMapOf<String, Any?>("id" to "q${index + 1}-${language.name}", "question" to question,
                "language" to language.name, "route" to if (structured) "STRUCTURED_LOCAL" else "LEGACY_LOCAL_FALLBACK",
                "coreResponse" to core, "displayedResponse" to displayed, "review" to "PENDING",
                "responseSha256" to MessageDigest.getInstance("SHA-256").digest(displayed.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) },
                "topics" to request.plan.questions.map { it.topic.name }, "facts" to facts,
                "claims" to request.claims.map { linkedMapOf("topic" to it.topic.name, "text" to it.text,
                    "support" to it.support.name, "factIds" to it.factIds, "requiredCaveatIds" to it.requiredCaveatIds) },
                "payloadAvailable" to (DiagnosisPayload.build(request) != null))
        } }
        val output = File(requireNotNull(System.getenv("APA_OEM_ACCEPTANCE_DIR")))
        check(output.isDirectory)
        File(output, "$id.json").writeText(GuidedWireJson.encode(linkedMapOf(
            "schemaVersion" to 1, "runId" to runId, "sampleId" to id, "sampleSha256" to hash,
            "kind" to "LOCAL", "model" to model, "drainLowerMah" to lower, "drainUpperMah" to upper,
            "windowMillis" to window.durationMillis, "appRows" to snapshot.apps.size,
            "mappedRows" to snapshot.apps.count { it.packageNames.isNotEmpty() },
            "sections" to result.sections.associate { it.source to it.status.name },
            "ramVendor" to hardware?.ramVendor, "storageVendor" to hardware?.storageVendor,
            "answers" to answers)), Charsets.UTF_8)
    }
}
