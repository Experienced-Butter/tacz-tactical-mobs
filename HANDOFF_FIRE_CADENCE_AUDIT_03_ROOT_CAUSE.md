# 03｜源码与场上行为

2027-01-02 01:59 上海；`astra/fire-cadence-audit`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\fire-cadence-audit`，基线/当前 `140a2f9`。已完成主要根因定位；归档不能判定每一 tick 的首个拒因。

- `powershell.exe -NoProfile -ExecutionPolicy Bypass -Command './tools/fire-cadence-audit.ps1 context 79,80,81'` exit 0；三局最长空白分别对应换目标搜索、双短枪驻守+重获视线、无队长 1v1 同点重复驻守。对照组 `group 73,74,75,78` 完整消费输出 exit 0：758/9043，机枪手 321；5v5 315/6300，无机枪手。r81 L4007、4355、4381、4422、4450、4484、4515、4547、4554、4559、4561–65：红 0cc9b7 已 LAST_STAND，蓝 7f3442 六次相隔 96 tick 在原地恢复推进，末段 5 发余弹、射程 12、距离 30.89；红恢复开火时 aimTicks=597 非单纯等待 ADS。
- `runtime/ForwardHold.java:35–36,141–144,226,302–304`、`ShortRangeCombat.java:330,565–585` 指向驻守超时后重新获取近原点的路径；先查无进展循环，不放开射程。`TeamPhaseDirector.java:296–350` 表明 ready 不检查目标是否在射程内；`FireControl.java:198–257` 解释短枪距离；`WoundedCombat.java:205–271`、`WoundedReserve.java:11–27` 表明伤员压制有额外限额，不足以认定整段拒因。r79 L1433–1505 有拒绝后的双侧两步出击，不支持 CQB 导致三轮普遍静默。
- 本阶段只写交接和步骤日志；脚本及 01、02 未提交。一次自定义事件表达式经嵌套 shell 丢失引号，改默认过滤器已复核；无其他阻塞。未构建、未改代码、未实机。可直接接手，下一步优先汇总口径、分层反事实和可测建议，限制归因强度。
