package com.aegis.apa.agent

import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import java.util.Locale

/** Deterministic answer from this attachment; it does not establish a diagnosis or new baseline. */
object LocalPowerAnswerBuilder {
    private const val MIN_PROJECTION_MS = 2 * 3_600_000L

    fun build(snapshot: PowerDiagnosticSnapshot, question: String, language: AppLanguage): String {
        val en = language == AppLanguage.EN
        fun text(zh: String, english: String) = if (en) english else zh
        val intent = PowerAnalysisPreflight.classify(question)
        swellingWarning(question, language)?.let { return it }
        if (intent == PowerQuestionIntent.BATTERY_HEALTH) {
            if (listOf("锁容", "capacity limit", "artificially limited", "capacity capped").any { question.contains(it, true) }) {
                return text("这份报告不能确认电池是否锁容。单个容量值可能采用不同统计口径，不能当作设计容量、满充容量或健康度。需要可比的官方容量检测和循环记录；先查看官方电池检测结果，再决定是否需要售后核查。",
                    "This report cannot confirm an artificial battery capacity limit. A single capacity value may use a different measurement basis; it is not proof of design capacity, full-charge capacity or health. Comparable capacity and cycle records are needed. Start with an official battery test before deciding on service.")
            }
            return text("单凭耗电报告不能判断电池是否该换；还需要可信的容量或循环信息。可先做一次官方电池检测。",
                "A drain report cannot establish whether the battery needs replacement; trustworthy capacity or cycle evidence is missing. An official battery test can clarify this.")
        }
        val window = snapshot.system.batteryDrainWindow?.takeIf(::validWindow)
        val isRate = intent == PowerQuestionIntent.DRAIN_RATE || (intent == PowerQuestionIntent.OTHER && asksRuntime(question))
        val asksConsumption = PowerAnalysisPreflight.asksConsumptionRanking(question)
        val asksBackground = PowerAnalysisPreflight.asksBackgroundConsumptionRanking(question)
        val parts = mutableListOf<String>()
        if (isRate) {
            if (window == null) {
                parts += text("这份报告没有可用的平均耗电速度，暂时不能判断快慢。可在 APA 完成一次未充电续航观察。",
                    "This report has no valid average drain rate, so speed cannot be assessed. One unplugged observation in APA can provide a measurement.")
            } else {
                val hours = window.durationMillis / 3_600_000.0
                parts += text("自上次充满后累计电池运行 ${duration(window.durationMillis, en)}，平均耗电 ${range(window.drainMah / hours, window.drainUpperMah / hours)} mAh/小时（${range(window.drainMah / window.capacityMah / hours * 100, window.drainUpperMah / window.capacityMah / hours * 100)}%/小时）。",
                    "Since the last full charge: ${duration(window.durationMillis, en)} on battery, averaging ${range(window.drainMah / hours, window.drainUpperMah / hours)} mAh/hour (${range(window.drainMah / window.capacityMah / hours * 100, window.drainUpperMah / window.capacityMah / hours * 100)}%/hour).")
                parts += text("缺少相近使用条件的对照，不能判断是否比平时快；这个平均值不代表今天全天或连续亮屏使用。",
                    "Without a comparable usage baseline, this cannot establish fast or slow drain; it is not today's full-day or continuous screen-on rate.")
                if (asksRuntime(question)) parts += projectionDetails(window, language)
                else if (window.durationMillis < MIN_PROJECTION_MS) parts += text(
                    "统计不足 2 小时，只能参考这段时间的速率，不外推完整续航。",
                    "The window is under 2 hours; use only this measured rate, without projecting full runtime.")
            }
        } else if (asksConsumption) {
            val apps = AppPowerRanking.comparableApps(snapshot)
            val highest = apps.firstOrNull()?.estimatedPowerMah
            if (highest == null) {
                parts += text("暂无可归属到单个应用的有效耗电估算，不能选出最费电应用；共享／系统组不能拆给单个应用。",
                    "No usable app-level consumption estimate identifies a winner; shared/system groups cannot be split into apps.")
            } else {
                val tied = apps.takeWhile { it.estimatedPowerMah == highest }
                val names = tied.take(3).joinToString(text("、", ", ")) {
                    "${it.displayNames.firstOrNull() ?: it.packageNames.first()} (UID ${it.uid ?: "?"})"
                }
                val suffix = if (tied.size > 3) text("等 ${tied.size} 项", " and ${tied.size - 3} others") else ""
                parts += if (tied.size > 1) text("这份报告中，可归属到单个应用的估算耗电并列最多的是 $names$suffix，各 ${decimal(highest)} mAh。",
                    "In this report, $names$suffix tie for the highest app-level estimated consumption, at ${decimal(highest)} mAh each.")
                else text("这份报告中，可归属到单个应用的估算耗电最多的是 $names：${decimal(highest)} mAh。",
                    "In this report, $names has the highest app-level estimated consumption: ${decimal(highest)} mAh.")
                parts += if (window != null) text("统计是自上次充满后累计电池运行 ${duration(window.durationMillis, en)}，不是今天全天。",
                    "The window is since the last full charge, with ${duration(window.durationMillis, en)} on battery; not today's full day.")
                else text("报告窗口未确认，不能把这些估算当成今天的耗电。", "The report window is unconfirmed; these estimates cannot represent today's usage.")
                parts += text("耗电最多不等于异常；共享／系统组和统计口径冲突项另列，不拆给某个应用。",
                    "Highest consumption does not prove an anomaly; shared/system groups and conflicting estimates are listed separately, not assigned to an app.")
            }
        } else if (asksBackground) {
            val apps=AppPowerRanking.comparableBackgroundApps(snapshot)
            val highest=apps.firstOrNull()?.backgroundPowerMah
            if(highest==null) parts+=text("暂无可归属到单个应用的有效后台耗电估算；不能用总耗电或唤醒次数代替后台耗电。",
                "No usable app-level background estimate is available; total consumption or wakeup counts cannot substitute for background consumption.")
            else {
                val tied=apps.takeWhile { it.backgroundPowerMah==highest }
                val names=tied.take(3).joinToString(text("、",", ")) { "${it.displayNames.firstOrNull() ?: it.packageNames.first()} (UID ${it.uid ?: "?"})" }
                val extra=if(tied.size>3) text("等 ${tied.size} 项"," and ${tied.size-3} others") else ""
                parts+=text("可归属到单个应用的后台估算耗电${if(tied.size>1) "并列" else ""}最多的是 $names$extra：${decimal(highest)} mAh${if(tied.size>1) "（各）" else ""}。",
                    "$names$extra ${if(tied.size>1) "tie for" else "has"} the highest app-level background estimate: ${decimal(highest)} mAh${if(tied.size>1) " each" else ""}.")
                parts+=text("后台耗电最多不等于异常；共享／系统组及口径冲突不拆给某应用，也不把状态计时当作完整后台运行时长。",
                    "Highest background consumption does not prove an anomaly; shared/system groups and conflicts are not assigned to an app, and state timing is not total background runtime.")
                if(highest==0.0) parts+=text("报告所列可归属的后台估算均为 0.0 mAh；这不代表实际没有后台活动或耗电，不能据此确认正常。",
                    "The attributable background estimates are all 0.0 mAh; this does not prove no actual background activity or drain, or establish normality.")
                parts+=if(window!=null) text("这是自上次充满后的统计，不代表今天全天。","This is since the last full charge, not today's full day.")
                    else text("报告窗口未确认，不能代表今天的后台耗电。","The report window is unconfirmed; it cannot represent today's background usage.")
            }
        } else if (intent == PowerQuestionIntent.ATTRIBUTION) {
            val candidates = snapshot.localVerdict?.backgroundSuspects.orEmpty()
            val candidate = candidates.firstOrNull()
            if (candidate == null) parts += text("现有证据不足以确认哪个应用造成后台异常；耗电排行只能说明消耗多少。",
                "The evidence cannot confirm which app causes abnormal background drain; a drain ranking only shows consumption.")
            else {
                val group = candidate.packageNames.size != 1 || (candidate.uid ?: 10_000) < 10_000
                val label = if (group) text("共享／系统 UID ${candidate.uid ?: "未知"}", "shared/system UID ${candidate.uid ?: "unknown"}")
                    else "${candidate.displayNames.firstOrNull() ?: candidate.packageNames.first()} (UID ${candidate.uid ?: "?"})"
                parts += text("$label 有待核查线索：", "$label has evidence to check: ") +
                    candidate.facts.take(2).joinToString(text("；", "; ")) { PowerDiagnosticReportBuilder.factText(it, language) } + "."
                parts += if (group) text("这是整组数据，不能拆给某一个应用，也不能据此认定元凶。", "This is group evidence; it cannot be assigned to one app or establish a culprit.")
                    else text("这是待核查对象，尚未证明它是耗电原因；具体限制和建议见报告详情。", "This is a candidate to check, not a confirmed cause; review its evidence limits and advice in the report details.")
                if (candidates.size > 1) parts += text("另有 ${candidates.size - 1} 个待核查对象，见报告详情。", "${candidates.size - 1} other candidates need checking; see report details.")
            }
        } else {
            parts += text("这份报告提供耗电与后台线索，不能单独确定你描述的问题原因；可以问“耗电速度”或“哪个应用后台耗电”。",
                "This report supplies drain and background evidence, but cannot establish the cause of this issue alone. You can ask about drain rate or background app consumption.")
        }
        val conflicts = snapshot.apps.mapNotNull { PowerEvidenceConsistency.issue(it, window, language) }.distinct()
        if (conflicts.isNotEmpty()) parts += text("统计口径待核对：", "Measurement basis needs verification: ") + conflicts.first() +
            text("；这些估算不能用于认定应用异常${if (conflicts.size > 1) "，另有 ${conflicts.size - 1} 项冲突见详情" else ""}。",
                "; these estimates cannot establish an app anomaly${if (conflicts.size > 1) "; ${conflicts.size - 1} more conflicts are in details" else ""}.")
        // A rate question still retains an existing risk warning without turning it into attribution.
        if ((isRate || asksConsumption || asksBackground) && snapshot.localVerdict?.backgroundSuspects?.isNotEmpty() == true) parts += text(
            "报告还列有待核查的后台风险，见详情；它们尚不是已确认的耗电原因。",
            "The report also contains background risks to check in details; these are not confirmed drain causes.")
        return parts.joinToString("\n")
    }

    fun swellingWarning(question: String, language: AppLanguage): String? {
        val deniesSwelling = listOf("没有鼓包", "没鼓包", "未鼓包", "没有出现鼓包", "not swollen", "isn't swollen", "not swelling", "no swelling")
            .any { question.contains(it, ignoreCase = true) }
        if (deniesSwelling || listOf("鼓包", "swollen", "swelling").none { question.contains(it, ignoreCase = true) }) return null
        return if (language == AppLanguage.EN)
            "If the battery is actually swollen: Stop charging and using the phone and have it professionally inspected. This drain report cannot confirm swelling."
        else "你提到电池鼓包；若确有鼓包，应停止充电和使用，交给专业维修人员检查。APA 不能通过这份耗电报告确认鼓包。"
    }

    fun projectionDetails(window: BatteryDrainWindowEvidence, language: AppLanguage): String {
        val en = language == AppLanguage.EN
        if (!validWindow(window)) return if (en) "No valid runtime projection." else "数据无效，不能外推续航。"
        if (window.durationMillis < MIN_PROJECTION_MS) return if (en) "The window is under 2 hours; no full-runtime projection." else "统计不足 2 小时，不外推完整续航。"
        val hours = window.durationMillis / 3_600_000.0
        val low = window.capacityMah / (window.drainUpperMah / hours)
        val high = window.capacityMah / (window.drainMah / hours)
        if (!low.isFinite() || !high.isFinite()) return if (en) "No valid runtime projection." else "数据不足，不能外推续航。"
        val value = range(low, high)
        return if (en) "Full-battery extrapolation: $value hours; usage scene and standby share are unknown; not remaining or continuous screen-on runtime."
            else "从满电外推约 $value 小时，使用场景和待机占比未知；不是剩余续航，也不是连续亮屏时长。"
    }

    private fun validWindow(w: BatteryDrainWindowEvidence) = DrainRateInterpretation.validWindow(w)

    private fun asksRuntime(question: String) = listOf("续航", "还能用多久", "能用几小时", "runtime", "battery life", "battery last", "will it last", "can it last", "how long can i use", "how long will my phone last").any {
        question.contains(it, ignoreCase = true)
    }
    private fun range(low: Double, high: Double) = if (low == high) decimal(low) else "${decimal(low)}–${decimal(high)}"
    private fun decimal(value: Double) = String.format(Locale.US, "%.1f", value)
    private fun duration(ms: Long, en: Boolean): String {
        val s = ms / 1000
        return if (en) "${s / 3600} h ${s / 60 % 60} min ${s % 60} s"
            else "${s / 3600}小时${s / 60 % 60}分钟${s % 60}秒"
    }
}
