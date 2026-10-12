package com.aegis.apa

import androidx.lifecycle.SavedStateHandle
import com.aegis.apa.agent.AgentConversationMessage
import com.aegis.apa.agent.MessageRole
import com.aegis.apa.model.BatteryObservationPoint
import com.aegis.apa.tool.HardwareSupplyInfo
import com.aegis.apa.tool.HardwareSupplySource
import com.aegis.apa.localization.AppLanguage
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class MainSessionViewModelTest {
    @Test fun clearingConversationRejectsLateAnswerGeneration() {
        val session=MainSessionViewModel()
        val generation=session.beginAnalysis()
        session.clearConversation()
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"late answer"))
        assertTrue(session.messages.value.isEmpty())
    }
    @Test fun replacedReportRejectsLateDiagnosticPublicationAtSessionBoundary() {
        val session=MainSessionViewModel()
        val old=com.aegis.apa.model.PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),emptyList(),
            com.aegis.apa.model.SystemPowerEvidence(),emptyList())
        session.completePowerDiagnostic(old)
        val generation=session.beginAnalysis()
        val pending=session.diagnosisConversation.prepare(old,"今天耗电快吗",AppLanguage.ZH_CN)
        session.completePowerDiagnostic(old.copy(sampledAtInstant=Instant.ofEpochSecond(1)))
        session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"old report answer"),pending)
        assertTrue(session.messages.value.isEmpty())
    }
    @Test fun mutatedEvidenceAndInvalidatedTokenNeverPublishStaleAnswer() {
        for(mutate in listOf(true,false)) {
            val session=MainSessionViewModel()
            val apps=mutableListOf(com.aegis.apa.model.AppPowerEvidence(10285,listOf("com.tencent.mm"),listOf("微信"),32.5))
            val s=com.aegis.apa.model.PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),apps,com.aegis.apa.model.SystemPowerEvidence(),emptyList())
            session.completePowerDiagnostic(s);val generation=session.beginAnalysis()
            val pending=session.diagnosisConversation.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN)
            if(mutate) apps[0]=apps[0].copy(estimatedPowerMah=99.0) else session.diagnosisConversation.invalidatePending()
            session.appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,"old answer"),pending)
            assertTrue(session.messages.value.isEmpty())
        }
    }
    @Test fun everyConversationMutationQueuesItsCurrentSnapshotIncludingClear() {
        val session = MainSessionViewModel()
        val snapshots = mutableListOf<List<AgentConversationMessage>>()
        session.messages.onChanged = { snapshots += it }
        session.messages.value = listOf(AgentConversationMessage(MessageRole.USER, "question"))
        val generation = session.beginAnalysis()
        session.appendAnalysisMessage(generation, AgentConversationMessage(MessageRole.ASSISTANT, "answer"))
        session.messages.value = emptyList()
        assertEquals(listOf(1, 2, 0), snapshots.map { it.size })
    }
    @Test fun englishBatteryObservationNoticesAndInterruptionStayEnglish() {
        val session = MainSessionViewModel()
        session.setLanguage(AppLanguage.EN)
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")

        assertFalse(session.startBatteryObservation(
            BatteryObservationPoint(startedAt, 80, charging = true)
        ))
        assertEquals("Unplug the charger before starting a battery observation.", session.batteryObservationNotice.value)

        assertTrue(session.startBatteryObservation(
            BatteryObservationPoint(startedAt, 80, charging = false)
        ))
        assertEquals("Observation started. Keep the phone unplugged and use it normally for at least 30 minutes.", session.batteryObservationNotice.value)

        assertFalse(session.startBatteryObservation(
            BatteryObservationPoint(startedAt.plusSeconds(60), 79, charging = false)
        ))
        assertEquals("A battery observation is already running.", session.batteryObservationNotice.value)

        session.beginAnalysis(online = true)
        session.interruptAnalysis()
        assertEquals(
            "This analysis is shown as interrupted. The online request may still be processing; retrying sends another request.",
            session.messages.value.last().content
        )
    }

    @Test fun englishRestoredObservationExplainsContinuityAndCharging() {
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        val clean = MainSessionViewModel().apply { setLanguage(AppLanguage.EN) }
        clean.reconcileBatteryObservation(BatteryObservationPoint(startedAt, 80, charging = false))
        assertEquals(
            "The observation start was restored. When finishing, confirm whether the phone was charged; the result will be marked as a user-confirmed rough measurement.",
            clean.batteryObservationNotice.value
        )

        val contaminated = MainSessionViewModel().apply { setLanguage(AppLanguage.EN) }
        contaminated.reconcileBatteryObservation(
            BatteryObservationPoint(startedAt, 80, charging = false),
            chargingWasObserved = true
        )
        assertEquals(
            "The observation start was restored, but power was connected during it, so this measurement is invalid.",
            contaminated.batteryObservationNotice.value
        )
    }

    @Test fun switchingLanguageClearsAStaleTransientObservationNotice() {
        val session = MainSessionViewModel()
        session.startBatteryObservation(
            BatteryObservationPoint(Instant.parse("2026-09-14T00:00:00Z"), 80, charging = true)
        )
        assertNotNull(session.batteryObservationNotice.value)

        session.setLanguage(AppLanguage.EN)

        assertNull(session.batteryObservationNotice.value)
    }
    @Test fun activeBatteryObservationDoesNotRestoreWithoutDiskCheckpoint() {
        val handle = SavedStateHandle()
        val firstSession = MainSessionViewModel(handle)
        val start = BatteryObservationPoint(
            Instant.parse("2026-09-14T00:00:00Z"),
            80,
            charging = false,
            elapsedRealtimeMillis = 50_000
        )
        firstSession.startBatteryObservation(start)

        val restoredSession = MainSessionViewModel(handle)

        restoredSession.reconcileBatteryObservation(null)

        assertNull(restoredSession.batteryObservationStart.value)
    }

    @Test fun restoredActiveObservationUsesUserConfirmedRoughResult() {
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        val restoredSession = MainSessionViewModel()
        restoredSession.reconcileBatteryObservation(
            BatteryObservationPoint(startedAt, 80, charging = false),
            chargingWasObserved = false
        )

        restoredSession.finishBatteryObservation(
            BatteryObservationPoint(startedAt.plusSeconds(3600), 77, charging = false),
            userReportedCharging = false
        )

        assertEquals(
            com.aegis.apa.model.BatteryObservationValidity.VALID,
            restoredSession.batteryObservationResult.value?.validity
        )
        assertEquals(
            com.aegis.apa.model.BatteryObservationQuality.ROUGH,
            restoredSession.batteryObservationResult.value?.measurementQuality
        )
        assertTrue(restoredSession.batteryObservationResult.value?.isUsableEvidence == true)
    }

    @Test fun completedBatteryObservationRestoresFromSavedState() {
        val handle = SavedStateHandle()
        val firstSession = MainSessionViewModel(handle)
        val start = Instant.parse("2026-09-14T00:00:00Z")
        firstSession.startBatteryObservation(
            BatteryObservationPoint(start, 80, charging = false, elapsedRealtimeMillis = 1_000)
        )
        firstSession.finishBatteryObservation(
            BatteryObservationPoint(
                start.plusSeconds(2 * 60 * 60),
                74,
                charging = false,
                elapsedRealtimeMillis = 3_601_000
            ),
            userReportedCharging = false
        )

        val restored = MainSessionViewModel(handle).batteryObservationResult.value

        assertTrue(restored?.isUsableEvidence == true)
        assertEquals(3.0, restored?.drainPercentPerHour!!, 0.001)
    }

    @Test fun batteryObservationRejectsChargingStartAndKeepsNoActiveSession() {
        val session = MainSessionViewModel()

        session.startBatteryObservation(
            BatteryObservationPoint(Instant.parse("2026-09-14T00:00:00Z"), 80, charging = true)
        )

        assertNull(session.batteryObservationStart.value)
        assertTrue(session.batteryObservationNotice.value.orEmpty().contains("拔掉充电器"))
    }

    @Test fun batteryObservationFinishesIntoUsableLocalEvidence() {
        val session = MainSessionViewModel()
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        session.startBatteryObservation(BatteryObservationPoint(startedAt, 80, charging = false))

        session.finishBatteryObservation(
            BatteryObservationPoint(startedAt.plusSeconds(2 * 60 * 60), 74, charging = false),
            userReportedCharging = false
        )

        assertNull(session.batteryObservationStart.value)
        assertTrue(session.batteryObservationResult.value?.isUsableEvidence == true)
        assertEquals(3.0, session.batteryObservationResult.value?.drainPercentPerHour!!, 0.001)
    }

    @Test fun endingTooEarlyKeepsTheOriginalObservationRunning() {
        val session = MainSessionViewModel()
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        val start = BatteryObservationPoint(startedAt, 80, charging = false)
        session.startBatteryObservation(start)

        session.finishBatteryObservation(
            BatteryObservationPoint(startedAt.plusSeconds(10 * 60), 79, charging = false),
            userReportedCharging = false
        )

        assertEquals(start, session.batteryObservationStart.value)
        assertNull(session.batteryObservationResult.value)
        assertTrue(session.batteryObservationNotice.value.orEmpty().contains("不足 30 分钟"))
    }

    @Test fun duplicateStartDoesNotMoveTheOriginalBaseline() {
        val session = MainSessionViewModel()
        val first = BatteryObservationPoint(Instant.parse("2026-09-14T00:00:00Z"), 80, charging = false)
        val second = BatteryObservationPoint(Instant.parse("2026-09-14T00:01:00Z"), 79, charging = false)
        session.startBatteryObservation(first)

        session.startBatteryObservation(second)

        assertEquals(first, session.batteryObservationStart.value)
        assertTrue(session.batteryObservationNotice.value.orEmpty().contains("已经在进行中"))
    }

    @Test fun chargingEventContaminatesAndEndsObservation() {
        val session = MainSessionViewModel()
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        session.startBatteryObservation(BatteryObservationPoint(startedAt, 80, charging = false))
        session.markBatteryObservationChargingObserved()

        session.finishBatteryObservation(
            BatteryObservationPoint(startedAt.plusSeconds(3600), 77, charging = false),
            userReportedCharging = false
        )

        assertNull(session.batteryObservationStart.value)
        assertEquals(
            com.aegis.apa.model.BatteryObservationValidity.CHARGING_DURING_OBSERVATION,
            session.batteryObservationResult.value?.validity
        )
    }

    @Test fun userReportedChargingInvalidatesObservationEvenWithoutReceiverEvent() {
        val session = MainSessionViewModel()
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        session.startBatteryObservation(BatteryObservationPoint(startedAt, 80, charging = false))

        session.finishBatteryObservation(
            BatteryObservationPoint(
                startedAt.plusSeconds(3600),
                levelPercent = null,
                charging = false,
                powerStateKnown = false
            ),
            userReportedCharging = true
        )

        assertEquals(
            com.aegis.apa.model.BatteryObservationValidity.CHARGING_DURING_OBSERVATION,
            session.batteryObservationResult.value?.validity
        )
        assertFalse(session.batteryObservationResult.value?.isUsableEvidence ?: true)
    }

    @Test fun diskCheckpointRestoreUsesWallClockAndRoughQuality() {
        val session = MainSessionViewModel()
        val startedAt = Instant.parse("2026-09-14T00:00:00Z")
        session.reconcileBatteryObservation(
            BatteryObservationPoint(
                sampledAtInstant = startedAt,
                levelPercent = 80,
                charging = false,
                elapsedRealtimeMillis = 5_000
            ),
            chargingWasObserved = false
        )

        session.finishBatteryObservation(
            BatteryObservationPoint(
                sampledAtInstant = startedAt.plusSeconds(2 * 60 * 60),
                levelPercent = 74,
                charging = false,
                elapsedRealtimeMillis = 60_000
            ),
            userReportedCharging = false
        )

        val result = session.batteryObservationResult.value
        assertEquals(2 * 60 * 60 * 1000L, result?.durationMillis)
        assertEquals(com.aegis.apa.model.BatteryObservationQuality.ROUGH, result?.measurementQuality)
    }

    @Test fun repeatedReconciliationCannotReplaceCurrentCheckpointButMergesChargingEvidence() {
        val session = MainSessionViewModel()
        val first = BatteryObservationPoint(Instant.parse("2026-09-14T00:00:00Z"), 80, charging = false)
        val different = BatteryObservationPoint(Instant.parse("2026-09-14T01:00:00Z"), 70, charging = false)
        session.reconcileBatteryObservation(first)

        session.reconcileBatteryObservation(different, chargingWasObserved = true)
        assertEquals(first, session.batteryObservationStart.value)

        session.reconcileBatteryObservation(first, chargingWasObserved = true)
        session.finishBatteryObservation(
            BatteryObservationPoint(first.sampledAtInstant.plusSeconds(3600), 77, charging = false),
            userReportedCharging = false
        )
        assertEquals(
            com.aegis.apa.model.BatteryObservationValidity.CHARGING_DURING_OBSERVATION,
            session.batteryObservationResult.value?.validity
        )
    }

    @Test fun onlineInterruptionExplainsThatRetryIsANewRequest() {
        val session = MainSessionViewModel()
        session.beginAnalysis(online = true)
        session.interruptAnalysis()
        val notice = session.messages.value.single()
        assertTrue(notice.content.contains("在线请求可能仍在处理"))
        assertTrue(notice.content.contains("重试会再次发送"))
        assertNull(notice.cloudProvider)
    }

    @Test fun interruptedAnalysisKeepsConversationAndAllowsRetry() {
        val session = MainSessionViewModel()
        session.messages.value = listOf(AgentConversationMessage(MessageRole.USER, "question"))
        session.beginAnalysis()
        session.interruptAnalysis()
        assertFalse(session.analyzing.value)
        assertEquals("question", session.messages.value.first().content)
        assertEquals(MessageRole.ERROR, session.messages.value.last().role)
        session.interruptAnalysis()
        assertEquals(2, session.messages.value.size)
        session.beginAnalysis()
        assertTrue(session.analyzing.value)
    }

    @Test fun oldRequestCannotChangeRetriedConversationOrBusyState() {
        val session = MainSessionViewModel()
        val old = session.beginAnalysis()
        session.interruptAnalysis()
        val fresh = session.beginAnalysis()
        val before = session.messages.value
        session.interruptAnalysis(old)
        session.appendAnalysisMessage(old, AgentConversationMessage(MessageRole.ASSISTANT, "stale"))
        session.finishAnalysis(old)
        assertEquals(before, session.messages.value)
        assertTrue(session.analyzing.value)
        session.appendAnalysisMessage(fresh, AgentConversationMessage(MessageRole.ASSISTANT, "fresh"))
        session.finishAnalysis(fresh)
        assertEquals("fresh", session.messages.value.last().content)
        assertFalse(session.analyzing.value)
    }

    @Test fun sharedBugReportUriIsConsumedOnlyOncePerSession() {
        val session = MainSessionViewModel()

        assertTrue(session.consumeSharedBugReport("content://reports/bugreport.zip"))
        assertFalse(session.consumeSharedBugReport("content://reports/bugreport.zip"))
        assertTrue(session.consumeSharedBugReport("content://reports/second.zip"))
    }

    @Test fun replacingImportedHardwareClearsStaleSupplierData() {
        val session = MainSessionViewModel()
        val first = HardwareSupplyInfo(
            ramVendor = "Samsung",
            storageVendor = "SK hynix",
            source = HardwareSupplySource.ANDROID_BUGREPORT
        )

        session.replaceImportedHardwareSupplyInfo(first)
        assertEquals(first, session.hardwareSupplyInfo.value)

        session.replaceImportedHardwareSupplyInfo(null)
        assertNull(session.hardwareSupplyInfo.value)
    }
}
