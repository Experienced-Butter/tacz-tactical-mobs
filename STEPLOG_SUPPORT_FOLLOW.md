# 长枪伴随步骤日志

## 1 · 基线与根因复核
- `git status --short --branch --porcelain=v2`：干净 astra/support-follow，ff28a40d5454ca55645804f83027a86758ce2f07。只操作隔离工作树，不运行游戏。
- 只读核对 SupportStation:190–223、292–397 与 TeamPhaseDirector:1341–1369、3167–3199：normal/regroup 既控制新租又控制存活；48 tick 记忆过期、无新报告、计划/指令间隙能直接触发 authority_or_report；available 混合成员互斥与瞬时分配门，并在 tryRun、eligible 两处检查。现有 invalid 还合并枪况/路径/屏线/地形/占用等失败，不能把 r65 所有 invalid 归于 free。计划还会即时切换步态、冷却例外。
- 未改源码。下一步先核实伙伴/最低火力和 standoff 对旧点的依赖，再分离新租、续行、射权，保留 CQB/撤退/真实互斥硬门。

## 2 · 调度与屏线核验
- 读取 TeamPhaseDirector:2629–2662、2805–2897，LongGunStandoff:23–106，检索既有 R63CoherenceTest。LIVE floor 必须排除移动员；无计划搭档查询也受目标和计划收尾单帧限制，原射击路径另取新鲜视觉。r65 原日志 2356 行明确红 c164e7 出发时 lead=0、pivot=-，故此 RECONTACT 依赖静止伙伴而不是虚构突击屏线。原 Gap 40/48 保持为起租门。
- 下一步在动作层保存路线依据，不缓存射击许可。

## 3 · 续行实现
- 修改 SupportStation、TeamPhaseDirector：Leg 保持原起点计时、步态、真实报告点；非 FOLLOW_SCREEN 可跨刷新，STALEMATE 以真实来火/射击变化退出。硬互斥和 HOLD 实时排除本人后的 floor 单独判断，隔离仅供续行的伙伴查询。无 normal/available 时压枪、朝端点，不进 coverAdvance。保留真实路径、枪况、占位、墙前/射线并区分结束原因。
- 证据：apply_patch 涉及两个白名单生产文件；未编译。下一步添加轨迹、过期、换焦及负例回归。

## 4 · 自查到位与射权
- 核对旧测试的 JUnit/武器类型；审查动作时发现盲到位会落入同 tick 后续调度、原 supportGun 仍按步态判射击。改为无 normal 到位消费本 tick、仅停止自己的路径并压枪；到位复查当前脚位和预约。STALEMATE 起步/续行均校验实际伙伴，移动压制入口及枪手资格均检查当 tick covering。
- 尚未编译；下一步用新增独立 JUnit 夹具检验生产决策函数。

## 5 · 回归用例
- 新增 SupportFollowTest，8 个 JUnit 方法。以红 MG 288–305、红步枪 767–790、蓝方多个起跑 tick 构造假定安全走廊；直接调用 Leg、dispatch、Gap、LongGunStandoff、find、eligible 和 routeFailure，覆盖真实点重绑、空报告、失去 floor、拒绝启动、STALEMATE 交火、超时、路径与安全负例。未改旧断言，非服务端回放。
- 尚未执行；下一步独占执行全量离线命令。

## 6 · 构建与测试结果
- 本工作树独占运行 `.\gradlew.bat test build --offline --console=plain --rerun-tasks`，exitCode=0，BUILD SUCCESSFUL in 1m 35s，7 actionable tasks: 7 executed。仅见 Gradle 9 兼容性和过时 API 警告。
- Select-Xml 汇总 build/test-results/test/TEST-*.xml：172 套件、1038 项，failures=0 errors=0 skipped=0；SupportFollowTest=8，旧 171/1030 未改。
- Get-FileHash SHA256：build/libs/tacztactical-0.1.0-alpha.1.jar，1020962 字节，11F44250B1A8AB3B84C3AA54F00EEC84166BA5D351B7B1A9B84233C81FABD5BA。下一步提交源代码并交割。

## 7 · 范围及交割
- git add -v 精确列出 SupportStation、TeamPhaseDirector 和新增 SupportFollowTest；git commit 0becff2（3 文件，+301/-71）。未编辑其他业务文件，未 push。另提交本日志、docs/plans/SUPPORT_FOLLOW.md、HANDOFF_SUPPORT_FOLLOW.md，不涉及构建输入。
- 未在游戏内测试。下一步由主代理合入后先全量复验，再按计划观测 r66 的实位移与终止分布，勿以事件改名代替效果。
