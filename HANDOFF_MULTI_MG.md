# 多机枪协同最终交接 · 2027-01-02

- **分支/工作树**：`astra/multi-mg`（前序 30步/1 turn 中断）→ `astra/multi-mg-b`（34完整步骤/1 turn 收口），基线 `4fdbea5`；实现/测试 `8324965`（继承并修订 `b6b58a6`），主代理合入主线 `7ae67a5`。
- **改动**：新增 `runtime/MachineGunCoordinator`（Encounter 本地建议器，不授权路线/开火/收据）；`TeamPhaseDirector` 持有；`FireControl` 接入让拍/保留最后火线战术换弹（空匣永不拒）；`SupportStation` 站点同格/窄线/角度去重与 FIFO 轮转；`PersonalThreat` 合法候选内副目标分流；新增 `MachineGunCoordinatorTest` 14项。未改狙击/破局/编成/旧测试；floor/配额/真实 LOS/射界/弹药安全门保留。
- **规则要点**：同队≥2 MG 才启用；UUID 识别成员与伤亡；`spacing` 拒绝与同伴同格(<1.5格)或双方窄线(横向<0.9)，允许不同楼层，不替代 3D 枪线；`Turns` FIFO 跨 slot/租约轮转；同 tick 同目标成功让拍(每枪最多8t)，实际成功脉冲作用域按 Encounter/成员/目标；可选战术换弹在搭档不能压制且自己仍有射界时暂缓并给绝对期限（不阻止空匣/真实换弹）；`sweep` 按 UUID 分隔原 ±1.4 压制扇区；破局 eligible mover 不算 cover 也不阻止伙伴正常开火；单 MG/无 MG 完全走旧路。
- **验证**：隔离 `compileJava` exit 0；`test build --rerun-tasks` exit 0，189套件/1183项全绿（+1套/14项）；主线合并后独立强制 exit 0，**191套件/1204项** 0 失败/错误/跳过；JAR 1,157,075 字节 SHA-256 `B0F5C1AEF2988C745CA580BDA2A07EA2396703069DB3BD78448986C8684D67DB`。
- **实机**：r98 2MG vs 2MG 7v7 平原自然 RED_WIN 1616，四名 MG 全部真实开火（32/8/2/1发）、FIRE=122、SUPPORT_STATION_RUN/END=15/15、破局器仅2次正常强制双方队长前进、无误刷/无误触发；r97 12v12 3v3 出现新残局类型（双方失去方向/仅伤员+狙击手）已归档待后续；MG_RELOAD_COVER/副目标实机换弹循环仍未实机触发。
- **下一步**：同编成多局收集 MG 空匣/换弹交错实机正例；结合 r97 另开残局失联/狙击终局专项（非本轮多 MG 范围）。未 push、未部署。
