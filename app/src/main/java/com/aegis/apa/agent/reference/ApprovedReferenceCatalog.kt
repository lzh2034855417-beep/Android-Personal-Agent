package com.aegis.apa.agent.reference

import com.aegis.apa.agent.GuidedAndroidJson
import com.aegis.apa.agent.guidedUtf8Size
import com.aegis.apa.model.evidence.evidenceList
import java.net.URI
import java.time.LocalDate

class ApprovedReferenceCatalog(val revision:String,val researchRecordCount:Int,publishers:List<String>,records:List<ApprovedBatteryReference>) {
    val publishers=evidenceList(publishers)
    val records=evidenceList(records)
    companion object {
        const val ASSET="approved-battery-reference-v1.json"
        const val MAX_BYTES=256*1024
        val UNAVAILABLE=ApprovedReferenceCatalog("unavailable",0,emptyList(),emptyList())
        fun parse(raw:String):ApprovedReferenceCatalog?=try {
            if(guidedUtf8Size(raw)>MAX_BYTES) null else decode(GuidedAndroidJson.decode(raw))
        } catch (_:Exception) { null }
        fun decode(document:Any?):ApprovedReferenceCatalog?=try {
            val root=document as? Map<*,*> ?: error("schema")
            require(root.keys==setOf("schemaVersion","catalogRevision","researchRecordCount","publishers","records"))
            require(root["schemaVersion"]==1 || root["schemaVersion"]==1L)
            fun string(raw:Any?):String=(raw as? String)?.takeIf { it.isNotBlank() && it.length<=500 && it.none(Char::isISOControl) } ?: error("text")
            val revision=string(root["catalogRevision"])
            val count=(root["researchRecordCount"] as? Number)?.let { require(it is Int || it is Long);it.toLong() } ?: error("count")
            require(count in 0..100000)
            val publishers=(root["publishers"] as? List<*>)?.map(::string) ?: error("publishers")
            require(publishers.size<=100 && publishers.distinct().size==publishers.size)
            val rawRows=root["records"] as? List<*> ?: error("records")
            require(rawRows.size<=1000 && rawRows.size<=count)
            fun url(raw:Any?):String { val s=string(raw);val uri=URI(s);require(uri.scheme=="https" && uri.host!=null && uri.rawUserInfo==null);return s }
            fun number(raw:Any?):Double=(raw as? Number)?.toDouble()?.takeIf(Double::isFinite) ?: error("number")
            val rows=rawRows.map { raw->
                val r=raw as? Map<*,*> ?: error("record")
                require(r["review_status"]=="approved" && r["sample_status"]=="verified_retail" && r["sponsorship_status"]=="independent_reviewed")
                url(r["evidence_url"]);url(r["sample_evidence_url"]);url(r["sponsorship_evidence_url"])
                val brand=string(r["brand"]);require(ReferenceMatcher.brand(brand) !in setOf("apple","huawei"))
                val publisher=string(r["publisher"]);require(publisher in publishers)
                val date=string(r["test_date"]);require(LocalDate.parse(date).toString()==date)
                val runtime=number(r["runtime_minutes"]);require(runtime>0)
                val brightness=number(r["brightness_nits"]);require(brightness>0)
                val network=string(r["network"]);require(ReferenceMatcher.known(network))
                val method=string(r["method_version"]);require(ReferenceMatcher.known(method))
                val scenario=string(r["scenario"]);require(ReferenceMatcher.known(scenario))
                val resolution=string(r["resolution_refresh_setting"]);require(ReferenceMatcher.known(resolution))
                ApprovedBatteryReference(string(r["id"]),brand,string(r["model"]),string(r["system_version"]),method,scenario,runtime,
                    publisher,url(r["source_url"]),date,ReferenceConditions(brightness,network,number(r["ambient_temperature_c"]),resolution),
                    r["battery_variant"]?.let(::string),true)
            }
            require(rows.map { it.id }.distinct().size==rows.size)
            ApprovedReferenceCatalog(revision,count.toInt(),publishers,rows)
        } catch (_:Exception) { null }
    }
}
