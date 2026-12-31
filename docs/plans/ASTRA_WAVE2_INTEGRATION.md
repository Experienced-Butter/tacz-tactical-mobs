# Astra第二波委派与主线集成记录

用户明确要求P1–P4剩余工作交给Astra子代理，时间不敏感，并按最新协议执行：每个完整响应最多1工具、20步目标/17底线、上下文止损；传输断联后等待再由同一代理继续。以下只记录真实交卷与主线独立核验，不把离线通过当实机成果。

## 第一波（已先合入）

| Astra | 分支/提交 | 交付 | 结果边界 |
|---|---|---|---|
| astra-p1-rejoin-code | astra/p1-return `f250934` → main `bffbd65` | 返程绑定当前有效HOLD/同焦点同指挥；结束清状态/停移动；正式SUPPRESS真实SHOT/LAST_SHOT回执才续cover，8tick+计划/枪手边界；新增5测试 | 20步后报告被网关截断但真实commit/110套件698项已在；无新实机正向 |
| astra-p2-longgame | astra/p2-continuity `900028b` → main `e90be6c` | `TEAM_COMMAND_GAP`只读逐人资源诊断+4测试；三局旧日志静默统计 | 21步正常交卷；只修诊断盲区，未声称终局改善 |
| astra-rejoin-audit（更早失败） | 无提交 | 无 | 21步后250K上下文`INVALID_REQUEST`，无文件；未当成果 |

第一波联合强制重跑：exit0，111套件702项，0失败/错误/跳过；JAR 758778字节，SHA-256 `2948941E76A769C59209DECE50B9BDD17123F8364AE74B829D4BD696A78023DF`。

## 第二波：四名Astra各自在隔离worktree完成

| 共享任务 | Astra | 分支/提交（cherry-pick到main） | 真实增量 | 代理自报步数 |
|---|---|---|---|---:|
| task-10 P1产品化 | astra-p1-product | astra/p1-product `4bdcca4` → `a152d7a` | `OpenReloadMode.resolve/Startup`仅接受ASCII布尔，非法/矛盾组合fail-closed；修Unicode长s等误判；3测试。不改默认、不开放sprint | 20+总结 |
| task-11 P2下一增量 | astra-p2-next | astra/p2-next `14b910b` → `5cc0fdb` | 恢复候选优先分组：已有恢复门+原地/同高/routePurpose/useful/ETA下界预判优先，仍保留96检查/32结果及原掩体、路线、占位、暴露、开火门；4测试 | 传输断联后恢复续做，24步 |
| task-12 P3侧探 | astra-p3-exposure | astra/p3-exposure `21c677b` → `5b508cb` | `PeekController`等价细化firingPoint/protection原因且不改布尔门；`TEAM_EXPOSURE_RECHECK_REJECTED`、EARLY/attempt诊断补充；4测试 | 26步 |
| task-13 P4 CQB | astra-p4-cqb | astra/p4-cqb `6e61902` → `d295962` | `physical`原shared门等价并附证据类型；CQB接触/结束/拒绝诊断区分hazard_filtered/team_unlinked/separated/contact_unconfirmed/participant_lost/evidence_lost；3测试 | 约29步 |

- `astra-p2-next`曾报`TRANSPORT`（第15步，约62%上下文，最后动作是隔离树构建）；其会话恢复后已自行续做、重跑真实构建并交卷，主线没有把断联瞬间当最终失败。
- 四个分支均先审核diff再cherry-pick；P1/P3/P4未改权限阈值，P2-next只改候选优先级；没有修改既有测试断言、资源、依赖或Gradle配置。
- P1 `Startup`原因码尚未接入`TeamPhaseDirector`运行日志；P2-next不能由旧日志证明命中截断；P3无真实出弹；P4真实CQB正向仍为0。任务板继续保持in_progress，不把离线增量冒充整项验收。

## 主线最终集成验证

在main含上述全部提交的状态执行：

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，BUILD SUCCESSFUL，7 tasks executed。
- **115测试套件、716项测试，0失败/0错误/0跳过。**
- `build/libs/tacztactical-0.1.0-alpha.1.jar`：**767,395字节**。
- SHA-256：`5C55239CF01B46AEFDA3086279F538D1A888094BF25E9FCDFDCD3C90ADBF8644`。
- 本地main领先origin未推送；未部署。

## 已集成版真实专服证据（第一波构建e90be6c，不含第二波后续四项）

完整原始日志：[live-p1p2-astra-integrated-7568.log](../astra/live-p1p2-astra-integrated-7568.log)。人工岛恢复端部墙真实部署line_infantry镜像后清内部墙，JVM显式`openReload=true,walk=true`；红`843e3f`蓝`d6e84a`。运行约336s到开战后约7568tick手动停：红5蓝5，红98/168、蓝65/168，红81发17中、蓝68发12中；FIRE149、TEAM_SHOT75、DAMAGE55、DEATH4、无自然RESULT。

- 本局`OPEN_RELOAD_REQUEST=0`，所以没有新增GRANT/OBSERVED/RETURN样本；不能说明返程成功。
- 新增`TEAM_COMMAND_GAP=742`真实生效：红`843e3f` `LOADED_MAGAZINE=298`、`EMPTY_MAGAZINE=72`；蓝`d6e84a` `LOADED_MAGAZINE=297`、`UNFIT=75`。同一局`TEAM_DECISION_TRACE=761`，`TEAM_RECOVERY=1`。示例红MG最终`rounds=0,reload=false,canFire=false,fit=true,resource=EMPTY_MAGAZINE`；这只证明无指挥期间逐人资源可观测，不证明自然终局改善。
- 原始日志是持久追踪按局切片，含启动与最后手动停服前事件；未记录`ARENA_RESULT`，不能从缺事件推断自动超时或自然胜负。

## 仍需主线的验收

1. P1：合法健康窗口下真实`RETURN_REQUEST/START/TICK→IN_RANGE或ARRIVED→正常复出FIRE`仍待取得；现有仅受伤撤销+物理增弹样本，超时/覆盖丢失/计划切换等需更多真实或回归边界。
2. P2：用最终构建多局至明确终局，采集新`TEAM_COMMAND_GAP`并核对恢复候选优先后`TEAM_RECOVERY_MOVE_DENY`/派遣/到达/出弹；当前不能声称静默比例或非超时终局提高。
3. P3：按同遭遇/成员/计划/目标关联`TEAM_EXPOSURE_OFFER_ACCEPTED→attempt SHOT/LAST_SHOT→TEAM_SHOT→DAMAGE`；真实正向仍0。
4. P4：在真实硬柱/相邻掩体场景保持合法枪线和焦点验证CQB_CONTACT/PLAN/assigned→合规separated或实际近距SHOT/LAST_SHOT+DAMAGE；真实正向仍0；最终成品验收未完成。

## 最终集成版（d295962，含第二波全部四项）两局真实回归

以下两局均运行在已合入全部Astra增量的main代码（JAR 767395字节/SHA-256 `5C55239C…BF8644`），不是第一波e90be6c那份旧运行。相同人工岛恢复端部石墙→真实部署→清除内部墙→JVM显式`openReload=true,walk=true`；运行约426/426s后手动停服，均无自然`ARENA_RESULT`，不能当超时或自动终局样本。

### 第1局：line_infantry镜像

原始日志：[live-final-integrated-8659.log](../astra/live-final-integrated-8659.log)。红`82d5d0`蓝`855cbe`，开战约8659tick：红4蓝6、红70.75/168蓝111.50/168、红68发9中蓝110发17中；`FIRE=178, TEAM_SHOT=136, DAMAGE=50, DEATH=4`。

- `OPEN_RELOAD_REQUEST=17`，全为蓝MG `NO_COVERAGE, cover=UNAVAILABLE, safe=true`；`GRANT/END/OBSERVED/RELOAD_START/RETURN_*`全0。
- 无`TEAM_EXPOSURE_OFFER_ACCEPTED/RECHECK_REJECTED/EARLY`、无`CQB_*`；新增P3/P4细分诊断本局没有被实际走到，不能据此说验证过它们的分支。
- `TEAM_COMMAND_GAP=840`：红`82d5d0`有弹254/空匣82；蓝`855cbe`有弹336/空匣84/`UNFIT`84。`TEAM_DECISION_TRACE`中红NO_COMMANDER419、蓝NO_COMMANDER416；多数时间已失去队长，双方后期靠既有自主/残余行为仍有真实射击，但不是团队指挥授权续战。
- `TEAM_RECOVERY_MOVE_DENY=2`：红`FILTERED_CANDIDATES`（protectedStarts0/exposedStarts7/candidates5/etaReject5/checks0），蓝`COMMAND_OR_DANGER`。没有到达P2-next优先候选扫描的正向证据。

### 第2局：assault镜像

原始日志：[live-final-integrated-assault-8671.log](../astra/live-final-integrated-assault-8671.log)。红`dde26b`蓝`f1cc38`，开战约8671tick：红3蓝4、红61/168蓝96/168、红51发12中蓝115发19中；`FIRE=166, TEAM_SHOT=154, DAMAGE=56, DEATH=7`。

- `OPEN_RELOAD_REQUEST=24`全部未GRANT：蓝MG `HARD_COVER_FIRST cover=REACHABLE safe=false`2次、`NO_COVERAGE cover=UNAVAILABLE safe=true`14次、`BUSY cover=UNAVAILABLE safe=true`1次；红CAPTAIN `NO_COVERAGE cover=UNAVAILABLE safe=true`7次。`GRANT/END/OBSERVED/RELOAD_START/RETURN_*`全0。
- 无`TEAM_EXPOSURE_*`接受/重检/early事件、无`CQB_*`；不能用这局的普通交火冒充侧探实弹或CQB正向。
- `TEAM_COMMAND_GAP=339`：仅蓝`f1cc38`采样，有弹255/空匣83/`UNFIT`1；红`dde26b` `TEAM_DECISION_TRACE`重点为`NO_ACTIVE_FIRE=430`而非NO_COMMANDER，说明“有指挥但现计划未产生有效火力”与“已无指挥”必须分治；本局仍有166次FIRE，不代表已解除静默。
- `TEAM_RECOVERY_MOVE_DENY=557`：`NO_COVER_CANDIDATE=546`、`GUN_OR_PEEK_BUSY=11`。这些被记录行的`checks/candidates`最高均为0，不能声称新优先级改变过某次真实候选扫描，也不能证明候选截断是两局后段静默原因。P2-next现有离线回归只能证明边界正确，真实收益仍未证。

两局合计：最终集成版有真实FIRE344、TEAM_SHOT290、DAMAGE106、DEATH11与持续可观测战斗；但OPEN_RELOAD复出、P3侧探实弹、P4 CQB正向均为0，P2自然终局/持续团队循环仍未证。目标继续保留active，任务板不以离线测试标完成。
