# APA 0.3.2 核心证据链路实施记录

Spec: ../specs/2026-10-12-apa-032-ai-accuracy-design.md
Plan: 2026-10-12-ai-accuracy-implementation.md
起点 3924169；用户“写吧”授权实施。使用现有 output-032 工作树，0.3.1 独立正式包不变，私有 K60 报告不入 Git。

- Task 1 完成：不可变类型化证据、来源/缺口/冲突、区间与派生输入、SHA 快照版本。独立复核修正 alarm/jobscheduler 来源及未知计数窗口。8 项证据测试及原始 K60 验收通过。
- Task 2 完成：规则组合问题、本地结论目录、总量/后台排序分开、零估算与缺失分开。总排行+后台漏答、单后台误生成总排行均先失败后修正。10 项 engine 测试通过；复杂点名对象与跨轮解析仍待后续。
- Task 3 完成当前耗电接入：模型只选本次 claim/fact/caveat/通用解释 ID；严格 JSON/完整问题覆盖/版本与引用校验、32 KiB 完整单元预算、失败本地回退、取消与报告更换门控。两种 API 协议使用模拟传输验证，Android 仪器测试只编译未运行。非耗电与健康/Root 保留旧上下文，未实现所有领域的 typed adapter 或自由解释 HypothesisPlan。
- Task 4 完成资源出口与匹配模块：70 研究记录，69 pending、1 excluded、0 ready/enabled。逐条审核并显式开启才能出口；混合场景/未知条件/电池版本不强行匹配。App 请求携带可用状态，尚未接入用户场景测量与数值比较，不能声称已有有效测评比较。
- Task 5 完成自动验证与留存：离线契约筛查不生成准确率，12 基础场景/24 语言任务待人工真实运行；全量826 JVM（0失败/错误/跳过），Node20、Python25通过。Debug/Release Lint各0错误33警告，Debug与AndroidTest APK构建成功。独立审查反例闭环通过。

真实模型、Android仪器运行、普通用户理解、vivo/iQOO原始报告仍待验收。没有以合成响应或协议通过率代替准确率。整体设计的知识机制、HypothesisPlan、复杂跨轮对象、其他域采样与120场景冻结集尚未完成。

最终构建：testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain，设置本地 APA_K60_TEST_REPORT。
正式0.3.1 SHA256: 676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03，再次核对不变。仅留存独立0.3.2开发APK，未安装/发布。
