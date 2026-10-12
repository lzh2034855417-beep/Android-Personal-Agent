package com.aegis.apa.agent.diagnosis

import com.aegis.apa.agent.PowerEvidenceConsistency
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.PowerDiagnosticSnapshot
import java.util.Locale

internal object AppSubjectAnswer {
    fun build(selection:AppSubjectResolution,topic:DiagnosisTopic,snapshot:PowerDiagnosticSnapshot,language:AppLanguage):String {
        val en=language==AppLanguage.EN
        fun text(zh:String,english:String)=if(en) english else zh
        if(selection.state==AppSubjectState.MISSING) return text("在这份报告中未找到可对应的应用或 UID：${selection.label}；不能改用整机数据代答。",
            "The requested app or UID was not found in this report: ${selection.label}; whole-phone data cannot substitute for it.")
        if(selection.state==AppSubjectState.AMBIGUOUS) return text("找到多个对应对象：", "Multiple subjects match: ")+selection.rows.joinToString(" / ") {
            "${it.displayNames.firstOrNull() ?: it.packageNames.joinToString()} (UID ${it.uid ?: "?"})" }+text("。请选择具体应用或 UID；这些对象的耗电不合并。",
                ". Select the app or UID; their consumption is not combined.")
        if(selection.state==AppSubjectState.CONFLICTING) return text("${selection.label} 对应同一 UID 的多条估算不一致，统计口径待核对；不任取第一条或相加，也不能据此判断耗电速度或异常。",
            "${selection.label} has inconsistent repeated estimates for the same UID; verify their measurement basis. Do not arbitrarily select or sum rows, or infer drain speed or an anomaly.")
        val app=selection.rows.single()
        val label="${app.displayNames.firstOrNull() ?: app.packageNames.joinToString()} (UID ${app.uid ?: "?"})"
        val group=app.sharedUid || app.packageNames.size!=1 || (app.uid!=null && app.uid<10000)
        val lead=if(group) text("$label 属于共享／系统组，只能看整组估算，不能拆给该应用。", "$label is a shared/system group; its estimate cannot be assigned to that app.") else label
        if(topic==DiagnosisTopic.ACTION) return lead+text("：仅凭耗电估算不能决定关闭或限制它；需要对应异常证据，并由你决定操作。",
            ": a consumption estimate alone cannot justify stopping or restricting it; corresponding anomaly evidence and your decision are required.")
        fun value(v:Double?)=v?.takeIf { it.isFinite() && it>=0 }?.let { String.format(Locale.US,"%.1f mAh",it) }
        val parts=mutableListOf(lead)
        parts+=text("系统估算总耗电：", "System-estimated total consumption: ")+(value(app.estimatedPowerMah) ?: text("未提供", "unavailable"))
        if(topic in setOf(DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.BACKGROUND_CONSUMPTION,DiagnosisTopic.BACKGROUND_RISK))
            parts+=text("系统估算后台耗电：", "System-estimated background consumption: ")+(value(app.backgroundPowerMah) ?: text("未提供", "unavailable"))
        if(app.backgroundPowerMah==0.0) parts+=text("后台估算为零不证明实际没有后台活动或异常。", "A zero background estimate does not prove no actual background activity or anomaly.")
        PowerEvidenceConsistency.issue(app,snapshot.system.batteryDrainWindow,language)?.let { parts+=it }
        parts+=if(snapshot.system.batteryDrainWindow!=null) text("这是自上次充满后的累计估算，不代表今天全天。", "These are cumulative estimates since the last full charge, not today's full day.")
            else text("统计窗口未确认。", "The reporting window is unconfirmed.")
        parts+=if(topic==DiagnosisTopic.DRAIN_RATE || topic==DiagnosisTopic.RUNTIME) text("缺少应用自身有效的耗电观察时长与相近场景对照，不能算它的耗电速度或判定快慢；整机平均不能代替。",
            "There is no valid app-specific observation duration and comparable scenario baseline; its drain speed or normality cannot be established using the whole-phone average.")
            else text("这些估算不能单独确认该应用异常或造成问题的原因。", "These estimates alone do not establish an app anomaly or the cause of the issue.")
        return parts.joinToString("\n")
    }
}
