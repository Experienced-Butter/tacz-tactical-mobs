# 开阔平地卧姿：射击与待命

## 需求与根因

大平原没有遮挡时，战术小队停稳瞄准、射击和待命均应降低暴露，开始移动则起身。原来主循环多数分支传入非卧姿；部分角色和掩体已用 TaCZ crawl。对工程实际依赖执行 javap：TaCZ 1.2.0-hotfix2 的 LivingEntityCrawl.setCrawling 给非玩家切换 SWIMMING/STANDING；Minecraft 1.21.1 的 LivingEntity.getDimensions 除睡眠外走 getDefaultDimensions，默认仍按实体类型与缩放取尺寸。单独驱动 crawl 或自绘骨骼不能保证降低掠夺者碰撞箱。另有正式射控和换弹检查显式拒绝 TaCZ crawl；不能伪造其结果。

## 实现和边界

- SquadManager 在战斗 AI 前评估，在 AI 后复核移动/掩体接管；非战斗警戒在 guard 后评估。仅限受管理、手持 TaCZ 枪的成员。战斗等待拔枪、避险、撤离、peek、正式掩体 sortie 不接管；非战斗警戒可在持枪未拔时卧倒，不申请开火。GunnerBrain 的开放地形自由卧姿不再另起 crawl。既有掩体控制器、原有瞄准、换弹、射程、伤害、火力、LOS 和射击许可不变。
- OpenPronePolicy 要求非 CLOSE（OPEN 或 BROKEN）且接地、WALK、无冲刺、路径结束、水平速度低于 0.03 格/tick，连续 3 个不同且相邻的游戏 tick。不接管骑乘、离地、起跳、攀爬、游泳、水、熔岩及非 STANDING 姿态。自然遭遇默认 OPEN，竞技场使用环境采样；两者都复核脚下实际几何，不只看分类。
- **主线实机修订**：首轮四项联测中真实竞技场被采样成 `BROKEN`，旧策略只准 `OPEN` 导致 `OPEN_PRONE=0`。`BROKEN` 是较大范围战场的不规则/遮挡摘要，不代表此枪手脚下有掩体；现允许 OPEN/BROKEN，仍排除 CLOSE 并保留每tick实际几何/低眼位检查。不能把本次修订说成原Astra分支已实机验证。
- 要求可见天空、完整方块标高、脚下 3×3 同高坚实顶面、周围至少 1.6 格半径及原站立高度无碰撞/液体，邻近区块已加载。10 tick 内有目视点时，从预期低眼位额外做一次方块射线检查；挡住则留在站姿，不给任何射击权限。保守地排除半砖、狭窄地形、树下等不确定位置。
- NeoForge 21.1.228 的 Entity.refreshDimensions 将 EntityEvent.Size.getNewSize 同时写入实体尺寸与眼高。只为当前低姿实体替换尺寸，保留宽度，标准缩放下高度 **0.60**、眼高 **0.45** 格，按实体 scale 缩放。恢复时移除状态并 refreshDimensions，重新使用原版及其它监听器的结果。不是伤害倍率或随机闪避；轴对齐箱不模拟手脚单独命中。
- 不改 Member.prone 或 TaCZ 实际枪械状态，也不额外切换原版游泳姿态。服务端把实际低姿合入现有动画快照，客户端经过维度、实体 ID、UUID、版本校验后同步尺寸；TaCZ 的 SWIMMING 不套用开放地形尺寸。复用原有卧姿骨骼、瞄准及后坐，不再旋转整只实体。弱身份键区分单机客户端和服务端，无存档字段。移动、危险、halt、拔枪重试、离场、死亡、状态中断时释放；失去更新时服务端超过 1 tick、客户端超过 30 tick 失效。无新增配置/依赖。OPEN_PRONE 在评估姿态变化时记录实际 height、eyes 等，不逐 tick 输出。

## 验证

隔离分支 astra/open-prone，执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，BUILD SUCCESSFUL in 34s，7 tasks executed。`build/test-results/test` 共 128 个 TEST-*.xml，HTML 汇总 784 tests、0 failures、0 ignored。原 127 套 778 项未修改；新增 OpenPronePolicyTest 6 项：开阔瞄准和待命、非开放环境与遮挡、移动/跳跃、连续稳定与中断复位、真实 EntityDimensions 尺寸和眼高、待命至开火再起身的动画采样。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`。存在 Gradle 及过时 API 警告。

## 主线可见验证（本分支未启动游戏，以下不是实测结论）

1. 双端装同版本，在露天平坦无遮挡的竞技场和自然遭遇各观察一轮。打开 F3+B，侧视队员停步待命、举枪、真实射击，核对低矮碰撞箱、低眼线、枪口方向和 OPEN_PRONE 的实际尺寸；用真实开火事件与弹耗确认射击，不能只看动画。
2. 横移到低视线被挡的位置，比较站立开火及原有硬掩体 peek；再观察转移、避险、跳跃、入水和室内路径，应及时恢复且不钻入狭缝。复查近身交战、双方都趴下时实际弹道与瞄点、站起时突然放置顶部方块的碰撞处理。
3. 复查迟加入、区块重载、成员死亡、停止战斗及重新拔枪。客户端未装模组、禁用自绘渲染或使用模型替换模组时可能无法显示卧姿；网络同步延迟与 TaCZ 原有 crawl 切换瞬间的客户端箱体需联机确认。
