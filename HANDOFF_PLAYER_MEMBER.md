# HANDOFF_PLAYER_MEMBER

## 目标与验收
把测试服玩家作为成员纳入竞技场团队但不当 AI 指挥角色/容量成员；可被敌方索敌、被友军识别，参与真实伤害与实验统计，并能通过命令入队/离队。

## 已完成与真实验证
- 旧分支提交 `6ea8ac6` 干净移植到最新主线为 `a7b0b3d`，含 10 文件 451 行与 11 项 `ArenaPlayerMembershipTest`；无旧测试修改。
- 实现文件：`ArenaPlayers`、`ArenaDirector`、`CombatTarget`、`Encounter`、`FireControl`、`SquadCommands`、`SquadManager`、`SquadTactics`、`TacticalEvents`。
- 主线独立强制 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，**174套件/1057项，0失败/错误/跳过**；JAR 1,031,062字节，SHA-256 `E7FA1C5720489C256AB991EACF818DECF6CB2086743122B372B8C43DAB9C455F`。
- 实机尝试尚未成功：Dev 当前为创造模式且 x≈-18 在场地覆盖外，`arena join red` 按安全边界拒绝；不能宣称已实机通过。

## 下一步第一步
请把 `Dev` 切回生存/冒险并走进超平坦竞技场覆盖范围；主代理在开战后执行 `execute as Dev run tacztactical arena join red`，核对 `redPlayers=1`、敌方索敌/真实开火、友军不误伤、玩家造成的真实伤害、结算统计及死亡/离队清理。不要自动传送或修改用户模式；不得伪造索敌/FIRE。若实际加入后仍有问题，再针对真实现象开新任务。
