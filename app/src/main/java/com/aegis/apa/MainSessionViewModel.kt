package com.aegis.apa

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import com.aegis.apa.agent.ConversationMessageState
import com.aegis.apa.agent.ConversationPersistence
import com.aegis.apa.agent.AgentConversationMessage
import com.aegis.apa.agent.MessageRole
import com.aegis.apa.model.AppDetails
import com.aegis.apa.model.BatteryObservationAnalyzer
import com.aegis.apa.model.BatteryObservationContinuity
import com.aegis.apa.model.BatteryObservationPoint
import com.aegis.apa.model.BatteryObservationResult
import com.aegis.apa.model.BatteryObservationValidity
import com.aegis.apa.model.DeviceSnapshot
import com.aegis.apa.model.PowerDiagnosticSnapshot
import com.aegis.apa.tool.DeviceProfileSnapshot
import com.aegis.apa.tool.HardwareSupplyInfo
import com.aegis.apa.tool.RootBatteryInfo
import com.aegis.apa.tool.RootCommandRunner
import com.aegis.apa.model.RootAccessState
import com.aegis.apa.localization.AppLanguage

sealed interface PowerDiagnosticUiState {
    data object Idle : PowerDiagnosticUiState
    data object Importing : PowerDiagnosticUiState
    data class Collecting(val completed: Int, val total: Int, val source: String) : PowerDiagnosticUiState
    data object Ready : PowerDiagnosticUiState
    data class Error(val message: String) : PowerDiagnosticUiState
    data object Interrupted : PowerDiagnosticUiState
}

/** Session state. Credentials, raw reports and the active battery checkpoint do not enter SavedState. */
class MainSessionViewModel(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {
    private var appLanguage = AppLanguage.ZH_CN
    val agent = AgentPageState()
    val snapshot = mutableStateOf<DeviceSnapshot?>(null)
    val selectedAppDetails = mutableStateOf<AppDetails?>(null)
    val rootBatteryInfo = mutableStateOf<RootBatteryInfo?>(null)
    val rootBatteryReading = mutableStateOf(false)
    val rootAccessState = mutableStateOf(RootAccessState.UNKNOWN)
    private var rootAuthorizationGeneration = 0L
    private var rootAuthorizationRetryRequested = false
    private var rootAuthorizationJob: Job? = null
    val deviceProfile = mutableStateOf<DeviceProfileSnapshot?>(null)
    val deviceProfileReading = mutableStateOf(false)
    val hardwareSupplyInfo = mutableStateOf<HardwareSupplyInfo?>(null)
    val messages = ConversationMessageState()
    val diagnosisConversation = com.aegis.apa.agent.diagnosis.DiagnosisConversationContext()
    val conversationLoading = mutableStateOf(true)
    val conversationStorageError = mutableStateOf(false)
    val conversationExpired = mutableStateOf(false)
    val conversationSaving = mutableStateOf(false)
    private var conversationInitialized = false
    private var pendingConversationWrites = 0
    val analyzing = mutableStateOf(false)
    val powerDiagnostic = mutableStateOf<PowerDiagnosticSnapshot?>(null)
    val powerDiagnosticState = mutableStateOf<PowerDiagnosticUiState>(PowerDiagnosticUiState.Idle)
    val reportImportStatus = mutableStateOf<String?>(null)
    private var chargingObserved = false
    private var chargingDeclaredByUser = false
    private var observationContinuity = BatteryObservationContinuity.PROCESS_OBSERVED
    private var persistentCheckpointReconciled = false
    val batteryObservationStart = mutableStateOf<BatteryObservationPoint?>(null)
    val batteryObservationResult = mutableStateOf(restoredObservationResult())
    val batteryObservationNotice = mutableStateOf(
        when {
            batteryObservationResult.value != null -> BatteryObservationAnalyzer.explanation(
                batteryObservationResult.value!!.validity
            )
            else -> null
        }
    )
    private var analysisGeneration = 0L
    private var onlineAnalysis = false
    private var consumedSharedBugReportUri: String? = null

    fun requestRootAuthorizationRefresh() { rootAuthorizationRetryRequested = true }

    internal fun beginRootAuthorizationCheck(allowRetry: Boolean): Long? {
        if (rootAccessState.value == RootAccessState.CHECKING) return null
        if (!allowRetry && !rootAuthorizationRetryRequested && rootAccessState.value in setOf(
                RootAccessState.DENIED, RootAccessState.TIMED_OUT, RootAccessState.FAILED
            )) return null
        rootAuthorizationRetryRequested = false
        rootAccessState.value = RootAccessState.CHECKING
        return ++rootAuthorizationGeneration
    }

    internal fun completeRootAuthorizationCheck(token: Long, result: RootAccessState): Boolean {
        if (token != rootAuthorizationGeneration || rootAccessState.value != RootAccessState.CHECKING) return false
        require(result != RootAccessState.UNKNOWN && result != RootAccessState.CHECKING)
        rootAccessState.value = result
        return true
    }

    internal fun cancelRootAuthorizationCheck(token: Long) {
        if (token == rootAuthorizationGeneration && rootAccessState.value == RootAccessState.CHECKING) {
            rootAuthorizationGeneration++
            rootAccessState.value = RootAccessState.UNKNOWN
        }
    }

    internal fun markRootUnavailable() {
        rootAuthorizationGeneration++
        rootAccessState.value = RootAccessState.UNAVAILABLE
        rootAuthorizationJob?.cancel()
    }

    /** One in-flight probe survives rotation; denied/timed-out probes require explicit retry. */
    fun refreshRootAuthorization(hasRootInterface: Boolean, allowRetry: Boolean = false) {
        if (!hasRootInterface) { markRootUnavailable(); return }
        if (rootAuthorizationJob?.isActive == true) return
        val token = beginRootAuthorizationCheck(allowRetry) ?: return
        rootAuthorizationJob = viewModelScope.launch {
            try {
                val job = checkNotNull(currentCoroutineContext()[Job])
                val result = withContext(Dispatchers.IO) {
                    RootCommandRunner.checkAuthorization { !job.isActive }
                }
                completeRootAuthorizationCheck(token, result)
            } catch (cancelled: CancellationException) {
                cancelRootAuthorizationCheck(token)
                throw cancelled
            } catch (_: Exception) {
                completeRootAuthorizationCheck(token, RootAccessState.FAILED)
            }
        }
    }

    fun initializeConversation(persistence: ConversationPersistence) {
        if (conversationInitialized) return
        conversationInitialized = true
        viewModelScope.launch {
            try {
                val restored = persistence.load()
                messages.value = restored.messages
                conversationStorageError.value = restored.failed
                conversationExpired.value = restored.expired
                messages.onChanged = { snapshot ->
                    pendingConversationWrites++
                    conversationSaving.value = true
                    persistence.save(snapshot) { success ->
                        conversationStorageError.value = !success
                        if (success) conversationExpired.value = false
                        pendingConversationWrites--
                        conversationSaving.value = pendingConversationWrites > 0
                    }
                }
                if (messages.value.lastOrNull()?.role == MessageRole.USER) {
                    messages.value = messages.value + AgentConversationMessage(
                        MessageRole.ERROR,
                        if (appLanguage == AppLanguage.EN) "The previous analysis was interrupted. Send the question again."
                        else "上次分析未完成，请重新发送问题。",
                        source = "LOCAL · INTERRUPTED"
                    )
                }
            } finally { conversationLoading.value = false }
        }
    }

    fun clearConversation() {
        interruptAnalysis()
        diagnosisConversation.clear()
        if (messages.value.isEmpty()) messages.onChanged?.invoke(emptyList())
        else messages.value = emptyList()
    }

    fun setLanguage(language: AppLanguage) {
        if (appLanguage == language) return
        appLanguage = language
        batteryObservationNotice.value = when {
            batteryObservationResult.value != null -> BatteryObservationAnalyzer.explanation(
                batteryObservationResult.value!!.validity,
                language
            )
            batteryObservationStart.value != null && chargingObserved -> chargingObservedNotice()
            batteryObservationStart.value != null -> observationStartedNotice()
            else -> null
        }
    }

    fun consumeSharedBugReport(uri: String): Boolean {
        if (uri == consumedSharedBugReportUri) return false
        consumedSharedBugReportUri = uri
        return true
    }

    fun replaceImportedHardwareSupplyInfo(info: HardwareSupplyInfo?) {
        hardwareSupplyInfo.value = info
    }

    fun completePowerDiagnostic(snapshot: PowerDiagnosticSnapshot) {
        diagnosisConversation.clear()
        powerDiagnostic.value = snapshot
        powerDiagnosticState.value = PowerDiagnosticUiState.Ready
        agent.includePowerDiagnosticReport.value = true
    }

    fun startBatteryObservation(point: BatteryObservationPoint): Boolean {
        if (batteryObservationStart.value != null) {
            batteryObservationNotice.value = if (appLanguage == AppLanguage.EN) "A battery observation is already running." else "续航观察已经在进行中。"
            return false
        }
        val error = BatteryObservationAnalyzer.startError(point, appLanguage)
        if (error != null) {
            batteryObservationNotice.value = error
            return false
        }
        batteryObservationStart.value = point
        batteryObservationResult.value = null
        chargingObserved = false
        chargingDeclaredByUser = false
        savedStateHandle.remove<String>(ACTIVE_USER_DECLARED_WINDOW_KEY)
        observationContinuity = BatteryObservationContinuity.PROCESS_OBSERVED
        saveObservationResult(null)
        batteryObservationNotice.value = observationStartedNotice()
        return true
    }

    fun finishBatteryObservation(point: BatteryObservationPoint, userReportedCharging: Boolean) {
        val start = batteryObservationStart.value
        if (start == null) {
            batteryObservationNotice.value = if (appLanguage == AppLanguage.EN) "No battery observation has been started." else "还没有开始续航观察。"
            return
        }
        val result = BatteryObservationAnalyzer.finish(
            start,
            point,
            chargingObserved = chargingObserved || userReportedCharging,
            continuity = observationContinuity
        ).copy(userDeclaredCharging=chargingDeclaredByUser || userReportedCharging)
        val canContinue = result.validity in setOf(
            BatteryObservationValidity.MISSING_BATTERY_LEVEL,
            BatteryObservationValidity.TOO_SHORT,
            BatteryObservationValidity.NO_MEASURABLE_DROP
        )
        if (!canContinue) {
            batteryObservationStart.value = null
            batteryObservationResult.value = result
            saveObservationResult(result)
        }
        batteryObservationNotice.value = BatteryObservationAnalyzer.explanation(result.validity, appLanguage)
    }

    fun markBatteryObservationChargingObserved() {
        if (batteryObservationStart.value == null) return
        chargingObserved = true
        batteryObservationNotice.value = chargingObservedNotice()
    }

    fun reconcileBatteryObservation(point: BatteryObservationPoint?, chargingWasObserved: Boolean = false) {
        if (persistentCheckpointReconciled) {
            val current = batteryObservationStart.value
            if (
                current != null &&
                point?.sampledAtInstant == current.sampledAtInstant &&
                chargingWasObserved
            ) {
                markBatteryObservationChargingObserved()
            }
            return
        }
        persistentCheckpointReconciled = true
        if (point == null) {
            batteryObservationStart.value = null
            chargingObserved = false
            chargingDeclaredByUser = false
            savedStateHandle.remove<String>(ACTIVE_USER_DECLARED_WINDOW_KEY)
            observationContinuity = BatteryObservationContinuity.PROCESS_OBSERVED
            return
        }
        batteryObservationStart.value = point.copy(elapsedRealtimeMillis = null)
        batteryObservationResult.value = null
        chargingObserved = chargingWasObserved
        chargingDeclaredByUser = savedStateHandle.get<String>(ACTIVE_USER_DECLARED_WINDOW_KEY)==com.aegis.apa.agent.diagnosis.UserDeclarationPolicy.windowId(point)
        chargingObserved = chargingObserved || chargingDeclaredByUser
        observationContinuity = BatteryObservationContinuity.USER_CONFIRMED_AFTER_RESTORE
        saveObservationResult(null)
        batteryObservationNotice.value = if (chargingWasObserved) {
            if (appLanguage == AppLanguage.EN) "The observation start was restored, but power was connected during it, so this measurement is invalid." else "已恢复观察起点，但期间记录到连接电源；本次数据已作废。"
        } else {
            if (appLanguage == AppLanguage.EN) "The observation start was restored. When finishing, confirm whether the phone was charged; the result will be marked as a user-confirmed rough measurement." else "已恢复观察起点。结束时请确认期间是否充过电；结果将标为用户确认的粗略测量。"
        }
    }

    fun clearBatteryObservation() {
        batteryObservationStart.value = null
        batteryObservationResult.value = null
        batteryObservationNotice.value = null
        chargingObserved = false
        chargingDeclaredByUser = false
        savedStateHandle.remove<String>(ACTIVE_USER_DECLARED_WINDOW_KEY)
        observationContinuity = BatteryObservationContinuity.PROCESS_OBSERVED
        saveObservationResult(null)
    }

    fun handleLocalDeclaration(question: String, attachedReportLabel: String): Boolean {
        if(analyzing.value || conversationLoading.value || powerDiagnostic.value!=null && agent.includePowerDiagnosticReport.value) return false
        val pending=diagnosisConversation.prepareLocal(question,appLanguage,powerDiagnostic.value,
            batteryObservationResult.value,batteryObservationStart.value) ?: return false
        messages.value=messages.value+AgentConversationMessage(MessageRole.USER,question,attachedReportLabel=attachedReportLabel)
        val generation=beginAnalysis()
        appendAnalysisMessage(generation,AgentConversationMessage(MessageRole.ASSISTANT,pending.content,
            source="LOCAL · USER DECLARATION"),localDeclaration=pending)
        finishAnalysis(generation)
        return true
    }

    fun beginAnalysis(online: Boolean = false): Long {
        onlineAnalysis = online
        analyzing.value = true
        return ++analysisGeneration
    }

    fun appendAnalysisMessage(generation: Long, message: AgentConversationMessage,
        diagnostic: com.aegis.apa.agent.diagnosis.DiagnosisConversationContext.Pending? = null,
        localDeclaration: com.aegis.apa.agent.diagnosis.DiagnosisConversationContext.LocalPending? = null) {
        if (generation == analysisGeneration) {
            if(diagnostic!=null) {
                val current=powerDiagnostic.value ?: return
                if(!diagnosisConversation.commit(diagnostic,current)) return
                applyUserDeclarations(diagnostic.updates,diagnostic.observation,diagnostic.activeObservation)
            }
            if(localDeclaration!=null) {
                if(powerDiagnostic.value!=null && agent.includePowerDiagnosticReport.value) return
                if(!diagnosisConversation.commitLocal(localDeclaration,powerDiagnostic.value,batteryObservationResult.value,batteryObservationStart.value)) return
                applyUserDeclarations(localDeclaration.updates,localDeclaration.observation,localDeclaration.activeObservation)
            }
            messages.value = messages.value + message
        }
    }

    private fun applyUserDeclarations(updates:List<com.aegis.apa.agent.diagnosis.UserDeclaration>,
        observation:BatteryObservationResult?,activeObservation:BatteryObservationPoint?) {
        val userCharged=updates.any { it.kind==com.aegis.apa.agent.diagnosis.DeclarationKind.CHARGING &&
            it.scope==com.aegis.apa.agent.diagnosis.DeclarationScope.OBSERVATION && it.value==com.aegis.apa.agent.diagnosis.DeclarationValue.YES }
        if(userCharged) {
            val result=batteryObservationResult.value
            if(result!=null && (result===observation || activeObservation!=null && result.start===activeObservation) && result.isUsableEvidence) {
                batteryObservationResult.value=result.copy(validity=BatteryObservationValidity.CHARGING_DURING_OBSERVATION,
                    drainPercentPerHour=null,userDeclaredCharging=true)
                saveObservationResult(batteryObservationResult.value)
                batteryObservationNotice.value=if(appLanguage==AppLanguage.EN) "Your declaration of charging invalidated this rough observation; the report's independent statistics remain unchanged."
                    else "依据你口述的观察期间充电，这段粗观察已作废；系统报告的独立统计未改写。"
            }
            if(activeObservation!=null && batteryObservationStart.value===activeObservation) {
                chargingDeclaredByUser=true
                savedStateHandle[ACTIVE_USER_DECLARED_WINDOW_KEY]=com.aegis.apa.agent.diagnosis.UserDeclarationPolicy.windowId(activeObservation)
                markBatteryObservationChargingObserved()
                batteryObservationNotice.value=if(appLanguage==AppLanguage.EN) "You reported charging during this observation; its unplugged assumption is invalid."
                    else "你口述这段观察期间充过电；未充电观察条件已失效。"
            }
        }
    }

    fun finishAnalysis(generation: Long) {
        if (generation == analysisGeneration) analyzing.value = false
    }

    fun interruptAnalysis(generation: Long? = null) {
        if (generation != null && generation != analysisGeneration) return
        if (!analyzing.value) return
        diagnosisConversation.invalidatePending()
        ++analysisGeneration
        analyzing.value = false
        messages.value = messages.value + AgentConversationMessage(
            role = MessageRole.ERROR,
            content = if (appLanguage == AppLanguage.EN) {
                if (onlineAnalysis) "This analysis is shown as interrupted. The online request may still be processing; retrying sends another request."
                else "This analysis was interrupted. Send the question again."
            } else if (onlineAnalysis) {
                "本次分析显示已中断。在线请求可能仍在处理，重试会再次发送。"
            } else "本次分析已中断，请重新发送。",
            source = "LOCAL · INTERRUPTED"
        )
    }

    private fun restoredObservationResult(): BatteryObservationResult? {
        val start = restoredObservationPoint(RESULT_START_PREFIX) ?: return null
        val end = restoredObservationPoint(RESULT_END_PREFIX) ?: return null
        val persistedContinuity = savedStateHandle.get<String>(RESULT_CONTINUITY_KEY)
            ?.let { stored -> BatteryObservationContinuity.entries.firstOrNull { it.name == stored } }
            ?: BatteryObservationContinuity.PROCESS_OBSERVED
        val analyzed = BatteryObservationAnalyzer.finish(start, end, continuity = persistedContinuity)
        val persistedValidity = savedStateHandle.get<String>(RESULT_VALIDITY_KEY)
            ?.let { stored -> BatteryObservationValidity.entries.firstOrNull { it.name == stored } }
            ?: analyzed.validity
        return analyzed.copy(
            validity = persistedValidity,
            userDeclaredCharging = savedStateHandle.get<Boolean>(RESULT_USER_DECLARED_CHARGING_KEY) ?: false,
            drainPercentPerHour = analyzed.drainPercentPerHour.takeIf {
                persistedValidity == BatteryObservationValidity.VALID
            }
        )
    }

    private fun restoredObservationPoint(prefix: String): BatteryObservationPoint? {
        val epochMillis = savedStateHandle.get<Long>("${prefix}_time") ?: return null
        val storedLevel = savedStateHandle.get<Int>("${prefix}_level") ?: return null
        val charging = savedStateHandle.get<Boolean>("${prefix}_charging") ?: return null
        val powerStateKnown = savedStateHandle.get<Boolean>("${prefix}_power_known") ?: true
        return BatteryObservationPoint(
            sampledAtInstant = java.time.Instant.ofEpochMilli(epochMillis),
            levelPercent = storedLevel.takeIf { it >= 0 },
            charging = charging,
            powerStateKnown = powerStateKnown,
            elapsedRealtimeMillis = null
        )
    }

    private fun saveObservationPoint(prefix: String, point: BatteryObservationPoint?) {
        if (point == null) {
            savedStateHandle.remove<Long>("${prefix}_time")
            savedStateHandle.remove<Int>("${prefix}_level")
            savedStateHandle.remove<Boolean>("${prefix}_charging")
            savedStateHandle.remove<Boolean>("${prefix}_power_known")
            return
        }
        savedStateHandle["${prefix}_time"] = point.sampledAtInstant.toEpochMilli()
        savedStateHandle["${prefix}_level"] = point.levelPercent ?: -1
        savedStateHandle["${prefix}_charging"] = point.charging
        savedStateHandle["${prefix}_power_known"] = point.powerStateKnown
    }

    private fun saveObservationResult(result: BatteryObservationResult?) {
        saveObservationPoint(RESULT_START_PREFIX, result?.start)
        saveObservationPoint(RESULT_END_PREFIX, result?.end)
        if (result == null) savedStateHandle.remove<String>(RESULT_VALIDITY_KEY)
        else {
            savedStateHandle[RESULT_VALIDITY_KEY] = result.validity.name
            savedStateHandle[RESULT_CONTINUITY_KEY] = result.continuity.name
        }
        if (result == null) savedStateHandle.remove<String>(RESULT_CONTINUITY_KEY)
        if(result==null) savedStateHandle.remove<Boolean>(RESULT_USER_DECLARED_CHARGING_KEY)
        else savedStateHandle[RESULT_USER_DECLARED_CHARGING_KEY]=result.userDeclaredCharging
    }

    private fun observationStartedNotice(): String =
        if (appLanguage == AppLanguage.EN) "Observation started. Keep the phone unplugged and use it normally for at least 30 minutes."
        else "观察已开始。保持设备不充电，建议正常使用至少 30 分钟。"

    private fun chargingObservedNotice(): String =
        if (appLanguage == AppLanguage.EN) "Power was connected during the observation. This measurement is invalid; finish it and start again."
        else "观察期间检测到连接电源；本次数据已作废，结束后请重新开始。"

    private companion object {
        const val RESULT_START_PREFIX = "battery_observation_result_start"
        const val RESULT_END_PREFIX = "battery_observation_result_end"
        const val RESULT_VALIDITY_KEY = "battery_observation_result_validity"
        const val RESULT_CONTINUITY_KEY = "battery_observation_result_continuity"
        const val RESULT_USER_DECLARED_CHARGING_KEY = "battery_observation_user_declared_charging"
        const val ACTIVE_USER_DECLARED_WINDOW_KEY = "battery_observation_user_declared_window"
    }
}

class AgentPageState {
    val selectedLevel = mutableStateOf<String?>(null)
    val includeUsageReport = mutableStateOf(false)
    val includeAppReport = mutableStateOf(false)
    val includePowerDiagnosticReport = mutableStateOf(false)
    val reportPickerExpanded = mutableStateOf(false)
    val draft = mutableStateOf("")
    var visibleMessageCount by mutableIntStateOf(30)
    var followLatest by mutableStateOf(true)
    var firstVisibleIndex = 0
    var firstVisibleOffset = 0
}
