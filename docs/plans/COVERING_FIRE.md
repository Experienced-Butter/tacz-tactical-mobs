# 推进前的粗略压制/队友掩护射击

## 用户问题

“在没有到达武器优势范围的时候双方都不开火，但是正常情况此时应该直接粗略射击进行压制，而不是啥也不干。蓝队推进的时候也没有队友压制。”

前期ADS/散布修复已让具名瞄准更集中（r54–r58具名瞄准42/61等且adsReady全真）；但射控原先要求个人直接射程内真实可见sight才进入`FireControl.fire`，`fireSuppression`只在正式SUPPRESS/OVERWATCH职责已有目标时使用。推进端尚未进有效射程时没有新的“掩护推进者”职责，于是双方在接近阶段沉默。

## 最小实现

- `CoveringFire`（纯策略）：每小队一条补充压制射道，不取代正式计划/具名瞄准/最低火力。
  - Gun资格：MACHINE_GUNNER/RIFLEMAN、空闲、静止、fit健康（外部已排除wounded/reloading/hurt）、真实READY、弹匣合法>0；实际武器/ADS仍由FireControl/TaCZ负责。
  - Report：必须同队当前真实焦点且观测在20tick内；无报告/过期/换焦点不触发。
  - Demand：`advancing(previous,feet,report)`要求真实水平步长0.04–1.5且朝同一报告点的距离减少至少max(.03,步长*.35)；纯移动意图、侧移、后退、停滞或目标朝自己走来都不触发。由`TeamPhaseDirector.advancingAlly`逐小队检查真实位置/是否受伤/换弹/恢复/机动/支援站/长枪租约；要求确实有队友在向当前观测推进。
  - Envelope：超出自己当前直接射程，但在MG+20格/步枪+18格且总≤70格的粗略压制包线；短枪/其他角色不加入。
  - Budget：一次只给一个小队/机会；默认5tick间隔再连续3发后冷却16tick；只有真实FireControl.SHOT/LAST_SHOT才推进预算，WAIT/失败不消耗；另一把枪优先下一次机会（同枪需额外间隔3），不改变具名瞄准冷却/连发。
- `FireControl.fireCovering/fireSuppression`：沿用真实枪况、弹耗、冷却、瞄准请求、区域有界散布、真实射线/安全线/友军阻挡检查，日志`intent=SUPPRESSIVE, aimSource=COVERING_FIRE`（或DIRECTIONAL非该路径），记录真实aimError/spread/ads状态；不写TEAM_SHOT、不满足最低火力/支援回执、不伪造命中。旧具名瞄准仍走ADS门。
- `TeamPhaseDirector.coverAdvance`：只在个人近防、真实移动、peek、正常named shot都拒绝后的最后补充路径；要求arena/managed/非emergency/无正式plan/无其他租约/当前静止/非prone/健康无伤压/已观测敌点/真实安全lane；`raise`后复核真实枪况/弹量/冷却、`fireCovering`，随后清掉aim/burst不计入named aim。

## 验证与边界

代理草稿被平台INVALID_REQUEST中断后主线修复旧源码断言兼容并新增`CoveringFireTest`3项：资格/包线、真实推进/报告/lane门、预算与仅实弹消耗及轮换；全量工作树构建随后由主线重验。未实机；需r59观察推进窗口是否真实出现`COVERING_FIRE`/SUPPRESSIVE与`SUPPRESSIVE`回执、蓝队前出是否有队友压制、具名ADS比例不回退，同时检查是否误消耗弹药/压制抢正式任务；若`shoot`补丁调用路径/`plan != null`等门使真实触发率低，需据实继续，不把纯策略测试当实机通过。

## 主线独立构建与r59实机

主线 `1f78339` 强制离线 `test build --rerun-tasks`：exit 0，**162套件/982项**，0失败/错误/跳过；JAR977339字节，SHA256 `FC7CC7559CF54FB4A1AF5CAD2C73371EF06F6B4B987E35AFD3F045C753FAD5DB`。

r59干净超平坦自然局 `docs/astra/visible-r59-covering-fire-0ee5c0.log`：**BLUE_WIN1790，红2/蓝3，红撤退**；红29发/蓝62发。`COVERING_FIRE=38`，真实开火者：红MG `4c8458` 8发、红步枪`cc4f71` 5发；蓝MG `ced706` 5发、蓝步枪`44b621` 20发。日志例：红MG tick1573对远焦点reportAge1 directRange46发射SUPPRESSIVE `aimSource=COVERING_FIRE`，弹药roundsBefore 75→74→73；蓝MG同 tick1577向红焦点发射压制，蓝步枪随后多次在真实队友推进时向报告点区域压制且弹药逐发递减。双方都出现推进期队友掩护射击，且日志明确记录mover（真实前进队友）、focus、reportAge、directRange、intent=SUPPRESSIVE、result=SHOT、roundsBefore/aimPoint。

精确瞄准比例仍保留：成功FIRE 91 = AIMED_FIRE28（全部adsReady=true）+ SUPPRESSIVE39（38 COVERING_FIRE区域弹+1 AREA_POINT）+ DIRECTIONAL_FIRE24（短枪近距）。`AIM_ADS_WAIT=0`；26次具名ADS/压制真实。`CLOSE_THREAT=3`、`REAR_STEP=1`、`SUPPORT_STATION_RUN/END=11/11`，说明反突击/支援站/ADS与区域压制并存，没有回到“瞄准则散布巨大”或“没进射程双方全沉默”。具名瞄准仍约28/91(31%)，比r58 69%低是因为本局区域压制大幅真实启用；两类意图明确分开，非把区域弹冒充瞄准。

边界：r59红方仅29发、蓝62发，蓝区域压制多；这是单局战术结果，不据此调平衡；后续仍需多局检查压制弹是否过量（蓝步枪20发区域弹较多）、是否有效逼制/误耗弹及掩体朝向缺陷（截图一兵站在掩体前方的问题另案尚未修）。
