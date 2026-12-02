package com.aegis.apa.agent.diagnosis

import com.aegis.apa.agent.PowerAnalysisPreflight
import com.aegis.apa.agent.PowerQuestionIntent
import com.aegis.apa.model.evidence.evidenceList

enum class DiagnosisTopic { DRAIN_RATE, RUNTIME, TOTAL_CONSUMPTION, BACKGROUND_CONSUMPTION, CLARIFICATION,
    BACKGROUND_RISK, BATTERY_HEALTH, HEAT, MEMORY, STORAGE, HARDWARE, ACTION, OTHER }
data class DiagnosisQuestion(val id:String,val topic:DiagnosisTopic,val text:String="")
class DiagnosisQuestionPlan(val originalQuestion:String,questions:List<DiagnosisQuestion>,val continuousUsage:Boolean) {
    val questions=evidenceList(questions)
}

object QuestionPlanner {
    private val actionBoundary=Regex("要不要(?:处理|关|限制)|需要处理|关闭微信|关掉微信|should i (?:stop|close|restrict)|need to (?:stop|fix)",RegexOption.IGNORE_CASE)
    fun plan(question:String):DiagnosisQuestionPlan {
        val clauses=question.split(Regex("[，,；;。？！?!\\n]|\\band\\b|以及|还有|另外",RegexOption.IGNORE_CASE)).map(String::trim).filter(String::isNotEmpty)
        val parsed=mutableListOf<Pair<DiagnosisTopic,String>>()
        for(rawClause in clauses) {
            val correction=Regex("^(?:不是|并非|not\\s+).+?(?:而是|是|\\bbut\\b)\\s*(.+)$",RegexOption.IGNORE_CASE).find(rawClause)
            val clause=correction?.groupValues?.get(1)?.trim() ?: rawClause
            if(correction==null && Regex("^(不是|并非|不是说|not\\s+)",RegexOption.IGNORE_CASE).containsMatchIn(clause)) continue
            val found=topics(clause).filter { it!=DiagnosisTopic.OTHER }
            when {
                found.isNotEmpty()-> {
                    val action=actionBoundary.find(clause)
                    parsed+=found.map { topic->topic to when {
                        action!=null && topic==DiagnosisTopic.ACTION->clause.substring(action.range.first)
                        action!=null && action.range.first>0->clause.substring(0,action.range.first)
                        else->clause
                    } }
                }
                Regex("呢$|^what about\\b|^how about\\b",RegexOption.IGNORE_CASE).containsMatchIn(clause) && parsed.isNotEmpty()->parsed+=parsed.last().first to clause
                clause.lowercase() !in setOf("谢谢","thanks","please","thank you")->parsed+=DiagnosisTopic.CLARIFICATION to clause
            }
        }
        val questions=if(parsed.none { it.first!=DiagnosisTopic.CLARIFICATION }) topics(question).map { it to question } else parsed.distinct()
        val continuous=listOf("连续","一直看","一直玩","continuous","screen-on","screen on").any { question.contains(it,true) }
        return DiagnosisQuestionPlan(question,questions.mapIndexed { i,(topic,text)->DiagnosisQuestion("q${i+1}",topic,text) },continuous)
    }

    private fun topics(question:String):List<DiagnosisTopic> {
        var q=question.trim().lowercase()
        for (negation in listOf("没有鼓包","没鼓包","未鼓包","没有出现鼓包","not swollen","isn't swollen","not swelling","no swelling")) q=q.replace(negation,"")
        fun has(vararg values:String)=values.any(q::contains)
        val topics=linkedSetOf<DiagnosisTopic>()
        val signals=PowerAnalysisPreflight.detect(q)
        if (signals.asksBatteryHealth) topics += DiagnosisTopic.BATTERY_HEALTH
        val runtime=has("续航","还能用多久","能用几小时","看视频多久","看视频多长","runtime","battery life","battery last","will it last","how long") ||
            has("满电") && Regex("(?:撑|用)(?:多久|几小时)").containsMatchIn(q)
        if (runtime) topics += DiagnosisTopic.RUNTIME
        val rate=has("耗电快","掉电快","掉得快","耗电速度","掉电速度","今天耗电","电量下降","电量掉","掉电正常","耗电正常","drain rate","draining fast","drains fast","per hour","hourly drain","normal battery drain")
        // Bounded ellipses inside a power-report question; unrelated speeds remain unclassified.
        val localRate=Regex("^(?:(?:平均)?每小时(?:掉|消耗)(?:了)?(?:多少|几格)(?:电量|电)?|(?:这个|这)(?:掉电)?速度(?:正常吗|算正常吗|快吗)|(?:今天|今日)(?:全天)?(?:就是|都)?(?:掉电|掉)(?:得|这么|那么)?快(?:吗|不快)?)$")
            .matches(q.trimEnd('？','?'))
        if (rate || localRate || signals.asksDrainRate && !runtime) topics += DiagnosisTopic.DRAIN_RATE
        val bgRank=PowerAnalysisPreflight.asksBackgroundConsumptionRanking(q)
        val clauses=q.split(Regex("[，,；;。？！?!\\n]|\\band\\b|以及|还有|另外"))
        val totalRank=clauses.any(PowerAnalysisPreflight::asksConsumptionRanking) ||
            (has("总量","总耗电","total consumption","total battery") && has("最多","排行","排名","most","highest","ranking"))
        if (totalRank) topics += DiagnosisTopic.TOTAL_CONSUMPTION
        if (bgRank) topics += DiagnosisTopic.BACKGROUND_CONSUMPTION
        if (!totalRank && !bgRank && (signals.asksAttribution || PowerAnalysisPreflight.classify(q)==PowerQuestionIntent.ATTRIBUTION)) topics += DiagnosisTopic.BACKGROUND_RISK
        if (has("发热","烫","温度","overheat","hot","temperature")) topics += DiagnosisTopic.HEAT
        if (has("内存占","内存为什么","内存不够","ram usage","memory usage","memory full")) topics += DiagnosisTopic.MEMORY
        val hardware=has("厂家","厂商","内存抽奖","芯片","ram vendor","manufacturer","hardware","chipset")
        // Vendor identity alone is not a space question; quantities in the same clause still are.
        val storageUsage=has("空间","占用","剩余","还剩","剩下","容量","多大","大小","可用","不足","不够","满了",
            "space","room","capacity","how much","usage","available","remaining","free","full")
        if (has("存储","空间不够","storage","disk space") && (!hardware || storageUsage)) topics += DiagnosisTopic.STORAGE
        if (hardware) topics += DiagnosisTopic.HARDWARE
        if (has("要不要处理","需要处理","要不要关","关闭微信","关掉微信","要不要限制","should i stop","should i close","should i restrict","need to stop","need to fix")) topics += DiagnosisTopic.ACTION
        if (topics.isEmpty()) topics += DiagnosisTopic.OTHER
        return topics.toList()
    }
}
