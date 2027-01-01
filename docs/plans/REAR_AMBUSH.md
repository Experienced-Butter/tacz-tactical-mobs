# r55：后方被近身渗透时的定向、接敌与小幅换位

## 证据

`docs/astra/visible-r55-ads-station-503210.log`：蓝SHOTGUNNER `4a2d7c`从z73渗透到红后方z49，先后在10.5格击杀0发满弹红MG `0e3c3c`（受击tick369、死407），6–7.5格击杀红RIFLEMAN `832f11`，6–10.7格射击红CAPTAIN `9ee38a`。红MG死前READINESS还只有OUTOFRANGE，红步枪/队长被自己的后方掩体挡住`DIRECT_NOLOS|AREA_BLOCK`。AIM ADS正常，非散布问题。

根因：`PersonalThreat`只从当前视锥内可见敌人选目标；MG受击后没有把攻击者方向变成可执行近防证据，步枪/Captain被一格掩体挡LoS时也只能继续WAIT/等远端FORMAL计划，没有局部的真实换位寻找射线。

## 设计

- `RearAmbush`：只对RIFLEMAN/MACHINE_GUNNER/CAPTAIN、空闲/健康/真实READY/有弹且非换弹/奔跑/危险/正式职责占用者生效；每次执行前仍通过`rearCheck`核对无正式plan/order、恢复/观察/装填/撤退/支援站/长枪租约等不占用。每小队一个`Board`额外响应者；直接受害者不占位置。
- 信息：仅真实命中该成员的arena事件向`RearAmbush.hit`提供攻击者UUID与8向冲击方位；若本人到攻击者真实LOS≤16则共享方向点，并只有本人看见（同向视锥+LoS）才共享真实眼位。无LoS只允许本人朝量化方向转向，绝不共享隐藏实体坐标；目标解析必须`level.getEntity`真实加载/存活+本人真实视距/LoS，不缓存跨tick活目标，不凭空开火/不写FIRE/TEAM_SHOT。
- 选择：优先真实视觉同敌手近敌；受击但无视觉时先用方向提示转向并等待真实看见；视觉消失后不刷新为假目标，超过10tick(冲击)/24tick(视觉)过期。无受击/接触/真实 leth<报告时不触发。
- 换位：仅当已有真实视觉线索、未卧倒且出现侧后/一格硬掩体遮住射线时，向左右1–2格同高候选试位；要求新位置到线索有真实安全射线、到敌距离不明显更近、真实原版短路径≤2.5格/≤4节点、全部同高、安全无碰撞/无液体/有支撑/无危险，再真实WALK移动；不弃守远位、不冲脸、最多14tick临时步骤。无真实路径/遮挡仍不移动。正式任务/重伤/换弹/冲刺/钉死/危险等清除租约。
- 接入：`Perception`确认命中后记录方向/LoS；`PersonalThreat`新增受限`closeSight`状态供真实看见后的个人瞄准；`TeamPhaseDirector.rearCheck`在所有正式owner之后，以原`engagePersonal`走真实姿态/ADS/准星/冷却/弹药/友军安全，仅用于空闲成员。没有独立换弹/伤害或假回执。

## 验证与边界

`RearAmbushTest` 5项：r55 MG受击转向先于远OUTOFRANGE且需要新真实视觉；r55 6.1/7.5/6.7/10.7格一格掩体可用≤2.5格真实侧步清LoS且不前进；无证据/隐藏命中/过期/未来/远处报告不触发；伤亡报告仅一个响应者；不得抢正式职责或绕过健康/弹量/枪种/换弹/安全门。

代理初跑报告160套件/976项全绿（JAR962905字节）。主线需独立重跑/实机确认接线是否在r55无正式计划窗口真正触发`REAR_CHECK/REAR_STEP`与ADS实弹；若正式plan长期占用仍可能不触发，需据实继续，不可把纯策略测试当实机通过。代理被平台INVALID_REQUEST中断，主线补文档、提交与验收。

## 主线独立验证（r56/r57）

主线 `1ad8618` 强制离线 `test build --rerun-tasks`：exit 0，160套件/976项，0失败/错误/跳过；JAR962878字节，SHA256 `0E79218CB0B2E29C52635D61ECFF83F12AFCB9A1F06BC0D457839AD24239A83E`。

- r56 `docs/astra/visible-r56-rear-ambush-b67244.log`：BLUE_WIN528，红0/蓝5。`REAR_CHECK=1`（红RIFLEMAN d910cb在收到真实受击方向后生成了近防检查，visual=false），但`REAR_STEP=0`：只有受击方位、没有真实近距LOS，因此没有穿掩体移动；随后红方多人重伤撤退，该响应者阵亡。`AIM_ADS_WAIT=0`，26次瞄准全部adsReady=true，SupportStation RUN2，无停滞。
- r57 `docs/astra/visible-r57-rear-ambush-ae1ae7.log`：BLUE_WIN488，红1/蓝5红撤退。`REAR_CHECK=0/REAR_STEP=0`（本局未进入该触发窗口）；13次瞄准全部adsReady=true，`AIM_ADS_WAIT=0`，SupportStation RUN1。
- 这两局证明新后防逻辑在真实r55类受击事件可触发一次方向检查，未进行无视觉穿墙或假开火；但两局都未出现已见近距侧后威胁后的`REAR_STEP`和真实反杀，红方仍输。不能宣称“红方发呆”已被完全修好：需要构造/等到真实后防换位正例，继续核对正式计划、威胁计时和近距视觉触发窗口；当前仅证明无回归与首次真实触发。
