# SDD ledger — plan: 2026-10-12-roadmap-first-batch.md

Start: 128d7e0。用户“写吧”授权实施长期路线首批。
Ruling: 沿用Windows独立工作树与本文件记录，不运行Unix账本脚本。首批细化Q01/Q02和E01/E04；48项路线不是本轮全部交付承诺，完整120场景/真实多轮/模型运行另按依赖推进。
Pre-flight: QuestionPlanner的子问题文本供实体解析消费；实体解析对象同时控制本地正文与factIds；离线评分只消费捕获/人工记录，不修改产品结论。
Task 1: 核心实现完成，已验证；每个子问题保留对象文本，观察名称/包名/UID精确解析，分身歧义、长短标签跨度、共享UID完整行冲突、命名速率不套整机、同句补问及动作对象隔离。16对象回归及既有测试通过；未知对象仍有限句式启发式，Q01完整时间/场景类型与任意口语、Q03跨轮状态尚未完成。
Task 2: 实现与测试完成，实际捕获已保存；JVM合成管线导出24条LOCAL/一个group，人工工具10回归通过（Python全量35）；绑定runId+整段responseHash，MODEL不得混入LOCAL，同报告不跨split，未审保留PENDING。E02/E03完整120场景与冻结集待建设，E05云运行器未实现。
Task 3: 完成：独立复核闭环，843 JVM（0失败/错误/跳过）、35 Python、20 Node；Debug/Release Lint各0错误33警告，Debug/仪器APK编译成功；实际K60验收8.117秒。仅1条导出测试随后另运行成功，不以它冒充全量重跑。
Review rulings: 两轮查出精确对象/评测反例，均先失败后修复；“就是掉电快”回归发现过度判成未知应用，已保留设备问法。没有因模板更复杂宣称通用自然语言全覆盖。


Capture: cb5ff553bb49485c166417a33166371205659c6a 的实际LOCAL合成管线，24条记录，空审稿汇总0通过/24待审；docs/ai-evals/baselines/local-subject-v1.json。捕获SHA256 00C2FD2F87E7C36120DD47E35E32100C733AF95094F679976CE62DD12858011B。
开发APK SHA256 7D75B9D9A1FFFA633FC4EC3DA9A3E05CA3349BE0F77BE6C0A57B7C0C1D51BF6D。正式0.3.1再次核对676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03不变。未安装/发布，未云调用或真机仪器运行。
长期状态：E01的本地复现入口和捕获完成；E04评分基础完成，完整120集的逐原子论断标注/统计待后续；Q01对象/子句基础完成但完整时间/场景/通用口语尚待实现；Q02当前已观察实体精确解析完成，广泛真实报告验收待样本。Q03/Q04及E02/E03/E05等保持待做，不能将本批标成全部48项完成。
下一批建议：E02人工定义基础场景和可信输入，E03按原报告/系统族分组冻结；接Q03跨轮会话版本绑定，Q04声明纠正。先补真实反例再推进能力，不重复已提交实现。
额度阶段读数：周已用43%，剩余约57%；5小时已用65%。未操作重置额度。


## 第二批：E02/E03 作者语料与分组（2026-10-12）

120基础场景/240双语任务，六类各20，30合成来源家族，每族4问题。开发/验证/保留72/24/24基础场景；所有同源和双语共组。oracle有允许结论、必需限制、禁止结论、动作和字段出处，当前全部DRAFT作者标注，未逐例独立批准，不代表真实报告或模型成绩。
corpus.py支持source lineage/相同输入跨split拦截、模型导出不含oracle、按内容SHA revision绑定独立审阅与冻结。DRAFT保留导出实际拒绝；开发144语言任务实际导出到workspace根目录corpus-development-inputs.json，未调用模型。题库revision dd5ac2fb93ba933a0ce80eed18a48ab5efbc88c59a22fe1b8c286af9e9a489db。
Python全量46通过，Node20通过，generator --check与full validate通过；独立只读复核工具和抽样未见P1/P2，不能当作120条人工真值批准。CI增加产物一致性和完整结构检查，远端未运行。本批无Android产品改动，无需重跑既有843 JVM或刷新APK。
E02: 作者输入/真值条目落地；独立人工批准pending。E03: 分组、版本和冻结门控完成；保留集真正冻结/验收pending。真实OEM样本与E05运行器仍pending。
阶段额度：周剩约56%，五小时剩约24%；没有操作重置。


## 第三批：Q03受限跨轮对象（2026-10-12）

新增DiagnosisConversationContext，保留明确单一应用UID及当前Snapshot引用/revision/指标，不从持久化聊天或自由模型文本推断身份。prepare只产生候选token；ViewModel先校验generation/serial/当前Snapshot内容版本，再提交绑定和显示答案。取消丢候选保留上个已显示绑定；清空和报告替换清除；无附件请求清除。重启不恢复绑定，旋转在ViewModel内保留当前状态。
指代未明确或同名分身/共享组时澄清，不选排行第一；明确对象的“它呢”保留速度/续航/总量/后台量/后台风险/动作六指标，中英文与连续续问有回归；条件安全问法不被对象澄清覆盖。
独立复核找到指标模板、带前缀指代、先显示后拒绝版本、ACTION模板剪掉UID；对应反例均先失败后修复闭环。测试首次字段名误写sampledAt编译失败已更正为sampledAtInstant；没有把编译失败当行为验收。
最终testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain成功，APA_K60_TEST_REPORT已设置：855 JVM、0失败/错误/跳过，原始K60实际8.127秒；Debug/Release Lint各0错误33警告，开发/仪器编译成功。Python46、Node20在同一轮第二批实际通过，Q03未改这些工具，未额外重复跑。
仅完成受限当前对象上下文，不是完整自然语言多轮：有限前缀识别、当前单一UID、未实现Q04声明/场景时间图或通用歧义推理。既有裸“微信后台耗电最多吗”仍被旧planner判RISK，后续Q01规划改善；测试用已支持的“后台耗电排行”验证Q03指标继承，不声称裸问法已修。
用户明确“5小时额度剩余20%收尾”，停止开新任务。保留E02逐例独立批准、E03实际冻结、E05真实运行、Q04以及实机/仪器验收pending。未云调用、未安装、未公开发布，正式0.3.1哈希再次核对不变。

## 第四批：Q04类型化口述、纠正与观察窗口（2026-10-12）

新增UserDeclaration有限规则解析，充电/场景、NOW/OBSERVATION/REPORT/UNKNOWN范围、纠正/撤回与版本单独保存；模型附件仅带枚举与窗口标识，不把口述写成报告/传感器事实。声明候选随Context prepare/commit和ViewModel generation/serial/revision接受；取消、旧请求和换报告不回写。声明回复保留上次明确应用对象。
当前充电不否定Bug Report自上次充满后的电池运行累计；视频/游戏口述不启用外部测评比较，当前场景续航问法不以包含待机的累计外推冒充连续游戏/剩余时长。问题、假设、引用、转述和未明确否定不触发肯定充电判定；覆盖Unicode英文缩写及中文分离否定。
明确观察期间充过电只作废绑定粗观察窗口，并保留USER_DECLARATION来源；处理中完成同一窗口仍可匹配，新窗口不被旧声明污染。撤回不能恢复无效窗口或抹除真实充电。活动观察及完成结果在SavedState/检查点恢复中保留口述来源，失效报告不再同时写“用户确认未充电”。未改原始报告或传感器检查点事实。
独立复核提出的精确路径已补失败回归并修复，最终静态复核无剩余P1/P2。有限规则不能代表任意口语覆盖。当前仅接入附系统报告聊天及其捕获粗观察；无报告聊天、真实模型、Android仪器、vivo/iQOO与普通用户理解验收仍待推进。Q04核心路径完成，不代表长期48项完成。
最终testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain成功；APA_K60_TEST_REPORT已设置：878 JVM，0失败/错误/跳过，私有K60生产解析实际8.567秒。Debug/Release Lint各0错误33警告，开发与仪器APK编译成功。Python46、Node20、语料生成一致性及参考审计检查均通过；70研究记录、0启用，未把待审数据当基准。
开发APK SHA256 14EA35B0D7538B9145712C83E4B051939D4DE3029998EDE19B10956E21D8ADA0，根目录开发包及sha256已刷新；正式0.3.1再次核对676C10DB59EDCBCD0668BFF5DCDCCC55795101D4D51BFB9AFE63C180274F9E03不变。未安装/公开发布/推送，未调用真实云模型，未执行Android仪器。
额度阶段快照：5小时和周均剩约47%，未操作重置。下一步优先无报告聊天的声明接入、独立真值审阅及真实模型运行器；真实OEM报告仍等用户测试样本，不伪造覆盖。

## 第五批：ANSWER-01无问号问句与声明边界（2026-10-24）

起点0163cb9。Ruling：接续M0真实回答审阅，优先修复P1 ANSWER-01，再推进排行理解Q01；复用隔离output-032，当前批次不扩大为全部领域或全部自然语言实现。采用executing-plans/TDD与一次独立复核；Windows账本沿用。
UserDeclarationParser新增有限疑问/时长/能力与未来计划过滤，按独立分句判定。无问号“能连续看视频多久”不创建口述场景，不覆盖此前已接受声明；明确已发生/当前陈述、记忆不确定仍保留原有来源与值。英文句点后空白/句尾作为分句边界，避免后句问题吞掉前句事实。未来意向允许“准备现在/开始”等有限中间词；能力问法不被“已经…几个小时”陈述例外放行。OEM q8新增不产生场景声明断言。
7项新增测试：首4项实际失败后修复；独立复核指出时长陈述误过滤、英文句点分句和未来中间词，补反例实际3失败再修；剩余时长追问再1失败后修复。一次测试函数名笔误编译失败已更正，不当作行为失败证据。复核确认已指出路径闭环，不能代表通用口语无遗漏。
最终完整命令testDebugUnitTest lintDebug lintRelease assembleDebug assembleDebugAndroidTest --offline --no-daemon --console=plain成功，JVM共892项，888通过、4跳过、0失败/错误。4跳过分别为私有K60测试1项和三OEM原包3项；当前三个ZIP在配置原路径均不可用，指定Downloads/APA搜索未找到，一键验收实际拒绝missing report file: k60，不沿用10月18日成绩或称48回答本轮重放通过。未调用模型或执行UI/仪器。
Python工具46项及OEM验收契约5项共51通过，Node20通过；Debug/Release Lint各0错误33警告，开发/仪器APK编译成功。独立开发包与SHA256已刷新；正式0.3.1发布包哈希B5EDF109CE25ECDA239F35BF7A16662584DA1E62D86C7FF637D2E13B0528808A核对不变，未安装或公开发布开发版。
ANSWER-01：代码及合成回归完成，真实三包与实际UI验收仍待原样本。ANSWER-02/03/04未在本批修复，排行理解Q01随后推进；不将它们或长期48项标成已完成。下一步优先已知硬件/领域问答与指标对应展示；原包恢复后运行OEM批次再审阅。
开发APK SHA256：DE9ECF91F0B26AA4B89D282A050C6C02C1EF745E4703C3F72F1F56F1B10F008C。
