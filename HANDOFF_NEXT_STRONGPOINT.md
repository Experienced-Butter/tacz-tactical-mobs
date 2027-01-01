# HANDOFF_NEXT_STRONGPOINT

## 目标与验收
让短枪主动推进只奔向下一处真实可靠掩体据点，拒绝空地中心/敌投影目标；无可靠据点时停止或受保护等待，不无脑RUN穿过墙前暴露。范围仅 CoverSide/ForwardHold/ShortRangeCombat/GunnerBrain、新增测试与文档。

## 已完成与真实结果
- 子代理提交未完成即因平台 INVALID_REQUEST 中断，留下未提交草稿 193行、R65NextStrongpointTest 8项与6步日志；失败会话未补发消息。主线审查草稿后独占复验并补齐步骤/文档。
- 改动文件：`CoverSide.java`（nextStrongpoint 偏轴探索）、`ForwardHold.java`（begin/gait/据点查询与租约）、`ShortRangeCombat.java`（startBound/orderedAdvance/toPost，无墙等待）、`GunnerBrain.java`（短枪推进统一接管、无许可不再向空地漂移）、`R65NextStrongpointTest.java`（8项）。
- 隔离工作树真实强制构建：`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，**172套件/1038项，0失败/错误/跳过**；JAR 1,020,161字节，SHA-256 `55259CCF7F4AC183A3019AC0BD87871C84C3C1AABE7D7B1B5FA3D1F38E3E35ED`。未实机，未改旧测试。

## 风险与下一步
- 先合入主线，与 support-follow 集成后重跑全量；r66按上述观察点验收，核对红突击不再 x17–18 空地冲锋、蓝释放后不再奔向(12.5,67.5)。
- 若红突击现在全停/停留过多，先看 `STRONGPOINT_WAIT` 的几何：是否半径28内没有真实墙/侧肩(红在x15–18可能需选中央墙侧面)、`nextStrongpoint`的宽轴/保护判定是否把真实墙肩过滤、或占用/射界/path过严；不要放宽到无墙空地。
- 若蓝方原先的墙肩路径回归，查 `atPost`/`gait`/`toPost` 的末段WALK与pivot发布；若无视觉/换弹/伤员/近防回归，检查 orderedAdvance/startBound 的前置门。不得伪造FIRE或修改旧断言。
