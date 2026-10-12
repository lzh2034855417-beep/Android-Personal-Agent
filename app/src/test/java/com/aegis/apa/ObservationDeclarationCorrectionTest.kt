package com.aegis.apa

import androidx.lifecycle.SavedStateHandle
import com.aegis.apa.agent.AgentConversationMessage
import com.aegis.apa.agent.MessageRole
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ObservationDeclarationCorrectionTest {
    private fun report()=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),emptyList(),SystemPowerEvidence(
        batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true)),emptyList(),inputSource=DiagnosticInputSource.BUGREPORT)
    private fun finish(session:MainSessionViewModel,offset:Long=0) {
        session.startBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(offset),80,false,elapsedRealtimeMillis=offset*1000))
        session.finishBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(offset+7200),70,false,elapsedRealtimeMillis=(offset+7200)*1000),false)
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
    }
    @Test fun acceptedWindowChargingInvalidatesOnlyCapturedRoughObservation() {
        val session=MainSessionViewModel();finish(session);val s=report();session.completePowerDiagnostic(s)
        val original=session.batteryObservationResult.value!!;val generation=session.beginAnalysis()
        val pending=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,observation=original)
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,pending.request.renderLocal()),pending)
        assertEquals(BatteryObservationValidity.CHARGING_DURING_OBSERVATION,session.batteryObservationResult.value!!.validity)
        assertNull(session.batteryObservationResult.value!!.drainPercentPerHour)
        assertSame(s,session.powerDiagnostic.value)
        assertTrue(session.batteryObservationNotice.value!!.contains("口述"))
    }
    @Test fun nowOrUnknownScopeCannotInvalidateRoughObservation() {
        for(q in listOf("现在正在充电","刚才充过电","这份报告统计期间充过电")) {
            val session=MainSessionViewModel();finish(session);val s=report();session.completePowerDiagnostic(s)
            val before=session.batteryObservationResult.value!!;val generation=session.beginAnalysis()
            val p=session.diagnosisConversation.prepare(s,q,AppLanguage.ZH_CN,observation=before)
            session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"answer"),p)
            assertSame(before,session.batteryObservationResult.value)
        }
    }
    @Test fun staleDeclarationCannotInvalidateAReplacementObservation() {
        val session=MainSessionViewModel();finish(session);val s=report();session.completePowerDiagnostic(s)
        val generation=session.beginAnalysis();val p=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,observation=session.batteryObservationResult.value)
        session.clearBatteryObservation();finish(session,10000)
        val next=session.batteryObservationResult.value!!
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"answer"),p)
        assertSame(next,session.batteryObservationResult.value);assertTrue(next.isUsableEvidence)
    }
    @Test fun cancelledDeclarationAndLaterRetractionCannotRestoreInvalidWindow() {
        val session=MainSessionViewModel();finish(session);val s=report();session.completePowerDiagnostic(s)
        val generation=session.beginAnalysis();val p=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,observation=session.batteryObservationResult.value)
        session.interruptAnalysis();session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"late"),p)
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
        val next=session.beginAnalysis();val charged=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,observation=session.batteryObservationResult.value)
        session.appendAnalysisMessage(next,AgentConversationMessage(MessageRole.ASSISTANT,"charging"),charged)
        val revision=session.beginAnalysis();val retract=session.diagnosisConversation.prepare(s,"刚才记错了，这次观察期间没有充过电",AppLanguage.ZH_CN,observation=session.batteryObservationResult.value)
        session.appendAnalysisMessage(revision,AgentConversationMessage(MessageRole.ASSISTANT,"correction"),retract)
        assertFalse(session.batteryObservationResult.value!!.isUsableEvidence)
    }
    @Test fun invalidationAndDeclarationProvenanceSurviveSavedState() {
        val saved=SavedStateHandle();val session=MainSessionViewModel(saved);finish(session);val s=report();session.completePowerDiagnostic(s)
        val generation=session.beginAnalysis();val p=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,observation=session.batteryObservationResult.value)
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"answer"),p)
        val restored=MainSessionViewModel(saved).batteryObservationResult.value!!
        assertFalse(restored.isUsableEvidence)
        assertTrue(BatteryObservationReportBuilder.build(restored,AppLanguage.ZH_CN).contains("口述"))
    }
    @Test fun activeWindowDeclarationRetainsUserOriginWhenFinished() {
        val session=MainSessionViewModel();val s=report();session.completePowerDiagnostic(s)
        val start=BatteryObservationPoint(Instant.EPOCH,80,false,elapsedRealtimeMillis=0)
        assertTrue(session.startBatteryObservation(start));val generation=session.beginAnalysis()
        val p=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,activeObservation=session.batteryObservationStart.value)
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"answer"),p)
        session.finishBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(7200),70,false,elapsedRealtimeMillis=7200000),false)
        val result=session.batteryObservationResult.value!!
        assertFalse(result.isUsableEvidence)
        assertTrue(BatteryObservationReportBuilder.build(result,AppLanguage.ZH_CN).contains("口述"))
    }
    @Test fun restoredActiveDeclarationIsBoundToItsOriginalCheckpoint() {
        val saved=SavedStateHandle();val session=MainSessionViewModel(saved);val s=report();session.completePowerDiagnostic(s)
        val start=BatteryObservationPoint(Instant.EPOCH,80,false,elapsedRealtimeMillis=0)
        session.startBatteryObservation(start);val generation=session.beginAnalysis()
        val p=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,activeObservation=start)
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"answer"),p)
        val restored=MainSessionViewModel(saved);restored.reconcileBatteryObservation(start.copy(elapsedRealtimeMillis=null),false)
        restored.finishBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(7200),70,false,elapsedRealtimeMillis=null),false)
        val text=BatteryObservationReportBuilder.build(restored.batteryObservationResult.value!!,AppLanguage.ZH_CN)
        assertTrue(text.contains("口述"));assertFalse(text.contains("用户确认期间没有充电"))
    }
    @Test fun acceptedDeclarationStillInvalidatesSameWindowFinishedWhileAnswerWasPending() {
        val session=MainSessionViewModel();val s=report();session.completePowerDiagnostic(s)
        val start=BatteryObservationPoint(Instant.EPOCH,80,false,elapsedRealtimeMillis=0)
        session.startBatteryObservation(start);val generation=session.beginAnalysis()
        val p=session.diagnosisConversation.prepare(s,"这次观察期间充过电",AppLanguage.ZH_CN,activeObservation=start)
        session.finishBatteryObservation(BatteryObservationPoint(Instant.ofEpochSecond(7200),70,false,elapsedRealtimeMillis=7200000),false)
        assertTrue(session.batteryObservationResult.value!!.isUsableEvidence)
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"answer"),p)
        assertFalse(session.batteryObservationResult.value!!.isUsableEvidence)
        assertTrue(session.batteryObservationResult.value!!.userDeclaredCharging)
    }
}
