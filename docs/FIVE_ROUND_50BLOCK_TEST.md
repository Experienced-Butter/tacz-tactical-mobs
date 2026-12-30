# 约50格开场追加五轮实机记录

2026-12-30 深夜，在最终构建（提交 `1d05b35`，JAR 461,275字节，SHA-256 `68AC62BE6569FC2E265EE0D6A26394EFEC27CE839B367E36EDF9877E16D0CA64`）上追加5场7v7。未修改模组代码、未切地图、未换起始点；`Dev`保持创造观察者，游戏客户端窗口可见。此页只记录实跑结果与异常信号。

## 1. 条件与逐场结果

- 固定命令：`execute positioned 8 74 78 run tacztactical arena start <红> <蓝> 4 7`。
- 每场均选 `BROKEN / target_48_54 / separation=48.55`，红起始处 `(18.5,63,86.5)`、蓝起始处 `(-22.5,62,60.5)`。没有回退较小距离。
- 每场 `ARENA_FIGHT → ARENA_CONTACT → ARENA_RESULT → ARENA_AFTERMATH → ARENA_STOP` 各恰好1条；全部正常全灭结算，没有撤离判负、没有12000 tick超时、没有 `TERRAIN_STUCK`。
- 全部 FIRE 事件 `movement=WALK`（363/363），跑射禁止/停步开火生效。五场总墙钟约 **139.3秒**（每场含倒计时、搜索、战斗和3秒战后展示），单场22.9–40.3秒。

| 轮 | 红 → 蓝 | 开场→首次接敌 tick | 先发现 | 首次实弹（接敌后） | 胜方 / 战斗tick | 存活 红:蓝 | 总血 红:蓝 | 开火 红:蓝 | 命中 红:蓝 |
|---:|---|---:|---|---:|---|---:|---:|---:|---:|
| 01 | fire_support → assault | 122 | 红 | 红 ASSAULTER，+10 tick | **RED_WIN 357** | 4:0 | 96.00:0 | 29:18 | 22:11 |
| 02 | line_infantry → overwatch | 120 | 红 | 红 ASSAULTER，+13 tick | **RED_WIN 418** | 5:0 | 102.50:0 | 47:14 | 22:8 |
| 03 | overwatch → line_infantry | 119 | **蓝** | **蓝 RIFLEMAN +11 tick**；红+17 | **RED_WIN 681** | 2:0 | 27.49:0 | 42:41 | 25:22 |
| 04 | assault → line_infantry | 116 | 红 | 红 ASSAULTER，+15 tick | **RED_WIN 369** | 5:0 | 75.00:0 | 61:26 | 28:14 |
| 05 | fire_support 镜像 | 129 | 红 | 红 RIFLEMAN，+13 tick | **RED_WIN 336** | 4:0 | 61.51:0 | 46:39 | 24:17 |

## 2. 开场接敌和延时清理核对

- 五场首次真实接敌都在开战后第 **116–129 tick（约5.8–6.45秒）**，即25格目标区约122 tick；开场确实先向对方初始生成方向搜索，而不是发令即贴脸。
- 先发现方4场红、1场蓝；第03场只有蓝先真实发现红，但最终红方反打获胜。说明初始目标并非双方共享实时坐标，也说明先手不决定胜负。
- 每场双方第一发实弹都在首次接敌后 **10–15 tick**内，符合瞄准稳定延迟；没有开局凭空放枪或一直绕位不开枪。
- `ARENA_RESULT → ARENA_STOP`五场Tick差：**60、60、60、60、60**，全部精确3秒（名义20TPS）后清理。每场都能正常进入aftermath再idle，终局未被飞行弹丸改写。

## 3. 最值得注意的信号：这5场全是红方获胜

不能把5:0当作已证明“红方必然强”或流派排名，但也不能忽略。汇总：

| 汇总项 | 红方 | 蓝方 |
|---|---:|---:|
| 胜场 | **5** | 0 |
| 实弹 FIRE / 计分 shots | 225 | 138 |
| 计分命中 hits | **121** | 72 |
| 命中/计分开火比 | 53.8% | 52.2% |
| 阵亡 | **15** | 35 |
| 获得 `FIRE_PRIORITY` 的记录 | 135 | 68 |

全场总 FIRE 363发、`FIRE_PRIORITY`记录203次。红方命中效率53.8%与蓝52.2%相近，差距主要是**红方实际发射机会/实弹数更多**（225:138），不是单纯伤害系数。

可能解释与限制：

1. 这一批固定在同一 `(8,74,78)` 与同一红东/蓝西起始区域，地形虽同为BROKEN，但两端具体树干、坡阶、射线与射界不等价。红方起始高度63、蓝62，红侧朝向中间可能与清叶后林缘掩体组合更有利。
2. 即使镜像 `fire_support` 对自身，红方也以336 tick、4:0获胜；这更像起点/进入角/先发现差异，而不是某个教条碾压。此前最终50格构建的两场 `assault`红 vs `fire_support`蓝曾分别RED_WIN410与BLUE_WIN301，说明红方并非永胜，但本批样本明显偏红。
3. 先发现红4次、蓝1次；但红方开火更多并不全靠先发现。蓝先手的第03场双方共开火83发，红42发中25、蓝41发中22，红命中更高且最终剩27.49血险胜。`FIRE_PRIORITY`红135:蓝68也提示红方可能更早停步获得清晰开火窗口；也可能受位置/地形与随机目标影响，未做轨迹归因统计。
4. 五场不是固定随机种子，总样本仅5。若双方真正对称，全红概率约1/32≈3.1%，值得复验但不能据此定量红方胜率。

**建议下一轮公平性验证**：交换红蓝在同一端起点（让火力支援在蓝侧、突击在红侧），或在同地形旋转180°/镜像清叶区域重复；当前数据不能得出“fire_support>assault”“overwatch>line”等排名。例如本批红overwatch胜蓝line，但红line也胜蓝overwatch；两者最终都是红胜，正说明起始侧混淆了教派效果。

## 4. 原始证据

每场完整trace从启动前切片到`ARENA_STOP`（含搜索目标、聊天触发所在事件、首发/全部FIRE、DAMAGE/DEATH、结果与aftermath）：

| 轮 | 原始日志 |
|---:|---|
|01|[live-five-50block-01-fire_support-vs-assault.log](live-five-50block-01-fire_support-vs-assault.log)|
|02|[live-five-50block-02-line_infantry-vs-overwatch.log](live-five-50block-02-line_infantry-vs-overwatch.log)|
|03|[live-five-50block-03-overwatch-vs-line_infantry.log](live-five-50block-03-overwatch-vs-line_infantry.log)|
|04|[live-five-50block-04-assault-vs-line_infantry.log](live-five-50block-04-assault-vs-line_infantry.log)|
|05|[live-five-50block-05-fire_support-mirror.log](live-five-50block-05-fire_support-mirror.log)|

同目录 [live-five-50block-series.csv](live-five-50block-series.csv) 给出逐场可排序数值。测试结束查询为`arena=idle`，最近结果第05场RED_WIN336；客户端/服务器仍运行，`Dev`在线，配置仍 `arenaMaxMatchTicks=12000`。
