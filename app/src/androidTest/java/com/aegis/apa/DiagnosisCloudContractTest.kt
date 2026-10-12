package com.aegis.apa

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aegis.apa.agent.*
import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.model.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** Synthetic transport only. Exercises real Android JSON; never calls a service or reads a key. */
@RunWith(AndroidJUnit4::class)
class DiagnosisCloudContractTest {
    private fun snapshot()=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),emptyList(),
        SystemPowerEvidence(batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true)),emptyList())
    private fun key(provider:String)=StoredApiKey(provider,"SYNTHETIC_NOT_A_REAL_KEY",Long.MAX_VALUE)
    private fun reply(prompt:JSONObject):String {
        val claims=prompt.getJSONArray("claims")
        val sections=JSONArray()
        for(i in 0 until claims.length()) {
            val c=claims.getJSONObject(i)
            sections.put(JSONObject().put("questionId",c.getString("questionId")).put("claimId",c.getString("claimId"))
                .put("factIds",c.getJSONArray("factIds")).put("requiredCaveatIds",c.getJSONArray("requiredCaveatIds"))
                .put("noteIds",JSONArray()))
        }
        return JSONObject().put("schemaVersion",1).put("requestId",prompt.getString("requestId"))
            .put("bundleRevision",prompt.getString("bundleRevision")).put("sections",sections).toString()
    }
    @Test fun bothProtocolsRenderTheSameCoreFactsWithNoOldHistoryOrOriginalReport() {
        for(provider in listOf("DeepSeek","Anthropic · Claude")) {
            val result=CloudLlmProvider.analyze(null,"今天耗电快吗","Level 0",null,null,
                powerDiagnosticReport="ORIGINAL_REPORT_MUST_NOT_BE_SENT",
                conversationHistory=listOf(AgentConversationMessage(MessageRole.ASSISTANT,"OLD_EVIDENCE",cloudProvider=provider,
                    cloudAdviceScope=CloudAdviceScope.LEVEL_0)),credentials=key(provider),diagnosticSnapshot=snapshot(),
                transport={config,_,body,_->
                    assertFalse(body.contains("ORIGINAL_REPORT_MUST_NOT_BE_SENT"));assertFalse(body.contains("OLD_EVIDENCE"))
                    assertFalse(body.contains("SYNTHETIC_NOT_A_REAL_KEY"))
                    val request=JSONObject(body)
                    val messages=request.getJSONArray("messages")
                    val prompt=JSONObject(messages.getJSONObject(messages.length()-1).getString("content"))
                    val answer=reply(prompt)
                    if(config.protocol=="anthropic") JSONObject().put("content",JSONArray().put(JSONObject().put("type","text").put("text",answer))).toString()
                    else JSONObject().put("choices",JSONArray().put(JSONObject().put("message",JSONObject().put("content",answer)))).toString()
                })
            assertTrue(result.summary.contains("50.0"));assertFalse(result.summary.contains("确定正常"))
        }
    }
    @Test fun hallucinatedResponseFallsBackAndCancellationStillWins() {
        val fallback=CloudLlmProvider.analyze(null,"今天耗电快吗","Level 0",null,null,"attached",emptyList(),key("DeepSeek"),
            diagnosticSnapshot=snapshot(),transport={_,_,_,_->"""{"choices":[{"message":{"content":"确定正常，健康度99%"}}]}"""})
        assertTrue(fallback.summary.contains("50.0"));assertFalse(fallback.summary.contains("99%"))
        assertTrue(fallback.source.contains("本地回退"))
        val cancellation=CloudRequestCancellation()
        val failure=runCatching {
            CloudLlmProvider.analyze(null,"今天耗电快吗","Level 0",null,null,"attached",emptyList(),key("DeepSeek"),
                cancellation=cancellation,diagnosticSnapshot=snapshot(),transport={_,_,_,_->cancellation.cancel();"{}"})
        }.exceptionOrNull()
        assertTrue(failure is java.util.concurrent.CancellationException)
    }
    @Test fun strictAndroidDecoderRejectsDuplicateKeysMarkdownAndInvalidReferences() {
        val request=DiagnosisEngine.prepare(snapshot(),"今天耗电快吗",com.aegis.apa.localization.AppLanguage.ZH_CN)
        val valid=reply(JSONObject(DiagnosisPayload.build(request)!!))
        assertTrue(DiagnosisAnswerValidator.validate(valid,request) is DiagnosisAnswerResult.Accepted)
        for(raw in listOf("```json\n$valid\n```",valid.replace("\"schemaVersion\":1","\"schemaVersion\":1,\"schemaVersion\":1"),
            valid.replace(request.bundleRevision,"other"),valid.dropLast(1))) {
            assertTrue(DiagnosisAnswerValidator.validate(raw,request) is DiagnosisAnswerResult.Rejected)
        }
    }
}
