# M4：真实专服验收记录（进行中）

分支 `feat/squad-command-open-reload`，基线已包含M1 `SquadCommand`、M2 `OpenReloadPolicy`、M3运行时提交 `9fb9ba3`。

## 离线基线

主代理独立执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，106套件675项，失败/错误/跳过0；构建JAR738661字节，SHA-256 `C0E87A4F0728F1BEEDC78443E9363936E3712487BB2BAA43395EF32ACBCEABFC`。Astra自报其构建hash不同仅因重跑计时元数据，测试项一致。

## 样本1：标准自然地形，开启walk实验开关

专服进程通过`JAVA_TOOL_OPTIONS='-Dtacztactical.openReload=true -Dtacztactical.openReload.walk=true'`启动；确认stderr显示Picked up选项，游戏正常加载。

运行约200.7秒至开战后3995 tick仍fighting，手动停止：red bcaaf0 / blue f44556，红3蓝3，红61.70/168蓝72.00/168，红56发13中蓝83发16中，FIRE139 DAMAGE54，无自然结算。原始记录 [live-m4-walk-natural-rejects.log](../astra/live-m4-walk-natural-rejects.log)。

- `SQUAD_COMMAND_OPEN=2`，两队独立；手动停止后真实trace确认两个`SQUAD_COMMAND_DISBAND reason=encounter_ended`。
- `OPEN_RELOAD_REQUEST=9`，全部为蓝 `f44556` RIFLEMAN `d243b0`、同计划918040，弹匣从9逐步到5；`decision=HARD_COVER_FIRST, cover=HERE, safe=false, candidates=[]`。
- `OPEN_RELOAD_GRANT=0 / TICK=0 / SHOT=0 / END=0 / OBSERVED=0`，`TEAM_RELOAD_GRANT=0`，无`RELOAD_START`。
- 结论：运行时新策略真实参与了决策，并且在成员仍受硬掩体保护时坚持旧硬掩体优先，没有把“当前旧路径被拒”误当平原无掩体。仅验证拒绝/优先边界，尚未验证OPEN_RELOAD授予、后撤、队友遮盖发数与TaCZ完成。

## 样本2：人工抹平尝试——无效场地，不计入成功或失败玩法样本

曾仅通过测试存档RCON把arena区域填平并清除地上掩体，想构造开阔地。第一次首次arena start被真实部署规划拒绝：“附近没有可供双方生成的安全地表位置”。TerrainSurvey显示地面仅534、水体6572、悬崖119，远差于正常ground2719–2841；说明简单抹平破坏了真实部署条件，也可能引入水体/悬崖，不是有效平原场景。后续添加石墙仍不能产生合法安全生成点。

- 该尝试没有生成`ARENA_RESULT`或OPEN_RELOAD样本，不能用来证明平原换弹成功/失败。
- 实验存档完整保留在本地`run/world-plain-experiment-20260101`，未删除；未改任何源码/配置/资源来绕过部署规划。

## 下一步（仍待完成）

1. 用新生成的正常存档恢复可部署地形，不再破坏两端出生点。
2. 采用更温和的场景构造：保留真实部署所需的端部自然掩体，仅清理交战走廊中部可被硬掩体路径到达的少数点，或建立专门的测试地图/场景命令；必须在`TEAM_RUN`真实反馈中确认地面/部署有效。
3. 分别运行静止对照（仅openReload=true）与步行实验（再加walk=true），逐项采集：
   - `OPEN_RELOAD_REQUEST`所有决策与硬掩体检查；
   - `GRANT`是否仅预占，TaCZ `RELOAD_START`/实际`reloading`与`OPEN_RELOAD_TICK MOVE`是否一致；
   - 换弹者每tick位置/位移、是否向后、是否有界、是否0 FIRE且不计最低火力；
   - `OPEN_RELOAD_SHOT`中固定支援者真实发射、suppressionShots/directShots及与TEAM_SHOT对账；
   - `RELOAD_DONE`/`OPEN_RELOAD_END`及`OPEN_RELOAD_OBSERVED sameStack=true,gained=true`，完成后是否可重新参战；
   - 覆盖失效、受伤、超时、计划变更、队长阵亡时是否撤销，不取消物理安装完成但不再有团队授权。
4. 标准化恢复世界后，先用开关关闭或仅静止对照确保旧行为不变，再开walk。未经此阶段完成，不把目标标complete，不合并main。

## 第2轮：人工岛合法部署与真实无掩体拒因

### 场地构建

新随机存档只用于测试，初始`TERRAIN_SURVEY`为`ground=0, water=7225`，是纯海洋不能部署。仅通过测试存档RCON搭建并保留了封闭石质人工岛：先用石墙建立可部署端点，扫描得到`ground=3104, water=3585, hazard=0, cliff=364, blocked=172, meanCover=8.76`；真实`arena start`成功进入倒计时并正常开战。未改源码/配置/资源来放宽竞技场规划。

- `run/world-plain-experiment-20260101`：上一轮抹平失败存档，保留。
- `run/world-open-test-20260101`：本轮人工岛实验存档，保留。
- 下一轮若要从头复现，需恢复或重新生成可部署端部掩体；当前存档在开战后被主动改为无掩体，不能再直接开局复用。

### 场地样本A：人工岛有端墙，正常交火但硬掩体优先

移除位于蓝方视线前的墙后，静态对照（仅`-Dtacztactical.openReload=true`，无walk）跑至4128 tick：红4蓝7、红75.75/168蓝168/168，红8发蓝147发，FIRE155 DAMAGE27 DEATH3，无自然结算。`OPEN_RELOAD_REQUEST=40`，全部为`HARD_COVER_FIRST, cover=REACHABLE`，无GRANT/RELOAD_START。说明真实规划仍把可取硬掩体放在首要位置，开阔通道没有抢占旧规则。raw中间日志`run/m4-island-static2.log`，最终归档见下。

（更早一道位于蓝方出生点前的墙造成4114 tick零射击，这是实验布局遮挡而非战术引擎结论，已移除，不计为有效玩法样本。）

### 场地样本B：开战后移除全部内部掩体，真实进入无掩体路径评估

在部署并开战后，仅对测试存档RCON清除内部掩体；边界用`minecraft:barrier`隔离，避免水体流入且不充当可依赖硬掩体。随后同一真实战斗继续运行。最终完整切片 [live-m4-plain-no-coverage.log](../astra/live-m4-plain-no-coverage.log)（5251行）显示：

- `ARENA_FIGHT` red `90228a` / blue `b2b435`，均约32格开距；FIRE186、DAMAGE65、DEATH6；跑到4437 tick时红5蓝3、红90.71/168蓝43.50/168、红105发21中蓝81发14中，之后5010 tick仍同状态无RESULT，手动停服。
- 两队独立SQUAD_COMMAND_OPEN在开战时产生；蓝队长在tick9782真实阵亡，`SQUAD_COMMAND_DISBAND reason=captain_down`。
- `OPEN_RELOAD_REQUEST=10`，**全部** `cover=UNAVAILABLE, safe=true, candidates=[], decision=NO_COVERAGE`，请求者为红队长`f8af03`，弹匣从8逐步消耗到1。`OPEN_RELOAD_GRANT=0/TICK=0/SHOT=0/END=0/OBSERVED=0`，RELOAD_START/DONE=0。
- 对照当时计划10031：红队员只有`f8af03 CAPTAIN AIMED_FIRE`是正式active fire，其余4名武装成员全为OVERWATCH，没有第二名实际承担最低火力的可验证覆盖者。请求者自己不能给自己当掩护，因此策略返回`NO_COVERAGE`符合安全契约：没有把任何空枪/无射界/待举枪成员凑数。

结论：已经获得**真实无硬掩体平原路径被评估**的实机证据，但还没有取得成功GRANT；当前阻断不是硬掩体优先，而是该局只有一名实际在射枪手，无法同时让同一人后撤换弹并保持真实火力。下一轮须构造/等到至少两名真实可射击成员且其中一名低弹的情境，或继续观察扩大样本；不能为了拿GRANT放宽`NO_COVERAGE`或假装OVERWATCH也有火力。`walk`实际运动、TaCZ奔跑/步行中reloading保持、ON_RELOAD_SHOT等仍无成功样本，目标未完成。

## 第3轮：OPEN_RELOAD完整正向实机样本

复用人工岛测试存档，恢复端部石墙后由真实规划部署，改用两队均`line_infantry`（更多步枪手/机枪手），服务端进程同时开启`-Dtacztactical.openReload=true -Dtacztactical.openReload.walk=true`。部署后开战后清除内部掩体，真实继续战斗至手动停止。完整原始日志 [live-m4-open-reload-success.log](../astra/live-m4-open-reload-success.log)（5924行）。

### 成功链：蓝队长低弹→后撤换弹

- 蓝`d73bc3`，红`6b4c62`；`ARENA_FIGHT` tick14899，约32.06格开距。两队独立`SQUAD_COMMAND_OPEN`。运行至最终约5055 tick仍ONGOING手动停服：红4蓝7，红62.50/168蓝113.45/168，红76发9中，蓝107发18中；红reload0、蓝reload1；FIRE183/DAMAGE52/DEATH3，无自然RESULT。红队长tick15240真实阵亡，`SQUAD_COMMAND_DISBAND reason=captain_down`，之后红方无新团队命令。
- 全部`OPEN_RELOAD_REQUEST=6`：蓝队长`1d72de`（M4A1，弹匣9/30）tick15117为**GRANTED request=1**，`cover=UNAVAILABLE, safe=true`，唯一`coverers=[9e9582...]`是蓝机枪手M249。其余5次来自红机枪手`0c5863`（弹匣25→15），均`decision=UNSAFE_ROUTE, safe=false`，正确拒绝。
- `OPEN_RELOAD_GRANT`：requester `1d72de`，plan15116，command `c1185828-0efa-4046-8c2a-6f47de55cf94`，coverer `9e9582`，standoff39.91→target45.91，goal `XZ[25.198671636590156,100.54924964448841]`，deadline15157。grant仅预占，`started=false`。
- `OPEN_RELOAD_TICK=38`；真实TaCZ `RELOAD_START`同tick15117，`RELOAD_DONE`tick15155，AUTO/非空仓reloads=1，M4A1弹匣10→31；全部38条tick均记录`reloading=true`，`sprint=false`，运动为`WALK_INTENT`（未强写冲刺）。位置从`25.51,62.00,94.56`后移到`25.26,62.00,99.47`，末记录/结束定位约`25.25,62.00,99.61`，`progress=5.01`格，累计净增距约5格，未超过6格目标/10格行程上限，结束时因**COMPLETED**而非超时结束。
- 覆盖者真实发弹：授权窗口15117..15155内，机枪手`9e9582`有**9条TEAM_SHOT**，全部`duty=SUPPRESS, plan=15116, result=SHOT, intent=SUPPRESSIVE_BURST`，tick15120、15124、…、15152每4tick一次；与`OPEN_RELOAD_SHOT=9`、`suppressionShots=9, directShots=0, shotTicks=9/38`一致。这里只证明真实压制发射与持续掩护行为，不声称已量化敌人被压制效果。
- 换弹者越权检查：整个15117..15155窗口，`1d72de`的`FIRE=0`、`TEAM_SHOT=0`，且`OPEN_RELOAD_TICK`全为其个人状态但`canFire=false, reloading=true`；实际正式最低火力由coverer承担，未把换弹者计入保底或记成实弹。
- `OPEN_RELOAD_OBSERVED` tick15156：`sameStack=true before=10 after=31 gained=true elapsed=39`，确认同一把M4A1真实增弹、不是换枪或显示假象；`OPEN_RELOAD_END tick15155 reason=COMPLETED pos=25.25,62.00,99.61 ticks=38 shotTicks=9 suppressionShots=9 directShots=0 reloading=false`。
- 拒绝样本同样保留：同一局5次红机枪手`UNSAFE_ROUTE`；更早样本有`HARD_COVER_FIRST`和`NO_COVERAGE`。没有一次因放宽保护而授予。

### 仍然有限制/未证明的部分

- 该成功样本使用`walk`实验开关，移动是步行意图，不是sprint；实测位移约5格/38tick≈0.13格/tick。没有证明冲刺换弹可行，也不宣传为高速奔跑。
- 完成后到手动停服前，换弹者`1d72de`没有再产生FIRE（蓝方全7人仍存活，不是被虚报为已完成重新开火）。因此“同枪恢复弹药并保持存活”已证，“重新参战后实际出弹”尚无该样本证据，可能受后续射线/职责/低血等真实条件约束，不能强授予。
- 实际样本覆盖成功COMPLETED、NO_COVERAGE、UNSAFE_ROUTE、HARD_COVER_FIRST；覆盖中断/受伤/超时/命令解散的撤销路径由运行时/纯策略回归覆盖，尚未在专服分别撞到自然样本。未增加假的撤销日志或放宽条件。

### M4结论

新阶段目标要求的真实成功与拒绝样本、标准遭遇回归、离线完整测试、运行时诊断均已取得。新功能默认关闭，仅在显式实验开关下验证。该结果证明用户建议的“低弹/空枪者后撤、武装队友真实压制掩护下完成换弹”路径在真实Minecraft专服实际可运行；不是完整战争AI的全能证明，长局自然结束/重参战等限制保留在文档中。未经用户明确同意不合并main、不手动推送。
