package com.aegis.apa

import com.aegis.apa.agent.AttachedReportAnswerBuilder
import com.aegis.apa.agent.diagnosis.DiagnosisEngine
import com.aegis.apa.agent.diagnosis.DiagnosisConversationContext
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import com.aegis.apa.tool.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AttachedReportAnswerTest {
    private fun sample(hardware: RawDiagnosticSection? = null) = PowerDiagnosticPipeline.analyze(
        listOfNotNull(hardware), DiagnosticInputSource.BUGREPORT, Instant.EPOCH).copy(apps = listOf(
            AppPowerEvidence(10001, listOf("video"), listOf("Video"), 60.0, backgroundPowerMah = 2.0),
            AppPowerEvidence(10002, listOf("chat"), listOf("Chat"), 40.0, backgroundPowerMah = 31.7)))
    private fun answer(snapshot: PowerDiagnosticSnapshot, question: String, language: AppLanguage) =
        AttachedReportAnswerBuilder.build(snapshot, DiagnosisEngine.prepare(snapshot, question, language))

    @Test fun hardwareAnswersUseOnlyTheAttachedReportAndExplainMissingVendors() {
        for ((question, language) in listOf("RAM是什么厂商" to AppLanguage.ZH_CN,
            "Who is the RAM manufacturer?" to AppLanguage.EN)) {
            val known = sample(RawDiagnosticSection("hardware", DiagnosticSourceStatus.AVAILABLE,
                "DDR_VENDOR_HEX=000000ff"))
            val other = sample(RawDiagnosticSection("hardware", DiagnosticSourceStatus.AVAILABLE,
                "DDR_VENDOR_HEX=00000006"))
            assertTrue(answer(known, question, language).contains("Micron"))
            assertTrue(answer(other, question, language).contains("SK hynix"))
            assertFalse(answer(sample(), question, language).contains("Micron"))
            assertTrue(answer(sample(), question, language).contains(if (language == AppLanguage.EN) "identifiable RAM" else "可识别的 RAM"))
        }
    }

    @Test fun failedHardwareSourcesCannotAuthenticateLeftoverVendorText() {
        val bad = sample(RawDiagnosticSection("hardware", DiagnosticSourceStatus.PARSE_FAILED,
            "DDR_VENDOR_HEX=000000ff"))
        val response = answer(bad, "RAM是什么厂商", AppLanguage.ZH_CN)
        assertFalse(response.contains("Micron"))
        assertTrue(response.contains("可识别的 RAM"))
        assertTrue(response.contains("未成功读取"))
    }

    @Test fun heatAnswersExplainMissingEvidenceAndOneNextStepInBothLanguages() {
        val zh = answer(sample(), "为什么发热", AppLanguage.ZH_CN)
        val en = answer(sample(), "Why is my phone hot?", AppLanguage.EN)
        assertTrue(zh.contains("温度")); assertTrue(zh.contains("充电")); assertTrue(zh.contains("同一"))
        assertTrue(en.contains("temperature")); assertTrue(en.contains("charging")); assertTrue(en.contains("same"))
        assertFalse(zh.contains("Top 5")); assertFalse(en.contains("Top 5"))
    }

    @Test fun englishHeatInstructionsKeepASentenceBoundary() {
        val response = answer(sample(), "Why is my phone hot?", AppLanguage.EN)
        assertTrue(response.contains("fault. Start by recording"))
    }

    @Test fun storageVendorQuestionsDoNotInventAnUnaskedSpaceQuestion() {
        val snapshot = sample(RawDiagnosticSection("hardware", DiagnosticSourceStatus.AVAILABLE,
            "UFS INQUIRY ID = MICRON"))
        for ((question, language) in listOf("存储是什么厂商" to AppLanguage.ZH_CN,
            "What is the storage manufacturer?" to AppLanguage.EN,
            "Which storage manufacturer is used?" to AppLanguage.EN)) {
            val request = DiagnosisEngine.prepare(snapshot, question, language)
            assertEquals(listOf(com.aegis.apa.agent.diagnosis.DiagnosisTopic.HARDWARE), request.plan.questions.map { it.topic })
            assertTrue(AttachedReportAnswerBuilder.build(snapshot, request).contains("Micron"))
        }
    }

    @Test fun explicitStorageSpaceAndVendorQuestionsRetainBothTopics() {
        for (question in listOf("存储是什么厂商，存储空间够用吗", "What is the storage manufacturer, and is storage space low?")) {
            val request = DiagnosisEngine.prepare(sample(), question, AppLanguage.EN)
            assertEquals(setOf(com.aegis.apa.agent.diagnosis.DiagnosisTopic.HARDWARE,
                com.aegis.apa.agent.diagnosis.DiagnosisTopic.STORAGE), request.plan.questions.map { it.topic }.toSet())
            assertEquals(2, request.plan.questions.size)
        }
    }

    @Test fun sameClauseStorageVendorAndQuantityQuestionsRetainBothTopics() {
        for (question in listOf("存储是哪家厂商的还剩多少", "存储厂商是什么容量多大",
            "How much room does storage from which manufacturer have?")) {
            val request = DiagnosisEngine.prepare(sample(), question, AppLanguage.EN)
            assertEquals(question, setOf(com.aegis.apa.agent.diagnosis.DiagnosisTopic.HARDWARE,
                com.aegis.apa.agent.diagnosis.DiagnosisTopic.STORAGE), request.plan.questions.map { it.topic }.toSet())
        }
    }

    @Test fun capacityLimitsAreNotInferredFromSingleCapacityValues() {
        for ((question, language) in listOf("电池是不是锁容了" to AppLanguage.ZH_CN,
            "Is my battery capacity artificially limited?" to AppLanguage.EN)) {
            val snapshot = sample().copy(system = SystemPowerEvidence(
                batteryDrainWindow = BatteryDrainWindowEvidence(7_200_000, 2556.0, 100.0, true)))
            val response = answer(snapshot, question, language)
            assertTrue(response.contains(if (language == AppLanguage.EN) "capacity limit" else "锁容"))
            assertTrue(response.contains(if (language == AppLanguage.EN) "official battery" else "官方电池"))
            assertFalse(response.contains("Top 5"))
            assertFalse(response.contains("2556"))
        }
    }

    @Test fun nonBatteryLimitsDoNotBecomeBatteryHealthQuestions() {
        assertEquals(com.aegis.apa.agent.PowerQuestionIntent.OTHER,
            com.aegis.apa.agent.PowerAnalysisPreflight.classify("Is my CPU artificially limited?"))
    }

    @Test fun unrelatedAndAppScopedQuestionsDoNotAppendTotalRanking() {
        for ((question, language) in listOf("后台哪个应用耗电最多" to AppLanguage.ZH_CN,
            "RAM是什么厂商" to AppLanguage.ZH_CN, "今天耗电快吗" to AppLanguage.ZH_CN,
            "能连续看视频多久" to AppLanguage.ZH_CN, "Why is my phone hot?" to AppLanguage.EN,
            "UID 10002 which app uses the most battery" to AppLanguage.EN)) {
            assertNull(question, AttachedReportAnswerBuilder.ranking(sample(), question, language))
        }
        assertNotNull(AttachedReportAnswerBuilder.ranking(sample(), "哪个应用最费电", AppLanguage.ZH_CN))
        val background = answer(sample(), "后台哪个应用耗电最多", AppLanguage.ZH_CN)
        assertTrue(background.contains("31.7 mAh")); assertFalse(background.contains("60.0 mAh"))
    }

    @Test fun mixedHeatAndDrainQuestionsRetainBothAnswers() {
        val response = answer(sample(), "为什么发热，今天耗电快吗", AppLanguage.ZH_CN)
        assertTrue(response.contains("温度"))
        assertTrue(response.contains("平均耗电速度"))
        assertFalse(response.contains("Top 5"))
    }

    @Test fun incompleteHardwareKeepsOnlyRetainedFieldsAndDisclosesItsScope() {
        val snapshot = sample(RawDiagnosticSection("hardware", DiagnosticSourceStatus.AVAILABLE,
            "DDR_VENDOR_HEX=000000ff", truncated = true))
        val zh = answer(snapshot, "RAM是什么厂商", AppLanguage.ZH_CN)
        val en = answer(snapshot, "Who is the RAM manufacturer?", AppLanguage.EN)
        assertTrue(zh.contains("Micron")); assertTrue(zh.contains("不完整")); assertTrue(zh.contains("所附报告"))
        assertTrue(en.contains("incomplete")); assertTrue(en.contains("attached report"))
    }

    @Test fun pollutedVendorLinesCannotReconstructHardwareAndRootCannotBecomeReportEvidence() {
        val polluted = sample(RawDiagnosticSection("hardware", DiagnosticSourceStatus.AVAILABLE,
            "DDR_VENDOR_HEX=000000\u0000ff"))
        assertFalse(answer(polluted, "RAM是什么厂商", AppLanguage.ZH_CN).contains("Micron"))
        val root = PowerDiagnosticPipeline.analyze(listOf(RawDiagnosticSection("hardware",
            DiagnosticSourceStatus.AVAILABLE, "DDR_VENDOR_HEX=000000ff")), DiagnosticInputSource.ROOT, Instant.EPOCH)
        assertNull(root.reportHardware)
    }

    @Test fun swellingTakesPriorityOverHeatExperimentsAndUnrelatedRankings() {
        val zh = answer(sample(), "电池鼓包了而且发热，哪个应用最费电", AppLanguage.ZH_CN)
        val en = answer(sample(), "My battery is swollen and hot; which app uses the most battery?", AppLanguage.EN)
        assertTrue(zh.contains("停止充电和使用")); assertTrue(en.contains("Stop charging and using"))
        assertFalse(zh.contains("记录一次温度")); assertFalse(en.contains("Start by recording"))
        assertFalse(zh.contains("Top 5")); assertFalse(en.contains("Top 5"))
        val denied = answer(sample(), "没有鼓包但发热", AppLanguage.ZH_CN)
        assertTrue(denied.contains("记录一次温度")); assertFalse(denied.contains("停止充电和使用"))
    }

    @Test fun resolvedPronounsDoNotAppendADeviceRankingAndIndependentTotalQuestionsStillDo() {
        val snapshot = sample().copy(apps = listOf(
            AppPowerEvidence(10001, listOf("com.tencent.mobileqq"), listOf("QQ"), 60.0),
            AppPowerEvidence(10002, listOf("com.tencent.mm"), listOf("WeChat"), 40.0)))
        val context = DiagnosisConversationContext()
        assertTrue(context.commit(context.prepare(snapshot, "Is WeChat draining fast?", AppLanguage.EN), snapshot))
        val request = context.prepare(snapshot, "Is it the app which uses the most battery?", AppLanguage.EN).request
        val response = AttachedReportAnswerBuilder.build(snapshot, request)
        assertTrue(response.contains("10002")); assertFalse(response.contains("Top 5"))
        val combined = answer(snapshot, "Which app uses the most battery, and is WeChat causing background battery drain?", AppLanguage.EN)
        assertTrue(combined.contains("Top 5"))
    }

    @Test fun hardwareLossSurvivesPlainZipNestedAndBootlogExtraction() {
        val report = "DUMP OF SERVICE batterystats:\nStatistics since last charge:\n" +
            "DDR MR Manufacturer ID = 0xff\nUFS INQUIRY ID = MICR\u0000ON\n"
        fun zip(name: String, bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { it.putNextEntry(ZipEntry(name)); it.write(bytes); it.closeEntry() }
        }.toByteArray()
        val zipped = zip("bugreport.txt", report.toByteArray())
        val bootlog = ByteArrayOutputStream().also { output -> ZipOutputStream(output).use {
            it.putNextEntry(ZipEntry("bugreport.txt")); it.write("DUMP OF SERVICE batterystats:\nStatistics since last charge:\n".toByteArray()); it.closeEntry()
            it.putNextEntry(ZipEntry("bootlog.txt")); it.write(report.toByteArray()); it.closeEntry()
        } }.toByteArray()
        for (bytes in listOf(report.toByteArray(), zipped, zip("bugreport-inner.zip", zipped), bootlog)) {
            val imported = BugReportSectionExtractor.extract(bytes.inputStream(), "bugreport.txt") as BugReportReadResult.Success
            val snapshot = PowerDiagnosticPipeline.analyze(imported.sections, DiagnosticInputSource.BUGREPORT, Instant.EPOCH)
            assertEquals(DiagnosticSourceStatus.TRUNCATED, snapshot.reportHardware?.status)
            val response = answer(snapshot, "RAM是什么厂商", AppLanguage.ZH_CN)
            assertTrue(response.contains("Micron")); assertTrue(response.contains("不完整"))
            assertNull(snapshot.reportHardware?.storageVendor)
        }
    }
}
