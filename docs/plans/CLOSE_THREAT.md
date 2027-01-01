# 明显更近的真实威胁优先于远焦點：r56/r57

## 证据

r56 `5c0910` 蓝ASSAULTER 28发存活；r57 `72b3b2` 蓝ASSAULTER 24发存活。r57 `72b3b2` tick354已到红MG `2a0765` 约23.54格、tick388在19.50格以真实ADS具名瞄准MG，MG390–396受击、398死仍0发/75发；随后tick445–453在19.17格打红RIFLEMAN `7a9bf6`（0发/满30，455死），tick482–486在16.39格打红RIFLEMAN `e73d3e`（0发/满30，487死）；红MG/步枪READINESS仍只有OUTOFRANGE。旧`RearAmbush.RANGE=16`无法覆盖19.5格攻击；`rearCheck/mayDefend`又对受击后`threatUntil`、`pinned`、正式plan/order等一律封门，真正受害者反而不能自卫。

## 修改

- `RearAmbush.RANGE`扩到 `ThreatPriority.EXIT=26`，仅用于新`intercept`的直接目视/受击威胁扫描；共享线索/侧步距离仍保持原`LOCAL=16`，不放宽无视觉接触的共享/移动范围。`see`始终要求真实已加载、真实距离、真实LOS、自身视锥及可检测范围；`visiblePoint`验证真实安全射线。无视觉受击仍只给冻结方向提示，最多10tick，不能变成目标坐标/开火。
- 新`CloseThreat`纯策略：
  - `response(verified, now, threatUntil, pinned)`：仅本tick已由`RearAmbush.owns`验证的私有近身自卫视态返回`PRIVATE`，可在受击/近失弹/team threatUntil压力下不中止；其他情况仍按旧`BLOCKED/NORMAL`规则。
  - `idle(planned,current,order)`：无计划时无正式order；有计划时只允许“仍有效且当前计划中、duty=OVERWATCH、profile=STATIONARY、无destination”的静止值班枪响应，不抢移动/开火/最低火力职责。
  - `outranks`：仅新鲜、eligible、非侧后peripheral且真实安全线的候选；较远焦点需至少近5格（≤3格时近2格）才胜出；无焦点/过期焦点也可。每tick重新核验同敌/同焦点（`Lock.matches`），不跨缺帧持有。
- `RearAmbush.intercept`：每4槽扫描真实可见更近者，或受击追踪真实同敌；只有真正目标在范围内、更近且真实安全线才建立本tick私有lock，调用原`engagePersonal`走真实姿态/瞄准延迟/原生ADS/射速/弹量/冷却/冷却/友军安全；不生成TEAM_SHOT/最低火力/支援回执。若看不见只朝量化受击方位转向。
- `TeamPhaseDirector.closePost/closeGun`与`mayDefend`：为上述已证实`PRIVATE`视态提供紧约束静止自卫路径；仍要求arena/managed、非emergency/撤退/等待/暂停/恢复准备/装填/引导前摇/撤退治疗/重伤/移动租约/支援站/长枪/观察占用/peek/CQB，真实`fit`、可射击、未冲刺、导航已完成、HazardSensor冷却、武器可用、真实ADS/准星等由原FireControl继续决定。普通pressure/pinned旧行为保留；只有`PRIVATE`验证路径豁免停火等待。`engagePersonal`对close不占`opportunity.claim`回执。
- 保留旧FireControl源码结构/断言顺序与`PersonalThreat.owns(Sight,long)`兼容重载；修复草稿中5个旧边界断言失败。

## 验证

代理草稿被平台INVALID_REQUEST中断后主线修复并新增`CloseThreatTest`3项（verified PRIVATE在压力下、未验证仍BLOCKED；近5格/射程/安全/peripheral约束；lock同tick同敌同焦点与idle边界）。主线将在合入后跑全量离线 `test build --rerun-tasks`，结果另记。

未实机；需真实r58观察`CLOSE_THREAT`日志、红方在约20格受击/可见更近敌时是否先于死亡开始真实ADS开火、旧Outofrange焦点是否被压过、无LoS不误报；保留r54–r57已验ADS/SupportStation/后防/撤退不回归。若仍不能及时开火，需查是扫描时机、`see`检测还是ADS延迟/实际受击触发计数，不可仅凭纯策略宣称已修。

## 主线独立构建与r58实机正例

主线 `d2f59f1` 强制离线 `test build --rerun-tasks`：exit 0，161套件/979项，0失败/错误/跳过；JAR969294字节，SHA256 `C3A220169C835D42A8A5572A1EBDB32B39FFBEC898379F00D20764A4C04F897B`。

r58干净超平坦自然局 `docs/astra/visible-r58-close-threat-77c12c.log`：**RED_WIN1292，红1/蓝0**；红34发23中、蓝27发18中；`CLOSE_THREAT=4`、`REAR_CHECK=6`、`REAR_STEP=1`、`SUPPORT_STATION_RUN/END=6/6`、`AIM_READY=15`、`AIM_ADS_WAIT=0`。42次具名AIMED_FIRE全部`adsReady=true`，另有SUPPRESSIVE 8（7 ADS）、DIRECTIONAL 11（短枪近距）且无ADS等待停火。

- 红MG `cfe0cf`：`CLOSE_THREAT`记录距25.89与19.18格的蓝突击手，而远焦点约55格；随后以真实M249 `AIMED_FIRE adsReady=true`在20.6–22.1格对蓝突击 `979a6f`连打5发（实际误差0.50–1.43°），该蓝突击手tick328阵亡。
- 红RIFLEMAN `323811`：`CLOSE_THREAT`记录21.50格更近蓝突击、远焦点57.12格；真实M4A1`AIMED_FIRE adsReady=true`对蓝突击 `64a967`连打5发于16.8–21.0格（误差0.11–0.77°），该蓝突击手tick374阵亡。r58全部三名蓝ASSAULTER均在自然交战中阵亡，红方仍有1人存活获胜，未再出现README“明显更近但0发/OUTOFRANGE”的同一死法。
- 蓝MG `29e048`还有一次真实`REAR_STEP`侧移（pos9.49,83.96→goal11.50,83.50），证明后防真实换位链也能触发；双方死亡/受伤/撤退/真实换弹链继续运转，无长静默停滞。
- 结论边界：r58验证“真LOS、明显更近（约17–26格）的蓝突击手会被真实私有近防选中并以ADS实弹接战”，不是墙后感知；但这是单局正例，不保证所有地图/几何/多敌同时出现都能赢，仍需更多实机回归平衡与长期覆盖。
