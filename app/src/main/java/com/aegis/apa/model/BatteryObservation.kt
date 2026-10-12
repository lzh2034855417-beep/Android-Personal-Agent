package com.aegis.apa.model

import com.aegis.apa.localization.AppLanguage

import java.time.Duration
import java.time.Instant
import java.util.Locale

data class BatteryObservationPoint(
    val sampledAtInstant: Instant,
    val levelPercent: Int?,
    val charging: Boolean,
    val powerStateKnown: Boolean = true,
    val elapsedRealtimeMillis: Long? = null
) {
    companion object {
        fun from(snapshot: DeviceSnapshot, elapsedRealtimeMillis: Long? = null): BatteryObservationPoint {
            return from(snapshot.batteryInfo, snapshot.sampledAtInstant, elapsedRealtimeMillis)
        }

        fun from(
            battery: BatteryInfo,
            sampledAtInstant: Instant,
            elapsedRealtimeMillis: Long? = null
        ): BatteryObservationPoint {
            val explicitlyCharging = battery.status == "正在充电" || battery.status == "已充满"
            val externallyPowered = battery.plugged != null && battery.plugged != "未外接电源"
            val explicitlyUnplugged = battery.plugged == "未外接电源"
            return BatteryObservationPoint(
                sampledAtInstant = sampledAtInstant,
                levelPercent = battery.level,
                charging = explicitlyCharging || externallyPowered,
                powerStateKnown = explicitlyCharging || externallyPowered || explicitlyUnplugged,
                elapsedRealtimeMillis = elapsedRealtimeMillis
            )
        }
    }
}

enum class BatteryObservationValidity {
    VALID,
    MISSING_BATTERY_LEVEL,
    UNKNOWN_POWER_STATE,
    STARTED_WHILE_CHARGING,
    CHARGING_DURING_OBSERVATION,
    ENDED_WHILE_CHARGING,
    CONTINUITY_LOST,
    INVALID_TIME_RANGE,
    TOO_SHORT,
    BATTERY_INCREASED,
    NO_MEASURABLE_DROP
}

enum class BatteryObservationQuality {
    ROUGH,
    MODERATE,
    STABLE
}

enum class BatteryObservationContinuity {
    PROCESS_OBSERVED,
    USER_CONFIRMED_AFTER_RESTORE
}

data class BatteryObservationResult(
    val start: BatteryObservationPoint,
    val end: BatteryObservationPoint,
    val validity: BatteryObservationValidity,
    val durationMillis: Long,
    val dropPercent: Int?,
    val drainPercentPerHour: Double?,
    val continuity: BatteryObservationContinuity = BatteryObservationContinuity.PROCESS_OBSERVED,
    val userDeclaredCharging: Boolean = false
) {
    val isUsableEvidence: Boolean get() = validity == BatteryObservationValidity.VALID
    val measurementQuality: BatteryObservationQuality?
        get() = if (!isUsableEvidence || dropPercent == null) null else when {
            continuity == BatteryObservationContinuity.USER_CONFIRMED_AFTER_RESTORE -> BatteryObservationQuality.ROUGH
            durationMillis >= Duration.ofHours(4).toMillis() && dropPercent >= 10 -> BatteryObservationQuality.STABLE
            durationMillis >= Duration.ofHours(2).toMillis() && dropPercent >= 5 -> BatteryObservationQuality.MODERATE
            else -> BatteryObservationQuality.ROUGH
        }
}

object BatteryObservationAnalyzer {
    private val minimumDuration = Duration.ofMinutes(30)

    fun startError(point: BatteryObservationPoint, language: AppLanguage = AppLanguage.ZH_CN): String? = when {
        point.levelPercent == null -> if (language == AppLanguage.EN) "The charge level is unavailable, so the observation cannot start." else "未读取到电量，无法开始观察。"
        !point.powerStateKnown -> if (language == AppLanguage.EN) "The system did not report whether power is connected, so the observation cannot start safely." else "系统没有明确返回是否连接电源，无法安全开始观察。"
        point.charging -> if (language == AppLanguage.EN) "Unplug the charger before starting a battery observation." else "请先拔掉充电器，再开始续航观察。"
        else -> null
    }

    fun finish(
        start: BatteryObservationPoint,
        end: BatteryObservationPoint,
        chargingObserved: Boolean = false,
        continuity: BatteryObservationContinuity = BatteryObservationContinuity.PROCESS_OBSERVED
    ): BatteryObservationResult {
        val durationMillis = if (start.elapsedRealtimeMillis != null && end.elapsedRealtimeMillis != null) {
            end.elapsedRealtimeMillis - start.elapsedRealtimeMillis
        } else {
            Duration.between(start.sampledAtInstant, end.sampledAtInstant).toMillis()
        }
        val drop = if (start.levelPercent != null && end.levelPercent != null) {
            start.levelPercent - end.levelPercent
        } else null
        val validity = when {
            chargingObserved -> BatteryObservationValidity.CHARGING_DURING_OBSERVATION
            start.levelPercent == null || end.levelPercent == null -> BatteryObservationValidity.MISSING_BATTERY_LEVEL
            !start.powerStateKnown || !end.powerStateKnown -> BatteryObservationValidity.UNKNOWN_POWER_STATE
            start.charging -> BatteryObservationValidity.STARTED_WHILE_CHARGING
            end.charging -> BatteryObservationValidity.ENDED_WHILE_CHARGING
            durationMillis <= 0 -> BatteryObservationValidity.INVALID_TIME_RANGE
            drop != null && drop < 0 -> BatteryObservationValidity.BATTERY_INCREASED
            durationMillis < minimumDuration.toMillis() -> BatteryObservationValidity.TOO_SHORT
            drop == 0 -> BatteryObservationValidity.NO_MEASURABLE_DROP
            else -> BatteryObservationValidity.VALID
        }
        val rate = if (validity == BatteryObservationValidity.VALID && drop != null) {
            drop * Duration.ofHours(1).toMillis().toDouble() / durationMillis
        } else null
        return BatteryObservationResult(start, end, validity, durationMillis, drop, rate, continuity)
    }

    fun explanation(validity: BatteryObservationValidity, language: AppLanguage = AppLanguage.ZH_CN): String =
        if (language == AppLanguage.EN) validityEnglish(validity) else when (validity) {
        BatteryObservationValidity.VALID -> "观察有效，可用于判断这段时间的平均掉电速度。"
        BatteryObservationValidity.MISSING_BATTERY_LEVEL -> "系统没有返回起点或终点电量，本次观察无效。"
        BatteryObservationValidity.UNKNOWN_POWER_STATE -> "系统没有明确返回是否连接电源，本次观察无效。"
        BatteryObservationValidity.STARTED_WHILE_CHARGING -> "开始时处于充电状态，本次观察无效。"
        BatteryObservationValidity.CHARGING_DURING_OBSERVATION -> "观察期间检测到连接电源，本次观察无效，请拔电后重新开始。"
        BatteryObservationValidity.ENDED_WHILE_CHARGING -> "结束时连接了电源，本次观察无效。"
        BatteryObservationValidity.CONTINUITY_LOST -> "观察期间应用进程被系统重建，无法确认全程未充电，请重新开始。"
        BatteryObservationValidity.INVALID_TIME_RANGE -> "起止时间异常，本次观察无效。"
        BatteryObservationValidity.TOO_SHORT -> "观察不足 30 分钟，整数电量误差过大，请继续观察。"
        BatteryObservationValidity.BATTERY_INCREASED -> "结束电量高于开始电量，期间可能充过电，本次观察无效。"
        BatteryObservationValidity.NO_MEASURABLE_DROP -> "电量尚未下降至少 1%，暂时无法计算掉电速度。"
        }

    fun qualityLabel(quality: BatteryObservationQuality, language: AppLanguage = AppLanguage.ZH_CN): String =
        if (language == AppLanguage.EN) when (quality) {
            BatteryObservationQuality.ROUGH -> "Rough"
            BatteryObservationQuality.MODERATE -> "Moderate"
            BatteryObservationQuality.STABLE -> "Stable"
        } else when (quality) {
            BatteryObservationQuality.ROUGH -> "粗略"
            BatteryObservationQuality.MODERATE -> "较稳定"
            BatteryObservationQuality.STABLE -> "稳定"
        }

    private fun validityEnglish(validity: BatteryObservationValidity): String = when (validity) {
        BatteryObservationValidity.VALID -> "The observation is valid for the average drain rate during this period."
        BatteryObservationValidity.MISSING_BATTERY_LEVEL -> "The system did not return a start or end charge level, so this observation is invalid."
        BatteryObservationValidity.UNKNOWN_POWER_STATE -> "The system did not report whether power was connected, so this observation is invalid."
        BatteryObservationValidity.STARTED_WHILE_CHARGING -> "The observation started while charging and is invalid."
        BatteryObservationValidity.CHARGING_DURING_OBSERVATION -> "Power was connected during the observation. Unplug the phone and start again."
        BatteryObservationValidity.ENDED_WHILE_CHARGING -> "The phone was charging at the end, so this observation is invalid."
        BatteryObservationValidity.CONTINUITY_LOST -> "The app process restarted, so continuous battery-only use cannot be confirmed. Start again."
        BatteryObservationValidity.INVALID_TIME_RANGE -> "The observation time range is invalid."
        BatteryObservationValidity.TOO_SHORT -> "The observation is under 30 minutes, so whole-percent rounding is too large. Keep observing."
        BatteryObservationValidity.BATTERY_INCREASED -> "The ending charge is higher than the starting charge, so the phone may have been charged."
        BatteryObservationValidity.NO_MEASURABLE_DROP -> "Charge has not fallen by at least 1%, so a drain rate cannot be calculated yet."
    }
}

object BatteryObservationReportBuilder {
    fun buildAnswer(result: BatteryObservationResult, language: AppLanguage = AppLanguage.ZH_CN): String {
        if (!result.isUsableEvidence) return (if(result.userDeclaredCharging) {
            if(language==AppLanguage.EN) "Source: user declaration of charging during this observation. " else "来源：用户口述观察期间充电。"
        } else "")+BatteryObservationAnalyzer.explanation(result.validity, language)
        val measuredRate = result.drainPercentPerHour?.takeIf { it.isFinite() && it > 0 }
            ?: return if (language == AppLanguage.EN) "No valid drain rate is available." else "没有可用的掉电速度。"
        val rate = String.format(Locale.US, "%.2f", measuredRate)
        val quality = if (result.measurementQuality == BatteryObservationQuality.ROUGH) {
            if (language == AppLanguage.EN) " Whole-percent charge readings make this a rough estimate."
            else "整数电量读数有取整误差，这次只作粗略参考。"
        } else ""
        val continuity = if (result.continuity == BatteryObservationContinuity.USER_CONFIRMED_AFTER_RESTORE) {
            if (language == AppLanguage.EN) " Continuity relies on your confirmation that the phone was not charged."
            else "期间是否充电依赖你的确认，因此只作粗略参考。"
        } else ""
        return if (language == AppLanguage.EN) "Over ${durationText(result.durationMillis, language)}, charge fell ${result.dropPercent} percentage points, averaging $rate%/hour. " +
            DrainRateInterpretation.limitation(language) + quality + continuity
        else "观察 ${durationText(result.durationMillis, language)}，电量下降 ${result.dropPercent} 个百分点，平均每小时下降 $rate%。" +
            DrainRateInterpretation.limitation(language) + quality + continuity
    }
    fun build(result: BatteryObservationResult, language: AppLanguage = AppLanguage.ZH_CN): String =
        if (language == AppLanguage.EN) buildEnglish(result) else buildChinese(result)

    private fun buildEnglish(result: BatteryObservationResult): String = buildString {
        appendLine("[APA battery observation]")
        appendLine("Start: ${SampleTime.format(result.start.sampledAtInstant)}, ${result.start.levelPercent?.let { "$it%" } ?: "unknown charge"}")
        appendLine("End: ${SampleTime.format(result.end.sampledAtInstant)}, ${result.end.levelPercent?.let { "$it%" } ?: "unknown charge"}")
        appendLine("Duration: ${durationText(result.durationMillis, AppLanguage.EN)}")
        result.dropPercent?.let { appendLine("Charge change: down $it percentage points") }
        result.drainPercentPerHour?.let { appendLine("Average drain: ${String.format(Locale.US, "%.2f", it)}%/hour") }
        if (result.isUsableEvidence) appendLine("Interpretation: ${DrainRateInterpretation.limitation(AppLanguage.EN)}")
        result.measurementQuality?.let { appendLine("Measurement quality: ${qualityEnglish(it)}") }
        if (result.continuity == BatteryObservationContinuity.USER_CONFIRMED_AFTER_RESTORE && result.isUsableEvidence) {
            appendLine("Continuity: APA did not remain resident; this rough result relies on your confirmation that the phone was not charged.")
        }
        appendLine("Validity: ${validityEnglish(result.validity)}")
        if(result.userDeclaredCharging) appendLine("Invalidation source: user declaration of charging during this observation; sensor records were not rewritten.")
        appendLine("Limit: this measures average drain only for this window and cannot attribute usage to an app; attribution requires a system power diagnostic.")
        append("Next: if this was mostly screen-off standby and drain still seems abnormal, import an Android Bug Report. For active high-load use, repeat under comparable conditions.")
    }

    private fun buildChinese(result: BatteryObservationResult): String = buildString {
        appendLine("【APA 续航观察】")
        appendLine("起点：${SampleTime.format(result.start.sampledAtInstant)}，${result.start.levelPercent?.let { "$it%" } ?: "电量未知"}")
        appendLine("终点：${SampleTime.format(result.end.sampledAtInstant)}，${result.end.levelPercent?.let { "$it%" } ?: "电量未知"}")
        appendLine("观察时长：${durationText(result.durationMillis, AppLanguage.ZH_CN)}")
        result.dropPercent?.let { appendLine("电量变化：下降 $it 个百分点") }
        result.drainPercentPerHour?.let {
            appendLine("平均掉电速度：${String.format(Locale.US, "%.2f", it)}%/小时")
            if (result.isUsableEvidence) appendLine("判断范围：${DrainRateInterpretation.limitation(AppLanguage.ZH_CN)}")
        }
        result.measurementQuality?.let {
            appendLine("测量可靠性：${BatteryObservationAnalyzer.qualityLabel(it)}（观察越长、掉电跨度越大，整数电量误差越小）")
        }
        if (result.continuity == BatteryObservationContinuity.USER_CONFIRMED_AFTER_RESTORE && result.isUsableEvidence) {
            appendLine("连续性：APA 未持续驻留；结果依赖用户确认期间没有充电，因此只作粗略参考。")
        }
        appendLine("有效性：${BatteryObservationAnalyzer.explanation(result.validity)}")
        if(result.userDeclaredCharging) appendLine("作废来源：用户口述观察期间充电；传感器记录未改写。")
        appendLine("限制：该观察只能说明这段时间的平均掉电速度，不能据此归因到具体应用；应用归因仍需系统耗电诊断。")
        append("下一步：若这段时间主要是熄屏待机且你仍觉得掉电异常，请导入系统 Bug Report 定位后台来源；若是亮屏高负载，请在相同使用条件下再测一轮作对照。")
    }

    private fun durationText(durationMillis: Long, language: AppLanguage): String {
        val safeMinutes = (durationMillis.coerceAtLeast(0) / 60_000)
        val hours = safeMinutes / 60
        val minutes = safeMinutes % 60
        return if (language == AppLanguage.EN) {
            if (hours > 0) "$hours h $minutes min" else "$minutes min"
        } else if (hours > 0) "${hours} 小时 ${minutes} 分钟" else "${minutes} 分钟"
    }

    private fun qualityEnglish(value: BatteryObservationQuality) = when (value) {
        BatteryObservationQuality.ROUGH -> "Rough"
        BatteryObservationQuality.MODERATE -> "Moderate"
        BatteryObservationQuality.STABLE -> "Stable"
    }

    private fun validityEnglish(value: BatteryObservationValidity) = when (value) {
        BatteryObservationValidity.VALID -> "Valid for the average drain rate during this window."
        BatteryObservationValidity.MISSING_BATTERY_LEVEL -> "The system did not return a start or end charge level."
        BatteryObservationValidity.UNKNOWN_POWER_STATE -> "The system did not report whether external power was connected."
        BatteryObservationValidity.STARTED_WHILE_CHARGING -> "The observation started while charging."
        BatteryObservationValidity.CHARGING_DURING_OBSERVATION -> "External power was detected during the observation."
        BatteryObservationValidity.ENDED_WHILE_CHARGING -> "The phone was charging at the end."
        BatteryObservationValidity.CONTINUITY_LOST -> "App continuity was lost, so uninterrupted battery-only operation cannot be confirmed."
        BatteryObservationValidity.INVALID_TIME_RANGE -> "The time range is invalid."
        BatteryObservationValidity.TOO_SHORT -> "The observation is shorter than 30 minutes."
        BatteryObservationValidity.BATTERY_INCREASED -> "Charge increased, so the phone may have been charged."
        BatteryObservationValidity.NO_MEASURABLE_DROP -> "Charge has not fallen by at least 1%, so a rate cannot be calculated yet."
    }
}
