# 竞技场容量、部署和存档

2027-01-02 04:12 +08；`astra/roster-composition`，`.astra-worktrees/roster-composition`，`c65f87c` → `3b9242e`。已提交本部分源码和测试，未提交的只有分段交接与步骤日志。

- `runtime/SquadDeployment.fits/assemble/deploy` 以原 side 区分普通 LEGACY 7 与 arena LARGE_BATTLE 12。位置必须逐人匹配，装备准备后按 UUID 槽位组装，首次实体加入前登记完整编队。不绕过地表、占用、装备、总量与撤销检查。
- `runtime/EncounterCodec.read` 按 arena 标志限额，缺失默认普通；初始人数下限为幸存数。保持临时竞技场不写入世界的管理器契约。overlay 上限 128 不变。状态文本将在入口部分接入。
- `gradlew.bat compileJava --offline --console=plain` exit 0，56s，只有弃用提示；新增 `runtime/ArenaCapacityTest` 尚待全量跑，未实机。可独立接手，无阻塞；下一步先核对命令注册和状态文本，再接编成。
