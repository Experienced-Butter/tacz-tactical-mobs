# 测试对抗：野战小队约50格分离生成、相向搜索接敌、胜利保留3秒与聊天播报

仅改变 `/tacztactical arena start` 的受控怪物测试流程，自然巡逻遭遇、普通实战和既有玩家参战规则不被替换。

最终主代理运行 `gradlew.bat test build --rerun-tasks --offline --console=plain`：**exit 0，63套件439/439项通过**（上一提交60/436）。最终 JAR **461,275字节**，SHA-256 `68AC62BE6569FC2E265EE0D6A26394EFEC27CE839B367E36EDF9877E16D0CA64`。

## 1. 是野战小队之间的接敌，不是“基地攻防”

本轮没有生成建筑、指挥所、旗点、哨塔、占领区、复活点、补给点或任何基地实体。双方只是两支从不同起点进入野外的普通战术小队。

生成坐标在内部沿用既有 `Encounter.anchor` 数值字段，它只是该次编队的临时空间参照，原本用于站位/守备范围，本轮搜索也只把它当作“我方从哪出发、对方大致从哪个方向来”的方位提示。它没有耐久、不能被攻击/占领、不产生援军，也不参与复活。成员仍然只凭自己的真实 `Perception.visible` 目击获得具体目标坐标。

为免误解，本轮清理了面向玩家的术语：聊天、新trace字段和说明使用“生成/初始生成处/起始位置/生成处方向”，`ARENA_FIGHT` 新字段为 `redSpawn/blueSpawn`，不再叫基地或指挥所。竞技场双方不能部署时提示也改成“没有可供双方生成的安全地表位置”。

## 2. 将测试开场拉到50格目标

`BattlefieldPlanner.plan`保留旧默认14–30格/偏好20格；新增显式范围重载供受控测试调用。`TerrainSurvey.ARENA_RADIUS` 从36增至 **42格**（85×85调查快照，仍在调查器63格硬限制内），让两处起始编队有足够空间相隔约50格。

`ArenaDirector`的分级策略：

1. **首选目标50格**：允许范围 **48–54格**，评分偏好50.0。`TERRAIN_PLAN`标 `openingRange=target_48_54,preferredOpening=50.00`。
2. 如果附近没有满足的同高度/连通/自然掩体条件配对，回退上一阶段24–40偏好32，标 `fallback_24_40`。
3. 仍没有则回退原14–30，标 `fallback_14_30`；保证密林/受限地形仍可能开赛，但聊天总是显示实际距离，不冒充50。

实机定位：湖岸旧中心 `(16,74,48)` 向北多水，首选50范围没有合格配对，诚实回退并选中约33.1格；在已清叶、树桩仍然保留的南部林缘中心 **`(8,74,78)`** 执行 `execute positioned 8 74 78 run tacztactical arena start assault fire_support 4 7`，首选策略成功：

- `openingRange=target_48_54,preferredOpening=50.00`。
- 实际起始点间距离 **48.55格**（约49格；聊天`%.1f`显示48.5格）。
- 红队初始编队中心 `(18.5,63.0,86.5)`，蓝队 `(-22.5,62.0,60.5)`；两队各7人，相隔空地约48.55格。环境 `BROKEN`，自然树干/坡脊提供遮挡，不填平台。
- 两次在`(8,74,78)`启动均得到同一对起始区域和48.55格；目标并非硬性精确到小数点50.00，而是目标50、范围48–54。其它地形若没有合适宽阵地会按上述分级回退。

## 3. 相向搜索，真实目击才接敌

`ArenaDirector.tick`倒计时归零时把双方 `state`置为 `SEARCH`、`target=null`，不再调用会按名单发目标的 `CombatTarget.refresh`。部署知道“大致从哪个方向来”不是看见敌人。

- `GunnerBrain.needsSearch`因`e.target==null`启动 `search()`；每名成员从自己的起始编队位置 `e.anchor` 沿 `rival.anchor`方向，按槽位分扇区向对方起始处一带分段搜索前进（先35%间距、再64%、90%，之后换道）。搜索只用自身起始参照和敌方起始参照，不读取敌方实时位置。
- 只有成员自己的 `Perception.visible`真实LOS与侦察距离发现敌人，才 `observe`设具体目标、切接敌；随后才按已实现的真实枪械稳定时间、真实射界和可见目标火力优先开火。

最终50格实跑 [live-arena-opening-48.55-410.log](live-arena-opening-48.55-410.log)（红`a774dc` assault，蓝`897170` fire_support）：

| 事件 | tick | 观测 |
|---|---:|---|
| `TERRAIN_PLAN` | 697293 | 两起始区域相隔48.55格，目标50范围命中 |
| `ARENA_FIGHT` | 697323 | `approach=mutual_spawn_search separation=48.55 redSpawn=18.5,63,86.5 blueSpawn=-22.5,62,60.5` |
| 开场搜索 | 697323起 | 红RIFLEMAN首目标`(4.5,64,77.5)`、ASSAULTER`(5.5,64,74.5)`、CAPTAIN`(2.5,64,79.5)`，从红起始向东侧/蓝方向推进；蓝RIFLEMAN首目标`(-8.5,64,69.5)`、ASSAULTER`(-9.5,64,72.5)`、CAPTAIN`(-6.5,63,67.5)`，从蓝起始向西侧/红方向推进。开场共18条`SEARCH_ADVANCE`。 |
| `ARENA_CONTACT` | 697442 | 开场后 **119 tick≈5.95秒**首次接敌；此时`redSighted=false blueSighted=true`，只有蓝方先真实发现，证明没有双方原地共享精确坐标。随后红方也发现。 |
| `ARENA_RESULT` | 697733 | 战斗elapsed **410 tick**，RED_WIN，红5:蓝1，蓝方最终撤离；FIRE94条，真实枪弹/命中/死亡/换弹继续走既有逻辑。 |
| `ARENA_AFTERMATH` | 697733 | `cleanupAt=697793 lingerTicks=60` |
| `ARENA_STOP` | **697793** | 结果后恰好 **60 tick=3秒**才实际清理；`fighting=false` |

真实画面证据：

- [live-arena-50block-spawn-chat.png](live-arena-50block-spawn-chat.png)：最新最终构建在清叶林缘的生成阶段。红队7个红色霓虹轮廓在画面中上偏左的起始处，蓝队7个蓝色霓虹轮廓在画面右下远处；聊天写明红`(18.5,63,86.5)`、蓝`(-22.5,62,60.5)`、`两队相距48.5格`，以及中性提示“倒计时结束后，双方将从各自生成处朝对方生成处方向搜索接敌。”顶部残留上一条是上一场自动清理提示，正好也是延时清理证据。
- [live-arena-50block-search.png](live-arena-50block-search.png)：同一48.55格开场推进中段。红队向中间移动，蓝队仍从远侧沿蓝色真实路径线向红方方向搜索，中间隔着大片自然地形；是实际相距约50格的两处起始编队，不是两支沿同一掩体绕圈。

## 4. 胜利后保留战场3秒再清理

`ArenaRules.RESULT_LINGER_TICKS=20×3=60`。`evaluate`判出终局后不再立即`stop`：

- 结果tick立即写`ARENA_RESULT`、聊播胜利、保存`lastResult/decidedOutcome`；`fighting=false`、`cleanupAt=now+60`并写`ARENA_AFTERMATH`。
- `SquadManager`见arena非fighting即调用`GunnerBrain.halt`冻结幸存者，停止导航/瞄准/开火；伤害入口对已结束战局关闭，已经飞行的弹丸不能再改变结果。展示期间`arena status`返回`arena=aftermath winner=... cleanupIn=<剩余tick>`与结果快照；仍算active不允许开下一场，但手动`arena stop`仍可立即清理。
- 到达`cleanupAt`先聊播清理完成，再调用原`stop`退役存活成员、清理竞技场令弹丸、注销区块票据并写`ARENA_STOP`。已阵亡者仍按原版死亡tick正常消失；3秒保留的是终局时仍存活、原本会被`stop`立即清除的成员与现场。
- 上述50格实跑的结果与STOP tick差严格 **697793−697733=60**。前一轮同代码逻辑的蓝胜场中 `arena status`实测为 `arena=aftermath winner=BLUE_WIN cleanupIn=49 ... redAlive=0 blueAlive=3 blueHealth=28.50`，结果已判但三名蓝方实体仍保留；等待后重启查询才idle。服务器tick时限在20TPS名义下3秒，卡服时墙钟可略长。

## 5. 聊天栏自动播报控制过程

`ArenaDirector.chat`用`sendSystemMessage`向当前overworld玩家发送统一金色`[测试对抗]`前缀；队伍提示按红/蓝着色。实际客户端截图 [live-arena-50block-spawn-chat.png](live-arena-50block-spawn-chat.png) 验证：

1. `红队 assault（7人）已生成于 (18.5, 63.0, 86.5)。`
2. `蓝队 fire_support（7人）已生成于 (-22.5, 62.0, 60.5)；两队相距 48.5 格。`
3. `倒计时结束后，双方将从各自生成处朝对方生成处方向搜索接敌。`
4. 开局：`倒计时结束，双方开始向对方生成处搜索，首次真实目击前不锁定目标。`
5. 首接敌：例如`蓝队已发现红队（第119 tick；当前红7人、蓝7人）`；双方均已发现时说明双方，只播一次。
6. 胜利即时：`红队胜利！用时410 tick（20.5秒），存活红5:蓝1。实体保留3秒供观察后清理。`或蓝胜/平局，颜色随结果。
7. 真正清理时：`战后展示3秒结束，双方14名成员实体及弹丸已清理。可用 /tacztactical arena start 再次测试。`

聊天只说明实际生成、搜索、接触、结算与清理，不称为基地/指挥所，也不发玩家身份。RCON/控制台仍收到原命令回应；聊天面向在线玩家。

## 6. 测试与限制

- 新增 `ArenaAftermathTest`（60 tick/3秒）、`ArenaOpeningSeparationTest`（默认旧策略保持、显式范围校验）、`ArenaFiftyBlockOpeningTest`（目标50范围含48–54、偏好50.0、调查半径足够）；最终63套件439项全通过，旧默认计划测试继续通过。
- 首轮24–40/半径36的截图和记录已被本轮最终50目标版本替代；最终构建使用半径42、优先48–54。半径扩容增加一次性地形采样面积（85²），不改变离线TerrainRouter语义。
- 50是目标、48–54是首选允许范围；在`(8,74,78)`实测命中48.55格。其它位置若附近无合适宽阵地会有标注的两级回退，不保证每次都50；聊天/trace可核对实际值。
- 该流程仅控制测试竞技场。真实接敌仍需真实LOS，开阔极佳地形可能比48.55更早看见，但不会由名单/聊天坐标直接发目标；玩家主动参战免计时和10分钟纯怪物上限不变。3秒后清理的是arena运行时成员/弹丸，不改写存档中其它普通小队或世界方块。
