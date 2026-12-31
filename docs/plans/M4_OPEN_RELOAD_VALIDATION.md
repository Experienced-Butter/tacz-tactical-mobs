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
