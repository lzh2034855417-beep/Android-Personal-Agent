package com.aegis.apa.tool.evidence

import com.aegis.apa.agent.PowerEvidenceConsistency
import com.aegis.apa.model.*
import com.aegis.apa.model.evidence.*
import java.security.MessageDigest

/** Derived, immutable evidence. It retains parser uncertainty, never infers report ownership. */
object PowerEvidenceAdapter {
    fun from(snapshot: PowerDiagnosticSnapshot): DiagnosisEvidenceBundle {
        val facts = mutableListOf<DiagnosisEvidenceFact>()
        val gaps = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        val sourceStatus = snapshot.sources["batterystats"]?.status
        if (sourceStatus != DiagnosticSourceStatus.AVAILABLE) gaps += "batterystats:${sourceStatus ?: "UNKNOWN"}"
        val rawWindow = snapshot.system.batteryDrainWindow
        val usableWindow = rawWindow?.takeIf { w -> w.durationMillis > 0 && w.capacityMah.isFinite() &&
            w.capacityMah > 0 && w.drainMah.isFinite() && w.drainMah > 0 &&
            w.drainUpperMah.isFinite() && w.drainUpperMah >= w.drainMah }
        val window = usableWindow?.let { DiagnosisWindow("window:charged",DiagnosisWindowKind.SINCE_FULL_CHARGE,it.durationMillis) }
        if (window == null) gaps += "window:unavailable_or_invalid"
        fun add(id: String, metric: EvidenceMetric, number: Double?, unit: EvidenceUnit,
            subject: EvidenceSubject = EvidenceSubject(), upper: Double? = number,
            origin: EvidenceOrigin = EvidenceOrigin.SYSTEM_ESTIMATE, inputs: List<String> = emptyList(),
            issues: List<String> = emptyList(), source:String="batterystats") {
            val present = number != null && upper != null && number.isFinite() && upper.isFinite() && number >= 0 && upper >= number
            facts += DiagnosisEvidenceFact(id,metric,subject,
                if (present) NumericEvidence(number!!,upper!!,unit) else null,
                if (present) EvidenceState.PRESENT else if (number == null) EvidenceState.MISSING else EvidenceState.INVALID,
                origin,source,snapshot.sources[source]?.status,if(source=="batterystats") window?.id else null,
                metric.name.lowercase(),inputs,issues)
            val status=snapshot.sources[source]?.status
            if(status!=DiagnosticSourceStatus.AVAILABLE && "${source}:${status ?: "UNKNOWN"}" !in gaps) gaps+="${source}:${status ?: "UNKNOWN"}"
        }
        rawWindow?.let { w ->
            add("window:duration",EvidenceMetric.WINDOW_DURATION,w.durationMillis.toDouble(),EvidenceUnit.MILLISECONDS,origin=EvidenceOrigin.SYSTEM_RECORD)
            add("window:capacity",EvidenceMetric.WINDOW_CAPACITY,w.capacityMah,EvidenceUnit.MAH,origin=EvidenceOrigin.SYSTEM_RECORD)
            add("window:drain",EvidenceMetric.WINDOW_DRAIN,w.drainMah,EvidenceUnit.MAH,upper=w.drainUpperMah,
                origin=if (w.usesActualDrain) EvidenceOrigin.SYSTEM_RECORD else EvidenceOrigin.SYSTEM_ESTIMATE)
        }
        usableWindow?.let { w ->
            val hours = w.durationMillis / 3_600_000.0
            val inputs = listOf("window:drain","window:duration")
            add("derived:rate",EvidenceMetric.DRAIN_RATE,w.drainMah/hours,EvidenceUnit.MAH_PER_HOUR,
                upper=w.drainUpperMah/hours,origin=EvidenceOrigin.LOCAL_CALCULATION,inputs=inputs)
            add("derived:percent",EvidenceMetric.PERCENT_RATE,w.drainMah/w.capacityMah/hours*100,EvidenceUnit.PERCENT_PER_HOUR,
                upper=w.drainUpperMah/w.capacityMah/hours*100,origin=EvidenceOrigin.LOCAL_CALCULATION,inputs=inputs+"window:capacity")
        }
        snapshot.apps.forEachIndexed { index, app ->
            val subject = EvidenceSubject(app.uid,app.packageNames,app.displayNames,
                app.sharedUid || app.packageNames.size != 1 || (app.uid ?: Int.MAX_VALUE) < 10000)
            val issue = PowerEvidenceConsistency.issue(app,rawWindow)
            val issueIds = if (issue == null) emptyList() else listOf("conflict:app:$index")
            if (issue != null) conflicts += "${issueIds.single()}:$issue"
            val prefix = "app:$index:${app.uid ?: "unknown"}"
            add("$prefix:total",EvidenceMetric.APP_TOTAL,app.estimatedPowerMah,EvidenceUnit.MAH,subject,issues=issueIds)
            add("$prefix:background",EvidenceMetric.APP_BACKGROUND,app.backgroundPowerMah,EvidenceUnit.MAH,subject,issues=issueIds)
            add("$prefix:foreground",EvidenceMetric.APP_FOREGROUND,app.foregroundPowerMah,EvidenceUnit.MAH,subject,issues=issueIds)
            for ((metric, value) in listOf(EvidenceMetric.WAKELOCK_DURATION to app.wakeLockDurationMillis,
                EvidenceMetric.WAKEUPS to app.wakeupCount, EvidenceMetric.ALARMS to app.alarmCount, EvidenceMetric.JOBS to app.jobCount)) {
                if (value != null) add("$prefix:${metric.name}",metric,value.toDouble(),
                    if (metric == EvidenceMetric.WAKELOCK_DURATION) EvidenceUnit.MILLISECONDS else EvidenceUnit.COUNT,
                    subject,origin=EvidenceOrigin.SYSTEM_RECORD,
                    source=when(metric) { EvidenceMetric.WAKEUPS,EvidenceMetric.ALARMS->"alarm";EvidenceMetric.JOBS->"jobscheduler";else->"batterystats" })
            }
        }
        // Length-delimited fields prevent subject/name delimiters from creating ambiguous revisions.
        val canonical = buildString {
            fun field(value: Any?) { val s=value?.toString() ?: "<null>"; append(s.length).append(':').append(s) }
            field(1); field(snapshot.sampledAtInstant); field(snapshot.collectionDurationMillis); field(snapshot.inputSource)
            field(snapshot.verificationMetadata?.reportedAt);field(snapshot.verificationMetadata?.device)
            snapshot.verificationMetadata?.windowsBySource?.toSortedMap()?.forEach { (key,value)->field(key);field(value) }
            snapshot.sources.toSortedMap().forEach { (key,v) -> field(key);field(v.status) }
            snapshot.evidenceCoverage.fields.toSortedMap(compareBy { it.name }).forEach { (k,v)->field(k);field(v) }
            facts.forEach { f -> field(f.id);field(f.metric);field(f.state);field(f.value);field(f.origin);field(f.windowId)
                field(f.subject.uid);field(f.subject.isGroup);field(f.subject.packages.size);f.subject.packages.forEach(::field)
                field(f.subject.displayNames.size);f.subject.displayNames.forEach(::field)
                field(f.conflictIds.size);f.conflictIds.forEach(::field);field(f.inputFactIds.size);f.inputFactIds.forEach(::field) }
            gaps.forEach(::field);conflicts.forEach(::field)
        }
        val revision = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return DiagnosisEvidenceBundle(revision=revision,sampledAt=snapshot.sampledAtInstant,
            inputSource=snapshot.inputSource,window=window,facts=facts,gaps=gaps,conflicts=conflicts)
    }
}
