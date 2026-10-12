package com.aegis.apa

import com.aegis.apa.agent.*
import com.aegis.apa.localization.AppLanguage
import org.junit.Assert.*
import org.junit.Test

/** Tests the actual model-bound prompt contract, not the quality of a live model response. */
class FocusedAnalysisPromptTest {
    @Test fun healthPromptHasNoResidualAnswerLengthTarget() {
        val prompt=buildCloudAnalysisPrompt(context,"电池是否该换","Level 0",null,null,null)
        assertFalse(prompt.contains("400 至 600"))
    }
    @Test fun highestConsumptionRequestIsNotReplacedWithAnomalyDiagnosis() {
        val zh = buildCloudAnalysisPrompt(context, "哪个最费电", "Level 0", null, null, "报告已有排行")
        val en = buildCloudAnalysisPrompt(context, "Which app uses the most battery?", "Level 0", null, null, "Ranking available", AppLanguage.EN)
        assertTrue(zh.contains("先回答耗电总量"))
        assertTrue(en.contains("answer consumption first"))
    }
    @Test fun conciseAnswerUsesNaturalProseWithoutErasingUnknownsOrWarnings() {
        for (language in AppLanguage.entries) {
            val prompt = buildCloudAnalysisPrompt(context, "哪个应用后台耗电", "Level 0", null, null, "统计口径待核对", language)
            if (language == AppLanguage.ZH_CN) {
                assertTrue(prompt.contains("用自然段直接回答，不必逐项列出栏目"))
                assertTrue(prompt.contains("未能确认异常不等于确认正常"))
                assertFalse(prompt.contains("可用纯文本字段：结论：、异常：、建议：、必要限制："))
            } else {
                assertTrue(prompt.contains("Unconfirmed abnormality is not confirmed normality"))
                assertTrue(prompt.contains("Use natural prose"))
            }
        }
    }
    @Test fun runtimeIsNotProactivelyPromotedIntoRateAnswer() {
        val zh = buildCloudAnalysisPrompt(context, "今天耗电快不快", "Level 0", null, null,
            "统计周期：自上次充满后\n平均耗电：45.1–47.2 mAh/小时\n同等使用强度预计续航：92.7–96.9小时")
        val en = buildCloudAnalysisPrompt(context, "Is my battery drain rate normal?", "Level 0", null, null,
            "Average drain: 45.1–47.2 mAh/hour", AppLanguage.EN)
        assertTrue(zh.contains("未明确询问续航时，正文不主动输出外推时长"))
        assertTrue(en.contains("Do not proactively include projected runtime"))
        assertFalse(zh.contains("直接报告该统计周期的平均耗电速度和同强度预计续航"))
    }
    @Test fun validRateDoesNotEstablishFastSlowOrNormalInEitherLanguage() {
        val report = "统计周期：自上次充满后\n平均耗电：45.1–47.2 mAh/小时（1.0–1.1%/小时）"
        val zh = buildCloudAnalysisPrompt(context, "今天耗电快不快", "Level 0", null, null, report)
        val en = buildCloudAnalysisPrompt(context, "Is my battery drain rate normal?", "Level 0", null, null,
            "Period: since last full charge\nAverage drain: 45.1–47.2 mAh/hour", AppLanguage.EN)
        assertTrue(zh.contains("有效速率不等于有可比基线"))
        assertTrue(zh.contains("不能仅凭速率判断快、慢、正常或异常"))
        assertTrue(en.contains("A valid rate does not establish a comparable baseline"))
        assertTrue(en.contains("fast, slow, normal or abnormal"))
        assertTrue(zh.contains(report))
        assertFalse(zh.contains("如果无法判断速度，围绕速率缺口给出一个测量步骤"))
    }
    @Test fun attributionAllowsUnverifiedCluesWithoutTurningCountsIntoAnomalies() {
        val report = "com.tencent.mm: wake lock 24 min; wakeups 500; unverified"
        val zh = buildCloudAnalysisPrompt(context, "微信后台耗电怎么回事", "Level 0", null, null, report)
        val en = buildCloudAnalysisPrompt(context, "Which app is causing battery drain?", "Level 0", null, null, report, AppLanguage.EN)
        assertTrue(zh.contains("待验证线索"))
        assertTrue(zh.contains("不得把累计次数换算成本周期频率"))
        assertTrue(en.contains("unverified clue"))
        assertTrue(en.contains("Do not convert cumulative counts into a rate for this drain window"))
        assertTrue(en.contains(report))
    }
    @Test fun conciseContractOmitsNormalCommentaryAndDoesNotForceRepeatedMeasurements() {
        val zh = buildCloudAnalysisPrompt(context, "今天耗电快不快", "Level 0", null, null,
            "统计周期：自上次充满后\n平均耗电：339.3 mAh/小时（4.6%/小时）")
        val en = buildCloudAnalysisPrompt(context, "Is my battery drain rate normal?", "Level 0", null, null,
            "Average drain: 339.3 mAh/hour; 4.6%/hour", AppLanguage.EN)
        assertTrue(zh.contains("同一速率和窗口只说一次"))
        assertTrue(zh.contains("没有异常就省略异常段落"))
        assertTrue(zh.contains("不因缺少历史基线就主动安排新的观察任务"))
        assertTrue(en.contains("State each rate, projection and window only once"))
        assertTrue(en.contains("Omit the anomaly section when no anomaly is supported"))
        assertFalse(en.contains("Conclusion, Evidence, Priority action, Verification/rollback, Critical limitation"))
        assertTrue(zh.contains("339.3 mAh/小时"))
        assertTrue(en.contains("339.3 mAh/hour"))
    }
    private val context = DeviceContext("Fixture", "16", 60, 10, 20, 30, 40, 2)

    @Test fun deviceSystemPolicyRequiresTargetEvidenceAndOneVerifiableActionInBothLanguages() {
        val zh = AgentPromptPolicy.systemPrompt(language = AppLanguage.ZH_CN)
        val en = AgentPromptPolicy.systemPrompt(language = AppLanguage.EN)
        listOf("优先对象", "数值、单位、来源和统计窗口", "一个优先动作", "回退", "不得编造置信度百分比").forEach {
            assertTrue("Missing Chinese contract: $it", zh.contains(it))
        }
        listOf("priority target", "value, unit, source, and measurement window", "one priority action", "rollback", "Never invent confidence percentages").forEach {
            assertTrue("Missing English contract: $it", en.contains(it))
        }
    }

    @Test fun attributionTasksAnchorPriorityToLocalVerdictInsteadOfInventingCulprits() {
        val report = "Fixture app (com.fixture.app): 120 mAh; confidence low"
        val zh = buildCloudAnalysisPrompt(context, "哪个应用最费电", "Level 0", null, null, report)
        val en = buildCloudAnalysisPrompt(context, "Which app is causing battery drain?", "Level 0", null, null, report, AppLanguage.EN)
        assertTrue(zh.contains("只从本地裁决已有的候选中选择优先对象"))
        assertTrue(en.contains("Choose the priority target only from candidates already in the local verdict"))
        assertTrue(zh.contains("不能唯一排序"))
        assertTrue(en.contains("cannot establish a unique priority"))
        assertTrue(en.contains(report))
    }

    @Test fun englishHealthQuestionExcludesUnrelatedAppAndPowerPayloads() {
        val prompt = buildCloudAnalysisPrompt(context, "Should I replace my battery?", "Level 0",
            "Health: good", "UNRELATED_APP_PAYLOAD", "UNRELATED_POWER_PAYLOAD", AppLanguage.EN)
        assertTrue(prompt.contains("Health: good"))
        assertFalse(prompt.contains("UNRELATED_APP_PAYLOAD"))
        assertFalse(prompt.contains("UNRELATED_POWER_PAYLOAD"))
        assertTrue(prompt.contains("Do not turn a coarse good-health status into a health percentage"))
        assertTrue(prompt.contains("official battery test"))
    }

    @Test fun englishShortDrainWindowCannotBecomeRuntimeProjection() {
        val prompt = buildCloudAnalysisPrompt(context, "Is my battery drain rate normal?", "Level 0", null, null,
            "Period: since last full charge\nAverage drain: 90 mAh/hour\nWindow note: under 2 hours", AppLanguage.EN)
        assertTrue(prompt.contains("90 mAh/hour"))
        assertTrue(prompt.contains("Do not project full runtime from a window under 2 hours"))
        assertTrue(prompt.contains("Do not label a rate abnormal without a comparable baseline"))
    }

    @Test fun drainQuestionDoesNotRedirectMissingRateIntoUnrelatedAppRankings() {
        val prompt = buildCloudAnalysisPrompt(context, "掉电速度正常吗", "Level 2", null, null, "没有有效速率")
        assertFalse(prompt.contains("即使无法判断速度，仍可解释高耗电应用和后台耗电排行"))
        assertFalse(prompt.contains("后台耗电排行优先指出后台耗电量和占比"))
        assertFalse(prompt.contains("可解释报告给出的一项 Scene 手动操作"))
        assertFalse(prompt.contains("主要耗电："))
        assertTrue(prompt.contains("一个取得该证据的下一步") || prompt.contains("一次 APA 未充电续航观察"))
    }

    @Test fun englishLevelZeroPromptDoesNotCarryAdvancedDiagnosticAdvice() {
        val prompt = buildCloudAnalysisPrompt(context, "Which app is causing battery drain?", "Level 0", null, null,
            "Evidence: com.fixture.app 120 mAh\nScene advice: freeze com.fixture.app", AppLanguage.EN)
        assertTrue(prompt.contains("Evidence: com.fixture.app 120 mAh"))
        assertFalse(prompt.contains("Scene advice: freeze"))
    }

    @Test fun freeChatRemainsNaturalRatherThanForcedIntoDeviceDiagnosis() {
        for (language in AppLanguage.entries) {
            val system = AgentPromptPolicy.systemPrompt(deviceAdviceMode = false, language = language)
            val prompt = buildCloudAnalysisPrompt(null, "Hello", null, null, null, null, language)
            assertFalse(system.contains("priority target"))
            assertFalse(system.contains("优先对象"))
            assertFalse(prompt.contains("[Focused answer task]"))
            assertFalse(prompt.contains("【定向回答任务】"))
        }
    }
}
