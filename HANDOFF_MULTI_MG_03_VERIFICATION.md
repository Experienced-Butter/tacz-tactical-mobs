# 多机枪协同验证交接 · 2027-01-02 +08

## 代理与提交

- 前序 `astra-multi-mg` 30 步/1 turn 平台中断，留下 `b6b58a6`（compileJava 过）与草稿/测试未提交；全新 `astra-multi-mg-b` 34 完整步骤/1 turn 收口，提交合并实现+测试为 `8324965`（含 b6b58a6 内容并补强测试/协调器，14 项 `MachineGunCoordinatorTest`）。
- 主代理最终文档补交；主线 cherry-pick `8324965` → `7ae67a5`。

## 真实测试/构建

- `astra-multi-mg-b`：`gradlew.bat compileJava --offline --console=plain` exit 0；全量 `gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0；XML **189 套件 / 1183 项**，failures/errors/skipped=0（基线 188/1169 + 新增 1 套/14 项；旧断言未改）。
- 主代理把多 MG、多狙击、破局回退修复、编成全部合并到 `7ae67a5` 后独立强制 `test build --rerun-tasks`：exit 0，BUILD SUCCESSFUL，**191 套件 / 1204 项**，0 失败/错误/跳过；JAR 1,157,075 字节，SHA-256 `B0F5C1AEF2988C745CA580BDA2A07EA2396703069DB3BD78448986C8684D67DB`。
- 新增测试 `MachineGunCoordinatorTest` 14项：12 成员/伤亡 UUID 不塌缩；空闲/空匣同伴不能压制剩余枪；UUID 子扇区（2/3 枪、原包线内）；同 tick 同目标成功才让拍且有界等待；副目标压力作用域/过期；让拍可选换弹绝不阻止空匣；同伴永不回来时换弹让拍有绝对期限；破局 eligible mover 不算掩护/不挡伙伴开火；站点拒绝同格和双向窄线；不同楼层不冲突但斜线可能挡近枪；改选另一有掩体肩位但不造枪线/路径；三枪冲突槽位跨重试租约轮转；间歇冲突+不同 slot 轮转；缺席申请者不永久挡枪。

## 实机证据（主代理，最新合并构建）

- **r98** `docs/astra/visible-r98-multimg-fcaec8.log`：平原 `(0.5,72,-43.5)`，`arena start overwatch fire_support custom CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4`，红 `fcaec8`/蓝 `448bf4`，双方各 **2 MG**；自然结束 **RED_WIN 1616，红4/蓝0，红55发/蓝67发、红27中/蓝13中**；`FIRE=122`：4 名 MG 全部真实开火（蓝 `76a508` 32发、`75df21` 8发；红 `ac28aa` 2发、`9756a8` 1发）；`SUPPORT_STATION_RUN/END=15/15`；`STALEMATE_BREAKER=2/FORCED_ADVANCE=2`（双方各一名 CAPTAIN 真实前进）；无 `no_eligible/no_direction` 误刷，无破局器误触发；`RELOAD_START=0`（M249 弹容，本局未耗空/未触发战术换弹）故 `MG_RELOAD_COVER` 未在实机触发；`DEATH=10`。
- **r97** `docs/astra/visible-r97-12v12-endgame-stall-662ef7.log`（12v12 同 r93 编成；最新构建）：自然交战到 3v3 后进入**新残局类型**——红 3 人重伤/隐蔽、蓝 2 狙击+1 步枪失去目视方向；`STALEMATE_BREAKER=22`（`no_direction=8`、`no_eligible_gunner=12`、`started=2`）、`FORCED_ADVANCE=2`、`FIRE=86`、`DEATH=18`、`SNIPER_TURN=15/SNIPER_PERCH=11/REPOSITION=45/HOLD=185`、`FIELD_RELOAD_WALK=1`；主代理在相对 tick≈6925 `arena stop`（无 ARENA_RESULT），不计自然结束。该局不是多 MG 回归失败，但暴露“双方失联/仅剩伤员与狙击手时破局器无方向/无合格远程火力”的后续残局问题，已记录待后续任务。
- **r93**（基线对照）：`visible-r93-12v12-custom-97c8fe.log`：12v12 蓝双 MG 18+23发、红单 MG 11发，自然 RED_WIN 1724；说明多 MG 基本火力通道已经可用，联合测试/协调器后仍保持。

## 边界

实机只验证了多 MG 编成/同时真实射击/自然结束、无破局器误触发；`MG_RELOAD_COVER` 交错换弹、`PersonalThreat` 副目标分流、站点同格窄线拒选主要在离线可控场景测试，尚未在 r98 实机耗空/换弹循环中出现；r97 残局类型待后续专项。未 push、未部署。
