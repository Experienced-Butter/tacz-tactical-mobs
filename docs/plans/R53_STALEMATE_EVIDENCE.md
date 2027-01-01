# r53干净场：首轮突击无后方火力支援，随后楚河汉界

## 用户观察与建议

“第一轮突击的时候背后的长枪没有掩护，突击完了之后就是截图里的楚河汉界。我觉得可以在长时间有敌人但是无交火的时候检查更大范围的掩体并作为预期掩体。”

## 实机条件与原始证据

- 主线 `273555a`（含r52窄接替窗口 `37ab120` 的cherry-pick）最终JAR930369；干净超平坦场地与r52相同，部署仍红z51–55、蓝z101–105，无分割队墙。
- r53 红 `0c06d9` 对蓝 `1ede8d`，line_infantry 7v7；玩家在线。因约tick908后长期无新增实弹，主代理在约tick2930后 `arena stop`，未记录结果。完整原始trace：`docs/astra/visible-r53-stalled-cover-0c06d9.log`（6181行）。

## 关键事实

- 至tick412共5人死亡：红SHOTGUNNER e6821d257、ASSAULTER aaaec3313；蓝SHOTGUNNER09da48271、ASSAULTER792829311、ASSAULTER7a12e2412。之后红5蓝4持续约2500 tick无人再死，分界停在中线两侧。
- 红最后成功FIRE：ASSAULTER7fcd5c最后tick642，d=64.64，位置最终约(12.50,40.19)，重伤/失能记录 `fit=false HEALTH|DIRECT_NOT_SAMPLED|AREA_NOT_SAMPLED`，余17发；RIFLEMAN d0d60d最后tick411，最终(19.47,51.26)，6发、余24；蓝MG1bb3d2最后tick908（d=45.53、余65，末态SPRINT/OUTOFRANGE）。自tick908至停止无新增实弹。
- 后方健康满弹却长期超距：
  - 红CAPTAIN8226b4 (11.49,49.73)，rounds30，fit/ready true，0发，OUTOFRANGE；
  - 红RIFLEMAN f96b26 (-2.76,50.88)，30发，fit/ready true，0发，OUTOFRANGE；
  - 红MG2b7a76 (23.45,52.23)，75发，fit/ready true，0发，OUTOFRANGE；
  - 蓝CAPTAIN843129、RIFLEMAN7b11f6、RIFLEMAN3660f0均满弹30、fit/ready true、0发、OUTOFRANGE，停在z105–107。
- 新接替补丁 `REAR_RELIEF_ADVANCE=0`，没在真实r53命中：虽然红方有 `ORDER ... FLANK ... reason=stalled_bound` 共17次（tempo PRESSURE），但 `disabledElement` 要求失能机动成员满足 `wounded.active() || !fit` 的组合；红ASSAULTER7fcd5c存活且fit=false HEALTH、却不在 `wounded.active`，使整组“全部失能”判定失败。并且红方后期没有前出到z72附近的实体屏障（最后一个突击手已退至z40），`reliefLimits` 要求非空前出screen，也无法开窗。该补丁窗口过窄且依赖特例，不可当作r52/r53已修。
- 首轮攻击时红长枪停在后方约z50左右、全为OUTOFRANGE，未能以压制/掩护支援前出突击；战斗停滞后双方都留在现有掩体附近，没有向战场中部更广范围寻找可执行的预期掩体/射位。

## 新方向

不再继续堆叠“全体机动组重伤/死亡且正式stalled_bound”这种窄条件。按用户建议，围绕“长时间存在真实敌情但无交火”设计通用、可测、最小安全的解僵：允许在真实已观测敌情/可加载世界里扩大掩体/预期射位的检查范围，为健康有弹后方兵员选出真实可达、与敌有真实LOS/有效射程的下一站位并接替推进；首轮突击时后方长枪也应有可执行掩护射位，不能一直超距旁观。仍需保留r51防低威胁长枪前伸贴脸、r52防掩体不可达空转、真实弹药/冷却/换弹/路径/LOS/友军安全与既有正式职责/重伤/独存/普通怪/12人策略；不得全局加速或造假。
