package com.aegis.apa.agent.diagnosis

import com.aegis.apa.agent.GuidedAndroidJson
import com.aegis.apa.agent.guidedUtf8Size

sealed interface DiagnosisAnswerResult {
    data class Accepted(val text:String):DiagnosisAnswerResult
    data class Rejected(val code:String):DiagnosisAnswerResult
}
object DiagnosisAnswerValidator {
    const val MAX_BYTES=32*1024
    fun validate(raw:String,request:DiagnosisRequest):DiagnosisAnswerResult {
        return try {
            if(guidedUtf8Size(raw)>MAX_BYTES) return DiagnosisAnswerResult.Rejected("response_too_large")
            validateDecoded(GuidedAndroidJson.decode(raw),request)
        } catch (_:Exception) { DiagnosisAnswerResult.Rejected("invalid_json") }
    }
    fun validateDecoded(document:Any?,request:DiagnosisRequest):DiagnosisAnswerResult {
        fun reject(code:String)=DiagnosisAnswerResult.Rejected(code)
        val root=document as? Map<*,*> ?: return reject("schema")
        if(root.keys!=setOf("schemaVersion","requestId","bundleRevision","sections") ||
            (root["schemaVersion"]!=1 && root["schemaVersion"]!=1L)) return reject("schema")
        if(root["requestId"]!=request.requestId || root["bundleRevision"]!=request.bundleRevision) return reject("stale")
        val rows=root["sections"] as? List<*> ?: return reject("sections")
        if(rows.size!=request.claims.size) return reject("question_coverage")
        val seen=mutableSetOf<String>()
        val output=mutableListOf<String>()
        for(rawRow in rows) {
            val row=rawRow as? Map<*,*> ?: return reject("section_schema")
            if(row.keys!=setOf("questionId","claimId","factIds","requiredCaveatIds","noteIds")) return reject("section_schema")
            val claim=request.claims.singleOrNull { it.id==row["claimId"] && it.questionId==row["questionId"] }
                ?: return reject("claim_reference")
            if(!seen.add(claim.questionId)) return reject("duplicate_question")
            fun exact(raw:Any?,expected:List<String>):Boolean {
                val list=raw as? List<*> ?: return false
                return list.all { it is String } && list.size==expected.size && list.toSet()==expected.toSet()
            }
            if(!exact(row["factIds"],claim.factIds)) return reject("fact_reference")
            if(!exact(row["requiredCaveatIds"],claim.requiredCaveatIds)) return reject("caveat_missing")
            val notes=row["noteIds"] as? List<*> ?: return reject("note_schema")
            if(notes.any { it !is String || it !in claim.allowedNoteIds } || notes.distinct().size!=notes.size) return reject("note_reference")
            val explanations=notes.map { DiagnosisKnowledge.text(it as String,request.language) ?: return reject("note_reference") }
            output+=listOf(claim.text).plus(explanations).joinToString("\n")
        }
        return if(seen.size==request.claims.size) DiagnosisAnswerResult.Accepted(output.joinToString("\n\n")) else reject("question_coverage")
    }
}
