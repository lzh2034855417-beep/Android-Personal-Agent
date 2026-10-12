package com.aegis.apa.model.evidence

import com.aegis.apa.model.DiagnosticInputSource
import com.aegis.apa.model.DiagnosticSourceStatus
import java.time.Instant
import java.util.Collections

internal fun <T> evidenceList(values: Collection<T>): List<T> = Collections.unmodifiableList(ArrayList(values))

enum class EvidenceMetric { WINDOW_DURATION, WINDOW_CAPACITY, WINDOW_DRAIN, DRAIN_RATE, PERCENT_RATE,
    APP_TOTAL, APP_BACKGROUND, APP_FOREGROUND, WAKELOCK_DURATION, WAKEUPS, ALARMS, JOBS }
enum class EvidenceUnit { MAH, MAH_PER_HOUR, PERCENT_PER_HOUR, MILLISECONDS, COUNT }
enum class EvidenceOrigin { SYSTEM_RECORD, SYSTEM_ESTIMATE, LOCAL_CALCULATION, DIRECT_MEASUREMENT, USER_DECLARATION }
enum class EvidenceState { PRESENT, MISSING, INVALID }
enum class DiagnosisWindowKind { SINCE_FULL_CHARGE }

data class NumericEvidence(val lower: Double, val upper: Double, val unit: EvidenceUnit) {
    init { require(lower.isFinite() && upper.isFinite() && lower >= 0 && upper >= lower) }
}
data class DiagnosisWindow(val id: String, val kind: DiagnosisWindowKind, val durationMillis: Long,
    val startedAt: Instant? = null, val endedAt: Instant? = null)

class EvidenceSubject(val uid: Int? = null, packages: List<String> = emptyList(),
    displayNames: List<String> = emptyList(), val isGroup: Boolean = false) {
    val packages = evidenceList(packages)
    val displayNames = evidenceList(displayNames)
}

class DiagnosisEvidenceFact(val id: String, val metric: EvidenceMetric, val subject: EvidenceSubject,
    val value: NumericEvidence?, val state: EvidenceState, val origin: EvidenceOrigin,
    val source: String, val sourceStatus: DiagnosticSourceStatus?, val windowId: String?,
    /** Logical field path, never a raw report URI, log line, account or serial. */
    val fieldPath: String, inputFactIds: List<String> = emptyList(), conflictIds: List<String> = emptyList()) {
    val inputFactIds = evidenceList(inputFactIds)
    val conflictIds = evidenceList(conflictIds)
}

class DiagnosisEvidenceBundle(val schemaVersion: Int = 1, val revision: String,
    val sampledAt: Instant, val inputSource: DiagnosticInputSource?, val window: DiagnosisWindow?,
    facts: List<DiagnosisEvidenceFact>, gaps: List<String>, conflicts: List<String>) {
    val facts = evidenceList(facts)
    val gaps = evidenceList(gaps)
    val conflicts = evidenceList(conflicts)
    init { require(facts.map { it.id }.distinct().size == facts.size) }
}
