# FIRE_CADENCE_AUDIT｜最终交接

2027-01-02 上海；`astra/fire-cadence-audit`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\fire-cadence-audit`，基线/撰写时 HEAD `140a2f9`。本轮只交离线研究，提交号见该分支 `git log -1`；无需应用生产补丁。

## 验收与产物

七局统一过滤、分母、成员、空窗、源码门控和建议见 `docs/plans/FIRE_CADENCE_AUDIT.md`，可执行分析工具 `tools/fire-cadence-audit.ps1`。同目录根的 01_DATA、02_METRICS、03_ROOT_CAUSE 交接和 STEPLOG 记录过程；仅此七项为交付范围。无另存草稿。无生产/测试/资源/配置改动，未启动游戏、未构建、未推送。

## 实际验证

在本树运行 `powershell.exe -NoProfile -ExecutionPolicy Bypass -Command './tools/fire-cadence-audit.ps1 group 79,80,81'`；`summary`（全七局）、`group 73,74,75,78`（完整消费）、`detail`、`members`、默认 `context`（后三局）均返回 0。此前环境与截断/引号问题见 02、03，已消除；额外 `stages` 按死亡逐段打印入口未单独执行。无 JAR 产出或实机通过声明。

## 结论与下一步

近期 315/6300，20 tick 窗首末枪覆盖 49.46%，按局 54.36/54.51/43.63%；七人队 758/9043，其中 321 发 MG，五人队无 MG。r81 L4355–4565：580 tick 无枪，蓝 7f3442 超距且连续六次 96 tick 同点恢复，红 0cc9b7 负伤。下一步第一件事：复现 `ForwardHold` 释放后同点重取，记录路径与射线首拒因；不普遍放宽安全门。未判定每 tick 唯一拒因，未验证改动收益。无阻塞，适合直接接手，报告给出命令、源码行号和测试反例。
