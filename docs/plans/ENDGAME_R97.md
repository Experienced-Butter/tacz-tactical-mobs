# R97 失联残局：移动线索与火控分离

## 现场纠偏

`docs/astra/visible-r97-12v12-endgame-stall-662ef7.log` 里拒绝全部来自红队。红 3 人均已伤退，蓝步枪手仍搜索，每次真位移都应重置队钟。问题是旧搜索路线不断穿过中场却没有深入红后翼，两个无报告的健康狙击手又只能等待。逐人、逐次记录见根目录 `HANDOFF_ENDGAME_R97_01_ANALYSIS.md`。

## 接口与优先级

1. `StalemateBreaker.update` 只在 arena fighting 且有效敌对编制仍在场时工作；不读取敌人实体、生命或实时位置。敌队消失、已撤离或清空则释放。队钟不再依赖 target 或报告，连续 200 个活跃无反应 tick 到期，射击、掉血、死亡或水平累计 0.25 格才作反应。失败 40t 后重试，同理由 400t 节流；有方向才导航。
2. `EndgameSearch.lead`：有效 REPORT（原 80t）→ RECENT（原 280t lastSeen）→ HISTORY/SECTOR（原 seenAt 起至 1200t，清焦不丢、重读不续）→ DEPLOYMENT（本局敌对部署 anchor）。无依据不前进。非 REPORT 距点不足 8 格时改搜 12 格外圈，按槽和进展变换扇区。只改变行走目的地，不写 sight、target、命中或开火许可。
3. `GunnerBrain.search` 仍用原 needsSearch、干地连通投影、屏线、CoverFront、TerrainWalker。入场并无受击/命中约 200t 且当前无报告时，六腿循环查线索、两侧部署后翼（纵深 10、侧偏 ±14）、线索周围和原巡逻线。不可达按旧腿超时/恢复处理。搜索腿日志 `SEARCH_ADVANCE source=...`。
4. 常规可用长枪首次优先、保留上次行者后的轮转；无普通候选或路径失败后的交替重试可由狙击手接手。普通 `available/execute` 依然排除狙击手。若同伴真移动将队钟归零，且处于上述冷场，个人连续 200 样本无反应的狙击手可另发 `ENDGAME_SCOUT`（失败 40t、启动后 200t 冷却）。两种模式共用每侧最多一条真实导航租约。
5. 多狙击集成点：`SniperPositioner.canScout` 仅作独立资格门；`tick` 在 FieldReload 后、正常择位前接 `breaker.offered/drive`，有清晰射线或压力立即让路。`surveyTeam` 通过 `breaker.scoutWalk` 感知同伴在途位置，保留 holdPosition、conflicts；不 consume 团队 MOVE、火力收据或 captain station。无弹/换弹/抽枪/枪锁、伤员及不健康者不出发，等正常服务后重评。狙击路线保留 8 格已知威胁间隔，当前报告落点至少离开 10 格。
6. `CheckedWalk.find/begin/valid` 保留真实可达、热区、占位、危险与对角检查，固定 Front、约 5 格实际到达判定不变。`STALEMATE_BREAKER` 或 `ENDGAME_SCOUT` 看 source/channel、`FORCED_ADVANCE` 看 achieved 和 reason；started 不是已到达。

## 集成复测

主代理在原平原 `(0.5,72,-43.5)` 以双方 CAPTAIN:1,SNIPER:2,MACHINE_GUNNER:2,ASSAULTER:3,RIFLEMAN:4，红 overwatch / 蓝 fire_support，核对 3v3 失联、仅狙击手、多枪轮转、全伤员保护。记录 200t 无反应后的真实前移、队友仍巡逻时独立前移、下一次 SIGHT 与合法 FIRE、最终 ARENA_RESULT。另核查遮挡/危险地形拒绝、回退振荡、无刷屏。无安全路径或双方全伤员不保证自然决胜，不以假射或强推伤员代替。
