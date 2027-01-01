# 交割：近身渗透反制
- 目标：r55红后方被蓝霰弹手近身击杀；修受击/视觉近防与换位获取LoS。
- 已完成提交：`fdcbfb9`（RearAmbush.java、RearAmbushTest.java、Perception/PersonalThreat/TeamPhaseDirector接线）；5新测试；代理报告160套件/976项全绿，JAR962905字节。
- 限制：代理被INVALID_REQUEST中断，未实机；接线要求空闲/无正式plan/order/无其他租约，r55 MG窗口符合但真实触发未证；侧步≤2.5格真实路径；方向提示无LoS不生成目标坐标/射击。主线需强制重跑、实机和日志验证，若仍发呆继续定位前门。
