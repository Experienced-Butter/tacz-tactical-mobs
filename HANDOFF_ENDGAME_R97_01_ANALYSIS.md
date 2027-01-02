# R97 / 01 分析 · 2027-01-02 11:54 +08

分支 `astra/endgame-r97`，树 `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\endgame-r97`，交办基线/当前 `60147bd`。目标：修失联后搜索覆盖与无普通长枪的静止破局，不扩大射击权限。已独立复算 `docs/astra/visible-r97-12v12-endgame-stall-662ef7.log`（7419 行；PowerShell 按 event、squad、member 分组，扣除 DEATH，合并 FORCED_ADVANCE 的长 UUID）。此阶段无源码变更、未运行构建或游戏。

## 实际时间线（绝对 tick）

216321 部署，216351 开战，红 (-19.5,67,-18.5) 蓝 (27.5,67,-29.5)。FIRE 86＝红18（末 218106）+蓝68（末 220459；不是 66），DAMAGE 红末 220461、蓝末 218107。220461 红 88eb36 死亡，第18人死亡，3v3 延续至 223246（相对部署 6925；距最后伤害 2785t），无 ARENA_RESULT。SNIPER_TURN/PERCH/REPOSITION/HOLD 15/11/45/185，FIELD_RELOAD_WALK 1。

幸存者：HP/rounds 来自 TEAM_COMMAND_GAP 红 222708、蓝 222705；位置为最后 pos 样本，不是停止瞬间全员同步快照。武器取 FIRE，未记录不猜。

|队/槽/ID|角色/武器|HP/弹|最后位置 @tick|最后伤害/开火/后撤到位|
|---|---|---|---|---|
|红0 4e2123|CAPTAIN 未见枪ID|5.23/30|-25.30,67,1.46 @218530|218499/无/218530|
|红1 c21fb5|RIFLEMAN 未见枪ID|5/30|-26.71,67,-0.39 @217631|217605/无/217631|
|红9 b53ddf|SNIPER m700|5/2|-29.50,68,-3.45 @221785|217332/217299/217415|
|蓝3 49648a|RIFLEMAN m4a1|18/13|-13.17,68,-22.49 @223243|217478/220459/无|
|蓝8 48e051|SNIPER m700|24/5|12.02,69,-43.99 @223181|无/218756/无；末换位发起 220418|
|蓝9 18b4a8|SNIPER m700|24/2|24.46,68,-44.20 @223192|无/218344/无；末换位发起 218509|

红合计 15.23，均 WOUNDED_RETREAT→WOUNDED_REAR、critical；蓝合计 66，均非 critical，未见 WOUNDED。223246 红 FORCE_ASSESS ownPower=0.63 enemyPower=2.75 ratio=4.33 ownAlive=3 enemyAlive=3 critical=3 meanHealth=0.21 losses=9 decision=WITHDRAW_TEAM reason=all_disabled breach=false lostSpecialist=true enemyInitialSize=12 inflictedDamage=222.00；223242 真正 ORDER=HOLD reason=fragile_team，seenAt=222710，ticksSinceSeen=532。评估与实际命令不同。

## STALEMATE_BREAKER 全部 22 条：tick/attempt/target

- 218307/1 红队长 → 22.72,69.66,-40.79，218319 short_safe_endpoint 1.73；同 218307/1 蓝步枪手 → -17.70,68.66,-11.53，218342 arrived 5.89。
- **全是红队** no_direction，target=-：218998/2、219398/12、219798/22、220358/36、221581/24、222101/37、222621/50、223021/60。
- **全是红队** no_eligible_gunner：218733/1/-9.60,69.66,-22.62；218959/1/-9.60,68,-22.62；219119/5/-10.17,69.66,-22.91；219479/14/-9.69,69.66,-22.50；219999/27/-8.61,69.66,-24.50；220439/38/-1.50,68.66,-20.32；220662/1/-1.50,67,-20.32；221062/11/-7.59,68,-26.26；221462/21/-9.56,68,-23.31；221822/30/-9.88,69.66,-22.90；222262/41/-13.46,68.45,-16.50；222742/53/-9.66,69.66,-23.32。40t 重试、同理由 400t 节流，日志不等于每次尝试。

## 诊断与下一步

- 基线 StalemateBreaker:77–97,190–218 仅 80t 有目标报告或 280t lastSeen；连 target 与点一起丢失还会停钟。红枪有弹但 fit 与 GunnerBrain:41–51 的 wounded 优先级阻止强推，非已证实的枪锁错误。
- **蓝没停扫，也没触发尾段 breaker**。220747 TARGET=b53ddf，223230 NO_REPORT 仍有 focus；3v3 后蓝 SIGHT 6（末 222703），红 2；蓝 SEARCH_ADVANCE 23、SEARCH_PROGRESS 32、TERRAIN_RECOVER 25，223235 完整路径，223243 已移动 1.15m。GunnerBrain:187–269 的 80t 失联搜索仅走部署间 .35/.64/.90/.54，循环 12 腿，蓝实际目标 x 最小 -15.5，红后方 x -25…-30、z -3…+1 未覆盖。位移正常重置整队时钟。不能由此推断敌后每格安全可达。
- SniperPositioner:42–47,158–213 无有效报告就 changed、停步、不 choose，普通搜索前已返回；同伴巡逻使单纯延长 breaker 记忆仍无效。非地图、12人专属。拟改 GunnerBrain 普通搜索覆盖、StalemateBreaker 失联方向与独立狙击响应、SniperPositioner 小接口、新 helper 和新测试。保留 CheckedWalk、Front、伤员、枪态、LOS、普通候选优先。下一步先实现仅供移动的历史/部署方向；可由新代理直接接手，无其它草稿。
