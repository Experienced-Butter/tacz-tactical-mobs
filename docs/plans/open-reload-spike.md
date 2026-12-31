# OPEN_RELOAD：TaCZ 移动装填证据与专服试验单

**状态：已核对本地字节码和调用方，专服样本 0。** 不把 `RUN`、`setSprinting(true)`、装填请求返回 true 或测试桩的 `reloading` 当成移动装填成功。实测前，不据此开启运行时功能或强制冲刺。

## 已有证据（不是游戏实测）

`libs` 和 `run/mods` 的 `tacz-neoforge-1.21.1-1.2.0-hotfix2.jar` 经 `Get-FileHash` 核对，SHA-256 同为 `B7E1CE718AE38D62FA20D50708038265128350C1F9B363C21CA084613C8D6CE1`。用 JDK 21 在项目根目录只读复核：

```powershell
$jar = 'libs/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar'
javap -classpath $jar -c -p com.tacz.guns.entity.shooter.LivingEntityReload com.tacz.guns.entity.shooter.LivingEntitySprint
javap -classpath $jar -c -p com.tacz.guns.mixin.common.LivingEntityMixin com.tacz.guns.item.ModernKineticGunItem
```

- `LivingEntityReload.lambda$reload$0` 检查已在装填、射击/拔枪冷却、拉栓、弹药和可取消事件等，设置空仓或战术 feeding 后仍可因枪械的 `startReload` 失败而回滚。`tickReloadState` 调用枪械的 `tickReload`，更新状态和时间戳。此处没有看到仅因走动或冲刺而立即拒绝装填的规则；武器脚本和事件仍可能改变结果。
- `LivingEntityMixin.onTickServerSide` 字节码偏移 131–137 读取 `isSprinting()`，经过 `getProcessedSprintStatus` 后写回 `setSprinting`。`LivingEntitySprint` 读取同步瞄准和装填状态：瞄准中或装填中且非 finishing 时返回 false，否则保留输入。**这条路径清的是冲刺标志，不是装填状态。** 同步值可能滞后，不能推出整段实际速度。
- 本模组 `GunnerBrain.startRunWindup/enableRun/maintainRunGait` 会先转身步行，再设冲刺、移除原版冲刺加速修饰并单独设置导航倍率。`MovementState.RUN`、`runGaitActive`、实际 `isSprinting()` 和每 tick 水平位移是不同量；`WALK` 也可能是静止。切勿每 tick 强行把 TaCZ 清掉的冲刺标志写回。
- `TaczGunAdapter.requestReload/requestTacticalReload` 通过 TaCZ 发起，确认服务端 holder 处于装填且手中仍是同一把枪。`State.magazine/capacity` 不含膛弹，`loadedRounds()` 含膛弹；`reloadRemainingMs` 仅为当前阶段倒计时，阶段切换可为 -1，不能当成总进度。`canFire=false` 不等同于装填。在 `FireControl.service/observedReload` 中，已有完成判据为同枪停止装填且总弹数增加；`pollReload` 每四 tick 一次，不足以证明逐 tick 连续性。

## 待主代理在隔离专服执行

1. 固定同一版本、枪包、附件、平坦已加载的无危险开放场地与同类 AI；不要用玩家客户端代替服务端 Pillager。记录版本、枪 ID、实例、初始匣/膛弹数和 TPS。空仓及低弹两组分别跑；每种条件至少三次，保留失败样本。每次先等拔枪/射击冷却和拉栓结束、解除瞄准，走真实适配器请求，不直接写弹药或装填状态。
2. 每组分别验证先达到目标步态再请求、先确认装填再起步。静止对照、WALK 导航、RUN 导航（记录转身和实际冲刺标志）、确已冲刺后请求分开统计。若观察不到实际持续冲刺，记“未维持”，不要把 RUN 标签当成独立冲刺成功样本。
3. 从请求前至少 5 tick 到结束后 5 tick，逐 tick 记录以下字段；同一 tick 记录 AI 操作后与实体服务端 tick 后的采样位置。每次只请求一次；不给缺失阶段补值。加入换枪/取消、真实失去火力线、受伤、队长死亡、边界阻塞等负例，区分撤销战术租约与 TaCZ 自然结束。

```text
runId,commandId,requestId,tick,samplePoint,mobId,weaponId,sameStack,mode,runTurning,runGaitActive,
isSprinting,navActive,speedModifier,x,z,horizontalDelta,aiming,requestAccepted,reloading,tacticalReload,
phaseIfAvailable,reloadRemainingMs,magazine,chambered,loadedRounds,shootCooldownMs,drawCooldownMs,
canFire,covererIds,actualShotTicks,reloaderShotCount,endReason
```

4. 同一把枪确实进入装填、装填与真实位移重叠、连续观测至 `reloading=false` 且总弹数增加，才计移动装填完成。记录启动失败、停止前中断、失去冲刺但仍移动、仅静止后完成、未知/缺帧等不同结局。对比装填期间实测水平总路程与 tick 数，不用输入倍率代替速度；仅选择重复成功且满足边界的最快实测步态。若仅能静止成功，保持新通道关闭。
5. 集成复验另查：授权期间本人零发、保底名单不含本人、覆盖者在窗口内有真实 TaCZ 成功回执、逐 tick 枪线与友军线合法，停止时没有遗留导航或直接射击资格。仅报告实发，不推断压制效果或命中。

| 条件 | 空仓 | 战术低弹 | 冲刺保持 / 实测速度 | 日志定位 |
| --- | --- | --- | --- | --- |
| 静止对照 | 待测 | 待测 | 待测 | — |
| WALK 导航 | 待测 | 待测 | 待测 | — |
| RUN 导航含起步 | 待测 | 待测 | 待测 | — |
| 实际冲刺后请求 | 待测 | 待测 | 待测 | — |

## M2 纯策略契约（供 M3 接线）

每个有效指挥对象持有一个 `OpenReloadPolicy`，不能每次重建。`requestId` 在该实例内递增，日志以 `(commandId, requestId)` 关联。策略只决定个人是否能启动一次装填和本 tick 是否可后撤；不申请掩体、不发射、不改变 TaCZ、不签发新的正式队令。

| 输入 | 必须由运行时验证的事实 |
| --- | --- |
| `Gate` | `commandId` 是指挥对象 ID，不是队长 ID；`commandValid` 校验对象、所属队、焦点、通信与指挥范围，`captainAlive` 来自同队真实存活队长。`available` 排除撤退、危险、其它人装填、准备、侧探、恢复、CQB 和其它互斥占用，不能把已授权者自己的物理装填当冲突。仅在全队实查无弹时设 `teamEmpty`，可在无计划时返回 `TEAM_EMPTY` 建议评估整队撤离；候选集为空不等于全队无弹。 |
| `Condition`、`Gun` | 本人和每个计入的射手均存活，生命比例 `(0.55, 1]`，近期未受伤，压力 `[0, 1.5)`；本人可移动，枪种已识别、容量正且匣弹合法。所有枪种用 `3 × (匣弹 + 膛弹) ≤ 容量`；含空仓，含恰好 1/3。旧硬掩体路径仍用原来的严格 `<`；不要改掉旧规则。`functional` 表示同一受支持、已取出的可用枪，不能直接用 `canFire` 或把装填本身当成故障。调用方另查同一枪栈，不能仅靠同型号 ID；`reloadReady` 仅启动前检查冷却、拉栓、动作和是否能发起请求。 |
| `Route` | 先检查当前位置防护和真实可达硬掩体。仅 `UNAVAILABLE` 放行，搜索未完成、预算耗尽、未知或旧授权因忙碌被拒都不是无掩体。给出最近真实威胁或有效焦点的水平坐标；不可读隐藏敌人的实时位置。`goal()` 给出固定后撤意图；运行时确认可行走、已加载、可达、无危险、不越战场和通信边界后才给 `safe=true`，不能只查终点。 |
| `support` | 以成员 UUID 为键。只传合法固定枪位：同枪、已举稳、未位移/规避/换弹、无警告弹或其它阻断，对当前职责有新鲜合法射线及友军线。`shot` 取同一计划下该职责真实成功的固定发射回执（非警告、非移动、非侧探、非续射替代）。`readyInTicks`：现在可射为 0；仅因可核实的正常射击冷却/节奏延迟时，取原生剩余冷却上取整到 tick 与 `nextShot - now` 的非负较大值。其它阻断、未知原因或不可排除过热等情况用 -1 或省略射手。 |

**保底**：限当前静态 `HOLD_FIRE`。至少 `plan.minimumFire()` 名其他合格射手，且其中至少一名为有实发回执的 `SUPPRESS`；正式 `AIMED_FIRE` 可补足人数，不能单独代替压制。人数直接沿用原保底而非永远要求两人，允许两人队的一名合格压制者掩护另一人；不把请求者、计划外成员或无枪线的准备者计入。逐人要求 `issuedAt ≤ shot < now` 且 `回执年龄 + readyInTicks < 8`，每 tick 重验。余弹至少为原职责最低值与 `TeamPhasePlanner.supportBudget` 的较大者：保留 `max(6, 容量 / 6 向下取整)`，另加剩余授权 tick 按压制每 4 tick、直射每 2 tick 的上取整耗弹。例：40 tick、30 发弹匣，至少 16 发压制或 26 发直射。`LAST_SHOT` 后姿态丢失和 8 tick 停顿不能靠历史回执硬撑；若无第二名合格压制者，应立即撤销。

**执行顺序**：

1. 在 `SquadManager` 的队级更新阶段、成员逐个开火前取完整快照，避免把本 tick 已写入 `shots` 的新回执错当上个完整 tick。当前 HOLD 至少剩 20 tick；一次授权时长为 `min(40, HOLD 剩余 tick)`，截止不含端点，计划、焦点或指挥改变即结束。`request(frame) == GRANTED` 只预占，不是启动成功。启动前后都从所有 `covered`、备位/换弹选择和实际射击分支中剔除 `blocksFire(id)` 的本人，包括仍挂原火力职责的成员。
2. 旧 `authorizeReload` 仍要求静止、真实硬掩体；`FireControl.service` 对非空匣还要求 `safeWindow` 且严格低于 1/3。新分支应独立调用真实适配器并复用启动统计和冷却，不能伪造 `safeWindow` 或改旧路径。失败立即取消；成功后**同 tick** 用新快照调用 `tick(id, frame)`，只有 `MOVE` 可执行当 tick 导航。此后每 tick 仅一次，重放、漏采和倒退时间均撤销。非本请求 ID 回调不动现租约。`TeamPhaseDirector.invalid` 目前会把正在换弹的原火力成员判为 `gun_or_health`，`execute` 还会停止其导航；需在普通职责分支前处理有效租约，不能放宽其余人员校验。
3. 水平距离须大于现有紧迫威胁半径 12 格。固定目标在初始远离方向 6 格处；实际威胁距离达到初距 +6 或距目标 ≤0.5 即停止，目标不会随敌人滚动。逐 tick 累积水平行程（绕路也计）上限 10 格；运行时在移动前按剩余额度限制下一步并确认路线仍安全。发现可用硬掩体、近威胁、目标反向、超限、失去覆盖/指挥或本人受伤受压均停止，不把停止当成装填成功。首次 `MOVE` 消耗本轮机会；即使更换计划或取消，也须实际观测同枪退出装填且高于低弹阈值方可重置，防止连续后撤。
4. `COMPLETED` 仅表示观测到同枪装填从进行中变为空闲且总弹数增加，不是重新授权射击或战术验收成功。所有结束分支停掉本租约的导航；解散/抢占调用 `cancel()`，不取消个人物理装填。若先到保护距离或先撤权，后续由正常装填监测调用 `observeRearmed`。仍须重验真实枪态、冷却、姿态、指挥和射线。单独核算授权窗口内覆盖者实际发数，不能用授予前的回执抵账。
