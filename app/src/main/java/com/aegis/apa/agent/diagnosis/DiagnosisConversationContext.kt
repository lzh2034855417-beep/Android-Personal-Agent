package com.aegis.apa.agent.diagnosis

import com.aegis.apa.agent.reference.ApprovedReferenceCatalog
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.PowerDiagnosticSnapshot
import com.aegis.apa.model.BatteryObservationResult
import com.aegis.apa.model.BatteryObservationPoint
import com.aegis.apa.tool.evidence.PowerEvidenceAdapter

/** Ephemeral, evidence-bound subject memory. No restored chat text or raw report is interpreted. */
class DiagnosisConversationContext {
    private data class Binding(val snapshot:PowerDiagnosticSnapshot,val revision:String,val uid:Int,val topic:DiagnosisTopic)
    class Pending internal constructor(val request:DiagnosisRequest,internal val snapshot:PowerDiagnosticSnapshot,internal val serial:Long,
        internal val declarationOnly:Boolean=false,internal val updates:List<UserDeclaration> = emptyList(),
        internal val observation:BatteryObservationResult?=null,internal val activeObservation:BatteryObservationPoint?=null)
    class LocalPending internal constructor(val content:String,internal val snapshot:PowerDiagnosticSnapshot?,internal val serial:Long,
        internal val values:List<UserDeclaration>,internal val updates:List<UserDeclaration>,
        internal val observation:BatteryObservationResult?,internal val activeObservation:BatteryObservationPoint?)
    private var serial=0L
    private var binding:Binding?=null
    private var report:PowerDiagnosticSnapshot?=null
    private var reportRevision:String?=null
    private var declarations:List<UserDeclaration> = emptyList()
    private var observationWindow:BatteryObservationPoint?=null
    private val pronoun=Regex("它|这个应用|那个应用|\\bit\\b|\\bthis app\\b|\\bthat app\\b",RegexOption.IGNORE_CASE)
    private val followup=Regex("^(?:那)?它呢[？?]?$|^what about (?:it|this app|that app)[?]?$",RegexOption.IGNORE_CASE)
    @Synchronized fun clear() { serial++;binding=null;report=null;reportRevision=null;declarations=emptyList();observationWindow=null }
    @Synchronized fun invalidatePending() { serial++ }

    /** Finite local declarations, without manufacturing a diagnostic report or using restored chat. */
    @Synchronized fun prepareLocal(question:String,language:AppLanguage,snapshot:PowerDiagnosticSnapshot?=null,
        observation:BatteryObservationResult?=null,activeObservation:BatteryObservationPoint?=null):LocalPending? {
        val parsed=UserDeclarationParser.parse(question)
        if(parsed.isEmpty()) return null
        val ticket=++serial
        if(report!==snapshot || reportRevision!=null) {
            binding=null;declarations=emptyList();report=snapshot;reportRevision=null
        }
        val anchor=activeObservation ?: observation?.start
        if(anchor!==observationWindow) {
            declarations=declarations.filter { it.scope!=DeclarationScope.OBSERVATION };observationWindow=anchor
        }
        val updates=parsed.map { d->if(d.scope==DeclarationScope.OBSERVATION && anchor!=null)
            d.copy(windowId=UserDeclarationPolicy.windowId(anchor)) else d }
        val proposed=UserDeclarationPolicy.merge(declarations,updates)
        val header=if(language==AppLanguage.EN) "Recorded as your declaration for this session, not a device reading."
            else "按你本次口述记录，仅用于当前会话，不作为设备实测。"
        return LocalPending(header+"\n"+UserDeclarationPolicy.describe(proposed,language),snapshot,ticket,
            proposed,updates,observation,activeObservation)
    }

    @Synchronized fun commitLocal(pending:LocalPending,current:PowerDiagnosticSnapshot?,
        observation:BatteryObservationResult?=null,activeObservation:BatteryObservationPoint?=null):Boolean {
        if(pending.serial!=serial || pending.snapshot!==current || reportRevision!=null ||
            (pending.activeObservation ?: pending.observation?.start)!==(activeObservation ?: observation?.start)) return false
        declarations=pending.values
        return true
    }

    @Synchronized fun prepare(snapshot:PowerDiagnosticSnapshot,question:String,language:AppLanguage,
        references:ApprovedReferenceCatalog=ApprovedReferenceCatalog.UNAVAILABLE,
        observation:BatteryObservationResult?=null,activeObservation:BatteryObservationPoint?=null):Pending {
        val ticket=++serial
        val initial=DiagnosisEngine.prepare(snapshot,question,language,references)
        if(report!==snapshot || reportRevision!=initial.bundleRevision) {
            binding=null;declarations=emptyList();report=snapshot;reportRevision=initial.bundleRevision
        }
        val anchor=activeObservation ?: observation?.start
        if(anchor!==observationWindow) {
            declarations=declarations.filter { it.scope!=DeclarationScope.OBSERVATION };observationWindow=anchor
        }
        val updates=UserDeclarationParser.parse(question).map { d->if(d.scope==DeclarationScope.OBSERVATION && anchor!=null)
            d.copy(windowId=UserDeclarationPolicy.windowId(anchor)) else d }
        val proposed=UserDeclarationPolicy.merge(declarations,updates)
        fun pending(request:DiagnosisRequest):Pending=Pending(UserDeclarationPolicy.apply(request,proposed,updates.isNotEmpty()),snapshot,ticket,
            updates.isNotEmpty() && UserDeclarationPolicy.statementOnly(request),updates,observation,activeObservation)
        val previous=binding?.takeIf { it.snapshot===snapshot && it.revision==initial.bundleRevision }
        if(previous==null) binding=null
        val rawSubject=AppSubjectResolver.resolve(question,snapshot.apps)
        val residue=pronoun.replace(rawSubject.label,"").replace(Regex("现在|我想知道|我想问|那|这个|那个|目前|now|please",RegexOption.IGNORE_CASE),"").trim()
        val explicit=rawSubject.state==AppSubjectState.RESOLVED || rawSubject.state==AppSubjectState.AMBIGUOUS ||
            rawSubject.state==AppSubjectState.CONFLICTING || rawSubject.state==AppSubjectState.MISSING &&
            residue.isNotEmpty()
        val healthOrOther=initial.plan.questions.any { it.topic in setOf(DiagnosisTopic.BATTERY_HEALTH,DiagnosisTopic.HEAT,
            DiagnosisTopic.MEMORY,DiagnosisTopic.STORAGE,DiagnosisTopic.HARDWARE) }
        if(!pronoun.containsMatchIn(question) || explicit || healthOrOther) return pending(initial)
        val en=language==AppLanguage.EN
        if(previous==null) {
            val body=if(en) "Which app or UID does 'it' refer to? No confirmed subject belongs to this report; the top app or an old report will not be substituted."
                else "你说的“它”指的是哪个应用或 UID？当前报告没有已确认对象，不能拿排行第一或旧报告的对象代替。"
            val plan=DiagnosisQuestionPlan(question,listOf(DiagnosisQuestion("q1",DiagnosisTopic.CLARIFICATION,question)),false)
            return pending(DiagnosisRequest(initial.requestId,initial.evidence,plan,language,listOf(
                DiagnosisClaim("c1","q1",DiagnosisTopic.CLARIFICATION,DiagnosisSupport.INSUFFICIENT,body,emptyList(),listOf("limit:q1"))),references))
        }
        val effective=if(followup.matches(question.trim()) && previous.topic==DiagnosisTopic.ACTION)
            if(en) "should I close UID ${previous.uid}" else "要不要关 UID ${previous.uid}"
            else if(followup.matches(question.trim())) "UID ${previous.uid} "+when(previous.topic) {
            DiagnosisTopic.BACKGROUND_CONSUMPTION->if(en) "which app uses the most battery in the background" else "后台哪个应用耗电最多"
            DiagnosisTopic.TOTAL_CONSUMPTION->if(en) "which app uses the most battery" else "哪个应用总耗电最多"
            DiagnosisTopic.BACKGROUND_RISK->if(en) "background battery drain anomaly" else "后台耗电异常"
            DiagnosisTopic.RUNTIME->if(en) "how long will the battery last" else "续航多久"
            DiagnosisTopic.ACTION->if(en) "should I close" else "要不要处理"
            else->if(en) "drain rate" else "耗电速度"
        } else pronoun.replace(question,"UID ${previous.uid}")
        val prepared=DiagnosisEngine.prepare(snapshot,effective,language,references)
        val originalPlan=DiagnosisQuestionPlan(question,prepared.plan.questions,prepared.plan.continuousUsage)
        return pending(DiagnosisRequest(prepared.requestId,prepared.evidence,originalPlan,language,prepared.claims,references))
    }

    /** Call only after the generation and UI publication were accepted. */
    @Synchronized fun commit(pending:Pending,current:PowerDiagnosticSnapshot):Boolean {
        if(pending.serial!=serial || pending.snapshot!==current || pending.request.bundleRevision!=PowerEvidenceAdapter.from(current).revision) return false
        val selected=pending.request.plan.questions.mapNotNull { q->
            if(q.topic !in setOf(DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.RUNTIME,DiagnosisTopic.TOTAL_CONSUMPTION,
                    DiagnosisTopic.BACKGROUND_CONSUMPTION,DiagnosisTopic.BACKGROUND_RISK,DiagnosisTopic.ACTION)) return@mapNotNull null
            val result=AppSubjectResolver.resolve(q.text,current.apps)
            result.rows.singleOrNull()?.takeIf { result.state==AppSubjectState.RESOLVED && it.uid!=null && it.uid>=10000 && !it.sharedUid && it.packageNames.size==1 }?.let { q.topic to it.uid!! }
        }
        // Multiple distinct named subjects require another explicit selection; never select the last arbitrarily.
        if(!pending.declarationOnly) binding=selected.takeIf { it.map { pair->pair.second }.distinct().size==1 }?.lastOrNull()?.let { (topic,uid)->
            Binding(current,pending.request.bundleRevision,uid,topic)
        }
        declarations=pending.request.declarations
        return true
    }
}
