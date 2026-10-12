package com.aegis.apa.agent.diagnosis

import com.aegis.apa.model.AppPowerEvidence
import com.aegis.apa.model.evidence.evidenceList
import java.util.Locale

enum class AppSubjectState { DEVICE, RESOLVED, AMBIGUOUS, MISSING, CONFLICTING }
class AppSubjectResolution(val state:AppSubjectState,val label:String,rows:List<AppPowerEvidence>) {
    val rows=evidenceList(rows.map { it.copy(packageNames=evidenceList(it.packageNames),displayNames=evidenceList(it.displayNames)) })
}

/** Exact package/UID or observed label matching; no fuzzy identity or device-model inference. */
object AppSubjectResolver {
    private val aliases=mapOf("微信" to "com.tencent.mm","wechat" to "com.tencent.mm",
        "qq" to "com.tencent.mobileqq","抖音" to "com.ss.android.ugc.aweme","相机" to "com.android.camera")
    private val packages=Regex("(?<![A-Za-z0-9_.])[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+(?![A-Za-z0-9_.])")
    private val uid=Regex("(?<![A-Za-z0-9_])uid\\s*[:：=]?\\s*([0-9]+)(?![0-9])",RegexOption.IGNORE_CASE)
    private fun spans(text:String,name:String):List<IntRange> {
        if(name.isBlank()) return emptyList()
        val token=Regex.escape(name.lowercase(Locale.ROOT))
        val regex=if(name.all { it.code<128 }) Regex("(?<![A-Za-z0-9_.])$token(?![A-Za-z0-9_.])") else Regex(token)
        return regex.findAll(text).map { it.range }.toList()
    }
    fun resolve(question:String,apps:List<AppPowerEvidence>):AppSubjectResolution {
        val text=question.lowercase(Locale.ROOT).replace(Regex("(?:不是|并非)\\s*[^，,；;]+?(?=是|而是)"),"")
        val requestedUids=uid.findAll(text).map { it.groupValues[1] }.distinct().toList()
        val requestedPackages=packages.findAll(text).map { it.value }.distinct().toList()
        val observed=apps.flatMap { it.displayNames }.distinct().associateWith { spans(text,it) }.filterValues { it.isNotEmpty() }
        fun covered(range:IntRange,other:IntRange)=range.first>=other.first && range.last<=other.last
        val labels=observed.filter { (name,ranges)->ranges.any { range->observed.none { (other,longer)->other.length>name.length && longer.any { covered(range,it) } } } }.keys.toList()
        val aliased=aliases.filterKeys { alias->spans(text,alias).any { range->labels.none { label->observed.getValue(label).any { covered(range,it) } } } }
        val labelPackages=apps.filter { app->app.displayNames.any { it in labels } }.flatMap { it.packageNames }
        val namedPackages=(requestedPackages+aliased.values+labelPackages).distinct()
        val explicit=requestedUids.isNotEmpty() || namedPackages.isNotEmpty() || labels.isNotEmpty()
        if(!explicit) {
            val candidate=Regex("^(.+?)(?:为什么)?(?:耗电|掉电|呢$)").find(text)?.groupValues?.get(1)?.trim()
                ?: Regex("^(?:why is|why does|is|does)\\s+(.+?)\\s+(?:draining|drains|using|consuming)").find(text)?.groupValues?.get(1)?.trim()
            val deviceWords=listOf("手机","电池","整机","今天","最近","这段","后台","哪个","谁","续航","为什么","是不是","有没有","就是","只是","感觉","累计","平均","自上次","每小时",
                "phone","battery","my","iqoo","vivo","oppo","redmi","小米","红米","一加","三星","pixel","samsung","realme","honor","荣耀","oneplus","nubia","poco","华为","苹果")
            fun deviceWord(word:String)=if(word.all { it.code<128 }) Regex("(?<![a-z0-9_])${Regex.escape(word)}(?![a-z0-9_])").containsMatchIn(candidate.orEmpty()) else candidate.orEmpty().contains(word)
            if(candidate!=null && candidate.isNotBlank() && candidate.length<=100 && deviceWords.none(::deviceWord))
                return AppSubjectResolution(AppSubjectState.MISSING,candidate,emptyList())
            return AppSubjectResolution(AppSubjectState.DEVICE,"",emptyList())
        }
        val label=(requestedPackages+aliased.keys+labels+requestedUids.map { "UID $it" }).distinct().joinToString(" / ")
        val matched=apps.filter { app->
            val uidOk=requestedUids.isEmpty() || app.uid?.toString() in requestedUids
            val nameOk=if(namedPackages.isNotEmpty()) app.packageNames.any { it in namedPackages }
                else labels.isEmpty() || app.displayNames.any { it in labels }
            uidOk && nameOk
        }
        // All explicitly requested packages/UIDs must exist; never silently ignore one missing target.
        if(matched.isEmpty() || requestedUids.any { u->matched.none { it.uid?.toString()==u } } ||
            namedPackages.any { p->matched.none { p in it.packageNames } })
            return AppSubjectResolution(AppSubjectState.MISSING,label,emptyList())
        val matchedUids=matched.mapNotNull { it.uid }.toSet()
        val completeRows=(matched+apps.filter { it.uid in matchedUids }).distinct()
        val grouped=completeRows.groupBy { it.uid?.let { id->"uid:$id" } ?: "packages:${it.packageNames.sorted()}" }
        val conflicting=grouped.values.any { rows->listOf(rows.map { it.estimatedPowerMah },rows.map { it.backgroundPowerMah }).any { values->values.distinct().size>1 } }
        val subjects=grouped.values.map { rows->
            val packagesForUid=apps.filter { it.uid!=null && it.uid==rows.first().uid }.ifEmpty { rows }
            rows.first().copy(packageNames=packagesForUid.flatMap { it.packageNames }.distinct(),
                displayNames=packagesForUid.flatMap { it.displayNames }.distinct(),sharedUid=packagesForUid.any { it.sharedUid } || packagesForUid.flatMap { it.packageNames }.distinct().size>1)
        }
        return AppSubjectResolution(if(conflicting) AppSubjectState.CONFLICTING else if(subjects.size==1) AppSubjectState.RESOLVED else AppSubjectState.AMBIGUOUS,label,subjects)
    }
}
