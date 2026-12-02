package com.aegis.apa.agent.diagnosis

import com.aegis.apa.agent.LocalPowerAnswerBuilder
import com.aegis.apa.agent.AppPowerRanking
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.PowerDiagnosticSnapshot
import com.aegis.apa.model.evidence.*
import com.aegis.apa.tool.evidence.PowerEvidenceAdapter
import java.util.UUID
import com.aegis.apa.agent.reference.ApprovedReferenceCatalog

object DiagnosisEngine {
    fun prepare(snapshot:PowerDiagnosticSnapshot,question:String,language:AppLanguage,
        references:ApprovedReferenceCatalog=ApprovedReferenceCatalog.UNAVAILABLE):DiagnosisRequest {
        val evidence=PowerEvidenceAdapter.from(snapshot)
        val plan=QuestionPlanner.plan(question)
        val en=language==AppLanguage.EN
        fun text(zh:String,english:String)=if(en) english else zh
        val claims=plan.questions.mapIndexed { i,q->
            val selection=AppSubjectResolver.resolve(q.text,snapshot.apps)
            val scoped=selection.state!=AppSubjectState.DEVICE && q.topic in setOf(DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.RUNTIME,
                DiagnosisTopic.TOTAL_CONSUMPTION,DiagnosisTopic.BACKGROUND_CONSUMPTION,DiagnosisTopic.BACKGROUND_RISK,DiagnosisTopic.ACTION)
            val metrics=if(scoped) setOf(EvidenceMetric.APP_TOTAL,EvidenceMetric.APP_BACKGROUND) else when(q.topic) {
                DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.RUNTIME->setOf(EvidenceMetric.DRAIN_RATE,EvidenceMetric.PERCENT_RATE,EvidenceMetric.WINDOW_DURATION,EvidenceMetric.WINDOW_CAPACITY,EvidenceMetric.WINDOW_DRAIN)
                DiagnosisTopic.TOTAL_CONSUMPTION->setOf(EvidenceMetric.APP_TOTAL,EvidenceMetric.WINDOW_DRAIN,EvidenceMetric.WINDOW_DURATION)
                DiagnosisTopic.BACKGROUND_CONSUMPTION->setOf(EvidenceMetric.APP_BACKGROUND,EvidenceMetric.APP_TOTAL,EvidenceMetric.WINDOW_DURATION)
                DiagnosisTopic.BACKGROUND_RISK->setOf(EvidenceMetric.APP_BACKGROUND,EvidenceMetric.APP_TOTAL,EvidenceMetric.WAKELOCK_DURATION,EvidenceMetric.WAKEUPS,EvidenceMetric.ALARMS,EvidenceMetric.JOBS)
                else->emptySet()
            }
            val ranked=when(q.topic) {
                DiagnosisTopic.TOTAL_CONSUMPTION->AppPowerRanking.comparableApps(snapshot)
                DiagnosisTopic.BACKGROUND_CONSUMPTION->AppPowerRanking.comparableBackgroundApps(snapshot)
                else->emptyList()
            }
            val relevantUids=if(scoped) selection.rows.map { it.uid }.toSet() else when(q.topic) {
                DiagnosisTopic.TOTAL_CONSUMPTION,DiagnosisTopic.BACKGROUND_CONSUMPTION->ranked.take(3).map { it.uid }.toSet()
                DiagnosisTopic.BACKGROUND_RISK->snapshot.localVerdict?.backgroundSuspects.orEmpty().take(3).map { it.uid }.toSet()
                else->emptySet()
            }
            val facts=evidence.facts.filter { it.metric in metrics && it.state==EvidenceState.PRESENT &&
                (if(scoped) selection.rows.any { row->it.subject.uid==row.uid && it.subject.packages.any { p->p in row.packageNames } }
                else (it.subject.packages.isEmpty() && it.subject.uid==null || it.subject.uid in relevantUids || it.conflictIds.isNotEmpty())) }
                .let { rows-> rows.filter { it.conflictIds.isEmpty() } + rows.filter { it.conflictIds.isNotEmpty() }.take(2) }
            val coreBody=if(scoped) AppSubjectAnswer.build(selection,q.topic,snapshot,language) else when(q.topic) {
                DiagnosisTopic.CLARIFICATION->text("还不能确定你这部分想问的指标：${q.text}。请说明是耗电总量、后台耗电还是速度；不会跳过这部分或拿其他问题代答。",
                    "The requested metric in this part is unclear: ${q.text}. Is it total consumption, background consumption or speed? This part cannot be silently replaced by another question.")
                DiagnosisTopic.DRAIN_RATE->LocalPowerAnswerBuilder.build(snapshot,if(en) "Is my battery drain rate normal?" else "今天耗电快不快",language)
                DiagnosisTopic.RUNTIME->if(plan.continuousUsage) text(
                    "这份累计统计的场景和待机占比未知，不能算出还能连续看视频或游戏多久；需要相应连续使用场景的独立观察。",
                    "Usage scene and standby share in this cumulative window are unknown; it cannot predict remaining continuous video or gaming time. A separate observation for that scenario is needed.")
                    else LocalPowerAnswerBuilder.build(snapshot,if(en) "How long will my battery last?" else "预计续航多久",language)
                DiagnosisTopic.TOTAL_CONSUMPTION->LocalPowerAnswerBuilder.build(snapshot,if(en) "Which app uses the most battery?" else "哪个应用最费电",language)
                DiagnosisTopic.BACKGROUND_CONSUMPTION->LocalPowerAnswerBuilder.build(snapshot,if(en) "Which app uses the most battery in the background?" else "后台哪个应用耗电最多",language)
                DiagnosisTopic.BACKGROUND_RISK->LocalPowerAnswerBuilder.build(snapshot,if(en) "Which app causes background battery drain?" else "哪个应用后台耗电",language)
                DiagnosisTopic.BATTERY_HEALTH->LocalPowerAnswerBuilder.build(snapshot,q.text,language)
                DiagnosisTopic.ACTION->text("耗电排名不等于异常；仅凭这份估算不能决定关闭或限制某应用。已有风险和建议应按各自证据核对。",
                    "A consumption ranking does not prove an anomaly or justify stopping or restricting an app. Check any existing risk and advice against its own evidence.")
                DiagnosisTopic.MEMORY->text("这份耗电证据没有内存占用及卡顿原因的有效测量，不能用耗电量判断内存问题。",
                    "This drain evidence has no valid memory-usage or lag measurement; battery consumption cannot diagnose a memory issue.")
                DiagnosisTopic.STORAGE->text("这份耗电证据不能判断存储空间问题，需要本机可用空间等存储数据。",
                    "This drain evidence cannot diagnose storage issues; device storage measurements are needed.")
                DiagnosisTopic.HARDWARE->reportHardwareAnswer(snapshot,q.text,language)
                DiagnosisTopic.HEAT->text("耗电量不能确认发热原因；需要温度传感器、充电状态和使用负载背景，单次读数不能判定故障。",
                    "Battery consumption cannot establish a heat cause; temperature, charging and workload context are required. One reading cannot establish a fault. ") + text(
                    "先在同一使用场景记录一次温度和是否充电，再比较相同条件下的变化；不要把电池温度当成芯片温度。",
                    "Start by recording temperature and charging state during the same activity, then compare under the same conditions. Battery temperature is not chip temperature.")
                DiagnosisTopic.OTHER->LocalPowerAnswerBuilder.build(snapshot,question,language)
            }
            val body=coreBody + if(q.topic==DiagnosisTopic.BACKGROUND_RISK && facts.any { it.source in setOf("alarm","jobscheduler") && it.windowId==null })
                text("\n唤醒、闹钟或任务计数的窗口未确认，不能换算成本周期频率或作为已确认原因。",
                    "\nThe wakeup, alarm or job counting window is unconfirmed; do not convert it into this period's frequency or a confirmed cause.") else ""
            val support=when {
                selection.state==AppSubjectState.CONFLICTING && scoped->DiagnosisSupport.CONFLICTING
                q.topic==DiagnosisTopic.RUNTIME && plan.continuousUsage->DiagnosisSupport.NOT_COMPARABLE
                facts.isEmpty()->DiagnosisSupport.INSUFFICIENT
                facts.any { it.conflictIds.isNotEmpty() }->DiagnosisSupport.CONFLICTING
                else->DiagnosisSupport.PARTIAL
            }
            val notes=when(q.topic) {
                DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.RUNTIME->listOf("window_scope")
                DiagnosisTopic.TOTAL_CONSUMPTION->listOf("estimate_method")
                DiagnosisTopic.BACKGROUND_CONSUMPTION,DiagnosisTopic.BACKGROUND_RISK->listOf("estimate_method","background_state")
                else->emptyList()
            }
            DiagnosisClaim("c${i+1}",q.id,q.topic,support,body,facts.map { it.id },listOf("limit:${q.id}"),notes)
        }
        return DiagnosisRequest(UUID.randomUUID().toString(),evidence,plan,language,claims,references)
    }
    private fun reportHardwareAnswer(snapshot:PowerDiagnosticSnapshot,question:String,language:AppLanguage):String {
        val en=language==AppLanguage.EN
        fun text(zh:String,english:String)=if(en) english else zh
        val ram=listOf("ram","内存").any { question.contains(it,true) }
        val storage=listOf("ufs","rom","存储","storage","flash").any { question.contains(it,true) }
        if(!ram && !storage) return text("请说明要查 RAM 还是存储厂商；只使用这份报告的字段，不按型号猜测。",
            "Do you mean the RAM or storage vendor? Only fields from this report are used; model names are not vendor evidence.")
        val hardware=snapshot.reportHardware
        if(hardware!=null && hardware.status !in setOf(com.aegis.apa.model.DiagnosticSourceStatus.AVAILABLE,
                com.aegis.apa.model.DiagnosticSourceStatus.TRUNCATED)) return text(
            "这份报告的硬件来源未成功读取，未获得可识别的 RAM 或存储厂商字段，不能确认厂商；不使用当前手机缓存补齐。",
            "The hardware source in this report could not be read successfully; no identifiable RAM or storage vendor fields are available. Current-device caches are not substituted.")
        return buildList {
            if(ram) add(hardware?.ramVendor?.let { text("这份系统报告的 RAM 厂商字段：$it。","RAM vendor field in this system report: $it.") }
                ?: text("这份系统报告没有可识别的 RAM 厂商字段，暂时无法确认；导入成功不代表一定提供厂商信息。",
                    "This system report has no identifiable RAM vendor field, so the vendor is unknown. A successful import does not guarantee this field is provided."))
            if(storage) add(hardware?.storageVendor?.let { text("这份系统报告的存储厂商字段：$it。","Storage vendor field in this system report: $it.") }
                ?: text("这份系统报告没有可识别的存储厂商字段，暂时无法确认。","This system report has no identifiable storage vendor field; the vendor is unknown."))
            if(hardware?.status==com.aegis.apa.model.DiagnosticSourceStatus.TRUNCATED) add(text(
                "硬件来源不完整；以上仅为保留下来的字段，缺失字段不能补猜。",
                "The hardware source is incomplete; these are only retained fields. Missing fields cannot be guessed."))
            add(text("来源限于所附报告，不代表当前手机；厂商名不能单独判断硬件质量。",
                "The source is the attached report, not necessarily this phone. Vendor names alone do not establish hardware quality."))
        }.joinToString("\n")
    }
    /** Other domains retain their existing context/Root paths until their typed adapters land. */
    fun supportsStructured(request:DiagnosisRequest)=request.plan.questions.all { it.topic in setOf(
        DiagnosisTopic.DRAIN_RATE,DiagnosisTopic.RUNTIME,DiagnosisTopic.TOTAL_CONSUMPTION,
        DiagnosisTopic.BACKGROUND_CONSUMPTION,DiagnosisTopic.BACKGROUND_RISK,DiagnosisTopic.ACTION,DiagnosisTopic.CLARIFICATION) }
}
