# 多机枪协同：长局验收单

源码与测试 2e9ec83；离线通过，不代表已发生实机事件。历史样本与证据行见仓库根 `HANDOFF_MULTI_MG_LIVE_01_ANALYSIS.md`。旧 r98 的 15 次全队站点运行不是 15 次机枪争位；同枪 32 发也不是 75 发弹链的低弹窗口。

## 由主代理在集成版本执行

使用独立测试世界，管理员权限，在平原、带两个可用肩位的狭窄通道各重复数局。按 `SquadCommands.register` 的语法，每局结束再启动下一局；不加入阵营，不改变枪栈或伪造视野。建议固定双枪，再以三枪和自动编成为对照：

```text
/tacztactical arena start overwatch fire_support custom CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4
/tacztactical arena start overwatch fire_support custom CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:9 CAPTAIN,MACHINE_GUNNER:3,RIFLEMAN:8
/tacztactical arena start overwatch fire_support large 4 12
/tacztactical arena status
/tacztactical arena result
```

`large` 不保证多机枪，按实际 `squad/member/role=MACHINE_GUNNER` 核实。保存每局完整 trace，按 squad、member、tick 分组，先数两名可用机枪手共同存活的窗口，再统计事件。`*_CHECK`、`*_PROBE`、`*_WAIT`、`*_REJECT` 只是诊断，不计为动作成功；同枪同事件普通诊断限频 20 tick，不能当逐 tick 计数。

1. **战术换弹。** 选择有掩体、能反复接敌而非一轮减员的局，尽量让两支 M249 都存活到单枪消耗 51 发以上。按真实 capacity/loadedRounds 判断：普通窗口 `0 < 3*rounds < capacity`；OPEN 本身仍检查 `3*rounds <= capacity` 等授权。显式安全窗口看 `MG_RELOAD_CHECK`（above_threshold/assigned/window/empty）；可选换弹且同伴不能覆盖、自己仍有清晰射界或同伴正在维护，才会有 `MG_RELOAD_COVER`，核对 rounds、lane、servicing、until。确认同枪没有在该次否决时记 `RELOAD_START`，同伴可继续真实开火或完成换弹。`MG_RELOAD_RELEASE` 的 covered/deadline/no_lane/no_peer 只解除 MG 否决，不授权换弹。首次延迟至第 12 tick 截止，不延长；之后可在下一个合法窗口请求。空匣只核对 `RELOAD_START empty=true` 和 TaCZ 后续实况。未达低弹或单枪早亡标记“未覆盖”，不要上调阈值。没有新增低弹作弊命令。
2. **副目标。** 两枪停止移动且获个人防卫权限。保持小队焦点较远，另有两个正面目标在 15–18 格、无遮挡、两次扫描均能确认，避免 12 格内紧急对象；或者有正式全距观察权限，焦点不可直击而另有两个已确认目标。`MG_TARGET_CHECK` 区分 no_contact/priority/protected/single/unclaimed/no_safe_alternate。`MG_TARGET original=X alternate=Y` 必须对应同伴刚选 X 或近 6 tick 真实对 X 开火，本人 `PERSONAL_RETARGET next=Y`；真正命中开火路径另看 `FIRE personal=true victimAim=Y`。选定不等于开枪。遮住 Y、只剩一个合法候选、受保护值守、正在瞄准或出现贴脸威胁时，不应强行分流。双枪仅压小队强制焦点并非分流资格。
3. **站点与让拍。** 让前卫领先、后方 MG 处于射程边界外，有合法指令、地形和同伴保护。观察 `MG_STATION_PROBE`（轮到尝试）、`MG_STATION_WAIT`（lease/fifo/last_lane）和 `MG_STATION_REJECT`（cell/column）。只有 `MG_STATION` 对应真实占位成功并启动导航，核对同一人的 `SUPPORT_STATION_RUN/END`、目标位置及另一肩位。队友临时占道看 `MG_STATION_RELEASE` 和 END 的 mg_cell/mg_column；不同高度且不穿过斜线应可选。全局占用或碰撞可能先淘汰同格，不承诺每个候选都有 MG 记录。FIFO 保证持续合格请求者的试探轮次，不保证每人都能拿到合法路径。`MG_TURN` 专指同 tick 同目标成功射击后的让拍，不是站点排队；须无正式计划、非探头、压制且距目标 >8 格，核对 retry=now+1。

## 若仍无实际触发

检查是否真正到达 `TeamPhaseDirector.defend`、`SupportStation.run` 或安全服务窗口。未进这些入口时不存在对应诊断。`FieldReload.tick` 的自主检查在清晰射界时会先拒绝，若要覆盖该入口的全部观测，应由后续获授权的改动在 `FieldReload.service` 的 required 判定之后、clearShot veto 之前共用同一个前置协调钩子，严禁绕过 veto。若想在 OPEN 授权前避开取消，应在 `TeamPhaseDirector.updateOpen` 的 `open.request(frame)` 前评估低弹请求；本分支未动该类，当前真实否决后的取消仍沿用 START_FAILED。没有就绪的合法个人候选时不应扩大射程、取消焦点保护或注入额外开火。
