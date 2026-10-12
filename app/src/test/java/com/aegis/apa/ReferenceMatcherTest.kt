package com.aegis.apa

import com.aegis.apa.agent.reference.*
import org.junit.Assert.*
import org.junit.Test

class ReferenceMatcherTest {
    private val conditions=ReferenceConditions(350.0,"Wi-Fi",25.0,"1080p120Hz")
    private fun reference(brand:String="vivo",scenario:String="video",system:String="OriginOS4",approved:Boolean=true)=
        ApprovedBatteryReference("r1",brand,"X100",system,"method1",scenario,400.0,"P","https://example.org/test",
            "2026-01-10",conditions,"5000mAh",approved)
    private fun observation(scenario:String="video",system:String="OriginOS4",conditions:ReferenceConditions=this.conditions)=
        ReferenceObservation("vivo","X100",system,"method1",scenario,ReferenceMetric.FULL_DISCHARGE_RUNTIME,
            conditions,"5000mAh")
    @Test fun exactKnownConditionsMatchAndRemainReferenceNotAnomaly() {
        val result=ReferenceMatcher.match(reference(),observation())
        assertEquals(ReferenceMatchKind.MATCHED,result.kind)
        assertEquals("r1",result.referenceId)
    }
    @Test fun mixedRuntimeCannotCompareVideoAndCumulativeRates() {
        assertEquals(ReferenceMatchKind.DESCRIPTIVE_ONLY,ReferenceMatcher.match(reference(scenario="mixed"),observation()).kind)
        assertEquals(ReferenceMatchKind.DESCRIPTIVE_ONLY,ReferenceMatcher.match(reference(),observation().copy(metric=ReferenceMetric.CUMULATIVE_DRAIN_RATE)).kind)
    }
    @Test fun missingBrightnessOrDifferentSystemIsOnlyPartial() {
        val missing=ReferenceMatcher.match(reference(),observation(conditions=conditions.copy(brightnessNits=null)))
        assertEquals(ReferenceMatchKind.PARTIAL_MATCH,missing.kind)
        assertTrue(missing.limits.contains("brightness_nits"))
        assertEquals(ReferenceMatchKind.PARTIAL_MATCH,ReferenceMatcher.match(reference(),observation(system="OriginOS5")).kind)
    }
    @Test fun variantsWrongDevicesAndExcludedBrandsCannotMatch() {
        assertEquals(ReferenceMatchKind.REJECTED,ReferenceMatcher.match(reference(),observation().copy(model="X100 Pro")).kind)
        assertEquals(ReferenceMatchKind.DESCRIPTIVE_ONLY,ReferenceMatcher.match(reference(),observation().copy(batteryVariant=null)).kind)
        assertEquals(ReferenceMatchKind.REJECTED,ReferenceMatcher.match(reference(brand="Huawei"),observation().copy(brand="Huawei")).kind)
        assertEquals(ReferenceMatchKind.REJECTED,ReferenceMatcher.match(reference(approved=false),observation()).kind)
        assertEquals(ReferenceMatchKind.REJECTED,ReferenceMatcher.match(reference(),observation().copy(model="17pm")).kind)
    }
    @Test fun emptyCatalogIsValidAndMetadataCannotMasqueradeAsEnabledBaselines() {
        val raw=mapOf("schemaVersion" to 1,"catalogRevision" to "r","researchRecordCount" to 70,
            "publishers" to listOf("极客湾","小白测评"),"records" to emptyList<Any>())
        val catalog=ApprovedReferenceCatalog.decode(raw)
        assertNotNull(catalog);assertEquals(70,catalog!!.researchRecordCount);assertTrue(catalog.records.isEmpty())
        assertNull(ApprovedReferenceCatalog.decode(raw+mapOf("schemaVersion" to 999)))
    }
}
