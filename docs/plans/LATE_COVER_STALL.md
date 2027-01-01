# 同墙斜距漏检与有指挥 CQB 早退/停火修复

## r72 实机证据

`docs/astra/visible-r72-late-cover-stall-ffb2b9.log`：开局推进已生效（t1228已5v6、124发成功射击、COUNTER_TRANSFER30、FORWARD_HOLD116、TEAM_PHASE16），但t2203后停住：红5/蓝5、红70发/蓝54发。短枪在中央墙 x7..9,z78 两侧，红bf4fdb(8.60,76.59)/7c0c14(9.88,77.11)，蓝d6dff4(8.44,80.53)/6f1983(7.25,79.97)，最终斜距约3.64–3.94超过旧 `WALL_RANGE=3.5`。

`CQB_PLAN=9`：t1767双方仍能在3.44格识别 `OPPOSITE_WALL`，但3tick后 `CQB_END reason=separated`；t1775/1875连续计划/早退。长枪多在出生侧（红MG/队长z48，蓝队长z107，多人HEALTH/EMPTY/OUT_OF_COMMAND），多次 `NO_ACTIVE_FIRE activeFire=0`；后段 `TEAM_RECOVERY NO_ACTIVE_FIRE` 持续、`CQB_SORTIE=0` 到tick4479。

## 改法

- `SameCover`：`WALL_RANGE`粗筛扩到4.5格，但 `opposite` 新增 `nearFaces` 条件：必须真实硬格在两人之间且墙两侧各距近面<2格；单纯远斜线/无墙不算。`exit` 允许凹入起点多一步，仍逐步真实 `step`/不越未破墙。保留旧 `shared/evidence/pairEnd` 2格语义与旧测试。
- `CoverConflictDirector`：同墙 CQB 计划区分真正有支援的协调（`coordinatedWall`：CLOSE_FIRE 或带真实 activeFire 同扇区支援的 FLANK）与无支援计划；墙计划瞄准等待扩到24tick（真实回执仍3tick），不再3tick因旧2格 pairEnd 误判 separated。无支援/不协调时释放这些墙对给 `WallSortie` 本地受控出击，不再全队无限 NO_ACTIVE_FIRE；墙计划不再自动 REAR 后撤破坏接触，FLANK 等待真实同扇区成功支援；执行/维持检查换弹(hard)门、占位租约续期、健康/钉住/受伤门，转角只允许已分配 FLANK 且真实仍遮挡的完成；OUT_OF_COMMAND/无支援短枪可走个人 sortie，但退休/重伤/换弹/防御仍禁止。
- `TeamSnapshot.Contact`：oppositeWall 允许到4.5的距离门，旧2格 shared 证据不变。

## 验证与边界

- 新增 `LateCoverStallTest` 7项：r72四组斜距都要求真实中间硬墙（两方向）；旋转/近面（墙两格外不算共享）；凹入起点多一步绕墙仍逐步真卡；无合法首步/无墙不给exit；有真实枪线可等ADS但移动仍需新实弹支援；无支援时移交给原短枪而非发布恢复；OUT_OF_COMMAND不越过健康/换弹/撤退/防御。
- 工作树强制离线 `test build --rerun-tasks`：exit 0，**179套件/1098项，0失败/错误/跳过**；JAR 1,058,818字节，SHA-256 `AFCFDBE9AC59398287F4E5C79A60675B2BDC5C81F25C3BA60DF0CD0AC73A3435`。
- 尚未实机。下一局观察：同墙斜距3.6–3.9是否被识别；有统筹是否产生持续CQB_DISLODGE/CLOSE_FIRE/FLANK并在24tick内出现真实支援射击；无支援/OUT_OF_COMMAND是否出现CQB_SORTIE并真实获得LOS；是否仍有全体停火、是否出现新的乱冲/绕圈；自然结算与真实FIRE/ADS/HP变化需复核。

## r73 实机验证（fa1d24b 集成构建）

`docs/astra/visible-r73-late-cover-cqb-8898fb.log`：同条件标准7v7纯AI，自然结束 **BLUE_WIN 3520，红0/蓝2，红137发/蓝108发、红24中/蓝27中、换弹红2/蓝1，`RETREAT_TEAM=0`**，未再出现满血站桩或tick~2200后终局停火。`FIRE=245`：COUNTER_TRANSFER101、AIMED56、COVERING42、AREA_POINT9、DIRECTIONAL11、SUPPRESSIVE/aimed25、WALKING1；`wounded=true`成功弹0。`CQB_PLAN=1`（蓝 activeFire=2, contacts=1, OPPOSITE_WALL horizontal=4.41）→5tick后reassess→`CQB_REJECT planner_refused`→`CQB_SORTIE` 1步绕墙→2tick后handoff回近战；CQB_REJECT共2、CQB_SORTIE_END1、CQB_FLANK1。`TEAM_RECOVERY=441`、DENY150，无持续全队 NO_ACTIVE_FIRE 冻结；TEAM_PHASE19、FORWARD_HOLD37/APPROACH50/STRONGPOINT_WAIT161、SUPPORT_STATION_RUN16、COUNTER_TRANSFER101。证明本轮同墙斜距能触发CQB并持续到合理reassess/退权，不再3tick误判separated，且无统筹/无支援短枪可受控sortie；长期同墙对峙已解决，后续仍需多局观察CQB频次与玩家不参与下的稳定性。
