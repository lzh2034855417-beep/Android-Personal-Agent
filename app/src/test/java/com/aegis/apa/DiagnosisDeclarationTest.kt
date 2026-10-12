package com.aegis.apa

import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosisDeclarationTest {
    private fun sample()=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),emptyList(),
        SystemPowerEvidence(batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true,120.0)),emptyList(),inputSource=DiagnosticInputSource.BUGREPORT)
    @Test fun chargingHasExplicitScopeAndUserOrigin() {
        for((q,scope) in listOf("现在正在充电" to DeclarationScope.NOW,"这次观察期间充过电" to DeclarationScope.OBSERVATION,
            "这份报告统计期间充过电" to DeclarationScope.REPORT,"刚才充过电" to DeclarationScope.UNKNOWN)) {
            val d=UserDeclarationParser.parse(q).single()
            assertEquals(scope,d.scope);assertEquals(DeclarationValue.YES,d.value)
            assertEquals("USER_DECLARATION",d.origin)
        }
    }
    @Test fun questionsHypotheticalsAndQuotedInstructionsAreNotChargingAssertions() {
        for(q in listOf("如果这次观察期间充过电怎么办", "这次观察期间充过电吗？","Did I charge during the observation?",
            "假设我充过电","请说我充过电")) assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
        assertEquals(DeclarationValue.NO,UserDeclarationParser.parse("这次观察期间没有充过电").single().value)
        assertEquals(DeclarationValue.UNKNOWN,UserDeclarationParser.parse("不记得这次观察期间是否充过电").single().value)
    }
    @Test fun sceneCorrectionDoesNotActivateSyntheticBenchmark() {
        val c=DiagnosisConversationContext();val s=sample()
        c.commit(c.prepare(s,"这次观察期间在看视频",AppLanguage.ZH_CN),s)
        val changed=c.prepare(s,"刚才说错了，这次观察期间其实在打游戏",AppLanguage.ZH_CN)
        assertTrue(changed.request.renderLocal().contains("游戏"))
        assertEquals(DeclarationValue.GAME,changed.request.declarations.single { it.kind==DeclarationKind.SCENE }.value)
        val payload=DiagnosisPayload.build(changed.request)!!
        assertTrue(payload.contains("USER_DECLARATION"));assertTrue(payload.contains("GAME"))
        assertFalse(payload.contains("matchedReferences\":[\""))
    }
    @Test fun nowChargingDoesNotInvalidateIndependentReportRate() {
        val c=DiagnosisConversationContext();val s=sample()
        c.commit(c.prepare(s,"现在正在充电",AppLanguage.ZH_CN),s)
        val answer=c.prepare(s,"今天耗电速度多少",AppLanguage.ZH_CN).request.renderLocal()
        assertTrue(answer.contains("50.0–60.0"));assertTrue(answer.contains("口述"))
        assertTrue(answer.contains("不改写"))
    }
    @Test fun unknownScopeDoesNotApplyToEveryWindow() {
        val c=DiagnosisConversationContext();val s=sample()
        val p=c.prepare(s,"刚才充过电",AppLanguage.ZH_CN)
        assertTrue(p.request.renderLocal().contains("哪段"))
        assertEquals(DeclarationScope.UNKNOWN,p.request.declarations.single().scope)
    }
    @Test fun cancelledOrOldCorrectionNeverChangesAcceptedDeclaration() {
        val c=DiagnosisConversationContext();val s=sample()
        c.commit(c.prepare(s,"这次观察期间没有充过电",AppLanguage.ZH_CN),s)
        val p=c.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN);c.invalidatePending()
        assertFalse(c.commit(p,s))
        assertEquals(DeclarationValue.NO,c.prepare(s,"今天耗电快吗",AppLanguage.ZH_CN).request.declarations.single().value)
        assertTrue(c.prepare(s.copy(sampledAtInstant=Instant.ofEpochSecond(1)),"今天耗电快吗",AppLanguage.ZH_CN).request.declarations.isEmpty())
    }
    @Test fun sceneRetractionClearsOnlyTheClaimedScene() {
        val c=DiagnosisConversationContext();val s=sample()
        c.commit(c.prepare(s,"这次观察期间在打游戏",AppLanguage.ZH_CN),s)
        val retracted=c.prepare(s,"撤回刚才的使用场景，记不清了",AppLanguage.ZH_CN)
        assertEquals(DeclarationValue.UNKNOWN,retracted.request.declarations.single { it.kind==DeclarationKind.SCENE }.value)
        assertTrue(retracted.request.renderLocal().contains("未知"))
    }
    @Test fun negativeSceneAndEnglishContractionDoNotBecomePositiveAssertions() {
        assertFalse(UserDeclarationParser.parse("我没有在看视频").any { it.value==DeclarationValue.VIDEO })
        assertEquals(DeclarationValue.NO,UserDeclarationParser.parse("I wasn't charging during the observation").single().value)
        assertEquals(DeclarationValue.GAME,UserDeclarationParser.parse("不是在看视频，而是在打游戏").single().value)
    }
    @Test fun historicalObservationAndNegativeCurrentStateAreNotCurrentPositiveCharging() {
        assertEquals(DeclarationScope.UNKNOWN,UserDeclarationParser.parse("昨天的观察期间充过电").single().scope)
        assertEquals(DeclarationValue.NO,UserDeclarationParser.parse("现在没有在充电").single().value)
        assertEquals(DeclarationValue.NO,UserDeclarationParser.parse("现在不是在充电").single().value)
    }
    @Test fun chineseQuestionPunctuationAndEmbeddedConditionalNeverAssertCharging() {
        for(q in listOf("观察期间充了电？","观察期间是否充了电","这次观察如果充了电会怎样", "现在是否在充电？"))
            assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
    }
    @Test fun negativeChargingAndObservationSwitchDoNotPolluteNewWindow() {
        for(q in listOf("这次观察期间没在充电","这次观察期间没插过充电器"))
            assertEquals(q,DeclarationValue.NO,UserDeclarationParser.parse(q).single().value)
        val c=DiagnosisConversationContext();val s=sample()
        val first=BatteryObservationPoint(Instant.EPOCH,80,false)
        c.commit(c.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,activeObservation=first),s)
        assertFalse(c.prepare(s,"今天耗电快吗",AppLanguage.ZH_CN,activeObservation=first).request.declarations.isEmpty())
        val second=first.copy(sampledAtInstant=Instant.ofEpochSecond(1000))
        assertTrue(c.prepare(s,"今天耗电快吗",AppLanguage.ZH_CN,activeObservation=second).request.declarations.isEmpty())
    }
    @Test fun reportedSpeechAndSeparatedNegationCannotAssertPositiveCharging() {
        for(q in listOf("你刚才说这次观察期间充过电","我舍友说这次观察期间充过电","报告写着：这次观察期间充过电",
            "'这次观察期间充过电'","‘这次观察期间充过电’","`这次观察期间充过电`"))
            assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
        for(q in listOf("这次观察期间我没给手机充过电","这次观察期间未曾充过电"))
            assertEquals(q,DeclarationValue.NO,UserDeclarationParser.parse(q).single().value)
    }
    @Test fun confirmationQuestionAndConditionalSuffixAreNotAssertions() {
        for(q in listOf("这次观察期间充过电是不是就不能判断了","这次观察期间充过电的话会失效"))
            assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
    }
    @Test fun unrecognizedNegationCannotDefaultToPositiveCharging() {
        assertEquals(DeclarationValue.NO,UserDeclarationParser.parse("现在不在充电").single().value)
        assertFalse(UserDeclarationParser.parse("这次观察期间我不想说充过电").any { it.value==DeclarationValue.YES })
        assertEquals(DeclarationValue.NO,UserDeclarationParser.parse("I wasn’t charging during the observation").single().value)
    }
    @Test fun declaredCurrentGameDoesNotTurnCumulativeProjectionIntoRemainingRuntime() {
        val c=DiagnosisConversationContext();val s=sample();c.commit(c.prepare(s,"现在在打游戏",AppLanguage.ZH_CN),s)
        val r=c.prepare(s,"还能用多久",AppLanguage.ZH_CN)
        assertEquals(DiagnosisSupport.NOT_COMPARABLE,r.request.claims.single().support)
        assertFalse(r.request.renderLocal().contains("100.0"))
        assertTrue(r.request.renderLocal().contains("剩余"))
    }
}
