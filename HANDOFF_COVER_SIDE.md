# 交割：掩体方向性
- 目标：禁止墙后兵被搜路/阵线/支援站领到敌侧暴露面前稳定趴射；真实保护侧/侧肩可射，开阔地照常。
- 已完成草稿：CoverSide.java、CoverFront.java、CoverCoordinator/CoverField/GunnerBrain/OpenLineDirector/OpenProne/SupportStation/TeamPhaseDirector/TerrainWalker接线；CoverSideTest2项；全量旧162套件+新2通过工作树。
- 未完成/风险：代理INVALID_REQUEST中断后主线补测试与文档；未commit/main强制构建/未实机。需观察cover recovery是否纠缠、R60正例；重伤/近防/walk/emergency豁免仍可能站在前侧。
- 下一步：提交/cherry-pick/main强制构建；真实r60验证COVER_FRONT_HOLD与不再前侧卧射且不僵化。
