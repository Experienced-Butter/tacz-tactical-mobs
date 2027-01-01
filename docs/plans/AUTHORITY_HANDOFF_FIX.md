# 短枪失令时的空匣交接

## 第一轮：解除 A1/A2 的循环依赖

旧路径用上一帧 `shortMode` 作换弹许可，TEAM 空匣会先 release，又因没子弹进不了 ADVANCE/ENGAGE。另一个方向，旧 ADVANCE 也不能充当本 tick 绕过团队硬掩体的凭据。

- `ShortRangePolicy.authority` 在空匣分流之前判定：不适战或非短枪交回原执行器；队长实载、存活且名册角色正确时，当前签发者和焦点一致的正式计划优先交回阶段执行器。无计划但有既有射程内长枪支援时保留团队路径；队长失效或无计划且无支援时才进入 LOCAL。`managed` 和旧移动模式都不是许可证。原有撤退、紧急、重入、OPEN 等优先级不变。
- 自主短枪在竞技场首个合法窗口有新报告、有效 CLOSE 实枪且零实弹，原地停步后请求 `FireControl.startIndependentFieldReload`。不预写武装态、装填起点或完成，不增加弹量；请求拒绝或非竞技场交还原处理。已有请求在本地等待时不因报告暂断重复发起。恢复支援、正式计划后不凭旧状态续跑、独立射击或申请野战换弹。
- `TaczGunAdapter.reload` 本来就为普通 AI 按缺额暂存 dummy 备弹，非有限背包模型；不能把 dummy 初值为零解释为没有后勤。沿用 TaCZ 对开始、喂弹、取消和时长的裁决。新增测试模拟物理请求拒绝，不冒称在真枪上验证了有限库存。

在 `astra/authority-handoff` 隔离工作树运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，1m 11s，7/7 任务执行。JUnit XML：133 套件、819 用例，失败/错误/跳过均为 0；含新增 `AuthorityHandoffTest` 5 例。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`。有既有 Gradle/API 弃用提示。

未启动游戏。测试使用真实策略和注入的停步/请求回调，不等于世界内时序证据。集成后仍需在平地验证队长移除、清令、同一成员 START→DONE→真实射击与耗弹，以及被打断、换枪和重新受令分支。持续隔墙支援判定和保弹战术不是本次修改范围。
