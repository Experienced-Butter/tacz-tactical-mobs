# Astra Wave 11 输入：可见客户端肉眼确认的P2长局停摆（Round14新目标）

## 1. 可见复现

用户要求“开一个客户端加入服务器，肉眼观察”。实际以`mcstudio_game launch visible=true`启动真实NeoForge客户端，自动连接本地运行中的专服，玩家`Dev`创造旁观。客户端日志确认首局自然到12000 tick由蓝胜出；随后用RCON恢复端部墙→开新7人line_infantry镜像→清内部墙，红`7ddc26`蓝`9df134`。

为避免旁观位置距场五百多格，RCON将`Dev`传送到竞技场南上空`(8.5,96,126.5)`朝北俯视；未改规则/队伍/血量/弹药。用户观察后指出“客户端看到的一动不动”。只读核对：服务端tick前进、客户端CPU增长且窗口响应，**是战斗逻辑停摆，不是渲染冻结**。

原始日志：[visible-r14-stalled-7ddc26.log](../astra/visible-r14-stalled-7ddc26.log)。本局最后于2367tick由用户要求停局、未记ARENA_RESULT；这是人工终止的可见负样本，不冒充自然终局。

## 2. 可复核停摆数据

- 本局trace 3218行，ARENA_START后FIRE206、TEAM_SHOT129、DAMAGE74、DEATH6、TEAM_RECOVERY405。`OPEN_RELOAD_REQUEST=19`但`GRANT=0`；P3/P4正向事件0。
- 最后一次`FIRE result=SUCCESS`：tick462799，蓝`9df134` MG `425c08`，M249 `order=HOLD suppress=true movement=WALK commandLinked=false commandDistance=-1`，75发、目标43.77。最后一次DAMAGE tick462788，最后DEATH tick462703。以ARENA_START约462110推算，有效交火约前600–700tick，之后到2367tick已超过约1600tick没有成功FIRE/DAMAGE/阵亡，战斗中态与血量/命中数从约833tick至停局完全不变。
- 红`7ddc26`最后`TEAM_DECISION_TRACE`（tick464649）：`stage=DECIDE status=NO_ACTIVE_FIRE reason=NO_ACTIVE_FIRE attempts=411 issuer=649323 focus=ffd8c2 members=4 linked=4 readyCount=2 liveCount=2 activeFireCount=0 floor=1 preparing=0`。
- 红最后逐人readiness（日志可能保留阵亡/早期成员最后样本；仅按记录陈述）：
  - slot2 CAPTAIN：rounds26，fit=false，settled=false，canFire=true，ready=false，live=false，direct/area PASS；
  - slot0 RIFLEMAN：rounds18，fit=false，ready/live=false，direct/area PASS；
  - slot1 ASSAULTER：rounds17，fit=true，ready=true，live=true，但direct/area均OUTOFRANGE，hardCover=false，settled=false；
  - slot3 RIFLEMAN：rounds0，fit=false，canFire=false，ready/live=false；
  - slot4 SHOTGUNNER：rounds6，fit=true，ready/live=true，direct/area OUTOFRANGE，hardCover=false；
  - slot5 MACHINE_GUNNER：rounds38，fit=false，ready/live=false，direct/area PASS；
  - slot6 ASSAULTER：rounds30，fit=true，ready/live=true，direct/area OUTOFRANGE，hardCover=false。
- 红`TEAM_RECOVERY_MOVE_DENY=132`：`COMMAND_OR_DANGER=110`、`NO_COVER_CANDIDATE=22`。红`TEAM_RECOVERY_SCAN`最后多帧完全相同：`stage=NO_ADJACENT samples=4 origins=2 scans=2 dry=542 adjacent=0 grouped=0 preferred=0 preferredSkipped=0 assessed=0 unassessed=0 checkCuts=0 hideCuts=0 noFace=0 badSegment=0 reserved=0 hides=0 probes=0 pathChecks=0`。说明红恢复反复尝试，但在实验平坦/内部墙已清除场地中找不到任何相邻硬掩体候选；不是preferred优先级截断。
- 蓝`9df134`：tick462557 `CAPTAIN_DOWN member=214e06 alive=6`，同tick`SQUAD_COMMAND_DISBAND reason=captain_down`。最后trace `stage=GATE status=NOT_RUN reason=NO_COMMANDER members=4 linked=0 attempts=17`；此前仍在自主执行的蓝MG在462799打完最后成功FIRE后也停止，此后无有效输出。
- 最后readiness蓝MG `425c08`（slot3）：rounds65、fit=true、canFire=true、ready/live=true，但direct/area=ALLY（友军挡线），hardCover=false；其余蓝存活多人可战但OUTOFRANGE。无团队指挥情况下现有自主行为没有继续转化为移动/恢复/伤害。

## 3. 交给Astra的诊断目标

这是肉眼确认、日志完整可复现的真实P2问题，不再是后台稀有窗口。最后决策时`readyCount=2/liveCount=2`（逐人最后快照有3名fit=true、ready/live=true，各记录时点不同），但无人形成正式activeFire。需要Astra在现有安全约束内找确定性可改的断点，例如：为何红队多名可战者仍因同一计划中多人fit=false/姿态未稳而长期`NO_ACTIVE_FIRE`，现有恢复为何被`COMMAND_OR_DANGER`与`NO_ADJACENT`同时困住，是否可在无硬掩体平地安全地通过合法射击姿态/距离/队形/接替恢复有效火力；蓝失去指定队长后的自主行为为何只打一轮便停，是否存在合规的既有撤退/认输/自然终局路径能避免拖到12000tick；不得通过放宽真实LOS/射程/健康/掩体/最低火力或伪造状态来“让画面动起来”。

完整服务端/客户端已停止并清理，无Java残留。用户核心诉求：之后实机验收必须有可见客户端供肉眼观察，脚本只做辅助记录。
