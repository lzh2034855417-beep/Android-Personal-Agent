package com.aegis.apa.agent

import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.PowerDiagnosticSnapshot

/** The local attached-report expression, shared with offline acceptance. */
object AttachedReportAnswerBuilder {
    fun core(request: DiagnosisRequest): String =
        LocalPowerAnswerBuilder.swellingWarning(request.plan.originalQuestion, request.language) ?: request.renderLocal()

    fun ranking(snapshot: PowerDiagnosticSnapshot, question: String, language: AppLanguage): String? =
        ranking(snapshot, DiagnosisEngine.prepare(snapshot, question, language))

    fun ranking(snapshot: PowerDiagnosticSnapshot, request: DiagnosisRequest): String? =
        if (LocalPowerAnswerBuilder.swellingWarning(request.plan.originalQuestion, request.language) == null &&
            request.plan.questions.any { it.topic == DiagnosisTopic.TOTAL_CONSUMPTION &&
                AppSubjectResolver.resolve(it.text, snapshot.apps).state == AppSubjectState.DEVICE })
            AppPowerRanking.build(snapshot, request.language) else null

    fun build(snapshot: PowerDiagnosticSnapshot, request: DiagnosisRequest): String =
        core(request) + (ranking(snapshot, request)?.let { "\n\n$it" } ?: "")
}
