# 多 MG 协同交接

2027-01-02，分支 `astra/multi-mg-live`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-mg-live`；基线 60147bd，已验证源码提交 2e9ec83，本文与节点文档随后单独提交。无未提交源码草稿，不推送。

## 验收

复核 r92/r93/r97/r98；未见 MG 换弹、MG 个人转火或 MG 站点启动，旧记录不证明曾有合法三类机会。修正 OPEN 请求人被自身阻火状态排除、明确安全窗口评估过晚、同拍预瞄缺乏认领以及整槽被租约占用后稀疏 FIFO 丢队。续租复核现位置，首现/变更追踪与真实枪响分离。仅改四个白名单 runtime 类与新增 MultiMgLiveTest，旧测试断言不变。没有更改编成、调度、破局或狙击路径。

`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0；192 套件/1215 项全部通过（原 MG 14 + 新增 11）。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1161094 字节，SHA-256 `2D430D75D5CACB026621DEC035F95DF9C25FB2B5B28BAD3A43100C8EF2AF1DE2`。详见同名 01_ANALYSIS、02_FIX、03_VERIFICATION 节点与 STEPLOG。

## 余项和风险

未启动游戏，未声称实机触发。限制：FieldReload 自主周期的清晰射界原 veto、OPEN 被否决后的通用取消原因、个人目标不抢小队焦点、站点探测不保证可走路径。12 tick 只约束协调器，不能保证实体同 tick 开始换弹。新诊断有节流，不能拿次数当全部样本。

适合直接接手。第一步：主代理集成 2e9ec83 并在最终树全量复验；按 `docs/plans/MULTI_MG_LIVE.md` 的 custom 双枪长局和三枪对照分别取完整记录，区分窗口未满足与动作未执行。无需改 TeamPhaseDirector 才能使用当前改动；如需更早的 OPEN 钩子和独立取消原因，见验收单末段。
