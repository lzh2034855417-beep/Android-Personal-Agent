package com.aegis.apa.model

import com.aegis.apa.localization.AppLanguage

/** Current inputs carry a measured window, but no matched comparison baseline. */
internal object DrainRateInterpretation {
    fun validWindow(w: BatteryDrainWindowEvidence): Boolean {
        if (w.durationMillis <= 0 || !w.capacityMah.isFinite() || w.capacityMah <= 0 ||
            !w.drainMah.isFinite() || w.drainMah < 0 || !w.drainUpperMah.isFinite() ||
            w.drainUpperMah <= 0 || w.drainUpperMah < w.drainMah || w.drainUpperMah > w.capacityMah) return false
        val hours = w.durationMillis / 3_600_000.0
        return (w.drainMah / hours).let { it.isFinite() && it >= 0 } &&
            (w.drainUpperMah / hours).let { it.isFinite() && it > 0 }
    }
    fun limitation(language: AppLanguage): String = if (language == AppLanguage.EN) {
        "Without a comparison under similar usage conditions, this rate alone cannot show whether drain is fast or slow; it describes only this measured window, not continuous screen-on use or today's full day."
    } else {
        "没有相近使用条件的对照，不能仅凭这个速率判断耗电快慢；它只说明本次统计时段，不代表连续亮屏使用或今天全天。"
    }

    fun modelInstruction(language: AppLanguage): String = if (language == AppLanguage.EN) {
        "A valid rate does not establish a comparable baseline. The supplied diagnostic has no matched comparison baseline: do not label the rate fast, slow, normal or abnormal, or treat missing anomaly evidence as proof of normal drain. Report the measured rate and known window; do not invent a baseline from model knowledge, a ranking, battery size or an unsupported user claim. Do not require another observation solely because a baseline is missing."
    } else {
        "有效速率不等于有可比基线。本次诊断没有相近使用条件的对照，不能仅凭速率判断快、慢、正常或异常，也不能把没有异常证据当成耗电正常的证明。直接报告实测速率与已知窗口；不要从模型常识、排行、电池容量或未经核对的用户说法编造基线。不因缺少基线就要求再次观察。"
    }
}
