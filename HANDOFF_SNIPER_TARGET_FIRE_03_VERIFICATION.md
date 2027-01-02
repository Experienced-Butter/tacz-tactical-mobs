# 03 离线验证

2027-01-02 上海｜`.astra-worktrees/sniper-target-fire-b`，`astra/sniper-target-fire-b`，基线 `b4a68a3`，源码/测试 HEAD `893fc16`。本阶段离线验收完成，旧断言未改；未提交部分只有本轮交接文档。

|实际命令|退出码|结果|
|---|---:|---|
|`gradlew.bat compileJava --offline --console=plain`|0|接收草稿，43s|
|`gradlew.bat test --tests '*Sniper*' --tests '*MachineGun*' --tests '*MG*' --offline --console=plain`|1|Windows 展开独立通配符，Gradle 将 HANDOFF_MULTI_SNIPER_01_ANALYSIS.md 当成任务；测试未执行|
|`gradlew.bat test --tests=*Sniper* --tests=*MachineGun* --tests=*MG* --offline --console=plain`|0|改用等号传参，1m06s，含新实现编译|
|`gradlew.bat test build --offline --console=plain --rerun-tasks`|0|1m16s，7/7 tasks executed，随后立即提交四个 Java 文件|

- `build/test-results/test/TEST-*.xml` 各 testsuite 汇总：195 套件、1244 测试，failures/errors/skipped 均 0。新增 `SniperSecondaryFireTest` 8 项，对应旧 194/1236 全量回归。仅有废弃 API / Gradle 未来兼容性提示。
- `build/libs/tacztactical-0.1.0-alpha.1.jar`：1,182,195 字节，SHA-256 `5E206CEEAEE460607C5167A932688C1CA47ABC4FE68475D9B1BC4F50797307F9`。此指纹仅对应本树本次产物。
- 离线使用受控枪态、候选行和 27 tick 观测延时，执行真实分配、个人跟踪、起瞄、授权和 `dispatchSecondary`；到回调返回 END，断言不增加 shots。未模拟 TaCZ SUCCESS、实机视野或伤害。旧错峰测试随全量执行。
- 无离线阻塞，可直接交主线。第一步按 `docs/plans/SNIPER_TARGET_FIRE.md` 集成复验，再做同编成实机对照；未启动游戏，未推送。

## 主代理集成与实机（2027-01-02 12:2x +08）

- 主代理 cherry-pick `893fc16` → 主线 `6a7b73a`、文档 `ccff219` → `f2155c0`；合并后独立强制全量 `gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，**195 套件 / 1244 项**，0 失败/错误/跳过；JAR 1,182,168 字节，SHA-256 `B71BE84C4B7835D085B1E067702C65AF49207F2F1F6720E64C4B790A79434BBA`。
- 实机 **r101** `docs/astra/visible-r101-12v12-sniper-secondary-823fa7.log`：r97 同编成 12v12，红 `823fa7`/蓝 `82a308`，平原 BROKEN；自然 **RED_WIN 1782，红9/蓝0，红34发/蓝49发、红25中/蓝22中**；`FIRE=83`；`SNIPER_TARGET=14`（split 8/primary 6）、`SNIPER_TURN=5`、`SNIPER_PERCH=5`、`SNIPER_REPOSITION=23`。**`FIRE personal=true=11`**：红狙击手 `e1978c` 用 `tacz:m700` 真实成功打出 **4 发 personal=true**（59.09/54.42/56.03/48.01 格，aimTicks 27/29/27/27，adsReady=true，visibleTarget=true，SUCCESS），其余 personal=true 为步枪手既有个人自卫；同局 `SNIPER_TARGET split`（如 e1978c→473580/83e7a1）与个人副目标实弹同时出现。真实耗弹/队伍焦点隔离/自然结束均正向；未出现 `ENDGAME_SEARCH/ENDGAME_SCOUT`（本局自然结束，r97终局未复现）；`MG_STATION_PROBE=14/WAIT=4/REJECT=11 column`、`MG_TARGET_CHECK=61`（MG_RELOAD_COVER/MG_TARGET 仍未触发）。
- 边界：r101 是专用入口首次实机正例；仍未复现 r97 式 3v3 失联终局，r99/r100/r101 的自然结束只作为回归，不代表①终局兜底已在实机触发；多 MG 的换弹错峰/副目标切换仍只有离线测试，需更多长局。
