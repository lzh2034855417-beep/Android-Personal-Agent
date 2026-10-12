package com.aegis.apa.agent.reference

import com.aegis.apa.model.evidence.evidenceList
import java.text.Normalizer

data class ReferenceConditions(val brightnessNits:Double?,val network:String?,val ambientTemperatureC:Double?,val resolutionRefresh:String?)
enum class ReferenceMetric { FULL_DISCHARGE_RUNTIME, CUMULATIVE_DRAIN_RATE }
data class ApprovedBatteryReference(val id:String,val brand:String,val model:String,val systemVersion:String,
    val methodVersion:String,val scenario:String,val runtimeMinutes:Double,val publisher:String,val sourceUrl:String,
    val testDate:String,val conditions:ReferenceConditions,val batteryVariant:String?,val approved:Boolean)
data class ReferenceObservation(val brand:String,val model:String,val systemVersion:String?,val methodVersion:String?,
    val scenario:String?,val metric:ReferenceMetric,val conditions:ReferenceConditions,val batteryVariant:String?)
enum class ReferenceMatchKind { MATCHED, PARTIAL_MATCH, DESCRIPTIVE_ONLY, REJECTED }
class ReferenceMatch(val kind:ReferenceMatchKind,val referenceId:String,limits:List<String>) { val limits=evidenceList(limits) }

object ReferenceMatcher {
    internal fun normalized(value:String?)=value?.let { Normalizer.normalize(it,Normalizer.Form.NFKC).trim().lowercase().replace(Regex("\\s+"),"") } ?: ""
    internal fun known(value:String?)=normalized(value).let { it.isNotEmpty() && it !in setOf("unknown","not_verified","notverified","n/a","na","未知","待核对","未确认") }
    internal fun brand(value:String)=when(normalized(value)) {
        "苹果","apple"->"apple";"华为","huawei"->"huawei";"荣耀","honor"->"honor"
        "小米","xiaomi"->"xiaomi";"红米","redmi"->"redmi";"一加","oneplus"->"oneplus";"真我","realme"->"realme"
        else->normalized(value)
    }
    private fun model(value:String,brand:String):String {
        val normalized=normalized(value)
        val aliases=when(brand) { "xiaomi"->listOf("xiaomi","小米");"redmi"->listOf("redmi","红米")
            "oneplus"->listOf("oneplus","一加");"realme"->listOf("realme","真我");else->listOf(brand) }
        return aliases.firstOrNull { normalized.startsWith(it) && normalized.length>it.length }?.let { normalized.removePrefix(it) } ?: normalized
    }
    fun match(reference:ApprovedBatteryReference,observation:ReferenceObservation):ReferenceMatch {
        fun result(kind:ReferenceMatchKind,vararg reasons:String)=ReferenceMatch(kind,reference.id,reasons.toList())
        val b=brand(reference.brand)
        if(!reference.approved || b in setOf("apple","huawei") || !reference.runtimeMinutes.isFinite() || reference.runtimeMinutes<=0)
            return result(ReferenceMatchKind.REJECTED,"reference_not_eligible")
        if(!known(observation.brand) || !known(observation.model) || Regex("\\d+(?:pm|p)").matches(normalized(observation.model)))
            return result(ReferenceMatchKind.REJECTED,"ambiguous_device")
        if(b!=brand(observation.brand) || model(reference.model,b)!=model(observation.model,b))
            return result(ReferenceMatchKind.REJECTED,"different_device")
        if(!known(observation.batteryVariant) || !known(reference.batteryVariant) || normalized(reference.batteryVariant)!=normalized(observation.batteryVariant))
            return result(ReferenceMatchKind.DESCRIPTIVE_ONLY,"battery_variant")
        if(observation.metric!=ReferenceMetric.FULL_DISCHARGE_RUNTIME || !known(observation.scenario) ||
            normalized(reference.scenario)!=normalized(observation.scenario)) return result(ReferenceMatchKind.DESCRIPTIVE_ONLY,"scenario_or_metric")
        if(known(observation.methodVersion) && normalized(reference.methodVersion)!=normalized(observation.methodVersion))
            return result(ReferenceMatchKind.DESCRIPTIVE_ONLY,"method_version")
        val limits=mutableListOf<String>()
        if(!known(observation.methodVersion)) limits+="method_version"
        if(!known(observation.systemVersion) || normalized(reference.systemVersion)!=normalized(observation.systemVersion)) limits+="system_version"
        val a=reference.conditions;val o=observation.conditions
        if(o.brightnessNits?.isFinite()!=true || o.brightnessNits<=0 || a.brightnessNits!=o.brightnessNits) limits+="brightness_nits"
        if(!known(o.network) || normalized(a.network)!=normalized(o.network)) limits+="network"
        if(o.ambientTemperatureC?.isFinite()!=true || a.ambientTemperatureC!=o.ambientTemperatureC) limits+="ambient_temperature_c"
        if(!known(o.resolutionRefresh) || normalized(a.resolutionRefresh)!=normalized(o.resolutionRefresh)) limits+="resolution_refresh_setting"
        return ReferenceMatch(if(limits.isEmpty()) ReferenceMatchKind.MATCHED else ReferenceMatchKind.PARTIAL_MATCH,reference.id,limits)
    }
}
