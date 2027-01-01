# 瞄准射击与可见散布审计（r52/r53）

## 用户问题与日志答案

“到底还有没有瞄准射击？怎么子弹散布这么大，不像瞄准时的散布。”

有真实瞄准射击，但最近两局可见实弹中大量并不是瞄准弹：

- r52成功FIRE 145：AIMED_FIRE 87（均具名 `victimAim`）；DIRECTIONAL_FIRE 33（`visibleTarget=false, spreadDegrees=3.50`）；SUPPRESSIVE 25（3.50/3.85/4.20/4.55/4.90）。非瞄准58/145≈40%。
- r53成功FIRE 79：AIMED_FIRE仅21（均具名）；DIRECTIONAL_FIRE 30（短枪在targetDist约52–56格对方向射击，spread3.50）；SUPPRESSIVE 28（3.50–4.90）。非瞄准58/79≈73%，瞄准弹只占约27%。

旧 `FireControl.fireSuppression/fireDirectional` 有意随机偏航 ±(3.5→8.5)°、俯仰×0.45，所以视觉上必然大片散开；短枪在50+格对空方向仍会实际发射。旧 `AIMED_FIRE` 还叠加 `AccuracyModel` 基础0.18–1.7°与距离/移动/瞄准/可见度/压制/受伤/走射/后坐力，最高10°；例如MG稳定45格基础约3.3°，连射后坐力可到5.3°，确实不像机瞄/ADS的散布。旧AIMED_FIRE日志没有采样误差，无法从实机区分两类。同时旧 `TaczGunAdapter.setAiming` 仅看data holder请求标志，不等于枪械脚本实际选择AIM/ADS散布。

## 修改

- `AccuracyModel`：AI角度误差上限从10°收紧为2.25°；基础角色误差降至0.08–0.38°，稳定/充分瞄准/清楚/静止的步枪与MG短点射目标约0.3–0.75°盘半径，并按距离、移动、准备时间、能见度、压制、受伤、受伤/走射、后坐力真实递增；极端失能/非法输入仍可达2.25°上限。警告弹仍强制8°偏移且绝不实弹。为非瞄准区域压制提供 `sampleArea`：水平半宽2.6–4.0°、俯仰×0.45，连发不无界增长。保留历史 `legacyErrorDegrees` 仅给 `EngagementBand` 旧站位带计算，避免收紧精度无声改变既有定位带/旧测试。
- `TaczGunAdapter.ads(mob)`：读取TaCZ `isAiming`、`getSynAimingProgress`、`InaccuracyType.getInaccuracyType(mob).isAim()`；`Ads.ready` 必须三者同时满足真实ADS（aiming、progress精确1、aimSpread）。`FireControl.fire` 在扣扳机前验证；未就绪则通过TaCZ重新请求aim并等待，绝不制造进度/在修复tick开火。AIM_FIRE日志新增 `adsProgress/adsReady/aimSpread/aiming/aimTicks/spreadDegrees/aimErrorDegrees/aimYawDegrees/aimPitchDegrees`，记录真正发送给TaCZ的角度采样。
- `FireControl.fire`：直接瞄准使用新 `AccuracyModel.sample`；`suppress` 使用有界area采样；真实最终射线统一复核 lane（不再只对部分场景检查）。日志 `intent` 仍区分 AIMED_FIRE / SUPPRESSIVE / DIRECTIONAL_FIRE；压制/方向弹使用 `aimSource=AREA_POINT`，不伪装具名瞄准。
- 短枪方向/压制范围由原来的竞技场视线范围收紧到自身有效射程+6（ASSAULTER默认27、SHOTGUNNER18；可用系统属性 `tacztactical.shortAreaFire` 关掉）；50+格短枪不再产生方向实弹；跨出范围不再走fireDirectional；`fireSuppression` 必须通过 `areaAllowed`，狙击/赏金首轮警告弹不能借压制绕过。

## 验证

隔离运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`。首次草稿暴露2个旧断言兼容问题：`EngagementBand`定位带被新精度推到射程上限、极端非法输入未达到新上限；已用历史误差尺度仅为定位带兼容、并调高非理想罚项使最坏输入达到2.25°。最终 **exit 0，158套件 / 963项，0失败/错误/跳过**；JAR932981字节，SHA256 `FFD06A1AC13A20CBA129FA9D759FC2A347F7F56467BFC49B279B93B254B35CDE`。

新增 `AimSpreadTest` 7项：稳定短点射紧但非零；早瞄/移动/受伤/后坐力仍降精度且cap2.25；operator请求标志不等于原生ADS；警告弹不借area live；区域弹有界且非AIMED；两路短枪超距拒绝含伤员压制；源码边界核对FIRE日志使用实际采样。旧测试未改。

未实机；无法离线确认TaCZ原生枪械脚本对各枪的AIM inaccuracy倍率、AI实际ADS进度与每发弹道分布。必须真实r54核对 AIMED_FIRE 日志 adsReady 是否成立、AIM_ADS_WAIT频率、真实命中/视觉散布与压制职责是否保留；若AI无法达到progress=1，需回退识别TaCZ NPC可用AIM状态而不能假装有瞄准射击。

## 主线独立验证与r54/r55实机

主线 `a031d29` 强制离线 `test build --rerun-tasks`：exit 0，159套件/971项，0失败/错误/跳过；JAR952710字节，SHA256 `B9CA2BF16B45CE2D0937649299EF003F6A1A8FFB7B04B71F4A6503387D505238`。

- r54干净超平坦自然局（`docs/astra/visible-r54-ads-station-87ac94.log`）：RED_WIN483，红7/蓝1，蓝撤退；成功实弹60 = AIMED_FIRE28 + DIRECTIONAL_FIRE17 + SUPPRESSIVE15。**28/28瞄准弹均 `aiming=true, adsProgress=1.00, adsReady=true, aimSpread=true`**；实际AI瞄准盘 `aimErrorDegrees` 0.28–1.77°，日志逐发记录采样角。`AIM_READY=4`、`AIM_ADS_WAIT=0`，没有因ADS门槛停火。方向弹例：Glock在26.83格、spread2.60、`aimSource=AREA_POINT`；旧的52–56格短枪3.5°方向弹不再出现。压制区域半宽2.60–4.00°，不再旧3.5→8.5°无界增长。
- r55（`docs/astra/visible-r55-ads-station-503210.log`）：BLUE_WIN601，红2/蓝5，红撤退；成功实弹35 = AIMED_FIRE16 + DIRECTIONAL_FIRE13 + SUPPRESSIVE6；**16/16瞄准弹adsReady=true**，实际误差0.17–1.12°，`AIM_READY=9`、`AIM_ADS_WAIT=0`。两局都自然短局结束，无停滞。
- 两局证明真实TaCZ NPC AIM progress/classifier可达且ADS门槛有效；但采样随机命中率、原生每枪散布倍率与更多武器的视觉手感仍需更多实机。SUPPRESSIVE/DIRECTIONAL仍是有意区域弹，不应描述成精准瞄准。
