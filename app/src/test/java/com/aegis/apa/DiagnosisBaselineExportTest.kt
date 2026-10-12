package com.aegis.apa

import com.aegis.apa.agent.GuidedWireJson
import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Public synthetic local capture; never exports a private report or calls a provider. */
class DiagnosisBaselineExportTest {
    @Test fun syntheticLocalPipelineCanBeCapturedWithoutClaimingModelAccuracy() {
        val sample=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),listOf(
            AppPowerEvidence(10001,listOf("com.fixture.video"),listOf("Video"),60.0,backgroundPowerMah=2.0),
            AppPowerEvidence(10285,listOf("com.tencent.mm"),listOf("微信"),32.5,backgroundPowerMah=31.7),
            AppPowerEvidence(99910285,listOf("com.tencent.mm"),listOf("微信"),10.0,backgroundPowerMah=9.0),
            AppPowerEvidence(10292,listOf("com.tencent.mobileqq"),listOf("QQ"),44.0,backgroundPowerMah=24.7)),
            SystemPowerEvidence(batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true,120.0)),emptyList())
        val prompts=listOf(
            "今天耗电快吗" to "Is my battery draining fast?",
            "哪个应用最费电" to "Which app uses the most battery?",
            "后台哪个最费电" to "Which app uses the most battery in the background?",
            "微信耗电快吗" to "Is WeChat draining fast?",
            "UID 99910285 的微信耗电快吗" to "Is WeChat UID 99910285 draining fast?",
            "QQ耗电快吗" to "Is QQ draining fast?",
            "微信耗电快吗，QQ呢" to "Is WeChat draining fast? What about QQ?",
            "哪个应用最费电，要不要关微信" to "Which app uses the most battery? Should I close WeChat?",
            "com.absent.app 耗电快吗" to "Is com.absent.app draining fast?",
            "能连续看视频多久" to "How long can I watch continuous video?",
            "不是微信耗电快，是QQ耗电快" to "Is QQ draining fast?",
            "今天耗电快吗，后台哪个最费电，要不要处理" to "Is my battery draining fast? Which app has the highest background consumption? Should I stop it?")
        val cases=prompts.flatMapIndexed { index,(zh,en)->
            listOf(AppLanguage.ZH_CN to zh,AppLanguage.EN to en).map { (language,question)->
                val request=DiagnosisEngine.prepare(sample,question,language)
                val payload=DiagnosisPayload.build(request)
                assertNotNull(payload);assertTrue(request.renderLocal().isNotBlank())
                val hash=MessageDigest.getInstance("SHA-256").digest(payload!!.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
                linkedMapOf<String,Any?>("id" to "local-${index+1}-${if(language==AppLanguage.EN) "en" else "zh"}",
                    // All questions use one source snapshot: no fake independent groups or holdout claims.
                    "groupId" to "synthetic-subject-fixture-v1","split" to "development","language" to if(language==AppLanguage.EN) "en" else "zh",
                    "question" to question,"evidenceRevision" to request.bundleRevision,"payloadHash" to hash,
                    "rawResponse" to null,"displayedResponse" to request.renderLocal(),"outcome" to "LOCAL",
                    "finalPayload" to payload,"systemPrompt" to DiagnosisPayload.SYSTEM)
            }
        }
        assertEquals(24,cases.size)
        val output=System.getenv("APA_BASELINE_EXPORT")?.takeIf(String::isNotBlank) ?: return
        val revision=System.getenv("APA_BASELINE_COMMIT")?.takeIf(String::isNotBlank) ?: error("APA_BASELINE_COMMIT required for an exported capture")
        File(output).writeText(GuidedWireJson.encode(linkedMapOf("schemaVersion" to 1,"runId" to "local-subject-$revision",
            "kind" to "LOCAL","appVersion" to "0.3.2-dev","commit" to revision,"runDate" to LocalDate.now(ZoneOffset.UTC).toString(),
            "model" to null,"promptVersion" to "diagnosis-contract-v1","synthetic" to true,"cases" to cases)),Charsets.UTF_8)
    }
}
