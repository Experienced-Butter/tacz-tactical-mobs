# 掠夺者持枪与探头动作：YSM / TaCZ 取证和接线边界

**结论：不引入 YSM。** 项目目标是 MC 1.21.1、NeoForge 21.1.228、TaCZ 1.2.0-hotfix2、Java 21。YSM 的官方持枪联动确实存在，但核实到的是玩家模型上的动作选择器，不是为任意 `LivingEntity` 安装玩家骨架的公共接口。项目保留 TaCZ 枪械、原版掠夺者模型和物品层，独立实现短时、只读的姿态叠加。第二阶段已新增载荷、渲染注册及服务端 Hub；战术调用点与游戏验收另计。

**许可复核：仅事实性研究和公开接口引用，无上游代码或资产复制到实现、测试或发行物。** 文中的上游类名、事件名、文件路径和查询名仅用于核查来源。项目没有引入 YSM 依赖、二进制、资源名称绑定、Java 实现片段、模型、纹理、控制器、JSON、关键帧或曲线参数表。姿态、动作预算、网络协议、渲染桥和测试均独立编写；原版模型部件名来自 Minecraft 自身接口，TaCZ 仅通过已配置依赖的公开 API 使用。下表三种许可不可互相替代：代码默认授权不涵盖内置资产，单一默认资产的声明不能授权发行包，发行元数据也不能改变独立上游文件的声明。忽略的本地研究材料不属于源码或资源集，不应打包、上传、提交或随整目录分发。

## 版本与许可：三件事分别看

| 对象 | 核查结果 | 对本项目的含义 |
| --- | --- | --- |
| [官方仓库，固定提交 9f11443f7262b5173316fcd84850b70ba7be7ff2](https://github.com/YesSteveModel/YesSteveModel/tree/9f11443f7262b5173316fcd84850b70ba7be7ff2) | `dev/1.20`；[gradle.properties:6](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/gradle.properties#L6) 为 `3.0-snap4-forge+mc1.20.1`；[README:3–7,19–27](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/README.md#L3-L27) 明示 API 未冻结，原创代码默认 [Apache-2.0](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/LICENSE)，另有例外 | 不是本项目加载器/版本；只研究架构，不复制实现。不能推定发布的所有旧版也采用该许可。 |
| [该提交的默认模型清单](https://raw.githubusercontent.com/YesSteveModel/YesSteveModel/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/resources/assets/ysm/builtin/default/ysm.json) | `metadata.license.type` 为 `CC 0`，动画作者见 `metadata.authors`；玩家动画分组引用枪械动画，玩家自定义控制器列表为空。`origin_ver: 2.6.5` 是资产属性，不是发行版源码证明 | [NOTICE:3–34](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/NOTICE.md#L3-L34) 要求逐资产看声明。未导入模型、贴图、关键帧或第三方代码。快照内嵌修改版 GeckoLib 3、Mocha 等（各自 MIT），另有配套 native 项目；不是简单安装新 GeckoLib 即可替代。 |
| [Modrinth 官方项目元数据](https://api.modrinth.com/v2/project/yes-steve-model) / [可安装发行版](https://modrinth.com/mod/yes-steve-model/version/HZWaR0LY) / [发布 JSON](https://api.modrinth.com/v2/version/HZWaR0LY) | 查询时项目 `86xjpqqS` 标 `LicenseRef-All-Rights-Reserved`，`source_url` 为空；2026-04-22 的 `2.6.5-neoforge+mc1.21.1`，文件 `ysm-2.6.5-neoforge+mc1.21.1-release.jar`，`dependencies: []`，更新说明提及 TaCZ 手枪动作修复。[官方介绍](https://ysm.cfpa.team/wiki/intro/)定位为玩家模型修改 | 没有外置 GeckoLib 的声明，不等于没有内嵌依赖。未核实该二进制与某一开源提交完全对应，未下载、反编译、重打包或运行它。ARR 不等于禁止个人安装；这里没有重分发授权依据，也没有确认过的掠夺者 API。 |

取证范围：Git clone 连接重置，GitHub API 限流，改用 GitHub 仓库页的提交号、固定提交 codeload 归档中已完整传输的 Java/声明条目及 raw 清单交叉核查。归档在后续资源目录处传输超时，不是完整 checkout；没有依据未取到的内容推断发行版实现。研究缓存只在忽略的 `run/research` 下。以下上游链接均固定同一提交。

## 持枪联动具体由谁完成

1. YSM [TACZCompat:20–61](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/client/compat/tacz/TACZCompat.java#L20-L61) 检查 `tacz` 并注册事件；[TacEvent:12–47](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/client/compat/tacz/TacEvent.java#L12-L47) 监听 `GunFireEvent`、`GunMeleeEvent`、`GunReloadEvent`，请求玩家动画通道重启。这里的 reload 标志**不是发起换弹**。
2. YSM 的 `PlayerMainPredicate:78`、`MainhandPredicate:35`、`GunFirePredicate:24` 分别分发走跑、持枪和一次性通道。[TacCompatInner:101–198,224–256](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/client/compat/tacz/TacCompatInner.java#L101-L256) 读取 `IGunOperator`、实体姿态和移动量，区分持枪、瞄准、爬行及静止卧姿；一次性通道先换弹、后近战，再区分不同姿态的开火。条件匹配优先，随后按武器类别分发给代码控制器。不是 TaCZ 提供的通用 YSM 骨架。
3. [TaczBuiltinComponent:13–67](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/client/compat/tacz/TaczBuiltinComponent.java#L13-L67) 暴露 MoLang `ctrl.tac_hold_gun`、`tac_gun_type`、`tac_gun_id`、`tac_is_fire`、`tac_is_aim`、`tac_is_reload`、`tac_is_melee`、`tac_is_draw`、`tac_fire_mode`。其中 fire 查询是冷却大于零，不应当作逐发事实。
4. [CapabilityEvent:89–110](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/event/CapabilityEvent.java#L89-L110) 只为 `AbstractClientPlayer` 安装这条玩家动画能力；[ReplacePlayerRenderEvent:20–51](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/client/event/ReplacePlayerRenderEvent.java#L20-L51) 订阅 `RenderPlayerEvent.Pre`。另有[载具、投射物等独立 renderer](https://github.com/YesSteveModel/YesSteveModel/blob/9f11443f7262b5173316fcd84850b70ba7be7ff2/src/main/java/com/elfmcys/ysm/client/event/RegisterEntityRenderersEvent.java#L28-L53)，不能说 YSM 只处理玩家；泛型 `LivingEntity` 也不表示任意生物都已绑定玩家能力。没有发现一键把 Pillager 接入以上枪械通道的注册项。

## 本地 TaCZ 与 Minecraft 证据

TaCZ 路径相对 `libs/tacz-neoforge-1.21.1-1.2.0-hotfix2-sources.jar!/com/tacz/guns/`；本地源包 SHA-256 `BC8D64FD5AFE49C21A996DFAE7EFE1A10F8130A6D36F0C8CE395B2EAFE68DF76`。检索其 Java 包未见 YesSteveModel、`yes_steve_model` 或 `IllagerModel` 专用挂钩。

* `entity/shooter/LivingEntityShoot.java:145–159` 的 `GunShootEvent` 是一次触发射击请求；`item/ModernKineticGunScriptAPI.java:156–180,191–217` 按 burst 循环，`GunFireEvent` 在弹药扣除前仍可取消；一轮中的弹丸循环之后才发 **`com.tacz.guns.api.event.common.GunFirePostEvent`**，并向追踪者发包。一发霰弹的多个弹丸不是多次后坐。后置表示已完成击发流程，不是命中确认。非标准枪包若不发布该事件，不用推测性动画补射。
* `api/event/common/GunFirePostEvent.java:8–35` 不可取消；`network/message/event/ServerMessageGunFirePost.java:44–60` 也会为客户端 `LivingEntity` 发布 CLIENT 事件。**只计 SERVER 一次**，不叠加 CLIENT、扳机、声音或剩余冷却。`api/entity/IGunOperator.java:39–54` 提供同步换弹与瞄准进度；瞄准意图和进度不是同一概念。
* `api/TimelessAPI.java:207–209`、`api/client/other/IThirdPersonAnimation.java:6–28` 的确支持注册持枪/瞄准方法；`client/animation/third/InnerThirdPersonManager.java:14–36` 按枪显示配置选动画。自动调用在 `mixin/client/HumanoidModelMixin.java:14–33` 的 `HumanoidModel.setupAnim` 尾部。仅注册动画不会让 `IllagerModel` 进入此路径。
* 本机 `neoforge-21.1.228-minecraft-sources.jar` 下 `net/minecraft/client/`：`renderer/entity/PillagerRenderer.java:15–18` 创建 `IllagerModel` 和 `ItemInHandLayer`；`model/IllagerModel.java:18–38,161–185` 继承 `HierarchicalModel`，合臂 `arms` 与 `left_arm/right_arm` 互斥，`translateToHand` 只应用选中手臂。`renderer/entity/LivingEntityRenderer.java:117–145` 先 setup，再主体，再各层，最后 Post；`renderer/entity/layers/ItemInHandLayer.java:36–73` 按主手侧取枪并调用 `translateToHand`。只改 root 会让枪脱手；Pre 里改臂会被 setup 覆盖，新增普通 layer 又晚于主体。

## 可行性与接线清单

| 方案 | 判断 | 验收前提 |
| --- | --- | --- |
| 安装 YSM 2.6.5 或直接链接 3.0 开发类 | 不作为依赖 | 前者没有确认掠夺者入口，后者 Forge 1.20.1、能力/渲染体系不匹配 |
| 只注册 TaCZ `IThirdPersonAnimation` | 不足 | 还缺 Illager 触发点、撤回及分层逐发事件 |
| 原创纯 Java 时间线 + 客户端模型桥 | 推荐 | 必须另接服务器事件、同步、客户端限定的渲染入口、实机回归 |

1. 服务端以实体为单位维护 `GunnerAnimation`，时间用 `level.getGameTime()`。每 tick 汇总一次 `Intent`：隐藏预瞄 → 站/卧探出 → 到位确认；实际移动、射线检查、射击许可、连发结束、有效卧姿和换弹状态均由原有 AI / TaCZ 裁决。`shot` 只接受 SERVER 后置事件，每发递增序号；`BURST_END`、`CANCEL`、`HURT`、`COVER_LOST` 当 tick 立即撤回，保留最后一发的短后坐，不等待动画结束，不调用 `shoot`、`cancelReload` 或修改 hitbox。撤回后由 AI 明确给 `HIDDEN` / `IDLE` 解除锁定，再发起下一轮。
2. 时间预算是**视觉**参数，不是射击计时器：站姿探出 4 tick、卧姿 6 tick、确认收紧约 2 tick、单发脉冲 3 tick、快速撤回 3 tick。中途受伤从当时的露出量撤回，不会先补满探头。姿态直接使用已确认的站/卧状态，不用视觉代替实际卧倒；真实游泳、骑乘、死亡或非枪手不套用。卧姿变换、不同枪包握把位置仍需实机校准。
3. [GunnerAnimationServer](../src/main/java/com/example/tacztactical/integration/animation/GunnerAnimationServer.java) 接受 `tick(level, e.id, m.id, p, now, phase, side)`；两个末尾参数可为 null。`onShot(level, p, now)` 只接一次 SERVER 成功事件，不从 AI 射击意图补发。[单向载荷](../src/main/java/com/example/tacztactical/network/GunnerAnimationPayload.java) 仅含维度、掠夺者 id + UUID、版本及可空快照；不传玩家、小队、目标或位置。阶段/击发变化和开始追踪时发送；稳定阶段每 10 tick 心跳一次。客户端以接收时的游戏时钟为基准推进阶段，超过 30 tick 未更新短暂回退站立持枪，超过 40 tick 删除。未获服务器确认的实体直接走原版。同 tick 多发保留序号，视觉合为最后冲量，不排队延长暴露。
4. [ClientAnimationStore](../src/main/java/com/example/tacztactical/client/animation/ClientAnimationStore.java) 只在物理客户端注册 `EntityRenderersEvent.RegisterRenderers`，确认有效快照、实体身份、主手 TaCZ 枪且姿态适用，否则返回 null 走原版。替换 `EntityType.PILLAGER` 的 renderer 可能与其他 mod 竞争。对 `entity_model_features`、`epicfight` 保守跳过注册（不代表已验出冲突），也可用 `-Dtacztactical.disablePillagerRenderer=true` 手动让出。没有对任意第三方工厂的通用检测。
5. 实机验收还应覆盖：普通与武装掠夺者交替绘制不串姿态，左右手、站/卧、连发末发兼撤回、被打断、换弹、旁观者晚加入、失联降级、死亡和换维度。骨骼不驱动位置、碰撞箱、眼高、枪口射线或伤害；若视觉探出但服务端仍被墙挡，应修移动/掩体选择，不改命中规则。

## 原型接口与已验证范围

* [GunnerAnimation](../src/main/java/com/example/tacztactical/integration/animation/GunnerAnimation.java)：`update(tick, intent, prone, side, reloading)` 与 `shot(tick)` 均返回完整快照。`started` 只在基础阶段改变时重置；`shotTick` 和 `shots` 独立，末发与撤回同 tick 时两种调用顺序等价。撤回至少保持 3 tick，随后必须收到 `HIDDEN` 或 `IDLE`。同 tick 多次更新需要在最终结果上统一发布，或另加网络版本号。`sample(snapshot, now)` 容忍本地时钟落后 2 tick，超过 30 tick 无更新、错位的站卧状态、非有限数据等回退 `Pose.HOLD`。
* [GunnerPillagerRenderer](../src/main/java/com/example/tacztactical/client/animation/GunnerPillagerRenderer.java)：客户端工厂注入 `ClientAnimationStore::pose`。内部用额外烘焙的专用骨架，`super.setupAnim` 后覆盖臂和身体，物品层结束后 `finally` 恢复原模型引用。未使用 YSM 或外部动画库。
* [GunnerAnimationTest](../src/test/java/com/example/tacztactical/integration/animation/GunnerAnimationTest.java)：JDK 21 `javac --release 21 -proc:none -Werror` 独立编译时间线；用本地 NeoForge 21.1.228 merged 与 mergetool `Dist` 注解类路径独立编译客户端类，均成功。隔离 JUnit Jupiter 5.10.2 实际运行 **11/11 成功，0 跳过，0 失败**（含 4 种中断参数）。主工程可用 `gradlew.bat --offline test --tests com.example.tacztactical.integration.animation.GunnerAnimationTest` 复验。未运行整包 Gradle、未启动游戏、未验证实际网络/渲染/联机或第三方共存。
