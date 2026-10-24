package com.aegis.apa

import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosisDeclarationTest {
    @Test fun durationAndMethodQuestionsWithoutPunctuationAreNotSceneOrChargingDeclarations() {
        for(q in listOf("能连续看视频多久", "现在看视频能用几个小时", "打游戏可以玩多长时间", "看视频怎么这么耗电",
            "这次观察期间充过电会影响结果吗", "这次观察期间充过电会怎样", "现在正在充电能不能继续观察",
            "How long can I keep watching videos", "Can I keep gaming", "Should I be charging now",
            "Am I charging during the observation", "How does charging affect the observation")) {
            assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
        }
    }
    @Test fun futurePlansDoNotBecomePresentOrPastObservations() {
        for(q in listOf("我准备现在看视频", "我准备开始看视频", "我准备看视频", "我打算打游戏", "我现在想看视频", "我等会在充电", "下次观察期间充过电再说",
            "I will be watching videos", "I am going to be charging now", "I plan to keep gaming", "Tomorrow I will be charging")) {
            assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
        }
    }
    @Test fun runtimeQuestionNeitherCreatesNorOverwritesAcceptedScene() {
        for((q,lang) in listOf("能连续看视频多久" to AppLanguage.ZH_CN,"How long can I keep watching videos" to AppLanguage.EN)) {
            val s=sample();val fresh=DiagnosisConversationContext()
            val request=fresh.prepare(s,q,lang).request
            assertTrue(q,request.declarations.isEmpty())
            assertTrue(request.plan.continuousUsage || lang==AppLanguage.EN)
            assertFalse(request.renderLocal().contains("用户口述场景"))
            assertTrue(fresh.commit(fresh.prepare(s,"现在正在打游戏",AppLanguage.ZH_CN),s))
            val followup=fresh.prepare(s,q,lang)
            assertEquals(DeclarationValue.GAME,followup.request.declarations.single().value)
            assertTrue(followup.updates.isEmpty())
        }
    }
    @Test fun separateFactualClauseIsPreservedBeforeAProspectiveQuestion() {
        val zh=UserDeclarationParser.parse("现在正在看视频，能连续看视频多久")
        assertEquals(DeclarationValue.VIDEO,zh.single().value)
        assertEquals(DeclarationScope.NOW,zh.single().scope)
        val en=UserDeclarationParser.parse("I am currently watching videos, how long can I keep watching videos")
        assertEquals(DeclarationValue.VIDEO,en.single().value)
        assertEquals(DeclarationScope.NOW,en.single().scope)
    }
    @Test fun elapsedStatementAndUncertainMemoryRemainDeclarations() {
        assertEquals(DeclarationValue.VIDEO,UserDeclarationParser.parse("现在已经看视频几个小时了").single().value)
        assertEquals(DeclarationValue.UNKNOWN,UserDeclarationParser.parse("不记得现在充电多久").single().value)
        assertEquals(DeclarationValue.UNKNOWN,UserDeclarationParser.parse("记不清这次观察期间看视频多久").single().value)
        assertTrue(UserDeclarationParser.parse("现在看视频几个小时了还能够继续看多久").isEmpty())
    }
    @Test fun periodSeparatesRealStatementFromAnEnglishQuestion() {
        for(q in listOf("I am currently watching videos. How long can I keep watching videos",
            "现在正在看视频. 能连续看视频多久")) {
            val declaration=UserDeclarationParser.parse(q).single()
            assertEquals(DeclarationValue.VIDEO,declaration.value)
            assertEquals(DeclarationScope.NOW,declaration.scope)
        }
    }
    @Test fun elapsedPrefixDoesNotTurnARemainingRuntimeQuestionIntoAnAssertion() {
        for(q in listOf("现在已经看视频了还能看几个小时", "能连续看视频", "我现在可以看视频", "看视频能撑一天")) {
            assertTrue(q,UserDeclarationParser.parse(q).isEmpty())
        }
    }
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
