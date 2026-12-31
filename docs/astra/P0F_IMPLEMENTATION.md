# P0F：恢复机动只对当前可执行有效火力让位

## 定位

P0E 长局 `live-p0e-natural-3386.log` 中，正式规划持续返回 `NO_ACTIVE_FIRE`（287次决策、1099次恢复记录），但恢复机动366次全部因 `LANE_EXISTS` 拒签。原始 readiness 行显示：

- 蓝方步枪手 `0d2a3b` 剩6发，但 `ready=false, live=false, HEALTH`；原始 `aimedLane=true` 来自重伤不能开火的成员，`TeamPhasePlanner.station` 不会把它算作 AIMED。
- 红方步枪手 `016af0` 空仓，`live=false`，同样持有静态 `aimedLane/suppressionLane`，不能执行区域压制（要求至少6发）。

恢复机动却只看 `aimedLane || suppressionLane`，没有检查 `gun.live()` 和区域弹量，于是一边拒签机动，一边没有任何正式开火。不是放宽射线或扩大保底。

## 修改

`TeamPhaseDirector.tryRecovery` 的 `lane` 改为与 `TeamPhasePlanner.station/suppressor` 同口径的真实可执行火力：

```java
boolean lane = samples.stream().anyMatch(s -> s.gun().live()
        && (s.contact().aimedLane() || s.contact().suppressionLane() && s.gun().rounds() >= 6));
```

机枪位于直射机会但被规划为区域压制时，仍由上面的区域分支算作可执行；未就绪的瞄准姿态不是有效火力，须走独立准备/恢复路径。没有修改正式规划、弹量门槛、姿态、射线或测试来让结果通过。

## 主代理真实专服验证（P0F）

构建后运行真实自然局约3500 tick仍未结束，手动停止并归档 [live-p0f-lane-unified-3500.log](live-p0f-lane-unified-3500.log)：最终红7:蓝6，红156.41/168、蓝120/168；红66发6中、蓝18发2中、1阵亡。`FIRE=84`，全部发生在接敌+148..+977；恢复机动仍 `GRANT=0/ARRIVED=0`，但拒签原因中 `LANE_EXISTS` 已归零，变成具体机动约束：蓝方 `NO_PROTECTED_START=173`（全员不在硬掩体、无近遮蔽起点），红方 `NO_SAFE_FORWARD_LEG=169`（唯一合格起点的候选全部被更近+当前ideal射程等筛选挡掉，checks=0）。这证明 P0F 消除了误判，但没恢复机动；下一轮 P0G 需要继续实现真实可达路线。
