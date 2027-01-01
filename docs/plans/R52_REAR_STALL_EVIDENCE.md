# r52干净场：红突击突破后，后方兵员不跟进并长期停滞

## 实机条件

- 主线 `0a76721` 最终整合构建（突击近敌优先、长枪站位边界、普通怪隔离/审计、独存/重伤等）。
- 超平坦干净场地与r50/r51相同：红身后z49、中央z78、蓝身后z107；部署红z51–55、蓝z101–105，未放污染横墙。
- r52 红 `a4e37e` 对蓝 `819ca8`，line_infantry 7v7；主代理自然观战，用户在线。原始trace：`docs/astra/visible-r52-rear-stall-a4e37e.log`（4617行）。最终因长期停滞以 `arena stop` 中止，未记录胜负。

## 用户观察

“红色突击手冲得很快很有效，但是后方的兵员没有跟进，而且光顾着躲掩体，这不合理。”

## 日志证据

- 红ASSAULTER `83ae48` 快速前冲，共17发成功FIRE，最后开火相对tick380（位置约11.50,56,72.27）。tick267已进入 `WOUNDED_NO_ROUTE` at (11.50,56,72.78)；后期生命4.05、余弹17、`fit=false  HEALTH`，无法继续独立推进。
- 红后方健康有弹三人停在出生/后方：
  - RIFLEMAN `d0e262`：READINESS约tick2168仍 `fit=true ready=true rounds=30`，位置约(-2.3,51.7)，`aim=false OUTOFRANGE`。
  - MACHINE_GUNNER `54654f`：READINESS `fit=true ready=true rounds=75`，tick282曾在(17.51,48.99)，之后长期无法前移；直到约tick2633才到(14.79,65.14)，2647才首次真实开火，d=44.46，最终约20发。
  - CAPTAIN `4cdfa0`：READINESS `fit=true ready=true rounds=30`；tick35 `CONTACT_RETREAT`，tick213/224有一次真实撤退后撤到z48附近。tick208起大量 `TEAM_RECOVERY reason=NO_ACTIVE_FIRE`，`TEAM_RECOVERY_MOVE_DENY` 中 `COMMAND_OR_DANGER` 102次。直到tick2532 `OPEN_LINE_ASSIGN goal=(14,56,64)`，tick2536到(12.50,56,62.28)进入OPEN_PRONE，但仍0发。
- 掩体/职责阻塞：三人长期 `TEAM_ASSIGN ... duty=OVERWATCH profile=STATIONARY feet=-`；`COVER_UNAVAILABLE`（很多 `reason=UNREACHABLE`）；`TEAM_HOLD_REVIEW reason=NO_QUALIFYING_LANE`；`TEAM_WATCH_BLOCKED reason=LIVE_FLOOR`。红CAPTAIN `COVER_UNAVAILABLE` 约29次，MG约27次；MG前出时早期 `LONG_GUN_HOLD stage=FOLLOW/RESURVEY buffer=30.00`（tick273/282）。
- 蓝最后存活RIFLEMAN `e72777`（4血）`WOUNDED_LAST_STAND` at tick712，位于(1.26,56,107.49)，最后成功开火tick752。自tick753后直到红MG约tick2647才再次出现实弹，中间约1894 tick无新增实弹；红健康长枪一直OUTOFRANGE，无法跟进到有效射程，战场形成“前方突击重伤停住、后方满弹躲掩体/等不可达站位”的死锁。

## 待Astra证实/修复的根因假设

最近的长枪防过伸边界可能把重伤/失能的前出突击从“友方屏障”中排除，使后方MG/队长失去前沿参照；同时固定30格敌情缓冲可能让后方无法跟进到有效射程。另有独立的Team Recovery/Overwatch STATIONARY cover UNREACHABLE/COMMAND_OR_DANGER路径可能没有及时回退到有界接替推进。专项 `astra-rear-followup` 负责从日志和代码证实并做最小安全修复；同时保留r51的低威胁长枪不得越线/贴近敌突击的约束，不能简单删除全部standoff或全局加速。
