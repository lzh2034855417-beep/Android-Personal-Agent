package com.aegis.apa.agent.diagnosis

import com.aegis.apa.localization.AppLanguage

/** Limited general explanations; none introduces a measured fact or a cause on this device. */
object DiagnosisKnowledge {
    fun text(id:String,language:AppLanguage):String? {
        val en=language==AppLanguage.EN
        return when(id) {
            "estimate_method"->if(en) "These application values are system estimates, not direct measurements of each app's battery loss."
                else "应用耗电值是系统估算，不能当成逐个应用直接测得的电池损耗。"
            "window_scope"->if(en) "A cumulative report may mix active use and standby. A projection for that mix cannot describe continuous video or gaming."
                else "累计报告可能混合使用和待机；按这种强度外推的时长不能代表连续视频或游戏。"
            "background_state"->if(en) "An app's recorded background-state timer is not the complete duration over which all background power was consumed."
                else "报告中的后台状态计时，不等于全部后台耗电发生的完整时长。"
            else->null
        }
    }
}
