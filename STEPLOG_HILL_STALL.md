# HILL_STALL 步骤记录（2027-01-02 +08）
1. read AGENTS / ASTRA_HANDOFF_PROTOCOL → 确认隔离、交接、仅离线测试；待核基线。
2. git status --porcelain=v2 -b → astra/hill-stall 24bac6f 干净；待复核归档。
3. read r83 L1–6 → 10817 基准，蓝角色与转述不同；待聚合。
4. Python/Node 未安装，改用 PowerShell 单遍按 event 和相对 tick 分组成功 → 93 FIRE 最后 +1133；待分队归因。
5. PowerShell 按 member、squad 和 t>1135 分组 → 蓝 64 次整队拒绝，红 98 次零候选；待查 gate。
6. grep 拒因、read TeamPhaseDirector 752–905、1370–1474 → 整队成员一致性与平路硬掩体，不放宽；待找替代链。
7. read SupportStation 与 LongGunStandoff → 跟进受前排投影和终点高差限制；待核前排卡点。
8. read ShortRangeCombat、ForwardHold、CoverSide → 固定出发 y 搜墙，没选中就不走；待核地图。
9. read CoverField 25–194、ShortRangeCombat 406–440 → 地图可达和实时站位可复用；分析见 01，下一步补跨高度受保护落点。
10. grep 核对 Field / Contact / localRecovery 接口；apply_patch 补前排沿实高干路找遮身落点，仍由 toPost 执行；未编译，下一步长枪。

## B · 2027-01-02 +08，astra/hill-stall-b，基线 68cfb48
B01. 核对 AGENTS 约束。
B02. 核对 ASTRA_HANDOFF_PROTOCOL 交接字段。
B03. 确定隔离编译、实现、测试与提交验收项。
B04. git status -sb 确认分支与原草稿范围。
B05. gradlew.bat compileJava --offline --console=plain 成功，51s，弃用警告。
B06. 接续 A 的十条步骤记录。
B07. 复核 01 的取证口径、相对时间与否定推论。
B08. 复核 02 前排范围，原分支与 B 分支不同。
B09. 抽查 r83 L5065–5073，目视新鲜、机枪 50 发、无射程、零候选、双方等待。
B10. 核对 git diff 中 claim、同层优先及实高筛选。
B11. 复核 HillBound 预算：应在路径回调前排除射程和射界不符。
B12. 核对 SupportStation Gap、Contact、候选及租约。
B13. 核对 Survey 安全、指挥、路径、占位、移动入口与复查。
B14. 核对 LongGunStandoff 前沿以健康队员实际位置为准。
B15. 核对 CoverSide 局部腹部射线与同层强点。
B16. 定位短枪 owner、toPost、safePath 与授权门。
B17. 核对 ForwardHold 开局步态及 leaseUntil/approachUntil。
B18. 定位 TeamPhaseDirector fit、localRecovery、station.run。
B19. 核对 regroup 的 80 tick 拒绝窗口及空闲条件。
B20. 核对 toPost 经 terrain.toStation 拿路并逐节点复核。
B21. 确认 CoverTactics.Field 可用体素场做行为测试。
B22. 确认 MAX_PATHS=3、TIMEOUT=110。
B23. 接入长枪 fallback、原路径预算和续约复核；前排新增指挥、健康同伴和 ready 检查。
B24. 标记实现完成，进入全量验证。
B25. 新增七项 HillBoundTest 行为与负例测试，旧断言未改，保存测试里程碑。
B26. 独占全量 test build --offline --console=plain --rerun-tasks，exit 0，93 秒。
B27. XML 汇总 181/1117，错误/失败/跳过 0，JAR 1074457 字节并核对 SHA-256。
B28. 核对安全边界与测试范围，写入 03、计划和最终交接；未实机，待本分支提交。
