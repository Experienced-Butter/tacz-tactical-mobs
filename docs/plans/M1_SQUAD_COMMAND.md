# M1：显式 SquadCommand 生命周期

分支 `feat/squad-command-open-reload`，基线 `3c6ae9a`。本里程碑是行为中性的指挥所有权整理，不包含开阔换弹或射击门槛改变。

## 实现

- 新增纯Java `core.team.SquadCommand`：拥有独立`commandId`、`squadId(captainId)`、`openedAt`、`disbandedAt`与原因；`activeFor(liveCaptain, now)`只在未解散、指定队长仍有效且时间不倒退时成立。`disband`不可逆、幂等，重复调用不覆盖第一次结束tick/原因。
- `Encounter`挂载transient `squadCommand`，不再只把指挥身份隐含在队长UUID上。`openSquadCommand`写`SQUAD_COMMAND_OPEN`，`disbandSquadCommand`写`SQUAD_COMMAND_DISBAND`后把引用清空，不在阵亡队长实体上保留任何指挥状态。
- `TeamPhaseDirector.update`每轮先按真实存活的已加载CAPTAIN成员对齐指挥对象：有效队长存在时确保对象存在；换队长产生新对象；无队长/不可用时原子解散。
- `TeamPhaseDirector.disbandCommand`先撤销其拥有的软硬团队状态：撤离侧探、结束恢复租约/准备令/understudy、释放正式阶段占用的掩体与移动、清空阶段/队伍枪线/回执表，并清除恢复重试与备位标记；随后移除指挥对象。TaCZ正在物理进行的个人换弹不被取消。
- `SquadManager.lost`在CAPTAIN死亡/丢失时立即调用原子解散；`SquadManager.retire`在遭遇离开管理器时也解散，重复调用幂等无日志。
- 既有legacy `Encounter.command`（CommandState）和单兵peek/个人cover仍保留原语义；非arena自然遭遇未在M1中切换到新团队阶段指挥。

## 验证口径

- `SquadCommandTest`：命名队长唯一权限、死亡立即失效、不可重启、重复解散保持首因/首tick、空/空白原因规范化、队伍隔离、非法时间和身份快速失败、开战同tick预部署失败合法。
- 全量旧回归必须原样通过，尤其Arena/FireControl/Exposure/Phase/Runtime测试。
- 真实专服标准遭遇：日志应出现每次TEAM_PHASE计划所属的SQUAD_COMMAND_OPEN，只有队长阵亡/遭遇结束时DISBAND；确认在队长存活期间原有交火、计划、恢复行为与基线一致。队长死亡后的该队不再出现新TEAM_PHASE/准备/侧探/恢复授权。
- 本里程碑不宣称解决长局静默或侧探实弹；它只保证后续OPEN_RELOAD有唯一、可撤销的团队授权宿主。

实现与真实结果见后续验证提交。
