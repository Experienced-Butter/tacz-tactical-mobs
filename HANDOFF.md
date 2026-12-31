# Goal and acceptance criteria
P0U：修复间歇出发池欠查，保持原流式预算契约、四焦点隔离和总检查不超过 3，不放宽安全条件。

# Completed changes
基线 1437801，未提交。RecoveryProbeBudget 新增 deferredPrimary / resolvePools，按焦点保留缺席池的欠查和游标而非空位。TeamPhaseDirector.tryRecovery 只暂存可能让位的第三主项，实际池收集完才决定是否补查。新增 RecoveryProbeBudgetIntermittentTest，反例、性能和限制详见 docs/astra/P0U_INTERMITTENT_BUDGET.md。前情见 docs/astra/P0R_REANALYSIS.md。

# Checks and actual results
独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：56s exit 0，XML 100 套 616 项，失败/错误/跳过均 0。旧预算 8、动态 3、新增 7 全通过。JAR 692390 字节，含预算、State、指挥器与局部 Retry。代码阶段 git diff --check exit 0，仅 LF/CRLF 提示。未启动游戏。

# Remaining work and first action
主代理审核含未跟踪的新测试和文档，独立串行构建、专服验证。按队和焦点核对无解且有出发池未查→缺席→重现、实际检查总数、签发/抵达和实际火力；不要将检查当作获签。

# Constraints and lessons learned
未改旧测试、配置、资源、存档、射击或安全门槛。resolvePools 必须在完整扫描后每轮调用，即使没有第三主项。主候选推迟可能影响平分次序；欠查池缺席时可用回一个原本闲置的名额，平均耗时未测。游标按序号，动态重排及四焦点淘汰不保证每个格子获查。禁止并发构建，不能宣称已解除实机静默。
