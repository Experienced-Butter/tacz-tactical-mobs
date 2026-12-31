# Goal and acceptance criteria
P0W：侧探签发须有本计划真实固定火力，复核最后一个合法时点，不延长租约或回执 TTL，不放宽执行安全门。

# Completed changes
基线 2dd30d0，未提交。TeamPhaseDirector 只在 HOLD 复核时发布侧探；新增 ExposureOfferPolicy 和 ExposureOfferPolicyTest，要求每名计入保底的射手同时通过原实时检查和本计划 1…7 tick 固定实弹回执。详见 docs/astra/P0W_EXPOSURE_RECEIPTS.md；前情见 docs/astra/P0U_INTERMITTENT_BUDGET.md。

# Checks and actual results
定向测试 48s exit 0，XML 12 套 38 项；独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：34s exit 0，XML 101 套 621 项，含新增 5 项，失败/错误/跳过均 0。JAR 694412 字节，含策略、指挥器和 FloorUse。代码阶段 git diff --check exit 0。未启动游戏。

# Remaining work and first action
主代理审核新增文件及 diff，独立串行复验、实机核对 TEAM_EXPOSURE_REVIEW → 签发 → 暴露或撤回 → 本人 FIRE → 归位。48 tick 计划可在 age=18 补查；跟踪实际火力与签发下降风险，不能把减少失败尝试当成恢复开火。

# Constraints and lessons learned
P0S 接受相对接敌 +292/+347/+396，早先 +323/+378/+427 相对开战。第二次机枪同 tick 的首发在接受之后。未改旧测试、配置、资源、存档、原实弹凭证、暴露保护、CQB 或射线。两次 floor_lost 的具体底层拒因和 early_exposure 几何仍需实机诊断；不并发构建。
