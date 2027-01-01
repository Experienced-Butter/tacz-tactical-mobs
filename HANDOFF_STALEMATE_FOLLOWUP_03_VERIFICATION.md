# r91｜离线验证

2027-01-02（UTC+8） · `.astra-worktrees/stalemate-followup-b` · `astra/stalemate-followup-b` · 基线 `4fdbea5` → 源码和测试 `c6872ba`。目标：在隔离工作树验证普通掩体防回退、长枪轮换和安全边界。离线通过，未启动游戏。

## 实际执行

```powershell
.\gradlew.bat compileJava --offline --console=plain
.\gradlew.bat test --offline --console=plain --tests '*StalemateFollowupTest' --tests '*StalemateBreakerTest' --tests '*SniperPositionerTest' --tests '*SniperReadinessTest' --tests '*TeamPhaseRuntimeTest'
.\gradlew.bat test build --offline --console=plain --rerun-tasks
```

1. 草稿编译 exit 0，57 秒。首次定向 exit 0，57 秒；五份 XML 分别 9、9、5、3、9 项，共 35 项，失败、错误、跳过均 0。
2. 审查发现换弹或威胁期间不一定会选普通掩体。将 `expireFront` 同时接入每 tick 采样和候选检查，增补无候选时经历换弹或威胁后不能重新启用旧限制、仅缺方向不误删的断言。相同五套定向复测 exit 0，92 秒，重新编译并执行测试。没有失败用例，未改旧测试。
3. 最终全量 exit 0，95 秒，7 个任务全部执行，包括 `compileJava`、`jar`、`compileTestJava`、`test`、`build`；仅见 API 和 Gradle 弃用提示。按 `build/test-results/test/TEST-*.xml` 的 testsuite 属性汇总：**189 套件 / 1178 项，failures=0，errors=0，skipped=0**。与基线 188 / 1169 相比新增 1 套 / 9 项。
4. `build/libs/tacztactical-0.1.0-alpha.1.jar`：**1,138,108 字节**，`Get-FileHash -Algorithm SHA256`：`4B898D4E8CE61C7A2C170967FBEE0B8A911D1F55A28B25DCB6E7720B366EE261`。仅为本次构建指纹；产物和测试报告不入库。

## 覆盖与交接

`StalemateFollowupTest` 以 r91 坐标检查旧 refuge 被拒、友军不受限和到期放行；连续三个 200t 窗从模拟脚点再推进，距报告点净缩短超过 14 格。还覆盖容差与短步排序、微小/垂直/后退无收益、本人/友军反应差异、换弹/威胁/撤退、五人轮转与重试、MP5 和狙击手排除、受阻路径与预算。7360t 稳定拒因样本中保留 180 次尝试、仅记录 18 次。测试采用注入的节点安全判断和模拟脚点，不能代替实际寻路、枪态和战局验收。

无未提交源码或测试草稿、无离线阻塞。适合直接接手：主代理先审查 `4fdbea5..c6872ba`，合并并重新全量验证，再按 [实机核对表](docs/plans/STALEMATE_FOLLOWUP.md) 复跑；没有验证自然结束或保证任何一方获胜。

## 主代理集成与实机（2027-01-02 04:5x +08）

- 文档提交 `06f68ef`；主线 cherry-pick `fd58ce6`（代码/测试）+ `2c0bf85`（文档）；随后合入多狙击 `8c4f1dc/50a6018`。主线独立强制 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，**190 套件 / 1190 项**，0 失败/错误/跳过；JAR 1,145,082 字节，SHA-256 `67889DD51AF7F9AFE13432B6A2464896643C30B8310BD731F5CF281399E5B3AB`（含多狙击；纯破局修复阶段为 189 套件/1178 项、exit 0、JAR 1,138,081 字节）。
- 实机 **r95** `docs/astra/visible-r95-hills-stalemate-fix-7df9ef.log`：同 r91 丘陵中心 `(-8.76,72.12,-111.76)`，红 fire_support `7df9ef` / 蓝 overwatch `a7bf43`，7v7 纯AI；自然 **RED_WIN 2870，红5/蓝0，红95发/蓝40发、红30中/蓝10中**，红 reload 1；`FIRE=135`、`STALEMATE_BREAKER=10`、`FORCED_ADVANCE=10`；10 次强制前进分给 **7 名不同成员**（红 RIFLEMAN a712c7/CAPTAIN d9d496×2/MG 975bef/RIFLEMAN bb43a8；蓝 RIFLEMAN 420770×2/CAPTAIN 1fcbd3×2/MG 81d629），`achieved` 范围 **5.01–5.60 格（均值 5.42，全部 ≥5）**；r91 的“同一步枪手每次回原点振荡”未再现，双方在多次强制前进后继续交火并自然结束。`RELOAD_START/DONE=1/1`。
- 边界：r95 为单局正例，仍可能在特定地图/掩体/终局出现其他僵持；日志显示部分成员之间有团队回位/重新选位（属正常机动），并非“永久强制锚定”；后续实机继续观察自然结束率与长静默。
