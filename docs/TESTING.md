# 测试与验证记录

## 问题驱动诊断向导全链路验收（2026-10-09，开发副本）

**已实现**：待机掉电／使用发热本地规则、显式回答／样本确认、版本化内存会话、单一手动主动作，以及独立可选解释的预览／确认／备注默认关闭／取消／过期结果保护。向导只在页面 ViewModel 内存保留，配置变化保留，进程死亡重新开始；最多两份已确认摘要。热读数按各自来源和时间描述性并列，不进入耗电比较、不计算散热改善或健康百分比；生产窗口起止未知不能计算调整效果。

**合成验证**：新增 `GuidedDiagnosticPipelineTest` 十项，从真实 Bug Report extractor/parser → adapter → 两套 evaluate → payload，覆盖选区／actual=0／重复区段拒绝、不完整映射／共享 UID、未知窗口／归属／回答门控、本地主动作不可替换、报告热状态优先级、备注及标识隐私、温度不进耗电比较和记录缺失／保存失败不伪造成功。正向验证动作只使用显式标注的合成窗口元数据；真实生产报告没有该能力。两份完整报告的解释载荷可超限，测试验证拒绝发送且不截断本地事实。

最终审查修复补充十项 JVM 测试：Activity 共用初始化器保留主动选择的无 Key 会话；整体耗电使用独立 `OVERALL_POWER_MAH` 覆盖，不升级应用 `POWER_MAH`；真实进程／恢复观察经 adapter→发热规则→payload 保留未知充电窗口及粗略掉电速度；共用主动作／手动重试／主动刷新事件分发与基础快照交付边界验证实际分发次数、完整版本键、在途任务和两样本替换上限。任务已结束但会话未结束时可主动刷新；已识别系统警告仍优先，实际结束会话不可复活。新读数仍须预览确认，无自动采样／重试。确认勾选项改为合并语义的带标签行，仪器断言检查标签及 checkbox role，仅编译未上机。

门控敏感性 RED：临时仅在测试的 adapter→rule 边界给真实 ROOT 样本伪造匹配的明确窗口和无充电状态；10 项中 1 项预期行为断言失败（期待 `idle.observe_condition`，实际 `idle.verify_background`）。移除变异后 10/10 通过。它证明断言能抓住错误窗口授权，不是发现或提交了生产缺陷。首次夹具运行的三项失败已纠正（重复支持标题应拒绝、缺失可选来源单独保留、双完整报告应超限），不计作产品行为 RED。

最终离线命令使用现有 Android Studio JBR、Gradle 缓存与 wrapper，在 `C:/Users/ROG/Documents/APA/work/current` 执行：

```powershell
$env:JAVA_HOME = 'C:/Program Files/Android/Android Studio/jbr'
$env:GRADLE_USER_HOME = 'C:/Users/ROG/.gradle'
./gradlew.bat testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline
$env:TEMP = 'C:/Users/ROG/Documents/APA/work/current/.superpowers/sdd/2026-10-03-guided-diagnostics/eval-temp'
$env:TMP = $env:TEMP
& 'C:/Users/ROG/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe' -B -X utf8 -m unittest discover -s scripts/ai_eval -p 'test_*.py' -v
```

最终审查修复后的 Gradle 退出 0（36 秒），`:app:testDebugUnitTest` 实际执行；新鲜 XML 为 **693 项／90 套件，0 failure/error/skipped**，时间范围 `2026-10-09T15:47:34.297Z` 至 `15:47:38.101Z`。原 pipeline 十项保留；本轮新增十项，另强化既有重复动作断言。Python **18/18** 通过，临时目录运行后为空。Debug 与 Android 仪器 APK 均重新构建，仪器 Kotlin 源码实际编译；这些结果不代表设备运行。

Lint XML：Debug **0 错误／35 警告**；Release **0 错误／33 警告**。共同警告为 `GradleDependency` 3、`ModifierParameter` 4、`OldTargetApi` 1、`RedundantLabel` 1、`UnusedResources` 12、`UseKtx` 9、`UseTomlInstead` 3；Debug 另有 `NewerVersionAvailable` 2（既有机型名称库／Compose 插件依赖）。这些位置在原有构建配置、Manifest、资源、聊天／诊断界面和偏好／分享工具；没有 `Guided*.kt`、两套新规则或新 pipeline 文件告警。未升级依赖或添加 suppression。报告：`app/build/test-results/testDebugUnitTest/TEST-*.xml`、`app/build/reports/tests/testDebugUnitTest/index.html`、`app/build/reports/lint-results-{debug,release}.{xml,html,sarif}`。

本地 APK：`app/build/outputs/apk/debug/APA-v0.3.0-debug.apk`（SHA-256 `A94974BB80785DB097491C591B2EB7361A158BDC220BB7422821425792ACC28E`）；已编译仪器 APK：`app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`（`4F12741BC663B10F8FBFD3F7DF8B615BA125374807EA290C4D9AA507E037A26C`）。均未安装／发布。

**设备验证：未运行**。发布前需另行授权执行 OEM／Root 输出、真实 Keystore、MainActivity 回调时序、旋转／后台返回／退出／取消／删除／进程死亡、小屏／大字体／IME／滚动／读屏与中英文，以及实际 Android 解码器及两种协议仪器测试。分别用缺失和冲突样本做人工可用性验收，确认用户能说明未知项与下一步。

**真实模型验证：未运行**。离线十二例是手工合成契约；格式 PASS 和合法 ID 不能证明准确，全部人工事实核查仍待执行。未来授权模型运行须保留精确载荷及原始响应，分别记录格式错误和人工事实错误的分母与未审数量，见 [guided-diagnostics-evaluation](guided-diagnostics-evaluation.md)。本轮不连接设备／服务、不下载依赖、不推送或发布；此开发副本验证不能替代主目录同步后的独立复验。

## 双语回答过滤与离线评测（2026-10-02）

- 基线 `7547b7c`，分支 `codex/bilingual-ai-evals`。补齐英文及混合语言的 L0/普通聊天高级动作过滤、已附报告重复索取过滤和英文健康任务字段清洗；按句段保留普通设置、否定性提醒与报告事实。
- 新增 19 项 JVM 回归。独立审查提出的应用停用、非 com 包名、普通后台数据设置、名词解释、混合语言否定、报告上传事件、项目符号及中文“报告提供了”均先复现失败再修复。过滤仍是保守词法规则，不保证拦截所有改写或证明证据准确。
- 全量 JVM **381 项，65 个套件，0 failure/error/skipped**；Debug 与仪器测试 APK 构建成功；Debug/Release Lint 各 0 错误、35 个既有警告。仪器测试未上机执行，远端 CI 未运行。
- 新增 12 个合成中英文场景（6 类风险）、标准库离线检查器和强制人工评分准则；CI 增加工具单测。Python **14 项通过**，包含 ISO 周日期先失败后修复的严格日期校验。
- 手工好样例退出 0：12/12 覆盖、0 个词法标记、12 项人工待审；手工坏样例退出 1：12/12 覆盖、4 例共 10 个标记、12 项人工待审。另 8 个语义错误样例仍可词法 CLEAR，明确展示自动筛查的局限。它们不是模型运行，不代表任何准确率。
- 真实评测要求保存精确系统提示词、最终模型消息、历史、参数、应用版本，以及分别保存原始/显示回答。本轮没有读取 Key、请求真实模型、安装手机、推送或发布。复核后的补丁无剩余重要审查意见。

## AI 定向回答约束（2026-10-02）

- 基线 `61034e7`，分支 `codex/focused-ai-output`。用户确认方向：回答优先点名有证据支持的对象，引用数值/单位/来源/窗口，只给一个优先动作，并说明副作用、验证与设置回退；不能靠加重语气伪装确定性。
- 中英文共用定向策略：区分总耗电、后台耗电与同窗口异常，服从本地裁决及最高建议级别；并列或证据不足时不强行选“元凶”，不编造置信度百分比、基线、阈值或设置路径。健康、速率、归因和普通设备问题分别约束；未附报告的自由聊天不套诊断格式。
- 英文健康任务和中文一致：不发送无关应用/耗电诊断正文；英文 L0 诊断正文不夹带 Scene 操作。速率证据不足不再转去解释无关的应用排行。
- 新增 7 项真实提示词输出契约测试：先复现 5 项失败，修改后补充速率重定向测试并复现其失败。全量 JVM **362 项，0 failure/error**；Debug 与仪器测试 APK 构建、双变体 Lint 通过，Lint 各 0 错误、35 个既有警告。
- 这些测试验证发送给模型的指令/数据边界，不证明真实模型一定遵守，也不等于诊断准确率提升。没有读取 Key、调用真实模型服务、执行仪器测试、推送或发布；真实回答效果仍需使用代表性报告与问题核对。
- 独立审查发现速率任务仍继承了后台排行/Scene 操作/主要耗电字段的旧指令。扩展 L2 回归并先复现失败后，将这些指令限定为归因任务，速率字段改为实测速率；审查复核没有剩余重要问题。

## 长对话、Root 采集与 CI 整合（2026-10-02）

- 基线 `ec83969`，分支 `codex/performance-root-ci`。长对话改用带稳定 UI 标识的 LazyColumn，初始最近 30 条、每次加载 30 条，内存与加密归档统一最近 100 条；阅读历史时不自动跟随新消息，提供返回最新入口。聊天页面及发送前检查从 MainActivity 拆到 AgentChatScreen。
- Root/普通硬件命令并行排空 stdout/stderr，采集输出限长；超时、取消、线程中断均清理进程/流，取消后不进入降级命令。界面提供停止读取，并阻止失效任务写回新会话状态。
- 中英文诊断统一结论、证据、样本与下一步；来源失败、覆盖缺口、未知原文和原始电量窗口保留，不把缺少证据表述为没有异常。
- 新增 GitHub PR/push JVM、双变体 Lint、Preview/仪器测试 APK 检查，以及独立 Android 16 模拟器任务。工作流仅完成静态检查，尚未推送或在 GitHub 运行；细节见 CI.md。
- 本地全量 JVM 355 项通过（0 failure/error）；Debug 与仪器测试 APK 构建成功，Debug/Release Lint 各 0 错误、35 个警告。最终审查后的复验以本节后续记录为准。
- 当前 adb 无设备、无 AVD、无系统镜像。仪器测试仅编译，未执行；Root 授权/OEM 输出、长对话滚动与字体放大、停止读取/旋转仍须上机确认。未调用真实模型服务、未覆盖手机正式版、未发布。
- 最终审查后复验：同一全量命令退出 0，63 个 JVM 套件共 355 项，0 failure/error；双变体 Lint 仍各 0 错误、35 警告，新增长对话与双语诊断 UI 测试已编译。审查修正自动滚动反馈、失效 L2 测试假设、懒加载离屏断言及测试会话隔离；模拟器配置启用软键盘。

审计日期：2026-09-16，实机记录核对至 2026-09-10。本次未发布、未覆盖手机正式版、未调用真实模型服务；经用户授权在手机安装独立 Preview 执行测试。

## 上机前可信度门控（2026-09-16，当前开发代码）

- 新增真实能力门控：L0 始终可用；L1 在尚未实现 Shizuku 服务连接与授权读取前不可选；L2 必须先在能力页成功读取 Root 数据，不能再把仅检测到 `su` 或用户点选等级当作已授权。
- 本地模式不再展示不会被本地分析消费的“应用报告”开关。在线发送说明现在列出等级报告、可选应用/使用习惯/系统耗电报告、同服务最近最多 12 条历史，并明确 Root 原始输出不发送但读取出的容量、循环、温度等摘要可能随 L2 等级报告发送。
- L0 响应保护补充 Magisk、KSU、LSPosed、Xposed、Zygisk、shell/命令等高级动作词，并按句段过滤，避免一个高级词删除同一行里无关的普通设置建议。
- TDD 红灯分别复现策略类缺失、附件策略缺失、同一行高级建议漏网，以及“尚未读取 Root 被误当作无错误读取”；修复后完整 JVM 共 **243 项，49 个测试套件，0 failure、0 error、0 skipped**。
- `assembleDebug`、`assembleRelease`、`lintDebug`、`lintRelease`、`compileDebugAndroidTestKotlin` 均成功。Debug/Release Lint 各 0 错误、26 个警告；本轮只完成仪器测试源码编译，没有连接设备运行。
- Debug APK：`APA-v0.2.0-debug.apk`，SHA-256 `714B30DF67ADD324D1480F176A24842689BA5343F682D3B31B1E9C894552447F`。Release APK 仅作为本地构建产物验证，不代表已签名发布。
- 待真机确认：Root 成功读取后 L2 解锁、拒绝/超时后保持 L0、旧会话高级等级自动降级、窄屏下禁用按钮与说明文案布局，以及在线发送前取消系统耗电报告。

## 普通用户续航观察（2026-09-14，当前开发代码）

- 新增两点式本地观察：拔电后记录起点，至少 30 分钟后记录终点，计算区间电量下降与平均 `%/小时`；不把结果冒充应用归因。
- JVM 共 195 项，0 failure、0 error。新增覆盖有效速率、测量可靠性分级、起止及中途充电、用户确认、未知电源状态、短区间电量反升、无可测下降、重复开始、过早结束继续观察、单调时钟、磁盘检查点编解码与恢复后固定粗略，以及电池语境、误匹配和混合速度/归因问法。
- `compileDebugAndroidTestKotlin`、`lintDebug`、`assembleDebug` 成功；Lint 0 错误，既有告警保留。新增仪器测试源码覆盖入口和有效结果展示，但本轮没有安装 APK 或运行真机仪器测试。
- 续航观察回答固定在本机生成；即使配置了模型 Key，也不会自动上传精确观察时间或电量轨迹。系统 Bug Report / Root 诊断摘要仍遵循独立的用户选择边界。
- 进行中的观察只把一个起点和已检测到的充电标记写入独立本地偏好；不保存轨迹、不依赖常驻服务、不进入系统备份。应用进程存活时由 Application 级接收器记录插电，进程回收或重启后恢复时忽略开机相对时钟，结束前强制询问是否充过电并固定降级为粗略。待真机验证后台 30 分钟以上、中途插拔电源、进程回收、重启、字体放大和任务移除。
- Bug Report 主报告改为流式逐行解析，只保留限长后的耗电白名单段落；导入回归覆盖标准主报告、FS 二进制附件、带载荷目录、`systrace.txt`、超过旧 8 MiB 上限的主报告、Android 9+ CRITICAL/HIGH 服务段落、旧式 ZIP MIME、重命名文件，以及既有的路径穿越、嵌套压缩包、条目数量、大小、损坏和取消边界。主报告与跳过附件使用独立预算，跳过任何大条目时也会持续检查取消信号。原始报告仍不落盘、不发送模型。
- 真实格式解析回归覆盖 AOSP 的 `Uid/UID` 耗电行和 CPU `fg/bg/fgs` 状态时长、含 `*ACTIVE*` 的新旧 Alarm Stats 包级嵌套块、`dumpsys package` 的 Package/userId/appId 块与工作资料 UID，并从合成完整 Bug Report 一路验证到本地排行与可回退 Scene 建议。额外覆盖超长 UID、时长和累计计数，确认无崩溃、无整数回绕且溢出状态不能被后续数据洗白。

### 明日 Android Studio 真机手测

1. 手机连接 Android Studio 后直接运行 `app` 的 Debug 变体；确认安装的是独立的 `APA Preview / 0.2.0-preview`，不用覆盖稳定版。
2. 进入 **Agent → 选择报告 → 系统耗电诊断**，确认“导入系统报告”在最前；展开 **辅助：粗略续航测量**。拔掉充电器后开始；若仍在充电，必须拒绝建立起点。
3. 正常开始后立刻点“结束观察并计算”，必须先出现“期间是否充过电？”；选择“没有充过电”后，因不足 30 分钟应继续观察且保留原起点。
4. 取消并重新开始，退出 APA，期间插一次电再拔掉；重新打开并结束时必须判定“观察期间检测到连接电源”，不能给出 `%/小时`。
5. 再做一次干净观察：开始后从最近任务划掉 APA，至少 30 分钟且下降至少 1 个百分点，再打开并选择“没有充过电”。结果应显示平均掉电速度、可靠性为“粗略”，并提示依赖用户确认。再以“充过电或不确定”结束一轮，必须作废。
6. 输入“今天耗电快吗”或“电量一小时掉了 5%，正常吗”：应直接出现 `LOCAL · BATTERY OBSERVATION` 的本地确定性回答，且可以“复制全文”，不能发出模型请求。
7. 输入“哪个软件最费电”：没有系统诊断时必须要求导入 Bug Report；仅有续航观察不能回答应用归因。输入“哪个软件占内存最多”或“游戏帧率掉了”则不应误触耗电拦截。
8. 输入“为什么今天耗电这么快”：这是速度加归因的混合问题，应提示拆成两个问题，不能漏答其中一半。
9. 展开“怎么生成系统报告”，检查小米拨号码、标准 Android 开发者选项路径和敏感数据提示；这里只读说明，不应自动打开拨号盘、修改系统或上传文件。
10. 用开发者选项生成一份真实 Bug Report ZIP，必要时把副本改成不以 `bugreport` 开头的名字；导入后应显示“本地读取完成”，并至少出现一个可用来源。再选一张图片或 PDF，必须拒绝为不支持格式。

## 系统耗电诊断分支验收（2026-09-11）

- 分支：`codex/system-power-diagnostics`；验收提交前代码：`bb5d2f9`。
- 命令：`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin`，Gradle 退出码 0。
- JVM：91 项，0 failure、0 error、0 skipped。覆盖报告上限、解析、关键包保护、Root 白名单、超时/截断分类、部分成功、会话选择和云端提示边界。
- Debug Lint 成功；Debug APK 生成；Android 仪器测试源码编译成功。源码搜索未发现 `batterystats --reset`、force-stop、卸载、`settings put` 或 sysfs 写入命令；Manifest 未增加存储权限。
- `adb devices` 无设备。本分支没有执行 Root 授权、OEM dumpsys 格式、真实采集时长、界面滚动和 connectedDebugAndroidTest；不得将以前的 Xiaomi 测试结果算作本功能的真机通过。
- 未请求真实模型服务、未读取用户 Key、未改变 Scene 或系统设置。第一版只显示诊断和手动建议。

## 模型响应可靠性修复（2026-09-10，当前代码）

- JVM：89 项，0 failure/error/skipped；新增 9 项测试。异常正文和密钥对象输出的两项测试在旧代码下失败，修复后通过。
- Debug/Release Lint 各 0 错误、23 个已有警告；Preview 与 androidTest APK 构建成功。
- 合成流验证中文 UTF-8、恰好 1 MiB、超限只多读 1 字节即停止、非法 UTF-8、读失败后关闭；错误测试验证认证/额度/服务异常分类及本地提示。
- 未请求真实服务，未做手机或完整 HTTP 服务端联调；现有 15 项仪器测试本轮仅编译。页面状态修复的 4 项新增真机回归仍待手机连接。
- 响应限流、脱敏不代表实现了网络取消；阻塞 HTTP 取消和协议/状态码端到端契约测试仍是技术债。
- 独立审查因额度限制中断，没有取得独立审查结论；主线程已复核实际调用路径、错误映射及流关闭路径，不将此记为独立审查通过。

## 页面状态修复（2026-09-10，前轮代码）

- JVM：80 项，0 failure/error/skipped，新增 3 项请求中断/重试代次保护及在线重试提示测试。
- Debug/Release Lint 和 Preview/androidTest 构建成功，Lint 各 0 错误、23 个已有警告。
- 仪器测试覆盖草稿/等级/系统耗电诊断跨切页和重建、默认不发送、本地对话及清空、分析中断和设置状态。当前仅完成编译，本分支没有连接设备，不能把前轮真机结果当作新诊断的实机证据。
- 会话内容存于 Activity 级 ViewModel；页面 SaveableStateHolder 只保存滚动等轻量状态。API Key 和大段报告/对话不写入 SavedState Bundle。彻底退出和进程回收不恢复会话。
- 独立审查后修正了自动滚动覆盖恢复位置、设置页恢复后的服务/凭据槽位错配。网络层仍使用阻塞 HTTP，重建时会话停止接收旧结果，但旧连接可能继续至响应或超时；在线中断提示明确重试是新请求，不声称已撤回请求。真实网络取消测试仍待传输层改造。
- 测试先添加；首轮 JVM 因新状态类尚未存在而编译失败，不将其描述为已在旧版设备复现。手机连接后需运行完整 connectedDebugAndroidTest（现 15 项），保持独立 Preview 前台。

## 前轮架构及发布收尾结果

| 检查 | 结果与限制 |
| --- | --- |
| 基线 JVM 测试 | 52 项，包含一个模板加法测试；初始任务成功 |
| 最终 JVM 测试 | **77 项，0 failure、0 error、0 skipped**；本次收尾在前轮 75 项基础上新增 2 项使用习惯范围测试 |
| Debug / Release Lint | 任务均成功，各 0 错误、23 警告；不声称零警告 |
| Debug APK | assembleDebug 成功，预览包名 com.aegis.apa.preview |
| 仪器测试 APK | 编译成功；2509FPN0BC / Android 17 本轮 **11/11 通过**，0 failure/error/skipped；启动前台需人工辅助，见下文 |
| 缺少发布密钥的源码检查 | 指定不存在的签名配置后，JVM/Lint/Debug/androidTest 编译全部成功 |
| 缺少发布密钥的打包 | aggregate assemble 与 bundleRelease 被签名检查按预期拒绝；不是成功产出 Release |
| Gradle 配置缓存 | 检查和负向打包均可使用；修复了第一次负向验证中发现的脚本对象捕获问题 |
| 差异检查 | git diff --check 无空白错误 |

此前测试受锁屏、其他应用前台影响，主动终止过的 Process crashed 不作为 APA 自发崩溃证据。2026-09-10 收尾轮最终 JUnit XML 记录 11 项全部通过：4 项备份资源契约、2 项 FileProvider、5 项 UI。Gradle `connectedDebugAndroidTest` 为 BUILD SUCCESSFUL，耗时 4m 8s。设置返回使用真实系统 Back；键盘测试保持报告选择区展开，验证真实 IME、输入框距键盘 0–48 dp、发送按钮和收键盘后导航恢复。

这轮在 UI 测试启动时，预览 Activity 数次未自动进入前台；通过匹配 MAIN/LAUNCHER 的 adb 启动预览版后继续。没有代替脚本点击设置返回、输入或断言步骤，但不能称为无人干预运行。自动启动兼容性仍待独立模拟器/设备验证。未调用真实模型、未覆盖正式版；测试后移除本轮临时 Preview/测试包，保留正式安装与原有配置。

## 回归保护

| 测试 | 保护的行为 |
| --- | --- |
| DevicePublicNameTest / DeviceIdentityTest | 错误厂商不能套用映射；系统占位符、土耳其 locale、原值保留、数据库失败、重复品牌、未知 codename |
| PowerDiagnosticParserTest | UID/包名映射、共享 UID、来源截断、power/idle/thermal 保守解析 |
| PowerDiagnosticFindingEngineTest | 多证据置信度、单证据只观察、关键包不成为冻结候选 |
| PowerDiagnosticReportTest / PowerDiagnosticPromptTest | 事实与建议分离、16 KiB 上限、缺失来源、默认不发送和显式附件边界 |
| RootCommandRunnerTest / SystemPowerDiagnosticsCollectorTest | 固定只读白名单、失败输出不泄露、截断、部分成功及完整来源遍历 |
| CloudHistoryPolicyTest | 本地 Scene/提问排除、切换服务商隔离、先过滤后截取历史 |
| RootBatteryParserTest | sysfs 单位、带符号电流、数字循环数、非法读数、0 次循环 |
| TelemetryBoundaryTest | 未知电量、无效 RAM/存储不评价正常 |
| Level0ReportBuilderTest | 直接省略开关验证生产默认值；已授权的合成使用标签在关闭时排除、开启时保留，基础报告不含高级等级 |
| BackupPolicyTest | 实际打包 manifest 禁用备份，旧版云备份及 Android 31+ 云备份/设备迁移排除凭据文件；不触发真实恢复 |
| 既有 Usage/Profile/Prompt/Key 等测试 | 保留原有回归保护；完整列表见 app/src/test |

本次调度测试先复现 2 项失败，默认报告范围测试先复现 1 项失败；修复后通过。前轮新增异常输入用例曾在原行为下出现 9 项失败；独立历史策略测试再复现 3 项失败；Root 无效节点测试再复现 1 项失败。修复后最终全部通过。类型、格式等兼容测试也覆盖本轮迁移，不把所有新增测试都描述为曾复现缺陷。

## 仪器测试维护

`StabilityUiTest` 使用语义输入框和系统耗电诊断入口，断言旧 Scene CSV 入口不存在且诊断默认不发送；设置返回采用真实 Back 事件。新增诊断用例尚未在设备执行。

`ExampleInstrumentedTest` 已用真实 FileProvider 读文件及拒绝缓存目录外文件测试替换模板包名断言，两项已在上述设备通过。测试只创建/删除自己的合成临时文件。

待覆盖：旋转与页面往返丢状态、长摘要/大字体/横屏及其他屏幕尺寸、独立无人干预启动、完整分享 Intent 流程、所有权限拒绝/撤销、Root 大输出/超时/取消、OEM 备份恢复、真实网络两种协议、各品牌机型。

## 可复现命令

使用 Android Studio 自带 JBR 和匹配 SDK。在 Windows PowerShell 中：

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat --offline --no-daemon --console=plain testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest '-Papa.signingProperties=missing-audit-signing.properties'
```

签名缺失负向测试（**预期退出码 1**，原因必须是缺签名配置，不能是 Kotlin 编译或配置缓存错误）：

```powershell
.\gradlew.bat --offline --no-daemon --console=plain --continue assemble bundleRelease '-Papa.signingProperties=missing-audit-signing.properties'
```

`missing-audit-signing.properties` 应不存在，不要在这里填写真实凭据。正式签名配置不进 Git，负向测试不读取用户 Key。当前项目未注册 `testReleaseUnitTest`，不要把不存在的任务写入验证流程；Release 编译由 lintRelease 检查。

有独立测试设备或模拟器且启用软键盘后：

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

该命令会安装 APA Preview 和测试包，使用独立测试环境执行。不要为了自动化测试覆盖正式安装或删除用户数据。首次无依赖缓存时去掉 `--offline`。

报告路径：`app/build/reports/tests/testDebugUnitTest/index.html`、`app/build/test-results/testDebugUnitTest/`、`app/build/reports/lint-results-debug.html` 和 `lint-results-release.html`。生成报告不提交 Git。

## 发布前门槛

关闭 [TECH_DEBT](TECH_DEBT.md) 的 P1 项；完成独立设备/权限/配置变更测试；递增版本；用发布密钥生成 APK/AAB；验证签名和 SHA-256；记录实际模型服务验证范围；对照发行标签更新 README/CHANGELOG。不把本轮预览 APK 当作已审定的下一公开版本。
# Chat reliability — 2026-10-02

Source baseline: `7756a7b`, source version `0.3.0` / `versionCode 5`. Implementation on `codex/chat-reliability`.

Validated with Android Studio JBR, installed SDK 36.1 and cached Gradle dependencies:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain
```

- 332 JVM tests; 0 failures, 0 errors, 0 skipped.
- Debug preview APK and Android test APK built successfully.
- Debug lint: 0 errors, 34 warnings.
- Encrypted archive: provider/scope round-trip, last-100 retention, seven-day expiry, malformed/truncated/oversized archives, ciphertext tampering, failed encryption preserving prior history, and deletion on clear.
- Behavioral regressions reproduced before their fixes: queued clear must precede a subsequent restore; cancellation during lazy output-stream acquisition must send zero body bytes. Both pass after correction.
- Transport contracts: separate OpenAI-compatible/Anthropic authentication, successful connection cleanup and HTTP failure without reading or echoing an error body. No real service was contacted.

Limitations: `adb devices -l` reported no devices. Android Keystore, OEM atomic replacement, process termination/rotation, keyboard/layout and real network cancellation remain device checks. Saves run asynchronously; the UI shows saving/errors, and killing the process before completion can lose the latest change. Retention is enforced when reopening history; no background service deletes an unused archive at an exact seven-day wall-clock instant. A stopped request may already have reached the provider; retry can incur another request. Drafts and report objects are not restored, so retry uses current report choices.

## Earlier validation

## Diagnostic verification — local phase A (2026-10-02)

Task 6 connects the local Compose flow without a model Key: retained-summary preview → baseline → one manually confirmed adjustment/rollback note → current-diagnostic retest preview → original values/refusal reasons → close/delete. Synthetic instrumentation fixtures cover UNKNOWN declarations, affirmative declarations unable to supply missing windows, explicit old-retest removal, damaged-archive clear authorization, saving/failed-save indicators, and bounded lazy scrolling at 320dp / 1.5x font with a focused text field/IME. They use a temporary test archive and synthetic AES key, never a personal archive.

Required offline validation (Android Studio JBR, cached Gradle):

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --offline --console=plain
```

Preimplementation test compilation failed at the expected missing `VerificationPanel` / `onOpenVerification` APIs. Compilation after implementation succeeds. This is test-first compile evidence, **not instrumentation runtime RED/GREEN**. No device/emulator install or connected test is authorized or performed; layout, IME, Keystore lifecycle, and real OEM report handling remain pending device checks. Production statistics bounds are unknown, so no real adjustment-effect measurement is claimed. AI explanation/model evaluation is deferred.

Both full offline runs succeeded: 484 JVM tests, 0 failures/errors/skips, and debug preview / Android test APKs built. Final targeted build and lint after switching dialog sizing to `LocalWindowInfo` succeeded; debug and release lint each report 0 errors / 35 existing warnings. Unit XML and lint HTML/XML remain under the report paths documented above.

## Diagnostic verification — optional explanation (2026-10-02)

Task 7 implements a separate request with a fixed system prompt and one untrusted user payload, without chat history or the full device snapshot. Its explicit scope preview requests credentials only on confirmed send. All free-text title/scenario/change/rollback/side-effect notes default off; the exact UTF-8 attachment limit is 16 KiB with rejection rather than truncation. Model explanations remain in memory and never enter either archive. Local gates remain visible and errors do not modify the verification record; lexical capability filtering is reused without a semantic safety guarantee.

TDD evidence: the first focused payload/controller run executed 6 tests and failed 5 against minimal API scaffolds (missing notes projection, local reasons, byte boundary, credential failure, provider execution). A later queued-deletion regression failed at `expected 0 provider calls, actual 1`, before the pre-worker identity/revision/capability/language check. Final focused tests pass 9/9. Late-reply tests assert an active request and run fake provider work before withholding publication, then invalidate selected id/deletion/revision/cancel/dispose; separate tests cover capability/language changes, expired/no key, oversize and duplicate click.

Final offline command above succeeded: **493 JVM tests, 0 failures/errors/skips**; debug APK and Android test APK built; debug and release lint each **0 errors, 35 existing warnings**. Python `-B -X utf8 -m unittest discover -s scripts/ai_eval -p test_*.py -v` passes **14/14**. The good/bad synthetic evaluation fixtures cover all 14 ids, preserve 14 manual PENDING verdicts, and include Chinese/English overlapping-window answers falsely claiming causal savings that remain lexical CLEAR.

`VerificationExplanationProviderTest` uses Android's org.json with injected fake post and synthetic credentials. It asserts both request protocols, no history, separated system/user roles, 401/429, missing/expired key, unknown provider/protocol, empty/invalid/oversized response and cancellation. `VerificationExplanationUiTest` uses fake credentials/provider/executors and asserts preview before credential access/post, opt-in notes, no-key/read-failure errors and visible local gate. These **compile only**; neither protocol nor Compose instrumentation was executed on a device. No real Key was read, no provider was called, and no device install, live eval, push or release was performed. Keystore/OEM lifecycle, actual layout/IME, runtime JSON behavior and model compliance remain pending separate authorized checks. A cancelled accepted request may still be processed by the provider.

## Diagnostic verification — final review fixes (2026-10-03)

The final offline command above completed successfully: **500 JVM tests in 75 suites, 0 failures/errors/skips**, debug and Android test APKs built, debug/release lint each **0 errors / 35 existing warnings**. The bundled Python runtime ran `-B -X utf8 -m unittest discover -s scripts/ai_eval -p test_*.py -v`: **14/14 passed**.

Two real synthetic projector → controller → encrypted store flows first failed at retest save with `LIMIT`, after baseline and manual change saved. The complete 20-group fixture (`com.example.app01` through `20`, all nine finite PARSED app metrics plus overall power, production-shaped unknown bounds) now persists all **181 metrics** in both summaries; the plaintext record is **26,083 bytes**. An absent selected target reserves its slot and retains at most **19 other groups / 172 retest metrics**, with no invented target value; that record is **25,462 bytes**. Reopened records equal the original projected summaries, including values, units, statuses, windows, context and fingerprints.

The schema v1 compact metric section uses an explicit marker and bounded package/window dictionaries; stable enum string IDs remain. A golden intermediate-preview v1 archive still decodes, reloads encrypted and remains editable. This is preview-format compatibility, not a released-format migration claim; no real device archive was accessed. Strict UTF-8, negative/unknown references, unknown markers, dictionary/metric counts and trailing garbage remain bounded/rejected. The existing exact **49,152-byte** record acceptance / **49,153-byte** rejection and 20-record / 1 MiB bounds, retention, tamper, key failure, clear and tombstone tests remain passing.

Additional regressions cover a mismatched map-key/window source and bilingual tiny nonzero raw values/rates/deltas/percentages. The new failed-baseline Back → visibly unsaved list entry → reopen Compose regression **compiled only**, along with the existing instrumentation suite; device execution and visual/IME/Keystore/OEM checks remain pending. No real Key, network/model call, device/install command, push or release occurred in this fix wave.

### Main-project delivery verification (2026-10-03)

After the approved branch was locally synchronized to `D:/AndroidPersonalAgent`, the same full offline command succeeded again (33 seconds): **500 JVM tests / 0 failures, errors or skips**, both APKs built, and the Python tool suite passed **14/14**. This delivery-directory lint run reported **0 errors / 36 warnings per variant**, versus 35 in the isolated checkout. Report comparison identified only availability warnings for the unchanged device-marketing-name dependency and Kotlin Compose plugin; the two dependency configuration files have no feature-branch changes. No dependency upgrade or warning suppression was made. Actual instrumentation/device/model execution remains pending.

## 0.3.1 候选代码留存（2026-10-10）

用户确认本轮只整理和保留下一正式版本，不立即发布。配置更新为 `0.3.1` / `versionCode 6`，Debug 显示 `0.3.1-preview`。发布时间与剩余验收见 [RELEASE_0.3.1](RELEASE_0.3.1.md)。

在当前 Android Studio 副本 `C:/Users/ROG/Documents/APA/work/current` 上重新运行：

```powershell
./gradlew.bat testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --console=plain
& 'C:/Users/ROG/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe' -B -X utf8 -m unittest discover -s scripts/ai_eval -p 'test_*.py' -v
```

- Gradle `BUILD SUCCESSFUL`；95 个 JVM 套件、750 项测试，0 failures/errors/skips。
- Python 离线评测工具单测 18 项通过，不调用真实模型。
- Debug Lint：0 错误、35 警告；Release Lint：0 错误、33 警告。
- Debug 与 AndroidTest APK 编译成功；APK 元数据确认 `versionCode 6`、`versionName 0.3.1-preview`。
- 预览 APK：`app/build/outputs/apk/debug/APA-v0.3.1-debug.apk`，SHA-256 `20588E2CCA56A8FD7C6261276C1C74CBDA94E1E0AC698CCA1863CA7255DBAB5D`。
- `git diff --check` 通过。此轮未安装手机、未执行真机／真实模型测试、未生成签名正式 APK、未创建正式标签或 GitHub Release。

## K60 Pro 报告兼容修复（2026-10-10）

- 只读检查用户手机当天报告的 ZIP 结构和白名单字段：`actual drain: 962-1006`，同窗口 `Computed drain: 1.00`；硬件附件为 `bootlog_copy.txt`，UFS 厂商字段为 `SAMSUNG`、规格为 4.0。原始归档和日志正文没有存入仓库。
- 区间值之前回退到 1.0 mAh，导致错误速率、排行分母和冲突提示。六项新增回归先全部失败，修复后通过；区间保留上下限，占比保留范围，超过总量上限才标记冲突，复测标量归档不保存区间端点为精确值。
- 复制版 bootlog／文本厂商端到端测试先因缺少硬件段落失败，再修复；RAM 厂商／类型没有找到可识别证据，保持未知。
- 独立只读审查无阻断问题，提醒科学计数法负指数会被区间检查拒绝；新增 `1e-3` 回归先失败后修复。
- 最终命令：`testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest assembleRelease --offline --console=plain`，使用现有本地正式签名配置。`BUILD SUCCESSFUL`；96 套件、758 项 JVM 测试，0 failures/errors/skips；Debug Lint 0 错误／35 警告，Release Lint 0 错误／33 警告。
- 最终正式 APK SHA-256：`0E5FCF70593DF70010882207B38257E436529ADD86C61509CE2F22F1C19F4344`；签名验证通过，发布证书不变。
- `adb install -r` 在 K60 Pro 成功，保留应用数据；MainActivity 冷启动 `Status: ok`，安装版本 0.3.1 / versionCode 6。未在手机 Download 保留 APK，未公开发布。
- 用户原报告的重新导入、厂商实际页面和新 AI 回答仍需人工复测；本轮没有执行仪器测试或真实模型评测，不能把安装启动视为完整验收。

### K60 Pro 身份匹配补验（2026-10-10）

- 用户反馈修复后仍显示报告无法匹配。定位为标准标题 `SYSTEM PROPERTIES (getprop)` 未被识别，导致身份白名单为空；新增嵌套 ZIP 回归先失败后通过，覆盖匹配／不匹配、序列号排除及段落外型号不被读取。
- 使用生产提取器、身份匹配和耗电／硬件解析器读取用户提供的完整 `bugreport-2026-10-10-175802.zip`，端到端验证通过：本机身份匹配、三星 UFS 4.0、实际耗电 962–1006 mAh；RAM 厂商仍无证据。原始报告没有加入 Git。
- 同一全量 Gradle 命令通过：759 项 JVM 测试，0 failures/errors；Debug/Release Lint 与三个 APK 编译通过。
- 签名验证通过，证书不变；最终 APK SHA-256 `44C409A53A0EEF5BBED7F118F472B487B42909034A8308A35C68CF179E92ECCA`。K60 Pro 覆盖安装成功，启动 `Status: ok`，保留数据，不在手机 Download 放安装包。
- 手机界面需重新导入原 ZIP 并确认“是本机报告”；未执行自动化仪器测试或真实模型评测，不把解析器验收替代人工页面验收。

### 通用硬件状态文案（2026-10-10）

- 用户截图确认三星 UFS 4.0、SM8550 和 walt 已显示。缺失的 RAM 厂商／类型提示改为“未知（当前读取结果未提供）”，未获得硬件读取结果时显示“未读取”；中英文设备页与分享卡片共用逻辑，适用于所有机型。
- `testDebugUnitTest assembleRelease --offline --console=plain` 通过，759 项测试、0 failures。正式签名验证通过，K60 Pro 覆盖安装成功并冷启动 `Status: ok`，保留数据。
- 最新 APK SHA-256：`349BF193CBB9D7C78CC1CDB9A79205C3353F0F010DAF82272C5E19AC72865140`。本轮只改显示状态，没有新增 RAM 厂商数据来源，未公开发布。

### 通用报告 RAM 来源补充（2026-10-10）

- 新增主报告／板级附件冒号 DDR 字段回归先因未生成硬件段落失败，修复后通过。解析器从主报告和 `dumpstate_board.txt` 提取已有硬件白名单，同时支持 DDR 字段冒号与下划线写法，不按机型推测厂商。
- `testDebugUnitTest lintDebug lintRelease assembleRelease --offline --console=plain` 成功；760 项 JVM 测试，0 failures/errors。完整用户 ZIP 的生产解析器复测通过：本机匹配、三星 UFS 4.0、962–1006 mAh；RAM 厂商仍为空，不能宣称解决这台设备的 RAM 识别。
- 签名验证、K60 Pro 覆盖安装和冷启动通过，保留应用数据，手机 Download 未放安装包。APK SHA-256：`FBD5163D3F028499E6C4AE879EDEA4F92776C6016F939D5E32D9DB784F02DDAA`。未执行仪器测试或真实模型调用，未公开发布。

### K60 Pro RAM 实际根因与更正（2026-10-10）

- 重新检查启动日志发现 `B - 1247450 - Manufacturer ID = 0xff, Device Type = 0x8`，前文有关报告未提供 RAM 字段的判断错误：扫描规则要求同一行存在 DDR 字样，漏掉无 DDR 前缀的配对记录。
- 新增三个来源的实际形状回归先失败后通过。仅接受完整高通启动记录前缀与配对数值，将模式寄存器厂商编号独立标记，避免混用扩展 JEDEC 编号。生产解析器对用户原始 ZIP 验收通过：RAM 美光 (Micron)／LPDDR5、三星 UFS 4.0、本机身份匹配、实际耗电 962–1006 mAh。类型码不推断 LPDDR5X 营销规格；原日志正文与个人信息未加入 Git。
- `testDebugUnitTest lintDebug lintRelease assembleRelease --offline --console=plain` 通过，761 项 JVM 测试，0 failures/errors。正式签名验证通过、K60 Pro 覆盖安装成功、冷启动 `Status: ok`。需重新导入报告更新硬件缓存，实际页面尚待用户确认。
- 最新 APK SHA-256：`CF307BD750EE8775FA0B571E9F5A90C9E4C911760B761D8567BCF0330CBC805F`。保留数据，手机 Download 未放 APK，未公开发布。

### 跨厂商 RAM 报告格式补充（2026-10-10）

- 按公开源码补充一加十进制 DDR 节点／MANU、三星 DDRV 和高通十进制配对记录。厂商编号与类型按来源解析，未知编号保留；不从 DSF 版本推断类型。来源和覆盖边界见 HARDWARE_REPORT_COMPATIBILITY.md。
- 正向样例先失败后通过；启动日志 NUL 拼号回归先失败后修复。白名单节点的 4 KiB 读取上限、取消、越界编号、乱码及无关组件有回归覆盖。
- 最终 testDebugUnitTest、lintDebug、lintRelease、assembleDebug、assembleDebugAndroidTest、assembleRelease 全部通过：767 项 JVM 测试，0 failures/errors；两种 Lint 均 0 错误。未运行仪器测试。
- 最终构建生产解析器复测用户 K60 Pro 原 ZIP 通过：本机身份匹配、美光 RAM／LPDDR5、三星 UFS 4.0、实际耗电 962–1006 mAh。一加、三星为源码格式合成样例，尚无这些品牌真机报告验收。
- 正式签名验证通过，原证书不变。APK SHA-256：43429A0DEBB2023C82EBD2DF8F8087E755B6D84FFDD60DC6411DD0F8BC98D79B。K60 Pro 覆盖安装成功、冷启动 Status: ok，保留数据；手机 Download 未放安装包，未公开发布。

### K60 报告精简与口径解释（2026-10-10）

- 共享 UID 名称与包名最多显示前三项和总数，完整包名复制仍保留；中文报告及中英文卡片均精简。应用总量与后台排行显示 UID，避免把分身／其他用户的同名应用混为一项。
- 原 K60 报告的 QQ UID 10292 总量 44.0 mAh；UID 99910292 总量 27.5 mAh、后台 24.7 mAh，89.8% 属于后者，未改动数值。小米服务的前台 2.16 mAh／后台 0.112 mAh 不足以解释总量 158 mAh，修正原先“前台主导”结论；状态计时不再推导耗电占比。
- 保留续航区间并明确为本周期含待机的满电外推，非连续亮屏或当前剩余续航。独立实际 ZIP 验收通过：两个 QQ UID 区分、区间／占比不变、共享组压缩、未截断；无标签解析生成报告 2719 字符。实际页面仍需重新导入后人工验收。
- 新增两个回归先失败后修复；全量 769 项 JVM 测试通过，0 failures/errors，Debug/Release Lint 0 错误，Debug／仪器／签名 Release APK 构建通过。未运行仪器测试。本轮优化展示与解释，未宣称 91 秒导入耗时已改善。
- 原正式签名核验通过；APK SHA-256：73F2290E8B4ADC5D955CE919A36B28AD549A6E85D0FDAC01141C53D6778A344A。K60 Pro 覆盖安装成功，启动 Status: ok，保留数据，不往手机 Download 放安装包；未公开发布。

### Agent 长按输入菜单退出（2026-10-10）

- 根因：聊天页缺少输入框外触摸清焦点处理；K60 真机测试先失败（点击标题外部后 Focused 仍为 true），修复后通过。保留原生长按／粘贴与选择；父级在 Initial 阶段观察外部触摸而不消费子控件事件，清焦点并隐藏键盘。返回在输入框聚焦时退出编辑。
- AgentInputDismissUiTest 在 K60 Pro 实际运行通过：长按、外部点击退出、草稿保留、再次输入、键盘收起后返回不离开聊天页。红米阻止 ActivityScenario 后台启动，测试采用项目已有的显式前台 ComponentActivity 启动方式；最初锁屏／通知栏阻挡的两次等待已中止，不计为通过。
- 全量 769 项 JVM 测试、Debug/Release Lint 与正式包构建通过；正式签名核验通过。最终测试 APK 的构建与设备执行通过，不将其视为全量仪器测试验收。
- 正式包 SHA-256：676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03。K60 正式版覆盖安装 Success、冷启动 Status: ok，数据保留，未在手机 Download 留 APK，未公开发布。

### Agent 长按菜单退出动画调整（2026-10-11）

- 菜单打开时第一次外部触摸仅取消原生菜单协程会话，不同时清焦点或隐藏键盘；第二次外部触摸退出编辑。保持原生剪贴板菜单，草稿不清空。
- 771 项 JVM 测试通过，0 failures/errors；Debug/Release Lint 与仪器 APK、正式签名 Release APK 构建通过。新增测试验证会话关闭、重复打开及页面退出清理，更新真机测试断言。
- 当前 adb 未检测到设备，本次未运行真机仪器测试，菜单退出动画的实际流畅度尚待手机验收；未安装、未更新手机 Download。旧正式包保留，新包另存 APA-v0.3.1-paste-menu-test.apk。

### 0.3.2 第一项：有效速率与可比基线（2026-10-11）

- 独立工作树 output-032 / codex/apa-0.3.2-output；0.3.2-dev / versionCode 7。0.3.1 APK SHA-256 仍为 676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03，未覆盖安装或改手机 Download。
- 新增三项生产路径回归：双语系统报告、双语在线提示、双语应用内观察；三项均先失败后修复。审查发现有效窗口仍要求补测的中文提示冲突，额外断言先失败后修复；独立复核通过。
- 最终命令 testDebugUnitTest lintDebug lintRelease assembleDebug --offline --console=plain --no-daemon 成功。774 项 JVM 测试，0 failures/errors；Debug/Release Lint 0 错误；独立预览 APK 构建通过。
- 本轮仅第一项实现和自动化验证；真实模型遵从、实际设备页面、普通用户理解尚未验收。未声称已实现续航移入详情或其余清单项目。vivo/iQOO 真实报告仍待用户测试。

### 0.3.2 后续项：简短回答、续航详情与共同事实（2026-10-11）

- 清单 2–5 已实现：本地聊天使用确定的短答案，在线附件携带同一答案边界；默认正文不输出满电外推，已有展开详情可查，明确问续航时保留含待机等限制。不强制空栏目或有效数据后的重复观察。
- 保留区间、统计周期、共享 UID、分身对象、统计冲突及已有风险；未确认不能写正常。鼓包咨询、否定和短窗口例外均有双语回归，普通用户问题单已准备。
- 最终命令：`testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain`，设置本地 `APA_K60_TEST_REPORT` 后成功。791 项 JVM 测试，0 failures/errors/skipped；原始 K60 ZIP 的生产解析与短答案验收实际执行通过（6.13 秒），保留 962–1006 mAh、45.1–47.2 mAh/小时及 1.0–1.1%/小时。原始 ZIP 未入 Git。
- Debug/Release Lint 均 0 错误，开发 APK 与仪器 APK 构建成功；独立代码审查通过。未运行真机仪器测试或真实在线模型，普通用户理解与 vivo/iQOO 样本验收待完成。
- 0.3.1 原正式 APK 哈希仍为 `676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03`，未改动、安装或发布；开发包另存 `APA-v0.3.2-dev-debug.apk`。

### 0.3.2 实用性补充：耗电最多与异常分开（2026-10-11）

- 本地与在线提示先回答可归属到单个应用的耗电总量及 UID，再解释异常证据边界；共享系统组、冲突项独立处理，分身不合并，并列最高明确说明。保留已有风险提示。
- 新增回归先失败后修复；独立审查发现“消耗最多内存”误入耗电分析、组合问题漏答耗电总量，两项均补充反例修复并复核通过。
- 设置本地 `APA_K60_TEST_REPORT`，执行 `testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain` 成功：796 项 JVM 测试，0 failures/errors/skipped；原始 K60 ZIP 生产解析验收实际执行，最高单应用为小米服务框架 UID 10181、158.0 mAh，既有区间保留。原始 ZIP 未入 Git。
- Debug/Release Lint 均 0 错误，开发及仪器 APK 构建成功。adb 未检测到连接设备，未执行真机仪器测试、在线模型或普通用户验收；vivo/iQOO 真报告仍待测试。
- 原 0.3.1 正式包 SHA-256 再次核对不变；仅刷新独立 0.3.2 开发包，未安装或公开发布。

### 0.3.2 长期数据维护：离线审核门控（2026-10-11）

- 新增逐记录规范化、缺口队列及机器可读审核结果；自动扫描顶层研究 JSON，不读取 raw、不请求网络、不自动开启 App 比较。70 条：69 pending、1 excluded、0 ready/enabled，不能用研究覆盖量声称基准可用。
- 18 项 Node 测试通过；初始门控测试先失败后实现，追加 malformed review_status、新文件扫描、无效导入保留旧文件、父级商业审核不得继承、失败审核保留产物与 Windows 换行一致性均先失败后修复。覆盖苹果/华为范围、商单/前期样机、未知条件、重复/复测、数值/日期/URL 和降亮度阻断。
- 独立复核发现数据集级 independent_reviewed 误作逐机型声明，已补失败回归修复；生成命令 --write、产物一致性 --check 成功。采集器先审核再原子替换，导入脚本作为模块不启动采集。
- CI 已加入离线测试与产物一致性步骤，远端尚未运行。本轮未改 Android 产品代码，未重新构建/安装 APK，未将前一轮 796 项 Android 测试当成本轮新执行结果；正式 0.3.1 保留。
- 技术债 TD-03/TD-06 文档按当前代码更正：CI、Job 生命周期及有界并发排空已实现，但远端 CI 与 Root 真机验收仍保留，不能只靠旧待办描述重复改代码。


### 0.3.2 证据契约核心链路（2026-10-12）

- 打通类型化证据、复合问题与本地目录、结构化引用验证及本地回退。证据版本、源状态、统计冲突、分身/共享组保留；报告替换与取消不回写旧结果。总量和后台排序独立，后台零估算不能证明正常。
- 设置 APA_K60_TEST_REPORT 后执行全量 testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain 成功。826 项 JVM，0 failures/errors/skipped，原始私有 K60 ZIP 验收实际执行；Debug/Release Lint各0错误33警告，开发和仪器APK构建成功。
- Node参考审核20项及产物一致性通过；Python离线评测25项通过。沙箱临时文件权限导致的工具测试失败在获准完整执行环境中重跑通过，未改变原子替换或测试逻辑绕过。
- 参考资源70条研究、0条批准可用；聊天只有基准可用状态，运行时匹配模块已测，用户场景数值比较待接入。协议模拟不等于真实模型；仪器测试未运行，vivo/iQOO、普通用户理解、跨轮对象与120场景冻结集待验收/后续实现。
- 0.3.1正式包SHA256保持676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03。独立0.3.2开发包刷新，未安装或发布。完整阶段状态见当前实施记录。


### 长期路线首批：对象与人工评测绑定（2026-10-12）

- 点名应用按各子问题的实际标签/包名/UID选择；整机均值不能代答应用速率。同名分身不合并，共享UID全组多行不一致保持待核对，QQ音乐/QQ、OEM相机、同句补问、纠正和无标点动作隔离有反例。通用口语与跨轮仍非完整实现。
- 全量命令testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain成功，设置APA_K60_TEST_REPORT：843 JVM，0失败/错误/跳过，原K60实际8.117秒；Lint各0错误33警告，开发/仪器编译成功。Python35和Node20通过，参考产物检查通过。
- 全量后单独执行DiagnosisBaselineExportTest，实际导出24条LOCAL/synthetic同组development，验证元数据通过，空人工审稿为24待审0通过。捕获不是120基础场景或真实模型结果。审稿绑定runId+完整输出哈希，原始/显示分开，MODEL不得混入LOCAL。
- 独立复核两轮阻断精确反例已闭环。开发包独立留存，正式包哈希未变；未安装/公开发布，未运行真机仪器或云模型。源码提交cb5ff55；样本/完整语义集合和余下路线继续待做。


### 受限跨轮上下文与评测集（2026-10-12）

- 120作者场景/240语言任务/30合成家族，72/24/24分组，当前DRAFT，未逐条独立批准或真实运行；保留导出需完整独立审阅和内容revision冻结。Python46、Node20和产物一致性通过，CI步骤已添加但远端未运行。
- 当前单一明确UID的指代接本地/云同一契约；六指标保持；未绑定澄清；清空、取消、换报告、可变集合版本变化和旧serial防串。独立复核重要问题闭环。
- 全量855 JVM，0失败/错误/跳过；原始K60验收实际8.127秒。Lint Debug/Release各0错误33警告，Debug/AndroidTest APK编译成功。未运行Android仪器或实际在线模型。
- 开发APK刷新并保存校验值，正式0.3.1哈希676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03保持不变。未安装/发布。完整跨轮语言与Q04等仍待实现。

### Q04 用户口述与观察窗口（2026-10-12）

- 类型化充电/场景声明与纠正、撤回接入附系统报告聊天，用户口述独立于报告/传感器事实；取消、换报告、旧请求与新粗观察窗口防串。当前充电保留累计报告速率，游戏/视频声明不作为实测或测评比较依据。
- 23项新增JVM回归覆盖否定、问题/假设/引述、口述范围、异步窗口完成/替换、撤回、SavedState与活动检查点恢复。独立静态复核提出路径已闭环；有限句式和附报告范围仍有明确限制。
- 设置APA_K60_TEST_REPORT后全量testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain成功：878 JVM，0失败/错误/跳过，原始K60实际8.567秒；Lint Debug/Release各0错误33警告，Debug及AndroidTest APK编译成功。Python46、Node20、语料产物一致性与参考审核检查通过。
- 无报告聊天、真实在线模型、Android仪器和vivo/iQOO实机待验证。研究资源70条、0启用，不宣称外部基准已可比较。独立开发APK SHA256 14EA35B0D7538B9145712C83E4B051939D4DE3029998EDE19B10956E21D8ADA0；正式0.3.1哈希再次核对不变，未安装或发布。


### 小米 15 非诊断二进制段落（2026-10-12）

- 用户外层 ZIP 为 176,147,096 字节，包含嵌套 bugreport ZIP；主文本为 186,695,363 字节，其中约 2,948,033 个 NUL。原生产提取器返回 UNSUPPORTED_FORMAT / signature=zip;text=nul_limit。主要 NUL 位于非白名单 Wi-Fi 服务，不能把它当作整个诊断报告无效。
- 新增嵌套非白名单服务与污染数值回归先失败。服务标记支持含 `/` 与 `:` 的 Binder 实例名，以退出上一诊断段落；NUL 密度仅统计诊断白名单原始字符数，含 NUL 的诊断行不拼接、不保留，并标记该来源 TRUNCATED。修正旧测试中删除 NUL 后重建数字的期待。大小、取消、嵌套深度、路径和段落上限保持。
- 最终 Release 生产类以默认配置复测原 ZIP 成功：Xiaomi / 24129PN74C / API 36；132 个合并应用条目，其中 120 个带耗电值、106 个有包名映射；周期 7,361,185 ms，实际耗电 1426 mAh。batterystats 与 packages 均未截断；唤醒锁时长仍为 NOT_PARSED。
- 生产硬件解析读出 DDR MR Manufacturer ID 0x6（SK hynix）、Qualcomm Device Type 0x8（LPDDR5 类型码）、MICRON UFS 4.0。类型码不推断 LPDDR5X 营销规格；异机报告不覆盖当前手机硬件缓存。
- 同一 Release 生产类复测 iQOO 原 ZIP 仍成功；775 项 JVM 测试 0 failures/errors/skips，Debug/Release Lint 0 错误；Debug、仪器及原签名 Release 包构建通过。未将原始报告加入仓库、未调用模型、未执行小米 15 实机界面测试。

### iQOO V2425A 大报告导入（2026-10-12）

- 用户原 ZIP 的主报告为 208,572,166 字节。原生产提取器在 192 MiB 限制下返回 ENTRY_TOO_LARGE；临时仅扩大限制虽可导入，但约 35 MB Battery History 占满 12 MiB 保留段落，实际耗电统计未读出。
- 两项新增回归先失败后通过：超过旧限制的有界流式文本；长历史流水后仍保留统计汇总。默认主报告／总量限制改为 256 MiB，逐行跳过不被诊断解析器消费的 Battery History，其他行长、段落、条目、取消、路径与解压限制保留。
- 设备页新增导入拒绝、异常和取消提示；成功但没有可识别硬件字段时说明可在 Agent 查看耗电诊断，不把缺少厂商数据当作导入失败。
- 最终 Release 生产类使用默认限制复测原 ZIP 成功：vivo / V2425A / API 36；182 个耗电条目、157 个有包名映射；耗电窗口 61,137,458 ms，实际耗电 1096 mAh。batterystats 汇总为 998,086 字符，未截断。packages 仍达 10 MiB 限制并保持 TRUNCATED；唤醒锁时长 NOT_PARSED，不能宣称完整归因。
- 当前提取器未读出 RAM／UFS 厂商字段；扫描原报告没有找到现有明确厂商／编号格式，不能据此推断厂商或硬件质量。报告容量值 2556 mAh 不用于证明锁容、健康度或完整电池容量。
- 773 项 JVM 测试，0 failures/errors/skips；Debug Lint 0 错误 / 35 警告，Release Lint 0 错误 / 33 警告；Debug、仪器与正式签名 Release APK 构建通过。签名配置沿用主项目，不读取或输出凭据。原始报告未加入仓库，未请求模型、未安装手机、未运行设备仪器测试、未发布。

### 0.3.1 导入修复合并至 0.3.2（2026-10-13）

- 来源：0.3.1 独立提交 ee23811；目标：codex/apa-0.3.2-output / work/output-032。产品代码自动合并，测试文档冲突以保留 0.3.2 所有记录并追加 OEM 记录解决。0.3.2 对象识别、多轮引用及用户声明纠正保持，版本 0.3.2-dev / versionCode 7。
- 完整离线命令 testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest assembleRelease，使用既有签名配置、APA_K60_TEST_REPORT 指向本地原样本：882 项 JVM / 108 套件，0 failures/errors/skips；K60 原报告验收实际执行通过（6.762 秒）。46 项 Python、20 项 Node 测试通过；两种 Lint 0 错误，Debug、仪器与签名 Release 包构建成功。
- 合并后的 Release 生产解析器以默认限制复测小米 15 原 ZIP：132 个合并条目、120 个耗电值、106 个包名映射，统计窗口和硬件字段与修复版一致；iQOO 原 ZIP：182 个耗电值，157 个映射，统计窗口一致。iQOO packages 仍 TRUNCATED、两份唤醒锁时长仍 NOT_PARSED，未夸大字段覆盖或用户体验。
- 独立静态复核无阻断问题；正式证书沿用，另存合并测试包。未安装手机、未公开发布、未调用模型、未执行 Android 仪器测试；原始样本和诊断日志未加入 Git。


### M0 三原包批次与本地回答审阅（2026-10-18）

- 新增 JVM 三原包用例及 Python 运行器，读取授权本地 manifest，绑定运行编号、样本和输出 SHA-256；缺样本、跳过、失败、旧输出及正文哈希不符都拒绝。原始报告、私人配置和捕获正文保存在忽略的 local-testing，不入 Git。
- 首次批次 20261018T102810Z-eaac85d0：3 项执行，0 failures/errors/skips；48 条中英文附报告 LOCAL 回答已捕获，状态 PARSER_PASS_ANSWERS_PENDING。审阅范围见 OEM_ANSWER_AUDIT_2026-10-18.md；四类既有产品缺口未伪装为语义通过。
- 配齐三原包及既有 K60 用例后，全量 JVM 885 项，0 failures/errors/skips，BUILD SUCCESSFUL；既有 Python 46 项、Node 20 项通过。新增 Python 契约测试最终 5 项通过；完整性加固的七个失败断言先复现后修正。
- 只改工具、测试和文档，无产品运行代码改动，不重打 APK。未安装、发布、执行 Android 仪器或请求在线模型；离线结果不替代手机界面成绩。

### ANSWER-01 无问号场景问题（2026-10-24）

- 明确区分时长/能力/未来意向提问与用户陈述，保留独立事实分句、既有场景、否定/未知与纠正；英文句点分句补齐。新增7项回归先失败后修复，独立复核反例闭环。
- 最终全量JVM共892：888通过、4跳过、0失败/错误；原K60与三OEM私包测试因当前文件缺失未运行，一键真实验收拒绝缺文件，不声称本轮48回答重放通过。旧实际验收只代表旧批次。
- Python51与Node20通过；Debug/Release Lint各0错误33警告，Debug/AndroidTest APK编译成功。未运行Android仪器、真实模型、UI或安装升级。有限规则不承诺任意自然语言；ANSWER-02/03/04仍待修复。
- 独立开发包与校验值已刷新，正式0.3.1发布包SHA256 B5EDF109CE25ECDA239F35BF7A16662584DA1E62D86C7FF637D2E13B0528808A未改变。
### ANSWER-02/03/04 本地回答与展示（2026-10-26）

- 基线 2a0f2e6，保留 ANSWER-01；新增共享 AttachedReportAnswerBuilder，MainActivity 和 OEM 捕获均使用已准备的本地请求。DOMAIN_LOCAL 不表示云结构化领域已经支持。
- 报告 RAM／存储字段随同一不可变诊断快照流转；失败来源不认证残留值，ROOT 不变成报告硬件；纯文本、ZIP、嵌套和 bootlog 硬件行损失传播为 TRUNCATED。缺少字段、读取失败和来源不完整分别说明，不读取当前手机缓存补齐。
- 发热、锁容回答说明证据边界与一个验证步骤；单个 2556 mAh 不证明锁容或健康。总耗电排行只用于逐问题确认的整体总耗电查询，不用于后台指标或已解析应用指代。鼓包提示优先于继续使用／测温建议。
- 12 项附报告测试及 1 项损坏附件测试新增。六项初始行为反例、英文非电池限容边界、独立复核的三类路径与失败来源说明均实际先失败后修复。损坏附件旧期待调整为 TRUNCATED 空段，同时断言厂商仍未知，未通过拼接污染值取巧。
- 最终 testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --console=plain 成功：905 项 JVM，901 通过、4 跳过、0 failures/errors；4 跳过是 K60 私有原包 1 项、三 OEM 原包 3 项。Debug/Release Lint 各 0 错误、36 警告；开发及仪器 APK 编译成功，未执行仪器。
- Python 46+6=52 项、Node 20 项通过；原报告运行器明确拒绝 missing report file: k60，没有本轮 48 条新捕获。未调用在线模型、未安装或公开发布。独立复核的小问题保留于实施账本：英文句间空格、存储厂商答复冗余。
- 根目录开发候选 APA-v0.3.2-dev-debug.apk SHA256：ADD22C7C56201B070594757619ADC7F2C719ED1101247B80D3FE2EFD5CE77B5F；这是开发预览包，不是新正式发布。

### 本地首用引导与回答余项（2026-10-29）

- 基线 10f36c4。英文发热解释补句间空格；存储厂商问题只回答硬件身份，明确厂商＋空间／容量问题仍保留两项，包括同句“存储是哪家厂商的还剩多少”。新增 5 项 JVM 用例，原问题与复核边界均实际先失败后修复；有限规则不承诺任意语句覆盖。
- 无 Key、未选报告时的现有 preflight 从仅要求配置云模型改为本地入口指引。文案匹配“选择报告 / Choose reports”和“Level 0”实际标签，强调速度先做续航观察；自由闲聊仍为可选云端能力，不修改附件默认状态、权限及发送路由。
- AgentChatHeaderLayoutTest 新增三项无 Key 路由测试，通过真实 Send 操作及惰性回调断言空选择、基础快照、已附系统报告三条路径。只编译通过，未执行；不能当作真实采集／解释或普通用户完成流程的成绩。当前 mobile inventory 为无设备。
- 最终 testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --console=plain 成功：910 项 JVM，906 通过、4 私有样本跳过、0 failures/errors。Debug/Release Lint 各 0 错误、36 警告；开发及仪器 APK 编译成功。
- 本日配置三份私有原 ZIP 均不存在，未产生新原包捕获；保留旧验收日期。独立复核一项 Important 已补失败反例修复，无新 Minor。未安装、发布或请求云模型。Python/Node 本轮无改动，未重复执行。
- 根目录开发候选 SHA256：38159FC82DB80FDEF16C51CEC129D910487E0EDCF8EF6822364469627C1301C5，源 APK 与副本一致。免 Key 人工／设备验收范围见 LOCAL_FIRST_ACCEPTANCE.md。

### B02 导入阶段与缺字段反馈（2026-10-29）

- 基线 5c4e635。有限 AOSP 生成日志签名新增 GENERATION_LOG，纯文本／ZIP 无正文时提示选完整 ZIP 或实际正文，普通 EMPTY 也给恢复步骤。正文优先，不按 TXT 扩展名拒绝；读取限额、取消和安全路径不变。签名来源与范围见 REPORT_IMPORT_ACCEPTANCE.md。
- 新增 11 项 JVM：4 项日志／正文／污染／界限守卫、6 项进度及完成覆盖反馈、1 项 EMPTY 恢复文案。日志拒绝、6 项反馈、恢复文案实际先失败后修复；文案测试一次漏 import 编译失败单独纠正，不当行为 RED。
- 设备页共享实际读取 MiB 和解析阶段；Agent 展开的“选择报告”面板 Ready 区分缺耗电统计、缺 RAM／存储厂商、硬件来源失败和截断。厂商未知不当作导入失败，不宣称窗口测速或完整归因。ROOT 采集不显示“系统报告已导入”。
- 补 4 项组件 UI 用例，均仅编译；独立复核无新增阻断。后续可补同层多 ZIP 候选顺序及日志后安全事件组合；当前真实文件选择、可见时长、取消恢复与 OEM 私人样本仍待验。
- 最终 testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --console=plain 成功：921 项 JVM，917 通过、4 私有原包跳过、0 failures/errors。两种 Lint 各 0 错误、36 警告；开发／仪器 APK 编译成功，未执行仪器。Python/Node 未改且未重复跑。
- 根目录开发候选 SHA256：95E90E732AB4DFEEBDCB727E3AA7FCFDC955B8B479CBB5B1EDEC489F22DBCFA5，源 APK 与副本一致。原包仍缺失，未生成新私有三包成绩；未安装、发布或请求模型。
### 0.3.2-beta.1 候选冻结与成品验证（2026-11-30）

- 从 01b449b 收敛已实现开发线为 0.3.2-beta.1 / versionCode 8；候选源码提交 c55bfcfb61a20120646bb804b342d032f3f0264a。除版本配置外未增加运行功能；无系统报告口述仍未接入，不把 B03、M1、原包或实机门槛写成已完成。
- README 中英文当前状态及构建路径、CHANGELOG 和范围文档已校正，修复历史字面量换行；本地文档链接验证通过。独立复核的旧 APK 路径和完成摘要所在页面两项已修正；没有公开发布、标签或推送。
- 构建环境缺少 Foojay、AAPT2、Kotlin／Lint 等缓存，离线尝试在依赖解析阶段失败；补固定公开依赖，不改版本。一次解析无进展的 beta 客户端经 PID／命令行确认后单独停止，未停止其他 Gradle 作业。最终完整任务 testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest assembleRelease --rerun --no-daemon --no-configuration-cache --info --console=plain，指定原有本地签名属性并设置 20 秒连接／读取超时，BUILD SUCCESSFUL。网络仅用于构建依赖，不是模型评测。
- JVM 921 总项，917 通过、4 私人原包用例跳过、0 failures/errors；校验全部 JUnit 时间晚于候选源码提交，拒绝沿用旧报告。Python 46+6=52、Node20 本次实际通过。两种 Lint 各 0 错误、38 警告，包含版本可用性提示；Debug／AndroidTest／签名 Release APK 成功构建，未执行仪器。
- 实际 APK 元数据：Release=com.aegis.apa / 0.3.2-beta.1 / 8；Debug=com.aegis.apa.preview / 0.3.2-beta.1-preview / 8。apksigner 验证通过，Release 证书 SHA256 与 0.3.1 一致（d1337122b50d6bccb31f6d70f5e8c96a3f0e92106ccb899cf7168776a9cb0feb）；基线为 Code6，满足覆盖安装身份条件，但升级与数据保留未实机验证。
- Release SHA256：28EA16D3CF0AC242D64B1C8E52F484559D61358073DDED6896377648048E9AA8；Debug SHA256：823F31CFF29160C33603665CF16F3703D62D4CECBBC4CC37E7A2EE005C928BCA。工作区根目录及独立归档副本均核对一致，旧 0.3.1 APK 未覆盖。
- 当前无本地手机／模拟器，三份私人 ZIP 配置路径均不存在；真实模型、真机升级、界面和重新导入后答案仍待验。详情及机器可读清单见 releases/0.3.2-beta.1.md 与 releases/0.3.2-beta.1-validation.json。验证文档提交不改变 APK 对应源码。

### R01 长期规划刷新与稳定性同步（2026-12-01）

- 当前规划入口更新为 PROJECT_PLAN_2026-12-01.md，保留历史任务来源。开发源码 fbca23e 将 main #7 的三个聊天实现文件和仪器夹具移植到 0.3.2，保留报告/本地入口增量；开发身份为 0.3.2-beta.2-dev / Code9。既有 beta.1 标签和发布成品不变。
- 本地实际执行 testDebugUnitTest、lintDebug、lintRelease、assembleDebug、assembleDebugAndroidTest，1m36s 成功。921 JVM：917 通过、4 私人原包用例跳过、0 失败/错误；两种 Lint 各 0 错误/40 警告（含两项新增 FrequentlyChangingValue 提示）；预览与仪器 APK 编译成功。未打签名 Release、未安装实体手机。
- 8 段工作流 shell 语法、变更文档链接和 diff 检查通过；显式 AVD 目录、启动进程检查和一致的 adb 目标已适配。独立只读复核未发现可操作问题。
- GitHub run 46616397139，源码 fbca23e，两项 job 均成功。离线 Python 46、Node20 通过；实际 Android16/API36 x86_64 仪器 XML 根节点 testsuites 统计为 104 项、101 通过、3 跳过、0 失败/错误，不把成功 job 误记为全部用例通过。
- 仪器跳过：BugReportMetadataDiagnosticTest.inspectSelectedReportMetadataOnly 缺少用户选定 URI；RootAuthorizationUiTest 的两项用例分别要求已授权的小米实机和 Root 接口。模拟器不能代替这些条件。其余已执行交互包含聊天阅读锚点、原生菜单/键盘及开发线首用/导入反馈用例。
- 本地 Debug SHA256：8EE7B865FD1C70366066022937956EE8EF91A67CF3A5D0DFFDC9B224438CA51D。校验记录见 releases/0.3.2-beta.2-dev-validation.json；实体手机、覆盖升级/数据保留、私人 OEM 原包和真实模型仍待验，不新增公开 Release。后续纯文档提交不会改变该源码的运行代码。

### R03 无已附报告的有限本地声明（2026-12-01）

- 源码 44c785e。复用 Q04 parser、DiagnosisConversationContext 序列及报告/观察绑定，新增无 Key/无已附报告的本地 pending/commit 和 Send 路由。提取共用说明及观察作废逻辑，不创建假报告、不修改解析器、不新增网络请求或系统写操作。
- 新增 14 项 JVM、4 项仪器路由。首轮夹具未解除聊天加载，不把该轮失败记行为 RED；修正后临时禁用入口实际 14 项/8 失败，恢复实现后全量 935：931 通过、4 私人原包跳过、0 失败错误。最终本地五任务 1m57s 成功，两种 Lint 各 0 错误/40 警告，Debug/AndroidTest 构建成功。
- 复核发现测试辅助函数尾随 lambda 绑定的编译问题，已修正并通过最终构建及仪器运行。复核增量确认 Boolean 回调拒绝时保留草稿，附报告/在线路由未变；没有忽略未修 Important。
- GitHub run 46621953283 在源码 44c785e 两个 job 成功；离线 Python46/Node20。Android16 XML testsuites 108 项、105 通过、3 跳过、0 失败/错误。四个新 Send 用例（声明先于预检、充电问题不记录、附报告维持原路由、拒绝后保留草稿）均存在于报告且无失败/跳过。
- 跳过项仍为 BugReportMetadataDiagnosticTest 的选定 URI 检查，以及 RootAuthorizationUiTest 两项 Root 设备条件用例。实体机、覆盖升级、私人 OEM 原包及真实模型仍待验；当前 Code9 开发身份未创建公开 Release。机器记录见 releases/0.3.2-beta.2-dev-local-declarations-validation.json。
- 同期准备首批 24 条真值审阅清单：6 个 development 家族各 4 题，源语料文件哈希绑定，24 条全部待审；不选择验证/保留集，不改变语料、不虚构捕获或人工批准。见 ai-evals/TRUTH_REVIEW_BATCH_24.md。

### C01 首批 24 条开发语料模型辅助审阅（2026-12-02）

- 起点 5f5a973。对六个 development 家族的24条逐题核对原始字段、允许结论、限制、动作和双语意图；24条MODEL记录已留存，其中7条修订、17条暂未发现明显冲突，人工状态仍24条PENDING/0批准。
- 修订包括：不凭缺失场景强称包含待机；按给定容量归一化的百分比不当观测SOC下降；中英文补齐今天/报告设备耗电/满充意图；给定容量比例不叫实测；禁止仅凭排名强制处理应用。没有补造输入来迎合旧标注。
- 作者定义重新生成corpus-v1.json，生成一致性和完整结构校验通过。46项离线工具测试通过；初轮因默认临时目录访问受限产生32条错误，改用工作区临时目录后通过，未修改测试来掩盖问题。
- 修改前后canonical corpusRevision：dd5ac2fb93ba933a0ce80eed18a48ab5efbc88c59a22fe1b8c286af9e9a489db → e12630bfdcc8967e8454e89dca6f61f83f1b755916792e046186c29d020e6024。120基础案例/240双语任务/30家族、72/24/24分组和DRAFT状态保留；所有家族输入及分组不变，其他96条未改且未下审阅结论。
- 逐题证据值、变更前后字段及文件摘要见 ai-evals/reviews/2026-12-02-batch-24-model-review.json。只读复核未发现可操作问题，未把第二次模型检查当独立人工批准。
- 本轮未修改应用代码、执行产品回答、请求评测服务、冻结语料或发布新版本；不重复Android构建，不沿用前批JVM/仪器数字冒充本次结果。实际本地回答捕获适配与人工真值审阅仍待推进。

### E05 实际本地回答捕获及反例修复（12/02执行，12/10归档）

- 首条执行链读取24个development案例的48条语言任务，仅向JVM传输入、不含oracle；通过生产DiagnosisConversationContext与AttachedReportAnswerBuilder执行。精确区间窗口适配8条，其余40条NOT_RUN，不补造设备、包名、健康或参考证据。两次实际执行器均4项/零跳过并产生新runId收据。
- 首轮de73315发现中文四条问法落入通用回复和外推无证据断言包含待机；新增行为回归实际4项/3失败（修正测试声明笔误后），修复为有限中文分类及场景/待机占比未知。修复源码28b749e，同一证据/问题复测8条，5条显示回答变化；48条输入对齐不代表48条已执行或回答正确。
- 本地全量943：938通过、5跳过（4私人原包、1未配置的可选捕获入口），零失败；Python52通过，Debug/Release Lint零错误，预览与仪器APK构建成功。实际捕获是单独配置的运行，不把常规套件中可选入口跳过当作已捕获。
- 云端run46813130478两项job均成功；12/10从GitHub重新核对源码28b749e及原始XML，Android16/API36共108项/105通过/3跳过/零失败错误。三跳过仍为选定报告URI及两项Root设备条件。测试执行日期为12/02，12/10仅归档，没有重跑Android。
- 复核发现实际请求绑定校验缺口，增加缺失/错问题/错revision反例并修复；增量复核无未解决问题。完整前后合成捕获见ai-evals/captures/window-before.json、window-after.json及window-comparison.json，校验摘要见releases/0.3.2-beta.2-dev-corpus-validation.json。所有语义状态PENDING，未作人工批准或准确率评分。
- 此前收尾因自动审批服务额度用尽而未执行下载/归档，现按正常审批路径恢复。实体手机、私人OEM原包、真实模型、升级数据保留仍待验，未发布新安装包。
