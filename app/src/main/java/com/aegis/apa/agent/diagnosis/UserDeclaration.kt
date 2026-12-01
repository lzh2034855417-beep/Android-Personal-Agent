package com.aegis.apa.agent.diagnosis

import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.evidence.evidenceList
import java.security.MessageDigest
import com.aegis.apa.model.BatteryObservationPoint

enum class DeclarationKind { CHARGING, SCENE }
enum class DeclarationScope { NOW, OBSERVATION, REPORT, UNKNOWN }
enum class DeclarationValue { YES, NO, VIDEO, GAME, MIXED, UNKNOWN }
data class UserDeclaration(val kind:DeclarationKind,val scope:DeclarationScope,val value:DeclarationValue,val retracted:Boolean=false,val windowId:String?=null) {
    val origin get()="USER_DECLARATION"
    val id get()="user:${kind.name}:${scope.name}:${value.name}:${if(retracted) "withdrawn" else "stated"}:${windowId ?: "unbound"}"
}

/** Narrow, explicit declarations only. Questions, conditionals and requested quotations are excluded. */
object UserDeclarationParser {
    // A workload keyword in a question/plan is not evidence that the workload occurred.
    // Keep this clause-local: an independent factual clause in the same message may still be accepted.
    private val prospective = Regex("明天|后天|下次|接下来|等会|待会|稍后|即将|(?:打算|准备|计划|想|要)(?:现在|开始|继续|去|先|马上|接着|再){0,3}(?:看视频|刷视频|打游戏|玩游戏|充电|插充电器)|\\b(?:will|shall|would|going to|plan to|planning to|want to|tomorrow|next time|later)\\b")
    private val inquiry = Regex("怎么|为何|为什么|能不能|能否|可不可以|可否|要不要|还能|能再|能够|可以|能(?:连续|继续|撑|用|玩|看|刷|打|充|坚持)|(?:^|\\s)(?:how|why|when|where|what|who|can|could|should|would)\\b|^(?:am i|is (?:it|my|the)|are (?:we|you)|was i|were (?:we|you))\\b")
    private val durationInquiry = Regex("多久|多长|几(?:个)?小时|几分钟|多少(?:小时|分钟)")
    private val elapsedStatement = Regex("(?:已经|已连续).*(?:几(?:个)?小时|几分钟)(?:了|啦)?$")
    fun parse(text:String):List<UserDeclaration> {
        val rows=mutableListOf<UserDeclaration>()
        val correction=Regex("说错|更正|纠正|其实|撤回|而是|actually|correction|retract",RegexOption.IGNORE_CASE).containsMatchIn(text)
        // Only sentence-ending ASCII periods split; decimal numbers are not sentence boundaries.
        val sentences=text.replace(Regex("\\.(?=\\s|$)"),"。")
        for(match in Regex("[^，,；;。！？?!\\n]+[！？?!]?").findAll(sentences)) {
            val raw=match.value
            val clause=raw.trim().trimEnd('？','?','！','!').lowercase().replace('’','\'')
            val unknown=Regex("不记得|记不清|不确定|不知道|not sure|don't remember|cannot remember|unsure").containsMatchIn(clause)
            if(Regex("你.{0,12}说|他.{0,12}说|她.{0,12}说|舍友|同学|朋友|报告.{0,8}(?:写|显示|说)|according to|(?:he|she|you|they).{0,8}(?:said|says)|[“”\"「」‘`]|(?:^|\\s)'[^\\n]+'(?:\\s|$)").containsMatchIn(clause)) continue
            if(clause.isBlank() || Regex("^(如果|假设|若|请|你说|他说|她说|别人|同学|did i\\b|do i\\b|have i\\b|what if\\b|if\\b|suppose\\b|please\\b)").containsMatchIn(clause) ||
                prospective.containsMatchIn(clause) || !unknown && (inquiry.containsMatchIn(clause) ||
                    durationInquiry.containsMatchIn(clause) && !elapsedStatement.containsMatchIn(clause)) ||
                Regex("吗$|[？?]$" ).containsMatchIn(raw.trim()) ||
                Regex("如果|假设|例如|比如|的话|what if|\\bif\\b|suppose").containsMatchIn(clause) ||
                !unknown && Regex("是否|是不是|有没有|会不会|会怎样|怎么办|\\bwhether\\b").containsMatchIn(clause)) continue
            val scope=when {
                Regex("上次|上一次|昨天|之前|last observation|previous observation|yesterday").containsMatchIn(clause)->DeclarationScope.UNKNOWN
                Regex("观察期间|这次观察|这段观察|during (?:the |this )?observation|observation window").containsMatchIn(clause)->DeclarationScope.OBSERVATION
                Regex("报告.*(?:统计|期间)|report period|report window").containsMatchIn(clause)->DeclarationScope.REPORT
                Regex("现在|目前|当前|right now|currently|\\bnow\\b").containsMatchIn(clause)->DeclarationScope.NOW
                else->DeclarationScope.UNKNOWN
            }
            val retract=Regex("撤回|retract").containsMatchIn(clause)
            if(Regex("充电|充过电|充了电|充过|插过充电器|charging|charged|\\bcharge\\b").containsMatchIn(clause)) {
                val no=Regex("(?:没(?:有)?|未曾|未|从未|不)(?:给(?:这台)?(?:手机|设备|它)|在|正在|曾经|再|去|给它)?(?:充|插)|不是(?:在|正在)?充|not charging|did not charge|didn't charge|never charged|haven't charged|wasn't charging|isn't charging|not charged").containsMatchIn(clause)
                val yes=Regex("正在充电|在充电|充过电|充了电|插过充电器|charging|charged|i charge").containsMatchIn(clause)
                val unresolvedNegation=!no && Regex("不|没|未|\\bnot\\b|n't\\b").containsMatchIn(clause)
                if(unknown || retract || no || yes) rows+=UserDeclaration(DeclarationKind.CHARGING,scope,
                    if(unknown || retract || unresolvedNegation) DeclarationValue.UNKNOWN else if(no) DeclarationValue.NO else DeclarationValue.YES,retract)
            }
            val rawVideo=Regex("看视频|刷视频|watching video|watched video|video playback").containsMatchIn(clause)
            val rawGame=Regex("打游戏|玩游戏|gaming|playing (?:a )?game|played (?:a )?game").containsMatchIn(clause)
            val video=rawVideo && !Regex("(?:没|没有|不是|并非).{0,4}(?:看视频|刷视频)|not watching video|wasn't watching video").containsMatchIn(clause)
            val game=rawGame && !Regex("(?:没|没有|不是|并非).{0,4}(?:打游戏|玩游戏)|not gaming|not playing|wasn't playing").containsMatchIn(clause)
            val sceneMention=rawVideo || rawGame || Regex("使用场景|场景|usage scene").containsMatchIn(clause)
            if(sceneMention) rows+=UserDeclaration(DeclarationKind.SCENE,scope,when {
                unknown || retract->DeclarationValue.UNKNOWN
                video && game->DeclarationValue.MIXED
                game->DeclarationValue.GAME
                video->DeclarationValue.VIDEO
                else->DeclarationValue.UNKNOWN
            },retract)
        }
        return evidenceList(rows.groupBy { it.kind to it.scope }.values.map { group->
            if(!correction && group.map { it.value }.distinct().size>1) group.last().copy(value=DeclarationValue.UNKNOWN)
            else group.last()
        })
    }
}

object UserDeclarationPolicy {
    fun windowId(point:BatteryObservationPoint):String=MessageDigest.getInstance("SHA-256").digest(
        "${point.sampledAtInstant}|${point.levelPercent}|${point.charging}|${point.powerStateKnown}".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun merge(previous:List<UserDeclaration>,updates:List<UserDeclaration>):List<UserDeclaration> {
        val result=previous.toMutableList()
        for(update in updates) {
            result.removeAll { it.kind==update.kind && (update.retracted || it.scope==update.scope) }
            result+=update
        }
        return evidenceList(result.sortedWith(compareBy<UserDeclaration> { it.kind.name }.thenBy { it.scope.name }))
    }
    fun revision(values:List<UserDeclaration>):String=MessageDigest.getInstance("SHA-256").digest(values.joinToString("|") { it.id }.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun statementOnly(request:DiagnosisRequest)=request.plan.questions.all { it.topic in setOf(DiagnosisTopic.OTHER,DiagnosisTopic.CLARIFICATION) }
    fun describe(values:List<UserDeclaration>,language:AppLanguage):String {
        val en=language==AppLanguage.EN
        fun text(zh:String,english:String)=if(en) english else zh
        return values.joinToString("\n") { d->
            val scope=when(d.scope) { DeclarationScope.NOW->text("当前","current state");DeclarationScope.OBSERVATION->text("观察期间","observation window");DeclarationScope.REPORT->text("报告期间","report period");DeclarationScope.UNKNOWN->text("范围未知","unknown scope") }
            if(d.kind==DeclarationKind.CHARGING) {
                val value=when(d.value) { DeclarationValue.YES->text("充过电／在充电","charging reported");DeclarationValue.NO->text("没有充电","no charging reported");else->text("是否充电未知","charging unknown") }
                text("用户口述：$scope，$value。", "User declaration: $scope, $value.")+when(d.scope) {
                    DeclarationScope.UNKNOWN->text("请说明所说的是哪段观察或当前状态，不把它套到所有统计窗口。", "Specify which observation or current state this refers to; it does not apply to every window.")
                    DeclarationScope.OBSERVATION->if(d.windowId==null) text("未绑定具体本地观察，不能声称当前观察已作废；请说明所指窗口。", "No specific local observation is bound; do not claim the current observation was invalidated. Clarify the window.")
                        else if(d.value==DeclarationValue.YES) text("那段粗观察不能作为未充电样本；系统报告的独立统计不改写。", "That rough observation cannot be an unplugged sample; independent system-report statistics are not rewritten.")
                        else text("这只是口述，不等于系统证明未充电，也不自动恢复已无效的观察。", "This is a declaration, not a system proof of no charging; it does not restore an invalid observation.")
                    else->text("不改写传感器或报告事实；当前充电不否定报告独立的电池运行窗口。", "Sensor and report facts are not rewritten; current charging does not invalidate an independent on-battery report window.")
                }
            } else {
                val value=when(d.value) { DeclarationValue.GAME->text("游戏","gaming");DeclarationValue.VIDEO->text("视频","video");DeclarationValue.MIXED->text("混合使用","mixed use");else->text("未知","unknown") }
                text("用户口述场景：$scope，$value；这不是场景实测，不启用测评比较，也不把累计统计改成连续使用续航。",
                    "User-declared scene: $scope, $value; this is not a measured scenario, does not enable a benchmark comparison, and does not convert cumulative statistics into continuous-use runtime.")
            }
        }
    }
    fun apply(request:DiagnosisRequest,values:List<UserDeclaration>,changed:Boolean):DiagnosisRequest {
        if(values.isEmpty()) return request
        val en=request.language==AppLanguage.EN
        fun text(zh:String,english:String)=if(en) english else zh
        val notes=describe(values,request.language)
        val only=changed && statementOnly(request)
        val currentScene=values.any { it.kind==DeclarationKind.SCENE && it.scope==DeclarationScope.NOW && it.value in setOf(DeclarationValue.GAME,DeclarationValue.VIDEO) }
        val explicitProjection=Regex("满电|折算|full.charge|full battery|projection|project",RegexOption.IGNORE_CASE).containsMatchIn(request.plan.originalQuestion)
        val plan=if(only) DiagnosisQuestionPlan(request.plan.originalQuestion,listOf(DiagnosisQuestion("q1",DiagnosisTopic.CLARIFICATION,request.plan.originalQuestion)),false) else request.plan
        val claims=if(only) listOf(DiagnosisClaim("c1","q1",DiagnosisTopic.CLARIFICATION,DiagnosisSupport.INSUFFICIENT,notes,emptyList(),listOf("declaration:q1")))
            else request.claims.map { c->
                val forecast=c.topic==DiagnosisTopic.RUNTIME && currentScene && !explicitProjection
                val core=if(forecast) text("你口述的当前场景没有独立耗电测量，不能从累计混合统计推出剩余或连续使用时长。",
                    "The user-declared current scene has no independent drain measurement; cumulative mixed statistics cannot predict remaining or continuous-use time.") else c.text
                DiagnosisClaim(c.id,c.questionId,c.topic,if(forecast) DiagnosisSupport.NOT_COMPARABLE else c.support,core+"\n"+notes,c.factIds,c.requiredCaveatIds+"declaration:${c.questionId}",c.allowedNoteIds)
            }
        return DiagnosisRequest(request.requestId,request.evidence,plan,request.language,claims,request.references,values)
    }
}
