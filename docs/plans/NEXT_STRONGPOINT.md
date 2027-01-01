# 突击推进下一处可靠掩体据点（拒绝空地中心）

## r65 证据

原始日志：`docs/astra/visible-r65-forward-pivot-d12fb1.log`。干净红石超平坦 `line_infantry` 7v7，中央短墙仅有 x7..9,z78 三格宽。

- 红 ASSAULTER `911bf6`：t284 `TERRAIN_PATH from=(14.67,67.53) goal=(17.50,79.50)`，t297 `from=(15.20,70.47) goal=(18.50,82.50)`，沿中央墙右侧 x15–18 空地/flank绕行，没有选真实墙侧肩，t309死于(16.30,73.50)。红170cc0死(15.98,73.10)、41a96d死(17.54,74.18)，都偏向墙右侧空地冲锋。
- 蓝霰弹 `523fb6`：t406 approach→t503 hold pivot(8.50,80.73)→t579 release→t606 re-approach→t682 release→t702 approach(10.83,79.28)→t712 hold pivot(10.30,79.29)→t788 release→t796 `TERRAIN_PATH from=(9.64,79.47) goal=(12.50,67.50) issuedOrder=OVERWATCH`，t1000死于(12.50,69.62)（释放后向空地/越墙方向RUN）。
- 根因：`ShortRangeCombat.advance` 用敌方向 minus band.ideal 的 `waypoint`（约前推12格的空地）作目标；`GunnerBrain.position` ASSAULTER/SHOTGUNTER 用敌投影加 spacing/flank 的空地目标；`ForwardHold` 只在距锚前推≥8格、超射程、有危险时且12格内发现墙才拦截，红方 x17 路径绕开墙/释放窗口后直接 RUN 向空地。

## 实现

- `CoverSide.nextStrongpoint`：在新的探索半径内（`ForwardHold.BOUND_RADIUS=28`）查找前方真实硬墙及一步侧肩，轴宽扩至±10以发现偏轴墙；要求敌人和队员分处墙面两侧、队员确实向墙/敌人靠近且缩短敌距、终点位于墙后/侧肩受保护面（保护半径仍用6格，不放大虚假掩体）、可走、干地/可达/占用/碰撞/射界验证。保留原 `foothold` 局部语义。
- `ForwardHold.begin/gait`：仅已授权推进可用；选择下一处据点并建立独立 advancing 租约，28格上限、19格左右待机预算；离站3格内 WALK，其余 RUN。到站后沿用上一阶段 `update` 状态机、实际脚位 `pivot` 发布、风险驻留与有限刹车；新目标/几何失效/路线拒绝/释放时停步刹车，不是回退空地目标。
- `ShortRangeCombat`：独立 ADVANCE 与队伍 `orderedAdvance` 均走 `startBound`；无可靠据点记 `STRONGPOINT_WAIT` 并停止/让出 mover lease，不再以敌投影或搜索空地出发；非竞技场使用真实干脚位和原版精确完整路径，不接受部分路径或14格截断；路径逐节点检查仍在支点后侧且可走；执行末段按 gait 切换，RUN 期间不伪装射击。
- `GunnerBrain.position`：ASSAULTER/SHOTGUNNER 的推进由 `orderedAdvance` 接管；无 advancePermit 时停在有保护肩位，不再自行往空地/敌投影 side-step；无墙时让出名额而非全队永久停火。队伍已预留的 MOVE hide 路径仍由 TeamPhaseDirector 原逻辑处理。

## 验证与边界

- 新增 `R65NextStrongpointTest` 8项：红911bf6在 x14–18 偏轴路径只选中央墙受保护侧肩(9.5,77.5)而不选(17.5,79.5)/(18.5,82.5)空地；后方出发→奔跑→末段WALK→到站发布pivot；蓝523fb6释放后无下一墙不得选(12.5,67.5)空地、有下一墙(67)则选(9.5,68.5)；侧肩需要真实墙+可走内缩格+可用射界；无墙/暴露侧/超半径/刹车带/无视觉/不可达/被占/非可走负例；有近墙时不能跳过近墙选远墙。
- 隔离工作树真实运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，**172套件/1038项，0失败/错误/跳过**；JAR 1,020,161字节，SHA-256 `55259CCF7F4AC183A3019AC0BD87871C84C3C1AABE7D7B1B5FA3D1F38E3E35ED`。
- 尚未实机。r66重点观察：红突击是否转向中央墙侧肩而不是 x17–18 空地；`STRONGPOINT_WAIT` 是否表示无处可去而非全局停火；蓝523fb6释放后是否有下一可保护据点才RUN、不再奔向(12.5,67.5)；旧 `FORWARD_HOLD/pivot` 与 `RELAY` 是否保持；不得出现全队呆站、无视觉假走位或假 FIRE。
