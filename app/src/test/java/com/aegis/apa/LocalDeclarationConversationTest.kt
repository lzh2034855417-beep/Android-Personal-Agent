package com.aegis.apa

import com.aegis.apa.agent.MessageRole
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class LocalDeclarationConversationTest {
    private fun session()=MainSessionViewModel().apply { conversationLoading.value=false }
    private fun finish(session: MainSessionViewModel, offset: Long = 0) {
        session.startBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(offset),80,false,elapsedRealtimeMillis=offset*1000))
        session.finishBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(offset+7200),70,false,elapsedRealtimeMillis=(offset+7200)*1000),false)
    }
    private fun report()=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),emptyList(),SystemPowerEvidence(),emptyList())

    @Test fun explicitObservationChargingWorksWithoutAReport() {
        val session=session();finish(session)
        assertTrue(session.handleLocalDeclaration("这次观察期间充过电","none"))
        assertNull(session.powerDiagnostic.value)
        assertFalse(session.batteryObservationResult.value!!.isUsableEvidence)
        assertTrue(session.batteryObservationResult.value!!.userDeclaredCharging)
        assertNull(session.batteryObservationResult.value!!.drainPercentPerHour)
        assertEquals(MessageRole.USER,session.messages.value.first().role)
        assertEquals("LOCAL · USER DECLARATION",session.messages.value.last().source)
        assertTrue(session.messages.value.last().content.contains("口述"))
    }
    @Test fun nowUnknownAndReportScopesDoNotInvalidateMeasurement() {
        for(question in listOf("现在正在充电","刚才充过电","这份报告统计期间充过电")) {
            val session=session();finish(session)
            assertTrue(question,session.handleLocalDeclaration(question,"none"))
            assertTrue(question,session.batteryObservationResult.value!!.isUsableEvidence)
        }
    }
    @Test fun questionsPlansAndHypothesesRemainUnhandled() {
        val session=session();finish(session)
        for(question in listOf("现在充电吗？","如果观察期间充过电会怎样","明天我准备打游戏","今天谁最费电"))
            assertFalse(question,session.handleLocalDeclaration(question,"none"))
        assertTrue(session.messages.value.isEmpty())
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
    }
    @Test fun correctedSceneReplacesPriorDeclarationWithoutClaimingMeasurement() {
        val session=session()
        assertTrue(session.handleLocalDeclaration("现在我在打游戏","none"))
        assertTrue(session.handleLocalDeclaration("更正，现在我在看视频","none"))
        val text=session.messages.value.last().content
        assertTrue(text.contains("视频"));assertFalse(text.contains("游戏"))
        assertTrue(text.contains("不是场景实测"))
    }
    @Test fun retractionDoesNotRestoreAnInvalidObservation() {
        val session=session();finish(session)
        assertTrue(session.handleLocalDeclaration("这次观察期间充过电","none"))
        assertTrue(session.handleLocalDeclaration("更正，这次观察期间没有充过电","none"))
        assertTrue(session.handleLocalDeclaration("撤回这次观察期间充过电的说法","none"))
        assertFalse(session.batteryObservationResult.value!!.isUsableEvidence)
    }
    @Test fun replacementObservationDropsOldWindowDeclarations() {
        val session=session();finish(session)
        assertTrue(session.handleLocalDeclaration("这次观察期间充过电","none"))
        session.clearBatteryObservation();finish(session,10000)
        assertTrue(session.handleLocalDeclaration("现在我在看视频","none"))
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
        assertFalse(session.messages.value.last().content.contains("不能作为未充电样本"))
    }
    @Test fun clearAndReportReplacementDiscardLocalDeclarations() {
        val session=session()
        assertTrue(session.handleLocalDeclaration("现在正在充电","none"))
        session.clearConversation()
        assertTrue(session.handleLocalDeclaration("现在我在看视频","none"))
        assertFalse(session.messages.value.last().content.contains("充过电／在充电"))
        session.completePowerDiagnostic(report())
        session.agent.includePowerDiagnosticReport.value=false
        assertTrue(session.handleLocalDeclaration("现在我在打游戏","none"))
        assertFalse(session.messages.value.last().content.contains("视频"))
    }
    @Test fun attachedReportCannotEnterTheLocalDeclarationRoute() {
        val session=session();session.completePowerDiagnostic(report())
        assertFalse(session.handleLocalDeclaration("这次观察期间充过电","report"))
        assertTrue(session.messages.value.isEmpty())
    }
    @Test fun englishLocalDeclarationsRemainExplicitlyUserReported() {
        val session=session();session.setLanguage(AppLanguage.EN)
        assertTrue(session.handleLocalDeclaration("I am currently watching video","none"))
        assertTrue(session.messages.value.last().content.contains("User-declared scene"))
        assertTrue(session.messages.value.last().content.contains("not a measured scenario"))
    }

    @Test fun loadingAndRunningAnalysisPreventLocalPublication() {
        val loading=MainSessionViewModel()
        assertFalse(loading.handleLocalDeclaration("现在正在充电","none"))
        val running=session();running.beginAnalysis()
        assertFalse(running.handleLocalDeclaration("现在正在充电","none"))
        assertTrue(running.messages.value.isEmpty())
    }
    @Test fun cancelledPendingDoesNotReplaceAcceptedSceneOrInvalidateObservation() {
        val session=session();finish(session)
        assertTrue(session.handleLocalDeclaration("现在我在打游戏","none"))
        val generation=session.beginAnalysis()
        val pending=session.diagnosisConversation.prepareLocal("这次观察期间充过电，现在我在看视频",AppLanguage.ZH_CN,
            observation=session.batteryObservationResult.value)!!
        session.interruptAnalysis()
        session.appendAnalysisMessage(generation,com.aegis.apa.agent.AgentConversationMessage(MessageRole.ASSISTANT,"late"),localDeclaration=pending)
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
        assertTrue(session.handleLocalDeclaration("现在正在充电","none"))
        assertTrue(session.messages.value.last().content.contains("游戏"))
        assertFalse(session.messages.value.last().content.contains("视频"))
    }
    @Test fun pendingObservationCannotInvalidateAReplacementWindow() {
        val session=session();finish(session)
        val generation=session.beginAnalysis()
        val pending=session.diagnosisConversation.prepareLocal("这次观察期间充过电",AppLanguage.ZH_CN,
            observation=session.batteryObservationResult.value)!!
        session.clearBatteryObservation();finish(session,10000)
        session.appendAnalysisMessage(generation,com.aegis.apa.agent.AgentConversationMessage(MessageRole.ASSISTANT,"late"),localDeclaration=pending)
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
        assertTrue(session.messages.value.isEmpty())
    }
    @Test fun newlyAttachedReportRejectsLocalPendingEvenAfterDeselection() {
        val session=session();val generation=session.beginAnalysis()
        val pending=session.diagnosisConversation.prepareLocal("现在我在打游戏",AppLanguage.ZH_CN)!!
        session.completePowerDiagnostic(report());session.agent.includePowerDiagnosticReport.value=false
        session.appendAnalysisMessage(generation,com.aegis.apa.agent.AgentConversationMessage(MessageRole.ASSISTANT,"late"),localDeclaration=pending)
        assertTrue(session.messages.value.isEmpty())
    }
    @Test fun aCapturedActiveObservationMayFinishBeforeDeclarationCommit() {
        val session=session()
        val start=BatteryObservationPoint(Instant.EPOCH,80,false,elapsedRealtimeMillis=0)
        session.startBatteryObservation(start);val generation=session.beginAnalysis()
        val pending=session.diagnosisConversation.prepareLocal("这次观察期间充过电",AppLanguage.ZH_CN,activeObservation=start)!!
        session.finishBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(7200),70,false,elapsedRealtimeMillis=7200000),false)
        session.appendAnalysisMessage(generation,com.aegis.apa.agent.AgentConversationMessage(MessageRole.ASSISTANT,pending.content),localDeclaration=pending)
        assertFalse(session.batteryObservationResult.value!!.isUsableEvidence)
        assertTrue(session.batteryObservationResult.value!!.userDeclaredCharging)
    }
}
