# 03 射击门控 | 2027-01-02 +08

- `astra/fire-gates-audit` / `.astra-worktrees/fire-gates-audit`，基线、HEAD 33b9377。主链已复核。新增本交接、进度及分析脚本（未提交）。未触碰游戏和测试，无构建、实机结论。
- `runtime/Perception.java:30–45` 发现距离与出枪距离不同；`TeamPhaseDirector.java:284–350` 常规 direct/pressure 和 ready 分开，`P0Diagnostics.java:39–54` 提示量非裁决。`FireControl.java:43–67,198–243,284–342,392–426,458–501,565–600` 复核装填授权、射程、走廊、目视/压制、ADS、弹耗。`WoundedCombat.java:205–260` 和 `WoundedReserve.java:19–27` 预留是有条件压制，不可套全部直射。
- 静态 grep/read 对照完成，尚未执行新脚本；下一步 `node tools/fire-gates-audit.mjs 85`，仅解析单份归档，后对照 84。可独立接手：严分位置时间戳、空白字段和 0；仍需核实红单兵个体路径，绝不以 NO_TEAM 代替直接原因。
