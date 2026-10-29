package com.aegis.apa.localization

import com.aegis.apa.model.*

/** Shared presentation of import stages; does not grant evidence or alter the report. */
object BugReportImportFeedback {
    fun reading(bytes: Long, language: AppLanguage): String = if (language == AppLanguage.EN)
        "Reading file… ${bytes.coerceAtLeast(0) / (1024 * 1024)} MiB read" else "正在读取文件… 已读取 ${bytes.coerceAtLeast(0) / (1024 * 1024)} MiB"
    fun parsing(language: AppLanguage): String = if (language == AppLanguage.EN) "Parsing diagnostic data…" else "正在解析诊断数据…"
    fun completed(snapshot: PowerDiagnosticSnapshot, language: AppLanguage): String {
        if (snapshot.inputSource != DiagnosticInputSource.BUGREPORT) return ""
        val en = language == AppLanguage.EN
        fun text(zh: String, english: String) = if (en) english else zh
        val power = snapshot.system.batteryDrainWindow != null || snapshot.apps.any { app ->
            listOf(app.estimatedPowerMah, app.backgroundPowerMah).any { it != null && it.isFinite() && it >= 0 }
        }
        val hardware = snapshot.reportHardware
        return buildList {
            add(if (power) text("系统报告已导入，耗电诊断按已读字段显示。", "System report imported; power diagnostics use the available fields.")
                else text("报告已读取，但没有可用的耗电统计。可尝试系统分享的完整报告；读取完成不代表已获得诊断依据。",
                    "Report read, but no usable power statistics were found. Try the complete system-shared report; a completed read is not diagnostic evidence."))
            if (hardware != null && hardware.status !in setOf(DiagnosticSourceStatus.AVAILABLE, DiagnosticSourceStatus.TRUNCATED)) {
                add(text("硬件来源未成功读取，不能确认厂商。", "The hardware source could not be read successfully; vendors cannot be confirmed."))
            } else {
                val missing = buildList {
                    if (hardware?.ramVendor.isNullOrBlank()) add(text("RAM 厂商字段", "RAM vendor fields"))
                    if (hardware?.storageVendor.isNullOrBlank()) add(text("存储厂商字段", "storage vendor fields"))
                }
                if (missing.isNotEmpty()) add(text("缺少可识别的${missing.joinToString("、")}；厂商暂时未知。",
                    "Missing identifiable ${missing.joinToString(" and ")}; these vendors remain unknown."))
            }
            if (hardware?.status == DiagnosticSourceStatus.TRUNCATED || snapshot.sources.values.any { it.status == DiagnosticSourceStatus.TRUNCATED } ||
                snapshot.evidenceCoverage.fields.values.any { it == EvidenceFieldStatus.TRUNCATED }) add(text(
                "部分来源不完整，只能参考已读字段，不能据此完整归因。",
                "Some sources are incomplete; only retained fields are available, so complete attribution is not supported."))
        }.joinToString("\n")
    }
}
