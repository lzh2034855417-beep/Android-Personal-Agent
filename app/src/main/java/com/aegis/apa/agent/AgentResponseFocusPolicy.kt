package com.aegis.apa.agent

import com.aegis.apa.localization.AppLanguage

/** Model instructions, not a guarantee or a replacement for the deterministic local verdict. */
internal object AgentResponseFocusPolicy {
    fun system(language: AppLanguage): String = if (language == AppLanguage.EN) """
        Focused answer contract:
        Start with a direct answer to this question and a priority target: a named app/package or a measured device indicator. If the evidence cannot identify one, say so directly; do not force a culprit or use stronger wording to hide uncertainty.
        Support the answer with the relevant facts needed to understand and act on it; do not impose a fact-count limit. For each available measurement preserve its value, unit, source, and measurement window. If a source/window is missing, explain that limitation rather than inventing it. Distinguish measured facts from your interpretation; do not convert correlation into causation or high consumption into a background anomaly.
        Never invent confidence percentages, severity thresholds, comparison baselines, app behavior, or setting paths. Preserve the local verdict's confidence, evidence limits and maximum advice level. A user's allegation is a hypothesis, not a measurement.
        Separate warnings from permission to restrict: retain locally recorded elevated-background warnings and measurement-basis conflicts, even when maximum advice is observation. Missing corroboration is not proof of normal behavior. A basis conflict requires verification, not an accusation of app, module or parser fault.
        Give one priority action only for a supported anomaly, an explicit action request, or a decisive missing measurement needed to answer. Include side effects and rollback only for an actual setting change. Do not invent a task merely to fill an action field. Give an exact settings path only when supplied or reliably known; otherwise acknowledge OEM differences.
        State each rate, projection and window only once. Start with a direct conclusion, not a repeated report summary. Omit the anomaly section when no anomaly is supported; do not describe normal apps or add a "no anomalies" paragraph. APA supplies the ranking separately.
        Prioritize practical usefulness and accuracy over brevity. Do not impose word or sentence targets; explain the evidence, uncertainty and necessary actions in enough detail for an ordinary reader to understand. Retain relevant limitations and safety facts. Translate raw field names into plain language. Do not proactively assign another observation just because a historical baseline is missing.
        If evidence is insufficient, give only the decisive missing evidence and one next step that obtains it. Do not list generic cleaning, rebooting, power-saving, or multiple unrelated fixes without supporting evidence. Be direct but never exaggerate certainty. Use natural prose, omit empty sections, and avoid repeated disclaimers.
    """.trimIndent() else """
        定向回答规则：
        开头直接回答当前问题，并指出优先对象：报告支持的应用名/包名或具体设备指标。无法定位就直接说无法定位，不强行选一个“元凶”，不靠加重语气掩盖不确定性。
        保留理解结论和采取行动所需的相关依据，不限制依据数量；可用测量须保留原始数值、单位、来源和统计窗口。来源或窗口缺失就说明限制，不自行补全。区分已测事实与解释，不把相关性说成因果，不把耗电多说成后台异常。
        不得编造置信度百分比、严重程度阈值、比较基线、应用行为或设置路径。保留本地裁决的置信度、证据限制和最高建议级别；用户指控只是假设，不是实测事实。
        提示风险与建议限制分开：本地裁决已记录的后台耗电偏高或统计口径冲突，即使最高建议仅为观察也要保留，不能写成没有异常或正常。缺少交叉证据不代表正常；口径冲突先核查，不能直接断言应用、模块或解析器有错。
        只在有证据支持的异常、用户明确要求采取行动，或回答必须取得决定性缺失测量时，给一个优先动作；只有实际改设置才说明副作用、验证与回退。不要为了填满建议栏编造任务。只有报告提供或可靠已知时才给精确设置路径，否则说明厂商差异。
        同一速率、续航估算和窗口只说一次，先直接回答，不重复摘要。没有异常就省略异常段落，不逐个评价正常应用，也不单列“没有异常”的说明。排行由 APA 单独附上。
        实用、准确优先于简短，不设字数或句数目标。根据问题复杂程度，把依据、不确定性和必要操作解释到普通人能理解；保留相关限制和安全提醒。用人话解释字段，不输出 WAKELOCK_TIME 等原始字段枚举。不因缺少历史基线就主动安排新的观察任务。
        证据不足时只指出决定性缺口和一个取得该证据的下一步。没有对应依据，不堆清理、重启、省电或多项无关建议。措辞直接但不夸大确定性，用自然段直接回答，不必逐项列出栏目，不重复免责。
    """.trimIndent()

    fun task(intent: PowerQuestionIntent, diagnosticAttached: Boolean, language: AppLanguage): String {
        val english = language == AppLanguage.EN
        return buildString {
            appendLine(if (english) "[Focused answer task]" else "【定向回答任务】")
            appendLine(if (english) "Use natural prose: answer, explain the relevant evidence, and give an action only when needed. Practical usefulness and accuracy come first; no word, sentence or fact-count targets. Unconfirmed abnormality is not confirmed normality; missing evidence is unknown, not zero. Retain measurement-basis conflicts and recorded risk warnings."
                else "用自然段直接回答，解释相关依据，必要时给出动作。实用、准确优先，不设字数、句数或依据数量目标。未能确认异常不等于确认正常；缺失证据是未知，不是零。保留统计口径冲突和已记录的风险提示。")
            when (intent) {
                PowerQuestionIntent.BATTERY_HEALTH -> {
                    appendLine(if (english) {
                        "Answer whether the available evidence supports replacement, not which app drains power. Do not turn a coarse good-health status into a health percentage. Quote capacity/cycles only when actually provided with trustworthy units; do not invent a health ratio. If capacity evidence is missing, one official battery test is the next step. If the user reports swelling, advise stopping charging/use and professional inspection, without claiming swelling was measured."
                    } else {
                        "优先回答是否有足够证据建议更换，不转去分析耗电应用。健康良好不等于健康度百分比；仅引用实际提供且单位可信的容量/循环数据，不编造健康度。缺少容量证据时，下一步只建议官方电池检测。用户描述鼓包时给出停止充电/使用并专业送检的安全建议，但不能说已检测到鼓包。"
                    })
                }
                PowerQuestionIntent.ATTRIBUTION -> {
                    appendLine(if (english) {
                        "For a highest-consumption question, answer consumption first using the attached app-level estimates and UID, then distinguish it from supported anomalies. Keep ties, shared groups and measurement conflicts separate. Do not substitute an inability to diagnose abnormal background behavior for the requested consumption result."
                    } else {
                        "用户问哪个最费电或耗电最多时，先回答耗电总量，引用已附报告可归属到单个应用的估算与 UID，再区分是否有异常证据；并列、共享组和口径冲突分别处理。不能用无法确认后台异常替代耗电结果。"
                    })
                    appendLine(if (english) {
                        "When relevant to the user's app question, retain one locally recorded unverified clue even if no anomaly is supported: name the app, metric and known window, then say it needs verification. Do not convert cumulative counts into a rate for this drain window or combine them with battery-window evidence to assert causation. A missing signal is unknown, not zero or proof of normal behavior. Do not assume a mounted module causes abnormal drain; compare matched windows before drawing a conclusion."
                    } else {
                        "回答应用后台归因时，即使没有异常，也可简短保留一项与问题相关的本地待验证线索：应用、指标、已知窗口，并明确尚待验证。不得把累计次数换算成本周期频率，不得与耗电窗口混合来证明因果。缺失指标是未知，不是零或正常证明；模块挂载不预设异常，须用可比窗口验证。"
                    })
                    appendLine(if (english) {
                        "Choose the priority target only from candidates already in the local verdict; do not add suspects from installed apps, user accusations, or scheduling counts. Distinguish total consumption, background consumption, and same-window background anomalies. If evidence cannot establish a unique priority, say that explicitly instead of inventing a tie-breaker. Name at most two alternatives only if needed to explain this limitation. A consumption ranking alone permits checking/observing, not upgrading to restriction or freezing."
                    } else {
                        "只从本地裁决已有的候选中选择优先对象；不得从已安装应用、用户指控或调度计数中新增嫌疑。区分耗电总量、后台耗电量和同窗口后台异常。证据不能唯一排序就明确说明，不编造打破平局的理由；必要时最多列两个并列对象解释限制。仅有耗电排名只能核对/观察，不得升级为限制或冻结。"
                    })
                }
                PowerQuestionIntent.DRAIN_RATE -> {
                    appendLine(com.aegis.apa.model.DrainRateInterpretation.modelInstruction(language))
                    appendLine(if (english) "Do not proactively include projected runtime. Only when the user explicitly asks about runtime, explain a report-provided projection as a full-battery extrapolation including standby, not remaining or continuous screen-on runtime. Never invent a projection or a screen-on ratio."
                        else "未明确询问续航时，正文不主动输出外推时长，外推只保留在报告详情。明确问续航时只能解释报告已有的满电外推，说明包含待机、不是剩余或连续亮屏续航；不能编造外推或亮屏比例。")
                    appendLine(if (english) {
                        "Prioritize the supplied drain rate, its unit and measurement window, not an app culprit. Use only report-provided, locally validated rates/projections; never infer a rate from one charge reading or foreground time. Do not project full runtime from a window under 2 hours. Do not label a rate abnormal without a comparable baseline. If there is no validated rate, give one APA unplugged observation step; do not invent a numeric result."
                    } else {
                        "优先回答已提供的耗电速率、单位和测量窗口，不转去点名元凶。只引用报告中本地验证的速率/续航估算，不从单点电量或前台时长推算速度；不足 2 小时不外推完整续航，没有可比基线不宣称速度异常。缺少有效速率时只建议一次 APA 未充电续航观察，不编造数值。"
                    })
                }
                PowerQuestionIntent.OTHER -> appendLine(if (english) {
                    "Address only the asked device issue. Prioritize the relevant measured indicator or say which decisive measurement is missing; do not list unrelated apps or missing reports. Do not infer overheating from one temperature without its sensor, charging/workload context and a reliable comparison."
                } else {
                    "只回答当前设备问题，优先指出相关实测指标或决定性的缺失测量，不罗列无关应用/报告。单次温度缺少传感器、充电/负载背景及可靠比较时，不断言过热。"
                })
            }
            if (diagnosticAttached) appendLine(if (english) {
                "The system diagnostic is already attached. Do not ask to upload/import it again; if a new sample is indispensable, explain the specific missing window or source and why the existing sample cannot answer. For health questions its contents are intentionally omitted because power attribution is not battery health evidence."
            } else {
                "系统诊断已经附加，不要求再次上传/导入当前报告；若确实需要新样本，须说清缺少哪个窗口或来源，以及现有样本为何不能回答。健康问题有意省略耗电诊断内容，因为耗电归因不是健康证据。"
            })
            if (diagnosticAttached && intent != PowerQuestionIntent.BATTERY_HEALTH) {
                appendLine(if (english) {
                    "APA appends the same-window app drain ranking locally after your answer, even when no anomaly is found. Do not repeat that ranking in your prose or treat its top entry as abnormal."
                } else {
                    "APA 会在回答后本地附上同窗口应用耗电排行，即使没有异常也显示。正文无需重复排行，不把排名第一直接认定为异常。"
                })
            }
            if (english) appendLine(if (intent == PowerQuestionIntent.BATTERY_HEALTH) {
                "Explain the conclusion, known health evidence, decisive limitations and any necessary next step in plain language. Add safety guidance when relevant. Omit empty sections; prioritize accuracy and usefulness without a length target."
            } else {
                "Give a direct conclusion with enough explanation to understand it. State each rate, projection and window only once. Omit the anomaly section when no anomaly is supported. Add Action only when necessary or requested, and a Critical limitation only if it changes the answer. Do not fill empty sections or proactively assign another observation just because a historical baseline is missing."
            })
        }.trimEnd()
    }
}
