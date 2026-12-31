# P0I — 有界恢复与有效推进

范围：只改恢复移动策略、接线及新增回归测试。保留正式计划、准备、换弹、近战优先级，RUN 禁射，抵达只触发重采样。P0H 自然局是诊断输入，不是 P0I 实机结论。

## 验收约束

- 让位不是 ARRIVED；只有新鲜、健康、受保护的本人可以重新参加搜索，不退还已用次数，不绕过退避。
- 不把危险、卡死、失联当让位；不以更长 ETA 代替寻路、近威胁或暴露检查。
- 射程外短枪避免原地消耗步数，同时保留暴露起点的必要避险。
- 离线 test build 与 XML 由本轮核对；专服自然局由主代理另验。

## 核对与策略

基线 902d2c5。按 live-p0h-relay-3715.log 的 8 对 GRANT/END 核对：1071/1398/1487 行 fe4647 跨两个焦点，前两次 REPOSITION 距离 43.09→43.82、43.14→43.49，RELAY 43.57→43.03；并非同一焦点已经用完四次。2929/2985 行 de6631 第一步零暴露让位；904/922 与 3322/3342 行 4a2eef 分属两个焦点，busy_or_pinned 与 unsafe_path 不能一概作为安全打断。1897/2187 行 ec3709 两步实际获批，后一步曾用到 SAFE 短段暴露预算，不能把短段统一改成零暴露。

策略分离 yielded / landed；只有非 EXPOSED、未过期、非同 tick、累计 0 暴露且仍有额度的明确抢占进入候选。旧 Chain、stepCost 及 grantStep 契约保留，扩展使用 route 系列接口。真实射程外的保护起点要求进入射程或前进至少 1.5 格；额外 65–80 tick 段要求至少 2 格收益，预测和执行零暴露。按 11 + ceil(length / .14)，80 tick 的理论路程上限 9.66 格，不等于实机可达。

## 接线和复验口径

原局 6500、6521、6538、6556 行：红方 7 个候选全部 ETA 过滤，checks=0、noArrival=2；6510、6526、6551 行：蓝方 reachable=2、overexposed=2、longExposed=0。DENY 的 member 是队长，计数是全队聚合，不证明具体是谁、哪种起点，更不知道原 7 条路径能否通过新条件。不要把分数或 ETA 当作实测可达。

1. END 的 retryPending=true 表示 stationary_lane_restored、reservation_lost 或 command_preempted 只保留重新竞选资格。相同 focus + member 后续 GRANT 应有 retry=true、step 递增，至少退避 15 tick、总数不超过 4。DENY.retryStarts 是当次重采样合格的让位者数。使用 12 tick 内的目标观察、当前真实 SAFE 或 SCREENED 脚格、健康、压力、武器、指挥与占位门。重试不给抵达加分，不发 ARRIVED，不继承旧路线；若没有安全候选，资格保留但不会发移动。busy_or_pinned、stalled、unsafe_path、失联、未知原因仍不自动重试。
2. GRANT 按 fromRange、remaining、fireRange 检查收益；noProgress 表示射程外无效候选被筛掉。距离是水平距离，射程内也未必有三维射线；仍要看 ARRIVED → resample → 正式计划 → FIRE，RUN 期间不授权。SEEK_COVER 沿用 32 tick / 预测 1 格 / 执行 6 tick。
3. extendedChecks 是直线下界超过 64 后实际追加的寻路检查，每人每次至多 2，extendedSkipped 是超出追加检查预算的数量；原每人至多 32 个候选不变。直线 ≤64、实际绕路 >64 的情况不属于追加寻路。只有 SAFE/SCREENED 的 FORWARD/RELAY 可扩展；实际路径、重寻路、脚下到中心段、近威胁、未知视线、硬掩体、执行暴露、固定截止时间继续检查。验收时筛选 GRANT.eta=65..80，核对 exposed=0、exposureTickLimit=0；执行出现暴露必须终止。无新增路径生成算法，候选顺序、平地限制、地图开口和 4 步总量仍可能使短枪打不到。
4. DENY 里 seekExposed + screenedExposed + safeExposed = overexposed，按起点分组；longExposed 是其中 ETA >48 的交叉统计，不能相加。unknownOrNear 单列。此轮只加诊断，未放宽暴露预算。

## 离线验证

`gradlew.bat test build --offline --console=plain` 退出 0，BUILD SUCCESSFUL in 46s，7 个任务中 4 个实际运行。JUnit XML：89 suites / 552 tests / 0 failures / 0 errors / 0 skipped，其中新增 RecoveryResumptionTest 六项全部执行。git diff --check 通过（仅 Git 行尾转换提示）。build/libs/tacztactical-0.1.0-alpha.1.jar 为 647365 字节；已检查包内 RecoveryManeuverPolicy 与 TeamPhaseDirector 均含 grantRoute、retryPending、routeMaxEta。未改旧测试、配置、资源、存档或适配器，未提交，未启动服务端；本轮没有 P0I 实机胜负或性能结论。

## 主代理P0I实机部分验证与用户暂停

P0I真实专服自然局运行约200.8秒到开战后4019 tick仍fighting，用户指示立即暂停，主代理手动tacztactical arena stop并stop，服务端已干净退出、无Minecraft Java进程。完整未截断观察片段 [live-p0i-partial-4019.log](live-p0i-partial-4019.log)：红7:蓝4，红147/168、蓝89/168；红103发12中、蓝57发2中，DEATH3、DAMAGE27、FIRE160、无ARENA_RESULT。TEAM_PREPARE_GRANT11、TEAM_RELOAD_GRANT0、TEAM_PHASE47；真实恢复 GRANT10/ARRIVED7/END10/DENY373：FORWARD1、REPOSITION1、SEEK_COVER5、RELAY step2两次、RELAY step3一次；抵达含 fa337d(+944 SEEK_COVER,+984 RELAY)与c0bcf9(+1476 SEEK_COVER,+1521 RELAY)。END中仅1次retryPending=true(eecede stationary_lane_restored +568)，全场GRANT retry=true为0，尚未实机证明安全让位后的重试路径。实弹集中接敌后+148..+1453，随后再次静默；额外侧探接受0、RELIEF_ARRIVED0、CQB未触发。离线经主代理 --rerun-tasks强制全量：89套件552项全过、exit0；JAR647365字节SHA256 D92C303FB50038B3E666D865874D3D8354D0B933309AD8A26DE9CAD0B4B7729D。不能声称自然终局或目标完成。
