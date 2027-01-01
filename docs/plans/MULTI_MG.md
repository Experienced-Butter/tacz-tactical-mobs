# 多机枪协同（MACHINE_GUNNER ≥2）

## 证据基线
- r93（12v12 custom，红蓝各2 MG）：`visible-r93-12v12-custom-97c8fe.log`，蓝 MG 18+23发、红 MG 11发，自然 RED_WIN1724；已有同时开火，但无主动协调保证/无证据抢格或同时换弹。
- r92（蓝2 MG 7v7）：`visible-r92-custom-multi-e7e9d9.log`，`18af22` 15发、`99fb92` 2发早亡；幸存 MG 可继续。
- r98（2MG vs 2MG 7v7 平原）：`visible-r98-multimg-fcaec8.log`，自然 RED_WIN1616，红55发/蓝67发；四名 MG 全开火（蓝32/8，红2/1），`FIRE=122`、`SUPPORT_STATION_RUN/END=15/15`、`STALEMATE_BREAKER=2/FORCED_ADVANCE=2`（双方队长各前移），无 `no_eligible/no_direction` 误刷，无破局器误触发；本局未耗空，未触发 `RELOAD_START`。

## 行为（MachineGunCoordinator）
- 仅同队≥2名存活、非伤员 MG 时启用（`paired` 需要存在 `partner`）；按 UUID/实例，不把 MG 当单例；单/无 MG 走旧逻辑。
- **站点与扇区**：`SupportStation` 单移动租约不变；`Turns` FIFO 轮转竞争（跨 modulo slot/长租约，缺席不永久阻塞）；`spacing(goal,report,peers)` 拒绝同格(<1.5格)或双方夹在目标射线上（横向<0.9）的候选，允许不同楼层；优先另一有掩体的肩位；`sweep` 将原 ±1.4 压制带按 UUID 分成稳定子扇区，不超原包线。
- **压制/开火**：同 tick 同目标成功脉冲才让拍（每枪最多等8t），脉冲按 Encounter/成员/目标作用域并过期；`breaker` 选中移动者不算覆盖也不阻止伙伴正常开火；不新增开火权限/不伪造收据。
- **换弹覆盖**：`FireControl` 仅在“有弹可选战术换弹、自己仍有真实射界、无可压制伙伴且伙伴在换弹/服务”时暂缓并记 `MG_RELOAD_COVER`，有绝对期限；空匣/不可射/冷却始终走真实 FieldReload/换弹；绝不阻止空匣或真实压制。
- **副目标**：`PersonalThreat` 在合法候选中重用真实选择器分流非紧急个人副目标；无合适候选回退原逻辑；不改变共享目标/威胁安全门。
- **保留**：真实 LOS/3D 枪线/枪态/弹药/冷却/伤害、`minimumFire/floor`、移动配额、独存队长、独立狙击手、FieldsReload/破局/编成契约均不变；旧断言未改。

## 验证
- `MachineGunCoordinatorTest` 14项（UUID/伤亡、不能压制、子扇区、让拍有界、副目标作用域、可选换弹让拍不挡空匣、同伴不回来绝对期限、破局 mover、站点同格/窄线/不同楼层/另一肩位、三枪轮转、间歇冲突、缺席请求者）；旧 188/1169→分支 189/1183；主线合并后 191套件/1204项全绿。
- 未实机边界：MG_RELOAD_COVER/副目标切换/多枪站点挤占循环在 r98 没有触发（未耗空/无同格冲突），仅离线验证；r97 12v12 3v3 失联/仅伤员+狙击手的新残局已另记录，不属于多 MG 协调本身。
