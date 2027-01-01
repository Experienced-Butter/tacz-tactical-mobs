# r72 修复步骤（2027-01-02，上海时间）
1. 读取 AGENTS 与 ASTRA_HANDOFF_PROTOCOL；只在独立树写入，旧测试只读。下一步核对基线。
2. git status --porcelain=v2 --branch 确认 astra/late-cover-stall @ beead4d，起始干净。下一步核实日志。
3. grep r72 CQB_PLAN/END/SORTIE/ARENA_RESULT：9 个计划、9 次结束，无出击与自然结算；继续查末段。
4. 日志 9104–9122：蓝仅二人 LINKED、红步枪无弹无硬掩护，两队 NO_ACTIVE_FIRE；继续追指挥路径。
5. grep WALL_RANGE、SameCover、pairEnd，定位运行时与快照两层筛选；继续核对转角。
6. SameCover 14–91：真实中面采样存在，但入口 3.5、路径 4 步；继续查计划。
7. CoverConflictDirector 48–162：2 格 pairEnd 仅解释日志，lane 才能产生射击点；继续查派发。
8. Director 164–343：队长存在时清空个人出击；无支援 REAR 会扩大距离。继续查执行。
9. Director 344–503：全队停下重置瞄准，FLANK 三 tick 无回执失效；继续核对个人检查。
10. WallSortie 25–130：已有逐步检查、近防交回与受伤/换弹门；继续查旧边界。
11. SameCoverCqbTest 24–140：保留离墙两格负例、四步接口、无支援 EVACUATE 纯决策、三 tick 真实回执。
12. GunnerBrain 43–44、SquadManager 303–304：冲突执行优先于常规阶段。TeamPhaseDirector 1447–53、2717–20：健康/距离筛选、换弹有硬掩体门。
13. TeamSnapshot 77–105：仅 oppositeWall 证据可扩展。r72 日志 3989–4024 确认双方后撤、蓝一实弹、3.44→3.68。分析交接落盘，下一步改几何。
14. 几何补丁：双近面/硬格/4.5 粗筛，BFS 至多五步。未验证；下一步拆分支援与个人权限。
15. TeamPhasePlanner 193–211 证实 FLANK 失败走 EVACUATE；改墙边指挥筛选、等待和本地退权，不扩大真实回执。待查租约。
16. CoverOccupancy 13、33–42：TTL=20，补原租约保有续期和健康/换弹门；未验证，下一步补测试。
17. 新建 LateCoverStallTest 七项，不修改旧断言；待独占 test build 验证。

18. 主线接手验证（子代理运行中因平台 INVALID_REQUEST 中断，不补发）：审查 SameCover/CoverConflictDirector/WallSortie/TeamSnapshot diff 与 7 项新测试，未改旧断言；在该隔离工作树独立运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，**179套件 / 1098项，0失败/错误/跳过**；JAR 1,058,818字节，SHA-256 `AFCFDBE9AC59398287F4E5C79A60675B2BDC5C81F25C3BA60DF0CD0AC73A3435`。未实机，下一步合入最新主线（含玩家接敌/转移掩护/开局推进）并复跑全量、实机验证同墙CQB或受控出击不再停火。
