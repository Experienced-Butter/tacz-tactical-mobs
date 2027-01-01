# 02｜开火时域与成员

2027-01-02 上海；`astra/fire-cadence-audit`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\fire-cadence-audit`，基线/当前 `140a2f9`。目标：七局同一分母和三局成员拆解；主要量化完成。

- 在本树运行 `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\fire-cadence-audit.ps1 summary`，exit 0，七局时差、双方人数/存活、成功发射数、开火与空白 tick 分割均自洽。`-Command './tools/fire-cadence-audit.ps1 group 79,80,81'`、`detail` 和 `members` 同参数 exit 0。对照组 `group 73,74,75,78` 输出截前八行时管道 exit 1，须无截断复跑。Python 不可用；本地默认/RemoteSigned 不能运行未签名脚本，以上只影响新进程，不写系统配置。
- r79/80/81 从首到末枪 1831/1338/2678 tick，成功且任意开火 tick 为 99/83/122，20 tick 完整滑窗覆盖 54.36/54.51/43.63%。最大空白 1890–2016、1297–1443、2230–2809。后者长 580 tick。r81 为 122 发、16 次 COUNTER_TRANSFER、39 COVERING_FIRE、27 TEAM_PHASE、0 CQB、9 死亡。三局 315 发全 SUCCESS，312 来自 M4A1；六名突击手全程零发，另三名霰弹手零发；ready 快照 1723/2000 true，直接超距 1802/2000。不能把超距与未稳定相加，不能把样本占比写成时长。
- 未提交稿：本交接、01、步骤日志、`tools/fire-cadence-audit.ps1`；仅离线分析，不触及生产/测试/资源/配置，无构建与实机。下一步先跑 `context 79,80,81` 核对空白段事件，再追源码。可直接接手，脚本读取 `docs/astra`，无额外依赖。
