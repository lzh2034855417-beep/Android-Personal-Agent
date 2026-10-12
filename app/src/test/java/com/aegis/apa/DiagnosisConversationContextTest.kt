package com.aegis.apa

import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosisConversationContextTest {
    private fun sample()=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),listOf(
        AppPowerEvidence(10285,listOf("com.tencent.mm"),listOf("微信"),32.5,backgroundPowerMah=31.7),
        AppPowerEvidence(10292,listOf("com.tencent.mobileqq"),listOf("QQ"),44.0,backgroundPowerMah=24.7)),
        SystemPowerEvidence(batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true,120.0)),emptyList())
    @Test fun committedNamedAppCanResolvePronounWithoutWholePhoneSubstitution() {
        val c=DiagnosisConversationContext();val s=sample()
        val first=c.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN);assertTrue(c.commit(first,s))
        val next=c.prepare(s,"它呢",AppLanguage.ZH_CN)
        assertEquals("它呢",next.request.plan.originalQuestion)
        assertTrue(next.request.renderLocal().contains("32.5 mAh"));assertFalse(next.request.renderLocal().contains("50.0–60.0"))
        val action=c.prepare(s,"要不要关它",AppLanguage.ZH_CN)
        assertTrue(action.request.renderLocal().contains("微信"))
        assertTrue(action.request.renderLocal().contains("不能决定"))
    }
    @Test fun unboundOrAmbiguousPronounDoesNotSelectTopApp() {
        val c=DiagnosisConversationContext();val s=sample()
        assertTrue(c.prepare(s,"它耗电快吗",AppLanguage.ZH_CN).request.renderLocal().contains("指的是"))
        val clones=s.copy(apps=s.apps+s.apps[0].copy(uid=99910285))
        assertTrue(c.commit(c.prepare(clones,"微信耗电快吗",AppLanguage.ZH_CN),clones))
        assertTrue(c.prepare(clones,"要不要关它",AppLanguage.ZH_CN).request.renderLocal().contains("指的是"))
    }
    @Test fun clearAndNewReportInvalidateBindingsAndPendingWork() {
        val c=DiagnosisConversationContext();val s=sample();val pending=c.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN)
        c.clear();assertFalse(c.commit(pending,s))
        c.commit(c.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN),s)
        assertTrue(c.prepare(s.copy(sampledAtInstant=Instant.ofEpochSecond(1)),"它呢",AppLanguage.ZH_CN).request.renderLocal().contains("指的是"))
    }
    @Test fun cancellingPendingQuestionPreservesLastDisplayedObject() {
        val c=DiagnosisConversationContext();val s=sample();c.commit(c.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN),s)
        val cancelled=c.prepare(s,"QQ耗电快吗",AppLanguage.ZH_CN);c.invalidatePending()
        assertFalse(c.commit(cancelled,s))
        assertTrue(c.prepare(s,"它呢",AppLanguage.ZH_CN).request.renderLocal().contains("32.5 mAh"))
    }
    @Test fun latestPreparationWinsAndWrongSnapshotCannotCommit() {
        val c=DiagnosisConversationContext();val s=sample()
        val old=c.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN);val latest=c.prepare(s,"QQ耗电快吗",AppLanguage.ZH_CN)
        assertFalse(c.commit(old,s));assertFalse(c.commit(latest,s.copy()))
        assertTrue(c.commit(latest,s))
        assertTrue(c.prepare(s,"它呢",AppLanguage.ZH_CN).request.renderLocal().contains("44.0 mAh"))
    }
    @Test fun explicitNewObjectAndEnglishPronounUseCorrectScope() {
        val c=DiagnosisConversationContext();val s=sample();c.commit(c.prepare(s,"Is WeChat draining fast?",AppLanguage.EN),s)
        assertTrue(c.prepare(s,"Should I close it?",AppLanguage.EN).request.renderLocal().contains("10285"))
        val next=c.prepare(s,"Is QQ draining fast?",AppLanguage.EN);c.commit(next,s)
        assertTrue(c.prepare(s,"What about it?",AppLanguage.EN).request.renderLocal().contains("44.0 mAh"))
    }
    @Test fun healthSymptomDoesNotLoseConditionalSafetyAnswer() {
        val c=DiagnosisConversationContext()
        assertTrue(c.prepare(sample(),"它鼓包了",AppLanguage.ZH_CN).request.renderLocal().contains("停止充电"))
    }
    @Test fun followupPreservesEveryBindableMetricInBothLanguages() {
        val queries=listOf("微信耗电快吗" to DiagnosisTopic.DRAIN_RATE,"微信续航多久" to DiagnosisTopic.RUNTIME,
            "微信总耗电最多吗" to DiagnosisTopic.TOTAL_CONSUMPTION,"微信后台耗电排行" to DiagnosisTopic.BACKGROUND_CONSUMPTION,
            "微信后台耗电异常吗" to DiagnosisTopic.BACKGROUND_RISK,"要不要关微信" to DiagnosisTopic.ACTION)
        for((question,topic) in queries) for(language in listOf(AppLanguage.ZH_CN,AppLanguage.EN)) {
            val c=DiagnosisConversationContext();val s=sample()
            val first=c.prepare(s,question,language);assertEquals(topic,first.request.plan.questions.single().topic);c.commit(first,s)
            val next=c.prepare(s,if(language==AppLanguage.EN) "What about it?" else "它呢",language)
            assertEquals(topic,next.request.plan.questions.single().topic)
            assertTrue(next.request.renderLocal().contains("10285"))
            c.commit(next,s)
            assertTrue(c.prepare(s,if(language==AppLanguage.EN) "What about it?" else "它呢",language).request.renderLocal().contains("10285"))
        }
    }
    @Test fun prefixedPronounUsesBindingButNewUnknownTargetDoesNot() {
        val c=DiagnosisConversationContext();val s=sample();c.commit(c.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN),s)
        assertTrue(c.prepare(s,"现在它耗电快吗",AppLanguage.ZH_CN).request.renderLocal().contains("32.5 mAh"))
        assertTrue(c.prepare(s,"我想知道它耗电快不快",AppLanguage.ZH_CN).request.renderLocal().contains("32.5 mAh"))
        assertFalse(c.prepare(s,"它比支付宝耗电快吗",AppLanguage.ZH_CN).request.renderLocal().contains("32.5 mAh"))
    }
}
