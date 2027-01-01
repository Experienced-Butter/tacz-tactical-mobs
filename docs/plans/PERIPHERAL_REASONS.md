# 锥外可见观测：为什么没有通过侧向判定？

## r38 基线（c6ffcb1）

在 [r38 日志](../astra/visible-r38-peripheral-413249.log#L370) 的 12 条 `TEAM_WATCH_NO_PICK` 中，8 条为 `visible>0, inView=0, peripheral=0`（共 12 次可见观测，不是 12 个不同敌人），整局未见 `peripheral=true`。例如红方步枪手 `43aff9` 在 tick 676628、plan 676620 的 `fullRange=true` 扫描中，`checked=3 visible=1 inView=0 detectable=0 clear=0 confirmed=0 peripheral=0`。没有对象身份、距离或角度，无法回填拒绝原因，也不能把可见当作已识别、可射或已开火。

## 只增加观测

`PersonalThreat.select` 仍先检查 `visible`，只有 `!inView` 才用原有的 watch、视线、眼位差及实体距离平方调用 `OverwatchOpportunity.peripheral`。四参兼容入口和带计数的入口共用一个纯分类器；每次按原短路顺序，只记第一个失败条件：

| 分类 | 日志字段 | 含义 |
| --- | --- | --- |
| `NON_WATCH` | 不上报 | watch < 0，非警戒扫描不会输出该事件。 |
| `DEGENERATE` | `sideDeg` | 距离平方不满足 > 0，含 NaN。 |
| `TOO_FAR` | `sideFar` | 距离平方 > 144；恰好 12 格仍可继续检查。 |
| `DEGENERATE` | `sideDeg` | 任一水平长度平方不满足 > 1e-6；点积若为 NaN 也在对应步骤归入此类。 |
| `BEHIND` | `sideBack` | 水平点积 < 0，即使三维点积为正也拒绝。 |
| `VERTICAL` | `sideVert` | 水平点积非负，但三维点积 < 0。 |
| `ALLOW` | 原字段 `peripheral` | 两个点积均非负，继续走原有探测、射线与确认流程。 |

仅在该成员当次 `watch >= 0 && scan` 内计数；仍需未选中且达到原 16 tick 限频才追加四个整数字段。不是过去 16 tick 的累计值。无额外实体访问、射线、候选身份或坐标日志。拒绝后仍立即跳过，不进入历史、确认或选择；瞄准、开火、回执、预算和 HOLD 保底不变。

## 下一局判读

先对每条新事件校验 `visible - inView = peripheral + sideFar + sideBack + sideVert + sideDeg`。按成员和 `fullRange` 分组累计拒绝次数；同一对象可能跨扫描重复出现，且日志只采样未选中的扫描。

- `sideFar` 为主：12 格半径未覆盖当时多数可见锥外对象，不能称近敌被拒，也不知道其角度是否会通过。
- `sideBack` 为主：距离内的水平前半球限制挡住了这些观测。下一轮再据实评估放宽是否安全，本轮不放宽。
- `sideVert` 或 `sideDeg` 为主：分别检查俯仰或退化输入；不能当作后方或超距。
- 没有分类证据（包括只有旧日志）就继续采样。`peripheral>0` 也只能说明通过这一道门，不能算作目标确认或实弹回执。

## 验证

在隔离工作树运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：首轮 exit 0，39 秒，7 项任务全部执行；JUnit XML 共 143 套件、880 测试，失败/错误/跳过均为 0。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`（879320 字节）。新增纯判定、分类计数及源码接线测试，旧断言未改。未启动游戏，未验证新字段的实机分布或战斗表现。

### 对抗复核（首轮提交 b15d967）

- 对照 `c6ffcb1` 生产代码差异：唯一取距调用在原侧向分支原位复用，未增加实体查找或射线。日志读取计数的条件蕴含创建计数器的条件；`TacticalTrace.line` 按键值对追加，不截断字段。旧事件及原字段顺序保留，没有逐对象事件。未发现需要修改策略或生产代码的缺陷。
- 补测两个向量在水平长度平方 `1e-6` 处拒绝、水平分量从 `0.001` 向上一个可表示值时通过，并用空引用作哨兵验证前置拒绝不会提前读取向量。以原布尔表达式为独立对照，检查 3 个 watch × 10 个距离平方 × 9 个 look × 9 个 delta，共 2430 组（含 NaN、无穷、正负零、144 两侧）；两个入口均一致，警戒拒绝恰记一次，其余不计。
- 原命令再跑一次：exit 0，65 秒，7 项任务全部执行；143 套件、882 测试，失败/错误/跳过均为 0，包含未修改的 `PeripheralWatchTest`。同名 JAR 实测 879320 字节。仅离线验证，不代替下一局实机采样。
