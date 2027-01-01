# r63 终局停滞、前进据点和远程伴随修复

## 实机证据（基线 dcb8dc9）

原始日志：`docs/astra/visible-r63-forward-relay-stall-5bb99b.log`。干净红石超平坦 `line_infantry` 7v7，红 5bb99b / 蓝 fdf56b，中央短墙 x7..9,z78。

- 红 ASSAULTER c45b7e 在 tick244 距中央墙约 11 格时进入独立 ADVANCE，未取得墙后据点，tick253 停在墙前 z69.45，tick283 死于 (10.50,69.92)。红 ASSAULTER ca6ee3 在 tick244/254 已进入 `FORWARD_APPROACH`，tick279 到 (7.42,77.02) 短暂驻留，但随后被 FLANK 队伍移动再次拉到 z89.5，tick300 死于 (6.52,78.08)。`FORWARD_APPROACH=8, FORWARD_HOLD=1, ADVANCE_RESUME=1`。
- 远程无伴随：`SUPPORT_STATION_RUN=7/END=7` 全部为 STALEMATE 且很快 handoff，未出现 RELAY 正例；红长枪最终在出生墙 z48–53，蓝长枪在 z106–109，超出 42/46 射程，`OUTOFRANGE/NOLOS`。
- 终局僵死：约 tick1607 后红3/蓝2，直到 tick4341 最近距离 56.02，全部 `fit=true/ready=true` 且无新增 FIRE。多次 `SEARCH_ADVANCE`+`TERRAIN_PATH`（如 tick1685 红025477 18步、tick1693 fb5847 23步、tick1884 蓝be0a6c、tick2014 0cc02a）后无位移；`TERRAIN_BLOCKED/STUCK=0`，`COVER_UNAVAILABLE=256`，`TEAM_RECOVERY_MOVE_DENY=351` 全为 `FILTERED_CANDIDATES`，`TEAM_RECOVERY NO_ACTIVE_FIRE` 反复出现。

## 修复

1. **搜索/恢复真实前进**
   - `GunnerBrain` 搜索改走 `TerrainWalker.search`；搜索开始时释放 `OpenProne`，`stepping()` 期间禁止重新趴下，避免搜索路线被旧姿态/短暂交接打断。
   - `TerrainWalker` 记录 search 任务与发送起点；`dispatch` 在受控搜索且尚未发出首步时，先尝试经 `issueStep` 校验的相邻安全格立即派发短步（不再等香草路径被下一扫描抢走），并输出 `SEARCH_DISPATCH`、真实移动≥1格后输出 `SEARCH_PROGRESS`。
   - `SupportStation` 新增 `RECONTACT`：仅当拒绝开火计划且无新视觉时，用持续静默≥40tick、最后目视≤48tick 的 `Gap` 记忆作**移动目的地**（`lookPoint` 只看目的地，绝不取记忆点瞄准/开火）；`TeamPhaseDirector` 在恢复期提供受控恢复窗口，并允许非值班 CAPTAIN 在独立可行动前提下作为移动候选。`Gap` 遇到换目标/换队长/新开火/受击会清空或重置。
   - 租约续期不重置路线起点/截止时间，不刷新弹量或开火回执；RELAY/RECONTACT/STALEMATE 只允许重绑移动，路径/射位/最低火力/换弹/伤员/近防仍在 `tryRun` 逐项重验。

2. **中央前进掩体驻守作为队友支点**
   - `CoverSide.foothold` 增加显式半径重载；`ForwardHold.ACQUIRE_RADIUS=12`，红突击在距中央墙约11格时即可提前选定墙后/侧肩据点；到站预算随距离放宽但仍有时限，离站超过13格或超时放弃。
   - `ForwardHold` 驻守风险改为 `consolidate`：受击/新交叉火力/低血仍延长驻守；开放或已越墙风险在支援到位后可用短整队节拍恢复，否则按槽位错峰最多约64–76tick后释放，避免永久锁死。
   - `ShortRangeCombat` 的 `forwardHold` 抽成统一入口；除独立 ADVANCE 外，`GunnerBrain.position` 的队伍推进（如 r63 的 FLANK）与 `TeamPhaseDirector.move` 的正规 MOVE 也必须先经过驻守检查；`posts` 不再因短枪职责交接被误删。
   - 支援判定改为 `supportedAtPivot`：必须有健康长枪已在支点后 ≤12 格、位于敌人方向的后侧、处于有效射程且枪线真实可用，才认为支点有支援；不再把“任一后方长枪有某条枪线”当作已迁移完成。

3. **远程随支点/屏线持续伴随**
   - `SupportStation` 取得已到站且仍受保护的 `ShortRangeCombat.pivot`；当长枪已有可用射位但距支点≥12格且不在掩体肩位时，`find` 强制选择支点后至少2格、位于支点后侧、仍能打到目标的真实掩体候选，并优先掩体分。
   - RELAY/RECONTACT 续租可跨普通射击/计划刷新重绑移动（不重算开局或延长110tick上限），持续推进时保持真实路径/屏线后的约束；`CoveringFire/WALKING_FIRE` 仍只在真实成功发射后记录，不伪造 FIRE。

## 验证与边界

- 新增 `R63CoherenceTest` 6项：r63 11格前墙靠扩展半径发现；驻守支援/无支援/伤员/受击/越墙时序；Gap 静默40tick与48tick目视过期且绝不用于瞄准；RELAY租约不刷新弹量期限；RECONTACT路线位于已占支点后并拒绝前侧暴露点；搜索首步只派发相邻干地格。
- 工作树真实运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，**170套件 / 1021项，0失败/错误/跳过**；JAR 1,015,223字节，SHA-256 `799950BD5236E69593A5108FA376291C00B78C9A8973098C32AA57ACFE2E4679`。
- 尚未实机验收。r64 重点观察：`SEARCH_DISPATCH/SEARCH_PROGRESS` 是否真实出现并有位置推进、`TEAM_RECOVERY NO_ACTIVE_FIRE` 与终局静默是否消失；红突击是否在中央墙外提前 `FORWARD_APPROACH/FORWARD_HOLD`、是否不再被 FLANK/MOVE 拉过墙；`SUPPORT_STATION_RUN mode=RELAY/RECONTACT` 是否有持续时长>handoff 2–3tick 的真实跟随、`pivot` 是否非空、长枪是否在支点后形成真实射界；并核对是否出现新僵局/过度驻守/站墙前暴露/假开火。
