package com.aegis.apa.agent.diagnosis

import com.aegis.apa.model.evidence.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.agent.reference.ApprovedReferenceCatalog

enum class DiagnosisSupport { SUPPORTED, PARTIAL, INSUFFICIENT, NOT_COMPARABLE, CONFLICTING }
class DiagnosisClaim(val id:String,val questionId:String,val topic:DiagnosisTopic,val support:DiagnosisSupport,
    val text:String,factIds:List<String>,requiredCaveatIds:List<String>,allowedNoteIds:List<String> = emptyList()) {
    val factIds=evidenceList(factIds)
    val requiredCaveatIds=evidenceList(requiredCaveatIds)
    val allowedNoteIds=evidenceList(allowedNoteIds)
}
class DiagnosisRequest(val requestId:String,val evidence:DiagnosisEvidenceBundle,val plan:DiagnosisQuestionPlan,
    val language:AppLanguage,claims:List<DiagnosisClaim>,val references:ApprovedReferenceCatalog=ApprovedReferenceCatalog.UNAVAILABLE,
    declarations:List<UserDeclaration> = emptyList()) {
    val claims=evidenceList(claims)
    val declarations=evidenceList(declarations)
    val declarationRevision get()=UserDeclarationPolicy.revision(declarations)
    val bundleRevision get()=evidence.revision
    fun renderLocal():String=claims.joinToString("\n\n") { it.text }
}
