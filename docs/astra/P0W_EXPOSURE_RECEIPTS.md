# P0W：侧探先等本计划实弹，补查最后一个合法签发 tick

基线 `2dd30d0`。仅修改新侧探的签发时机和证据要求，不给执行中的保底断档加宽限。旧数据不能判断机枪究竟因哪一项失去保底，也不足以放宽离开掩体时的几何保护。

## 原始时钟与事件顺序

Node 对同目录 `live-p0s-natural-timecap-12000.log` 10853 行按事件、队、成员、计划、tick 和行号复核。FIGHT=881114、CONTACT=881145，相差 31。先前 +323/+378/+427 是**相对开战**，不是相对接敌。唯一 RELIEF_ARRIVED 为红队 3c8df8 队长 14a396，L712 接敌 +275。三次接受均为同一人、RIGHT、TEAM_AREA、样本年龄 1，报告人 5283d0，也是唯一正式 AIMED_FIRE。三次均在各自 48 tick 租期第 16 tick（age=16）接受，侧探 shots=0，最后均 protected_return；全局 CQB_* 0。

|计划|接受行、绝对 tick / 接敌后|机枪本计划首个 TEAM_SHOT（age）|下一 tick 撤回|
|---|---|---|---|
|881421|L775，881437 / +292|L837，+322（46）|L778 floor_lost|
|881476|L921，881492 / +347|L925，+347（16），晚于 L923 start|L926 early_exposure|
|881525|L1045，881541 / +396|L1061，+400（20）|L1054 floor_lost|

三次接受前均无本计划已记录的机枪实弹。第二次在撤回前确有回执，但签发时没有。旧计划或 AIM_READY 不是新计划的实弹。P0T 诊断局未发生新接受，不能根据 P0S 反推具体冷却、抖动、姿态或提前暴露坐标。

## 代码证据与修复

旧 `covered(...,30)` 并非预测门：它和执行用 `covered(...,0)` 都经过成员、静止、武器、健康、弹量、真实射线和 `floorReady`，前者还多了弹药预算。`floorReady` 要求姿态与通道，并允许当前可射或本计划最多 8 tick 的回执。`raise` 在原生姿态不一致时重置瞄准时间，`settledAim` 对精瞄还需达到实际延迟；不能认定某次必因该逻辑失败。可确定的是当前可射不保证同 tick 后续实际开火，旧侧探可以在首枪前消耗唯一一次 `extra`，打断后该计划无法再试。

- 新 `ExposureOfferPolicy` 只收紧签发：正式枪逐人通过原 `covered` 全部检查和 30 tick 弹药预算后，还须有与本命令一致的已完成 tick 的固定射击回执，年龄 1…7。保证该证据本身下一 tick 仍在原 TTL 内，不保证姿态或通道仍有效。合格人数仍须达到 `minimumFire`。不累加其他成员的证据，不用侧探、移动、续压或未发射结果；原 `recordShot`、换令清空与 `extra` 排除保留。
- 新计划尚无本计划已完成 tick，故不在首次发令时预约或发布侧探；仅 `reviewHold` 进入 `offer`。保留每 4 tick 复核，并在租期恰好剩 30 tick 时额外补查一次（已对齐不重复）。48 tick 的计划复核年龄为 4、8、12、16、18；否则第 16 tick 复核后才开枪，到第 20 tick 已不足 30。新策略对上述首枪序列、假定其它检查都通过时只在第二个计划 age=18 有机会，第一/三不提前承诺。**这只是时序反例测试，不是实机重放结果。**
- `FloorUse` 明确区分 LIVE/RETAINED/SORTIE；执行继续逐 tick `covered`，失去保底仍立即撤回，换弹与轮换保留 8 tick 预算。未改 `TeamExposureDirector.offer` 的实际脚位、硬掩体、危险、碰撞、预约和窗口复查，也未改 `expose` 的步进、保护、射点、真实射线、开火和撤退；不延长租约或 TTL。P0U 恢复预算未动。

## 验证与限制

独占串行执行工程 wrapper，参数 `-p tacz-tactical-mobs`。`test --tests '*Exposure*' --tests '*P0ReadinessRuntimeTest' --tests '*P0SuccessionRuntimeTest' --offline --console=plain` exit 0，48s，XML 12 套件 38 项；`test build --offline --console=plain` exit 0，34s，XML 101 套件 621 项；两次失败/错误/跳过均 0。新增 ExposureOfferPolicyTest 5 项覆盖实测首枪顺序、1…80 租期、跨计划/未来/同 tick 拒绝、实时门否决与 TTL 边界。代码阶段 git diff --check exit 0，仅 LF/CRLF 提示；有 Gradle/API 弃用警告。`build/libs/tacztactical-0.1.0-alpha.1.jar` 694412 字节，核到 ExposureOfferPolicy、TeamPhaseDirector 和嵌套 FloorUse。未启动游戏、未提交。

代价是换令后、低频火力和晚开枪时可能明显减少签发；跳过签发不代表交火改善。初始 TEAM_PHASE 的 offers 固定 0，offerGate 为 NOT_HOLD/BUSY/WAIT_RECEIPT，不能再用它统计后续尝试；TEAM_EXPOSURE_SKIPPED 也改为通过保底复核后的候选子集。看 `TEAM_EXPOSURE_REVIEW` 的 plan/age/minimumFire/supported 与真实 TEAM_SHOT，再联结 OFFER_REJECTED/ACCEPTED → start → exposed/retreat → 本人 FIRE 与 release。supported=false 是综合拒绝，不必然是无回执。重点检查第 18 tick 机会、真实侧探弹数、原 TEAM_EXPOSURE_FLOOR/EARLY 诊断以及 CQB 抢占。没有几何新样本前不放宽 early_exposure。
