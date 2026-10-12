package com.aegis.apa

import com.aegis.apa.model.*
import com.aegis.apa.model.evidence.*
import com.aegis.apa.tool.evidence.PowerEvidenceAdapter
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosisEvidenceTest {
    private fun sample(apps: List<AppPowerEvidence> = emptyList(), window: BatteryDrainWindowEvidence? =
        BatteryDrainWindowEvidence(7200000, 5000.0, 100.0, true, 120.0)) =
        PowerDiagnosticSnapshot(Instant.EPOCH, 10, mapOf("batterystats" to DiagnosticSourceResult(
            "batterystats", DiagnosticSourceStatus.AVAILABLE)), apps,
            SystemPowerEvidence(batteryDrainWindow = window), emptyList(), inputSource = DiagnosticInputSource.BUGREPORT)

    @Test fun preservesRangesAndDerivationInputsWithoutInventingPrecision() {
        val bundle = PowerEvidenceAdapter.from(sample())
        val drain = bundle.facts.single { it.metric == EvidenceMetric.WINDOW_DRAIN }
        assertEquals(NumericEvidence(100.0, 120.0, EvidenceUnit.MAH), drain.value)
        val rate = bundle.facts.single { it.metric == EvidenceMetric.DRAIN_RATE }
        assertEquals(NumericEvidence(50.0, 60.0, EvidenceUnit.MAH_PER_HOUR), rate.value)
        assertEquals(EvidenceOrigin.LOCAL_CALCULATION, rate.origin)
        assertTrue(rate.inputFactIds.contains(drain.id))
        assertTrue(bundle.facts.filter { it.metric == EvidenceMetric.DRAIN_RATE }.all { it.windowId != null })
        assertEquals(DiagnosisWindowKind.SINCE_FULL_CHARGE, bundle.window?.kind)
        assertNull(bundle.window?.startedAt)
    }
    @Test fun cloneAndSharedUidSubjectsRemainDistinct() {
        val bundle = PowerEvidenceAdapter.from(sample(listOf(
            AppPowerEvidence(10292, listOf("com.tencent.mobileqq"), listOf("QQ"), 44.0),
            AppPowerEvidence(99910292, listOf("com.tencent.mobileqq"), listOf("QQ"), 27.5),
            AppPowerEvidence(1000, listOf("android","com.android.systemui"), estimatedPowerMah = 50.0, sharedUid = true))))
        val totals = bundle.facts.filter { it.metric == EvidenceMetric.APP_TOTAL }
        assertEquals(3,totals.size)
        assertEquals(setOf(10292,99910292,1000),totals.map { it.subject.uid }.toSet())
        assertTrue(totals.single { it.subject.uid == 1000 }.subject.isGroup)
        assertEquals(EvidenceOrigin.SYSTEM_ESTIMATE,totals.first().origin)
    }
    @Test fun invalidValuesAndMissingWindowDoNotCreateRates() {
        for (window in listOf(null, BatteryDrainWindowEvidence(0,5000.0,100.0,true),
            BatteryDrainWindowEvidence(7200000,5000.0,Double.NaN,true),
            BatteryDrainWindowEvidence(7200000,5000.0,120.0,true,100.0))) {
            val bundle = PowerEvidenceAdapter.from(sample(window=window))
            assertTrue(bundle.facts.none { it.metric == EvidenceMetric.DRAIN_RATE })
            assertTrue(bundle.gaps.isNotEmpty())
        }
    }
    @Test fun conflictsRetainRawEstimateAndCoverage() {
        val bundle = PowerEvidenceAdapter.from(sample(listOf(
            AppPowerEvidence(10001,listOf("com.fixture"),estimatedPowerMah=200.0,backgroundPowerMah=220.0))))
        assertTrue(bundle.conflicts.isNotEmpty())
        assertEquals(NumericEvidence(200.0,200.0,EvidenceUnit.MAH),
            bundle.facts.single { it.metric == EvidenceMetric.APP_TOTAL }.value)
        assertTrue(bundle.facts.single { it.metric == EvidenceMetric.APP_TOTAL }.conflictIds.isNotEmpty())
    }
    @Test fun bundleOwnsCollectionsAndChangesRevisionWhenEvidenceChanges() {
        val packages = mutableListOf("com.fixture")
        val apps = mutableListOf(AppPowerEvidence(10001,packages,estimatedPowerMah=10.0))
        val original = sample(apps)
        val bundle = PowerEvidenceAdapter.from(original)
        packages += "com.injected"; apps.clear()
        assertEquals(listOf("com.fixture"),bundle.facts.first { it.metric == EvidenceMetric.APP_TOTAL }.subject.packages)
        assertEquals(bundle.revision,PowerEvidenceAdapter.from(sample(listOf(
            AppPowerEvidence(10001,listOf("com.fixture"),estimatedPowerMah=10.0)))).revision)
        assertNotEquals(bundle.revision,PowerEvidenceAdapter.from(sample(listOf(
            AppPowerEvidence(10001,listOf("com.fixture"),estimatedPowerMah=11.0)))).revision)
        try { (bundle.facts as MutableList).clear(); fail("mutable bundle") } catch (_: UnsupportedOperationException) { }
    }
    @Test fun unavailableSourceIsNotMarkedAvailableOrTreatedAsMeasured() {
        val s=sample().copy(sources=mapOf("batterystats" to DiagnosticSourceResult("batterystats",DiagnosticSourceStatus.TRUNCATED)))
        val bundle=PowerEvidenceAdapter.from(s)
        assertTrue(bundle.facts.filter { it.source=="batterystats" }.all { it.sourceStatus==DiagnosticSourceStatus.TRUNCATED })
        assertTrue(bundle.gaps.any { it.contains("TRUNCATED") })
        assertTrue(bundle.facts.none { it.origin==EvidenceOrigin.DIRECT_MEASUREMENT })
    }
    @Test fun revisionDistinguishesPackageAndLabelBoundaries() {
        val a=PowerEvidenceAdapter.from(sample(listOf(AppPowerEvidence(10001,listOf("com.a","com.b"),emptyList(),10.0,sharedUid=true))))
        val b=PowerEvidenceAdapter.from(sample(listOf(AppPowerEvidence(10001,listOf("com.a"),listOf("com.b"),10.0,sharedUid=true))))
        assertNotEquals(a.revision,b.revision)
    }
    @Test fun alarmAndJobCountersKeepTheirOwnUnknownWindowsAndSourceStatuses() {
        val s=sample(listOf(AppPowerEvidence(10001,listOf("com.fixture"),wakeupCount=12,alarmCount=13,jobCount=14)))
            .copy(sources=mapOf("batterystats" to DiagnosticSourceResult("batterystats",DiagnosticSourceStatus.AVAILABLE),
                "alarm" to DiagnosticSourceResult("alarm",DiagnosticSourceStatus.TRUNCATED),
                "jobscheduler" to DiagnosticSourceResult("jobscheduler",DiagnosticSourceStatus.TIMED_OUT)))
        val b=PowerEvidenceAdapter.from(s)
        for(metric in listOf(EvidenceMetric.WAKEUPS,EvidenceMetric.ALARMS)) {
            val f=b.facts.single { it.metric==metric };assertEquals("alarm",f.source)
            assertEquals(DiagnosticSourceStatus.TRUNCATED,f.sourceStatus);assertNull(f.windowId)
        }
        val job=b.facts.single { it.metric==EvidenceMetric.JOBS }
        assertEquals("jobscheduler",job.source);assertEquals(DiagnosticSourceStatus.TIMED_OUT,job.sourceStatus);assertNull(job.windowId)
    }
}
