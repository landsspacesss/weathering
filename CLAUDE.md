# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 构建与开发命令（Windows）

Gradle 命令统一从仓库根目录运行。**环境陷阱：默认 PATH 上的 java 是 JRE21（无编译器），所有 Gradle 命令必须显式设 JAVA_HOME**：

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
.\gradlew.bat build        # 编译 + 测试 + 打包 build/libs/weathering-*.jar
.\gradlew.bat test         # 全量 JUnit 测试（纯逻辑，94 个）
.\gradlew.bat test --tests "dev.servercontent.weathering.eco.TransitionEngineTest"  # 单个测试
.\gradlew.bat runServer    # 启动 dev 服务器（run/ 目录，世界 weathering-test-world）
.\gradlew.bat compileJava  # 只编译主代码（改代码后重启服务器前用）
```

**mapupload 子项目**（独立 gradle 工程，非主构建；从仓库根 `cd mapupload` 后用根 gradlew 构建）：
```powershell
cd mapupload; ..\gradlew.bat build          # 编译 + 测试 + 打包 mapupload/build/libs/mapupload-*.jar
cd mapupload; ..\gradlew.bat test           # 全量 JUnit（4 个测试类，18 个）
cd mapupload; ..\gradlew.bat test --tests "dev.servercontent.mapupload.MapRendererTest"  # 单个测试
cd mapupload; ..\gradlew.bat runServer      # 启动 mapupload dev 服务器（mapupload/run/，HTTP 端口 8765）
```

**服务器交互**：dev 服务器游戏端口 **25575**，RCON **25576**（密码 `eco_test_2026`，`run/server.properties` 里 `enable-rcon=true`，game `server-port=25575`）。`%TEMP%\rcon_cli.py` 输出到 Windows 控制台会**中文乱码**（UTF-8 被按 GBK 显示）；需要读中文输出时用 `%TEMP%\rcon_query.py "<command>" <输出文件>`（按 UTF-8 写文件），再 Read 工具读。RCON 用于实时验证生态（`/weathering status <pos>` 显示群系/原型/密闭/密闭亮、`/weathering force/reload/rate`）。游戏内管理员 `landspace`（op 4）。

## 仓库结构

- `src/main/java/dev/servercontent/weathering/` — 主 mod：生态引擎 + 时间预算调度 + 命令（`WeatheringMod`/`WeatheringRuntime` + `eco/` 包）
- `src/main/resources/weathering/ecosystem-default.json` — 生态默认配置（新服首启复制到 `config/weathering/ecosystem.json`）
- `fakeplayer/`、`civilization/`、`mapupload/` — **独立子项目**（各自 build.gradle），不是主构建的一部分，含用户并行工作；不要动它们的未提交改动
- 编码风格/提交约定/测试指南见 `AGENTS.md`；设计文档见 `docs/superpowers/specs/` 与 `docs/superpowers/plans/`。新功能通常走 brainstorming → 设计文档（specs）→ 实施计划（plans）→ subagent-driven 执行的 superpowers 工作流

## mapupload 模组（独立子项目，网页上传转地图）

独立 Fabric 服务端小模组：把**恰好 128×128** 的图片转成 `filled_map` 物品发给指定玩家；同名重传**就地刷新**已摆展示框里的地图（轻量动态显示器）。只用原版物品，无 mixin，Geyser 兼容。

**接口 `POST /map`**（multipart：`player` 必填、`name` 可选、`file` 必须恰好 128×128 PNG/JPEG）→ JSON `{"status","mapId","player","created"}`。同名 `name` 重传 = 刷新（`created:false`，就地改 `MapItemSavedData`，不重发物品）；新建 = `created:true`，在线进背包/满则掉落、离线入补发队列（`ServerPlayConnectionEvents.JOIN` 时交付）。**玩家名不校验**（无 404），由外部前端负责校验；HTTP 只绑 `127.0.0.1`（无鉴权，靠回环边界 + 配置上限兜底：`maxBytes`/`cooldownMs`/`maxPhotos`/`workers`）。

**线程模型（关键）**：HTTP worker（`com.sun.net.httpserver`，JDK 自带、零依赖）只解码/转色板；所有游戏状态（`MapItem.create`、`MapItemSavedData.setColor`、发物品）经 `mc.execute` + `CompletableFuture` 只在**主线程**跑——Minecraft 状态非线程安全。

**26.2 要点（实机踩过）**：`MapColor.byId` 只有 **64** 色（`buildPalette` 循环上界必须是 64；×4 明暗 `Brightness.values()` = 256 个 packed id 填入 256 槽色板，`getPackedId(b)` 的返回值即写入 `MapItemSavedData.colors` 的 byte）；地图 id 从 `stack.get(DataComponents.MAP_ID).id()` 取（`MapItem` 无 `getMapId` 方法）；`ServerPlayer.level()` 返回 `ServerLevel`（无 `serverLevel()`）。命令：`/mapupload list`、`/mapupload delete <name>`。配置 `config/mapupload/mapupload.json`，注册表/补发队列 `config/mapupload/photo-registry.json` 与 `pending-delivery.json`。过期地图（跨重启 mapId 失效）重传会自愈重建（移除失效登记 → created:true）。

## 生态引擎架构（weathering 模块）

**数据驱动**：`config/weathering/ecosystem.json` 定义状态/群系原型/迁移规则/覆盖层/作物/腐化/性能。`EcoSpec`/`EcoConfig` 加载 + 完整校验 + 原子热重载（`/weathering reload`）。配置改动只需 `/weathering reload`，代码改动需 `compileJava` + 重启 `runServer`。

**每区块正交数据 `EcoCell`**（Fabric Attachment API 持久化，见 `EcoChunkStorage`）：植被状态 + `transitionProgress` + 能量（阳光/湿度）+ 压力（干旱/啃食）+ 覆盖层（苔藓/水生）+ 热度（保护/聚落/肥力）。

**每 pass 流程**（`EcosystemEngine.processChunk`，时间预算调度，约每 5 秒处理玩家所在区块）：
能量积累 → 干旱压力 → 热度衰减 → 状态迁移（`TransitionEngine` 纯函数 + 确定性种子）→ 进度淡入 → `applyVegetation`（长植物）→ `CoverLayers`（苔藓/睡莲）→ `CropNourishment`（作物，开放农田按群系 `crop` 倍率）→ `NaturalDecay`（腐化）。

**关键设计（实机验证过的）**：
- **本地品种模型**：`targetPattern` 支持类选择器 `"flower"`/`"grass"`/`"fern"`/`"vine"`/`"cactus"`——检测本区块+8邻区块地表已有的品种（`plantCategory` 按方块 ID 区分 grass 与 fern，因为同类），只扩散本地已有品种（种子传播）。无类别方块（蘑菇/特定 ID）不受 native 过滤
- **群系气候分类**：每个原型有 `nativePlants`（只扩散本土）/`alienPlants`（外来者被优先腐化）+ `scale` 语义键（`growth` 总倍率、`moss`/`vine` 倍率 0 则不长、`flora` 密度倍率）。共 14 原型覆盖全部主世界地表群系（含 ocean/beach/savanna/hills/mushroom/snowy）
- **安全生长位 `findGrowthSpot`**：向下扫描找支撑表面；目标格须非流体（防水下长花）、非雪、可盖过苔藓地毯；密度上限 = `transitionProgress × targetDensity × 64 × snowinessScale × growth×flora`
- **区域性群系影响 `snowinessScale`**：3×3 邻区块雪地占比（`getPrecipitationAt == SNOW`）压低生长上限（软性气候梯度）
- **过密腐化 `NaturalDecay`**：`applyVegetation` 返回密度现状/目标；过密（existing ≥ 目标）时移除 `maxRemovals` 棵（比生长稍狠，触发频率 ×10），形成「长满→腐化→再长」荣枯振荡；干旱也触发；alien 植物优先腐化
- **藤蔓层 `CoverLayers.applyVines`**：湿润原型（jungle/swamp，vine scale>0）在荫蔽墙壁蔓延
- **热量保护**：`protectionHeat`（玩家停留每 20 tick + 破坏事件延迟入队）抑制侵蚀/腐化——玩家活动区安全
- **只加不改**（默认）：生长只在空气/可替换/可盖过处，从不移除玩家方块；破坏型变化由 `destructive` 配置控制
- **动物互动 `AnimalSampler`**（v1.1）：每 `sampleIntervalTicks`（200）批量扫描玩家 ±radius 区块，AABB 一次查询按类型数羊/兔/牛/蜂，写 `grazingStress`（羊/兔啃食压制+腐化）/`cowPressure`（牛/羊/鸡肥力，lerp 平滑）/`pollination`（蜂授粉，花密度加成）；牛/羊/鸡发棕色 dust 💩粒子（`dungRate` 每秒/头，往下掉）；全走 tick 上下文无事件回调
- **可达性检查 `Reachability`**：生长点须可达（密封房子内不长）——快路径上方无实心非叶天花板（树叶不算墙，保林下）+ 有界洪泛 BFS；每 pass 列缓存 + 未加载区块守卫；`reachability.enabled` 可关
- **统一封闭空间生态 `EnclosedSpace`**：密闭检测（洪泛失败）+ 环境采样（光/湿度）→ 图案匹配（亮干→草原/亮湿→花海/暗湿→洞穴/暗干→不长）→ 地板/洞顶（cave_vines）/洞壁（glow_lichen）放置 + 苔藓块演化（湿度驱动 + protectionHeat 抑制）。**种源扩散**：只长密闭空间内已存在的品种（3D 腔体洪泛判定种源，实心墙阻断，不越界到腔体外）——无种源不长，玩家/原版带种后扩散。取代旧 `greenhousePattern`（`growGreenhouses`）与 `CaveLifecycle`（cave_air）。密闭空间（温室/洞穴/地下室）长什么完全看内部环境——洞穴加光+土壤可直接改造成温室。`plantCategory` 的 `cave` 类别保留（蘑菇/cave_vines/glow_lichen/moss_block，`isSurfaceCategory` 不算表面植被，不腐化）
- **苔藓腐化**：`moss.decayRate`/`decayMinStress`——干旱时苔藓退潮（独立于生长门控，满覆盖也能腐化）
- **全局随机腐化**：`decay.ambientChance`（每 pass 整体触发，2%）+ `ambientPerPlant`（触发后各株 roll）——全局稀疏荣枯，与干旱/过密/过牧独立
- **仙人掌生命周期 `CactusLifecycle`**：仅 cactus-native 原型（desert），严格 `maxPerChunk` 上限（超限削柱顶），`growthChance` 沙面繁殖，`flowerChance` 随机开 `cactus_flower`（26.2 是独立方块）
- **per-category 生长倍率**：archetype `scale` 支持 `grass`/`flower`/`fern` 键，`applyVegetation` 选目标按类别加权（草多群系草主导花缓慢）
- **替换生长**：移除 `existing >= densityTarget` 硬停止；超上限时生长转 REPLACE（用本地目标品种替换现有自然植物，净零），上限腐化阈值共用 densityTarget——密集群系花也能挤进来
- **群系作物倍率 `crop`**：archetype `scale` 支持 `crop` 键（开放农田生长倍率，默认 1.0）——沙漠/雪原 0.05（几乎不涨）、海洋 0、沼泽/丛林 1.2；`CropNourishment` 对开放农田（洪泛可达）按此倍率概率推进，密闭空间内（温室）不受群系气候限制照常滋养

**26.2 兼容陷阱（实机踩过的坑）**：
- `#minecraft:dirt` 标签**不含 grass_block**（被拆到 `#grass_blocks`）——表面匹配必须 `DIRT || GRASS_BLOCKS`
- 注册 `UseBlockCallback`/`ItemEvents.USE_ON` 即使返回 `PASS` 也会**干扰方块放置**（玩家放不了方块）——热度改由 tick 内玩家停留写入
- `Level.getPersistentData()` 已移除 → 用 Fabric Attachment API（`AttachmentRegistry.createPersistent`）
- `Biome.getDownfall()`/`getPrecipitation()` 不存在 → 用 `biome.getPrecipitationAt(pos, height)` 判断降雪
- `tall_grass`/`large_fern`/`TallFlowerBlock` 都是 `DoublePlantBlock`（两格），放置需同时设 `HALF` 的 LOWER/UPPER
- `minecraft:cave_air` **按深度生成不可靠**（不一定是洞穴）——洞穴识别应走密闭洪泛，不能靠 cave_air
- `Blocks.POPPY` 等在纯 JUnit 触发 `ExceptionInInitializerError`（注册表未引导）——测试 registry 相关逻辑要拆纯字符串函数（如 `plantCategoryId`/`EnclosedSpace.selectorBlock`）
- `glow_lichen` 是 `MultifaceBlock`，`defaultBlockState()` 无朝向会 `canSurvive` 失败——贴墙要用 `MultifaceBlock.canAttachTo` + `getFaceProperty(dir)`

## 服务器情况与顾虑

- **服务器定位**：原版体验 + 轻量优化。想要「好玩又轻松」的内容——世界肉眼可见地活（树、动物、植物互动），但不大改玩法
- **Terralith + Tectonic（2026-08-02 装回）**：run/mods 现含 `lithostitched-1.7.13` + `Terralith 2.6.4` + `tectonic 3.0.26`（曾因缺 lithostitched 移除，后补装）。`ecosystem-default.json` 显式映射 41 个 `terralith:*` 群系（报告 §4 缺口 + 4 个归错雪原群系），实机验证分类正确；`/weathering status <pos>` 调试输出显示群系 ID + 原型。群系绑定 `EcoBiomes` 三级匹配：群系 ID → 群系标签 → 气候兜底
- **Geyser 基岩客户端**：必须只用原版方块/物品/实体，否则基岩端缺贴图/异常——禁止新增物品/纹理类内容
- **性能顾虑**：离线补演算不能让服务器卡死（时间预算 + MSPT 迟滞保护）；真实环境需 10 人在线测试
- **Matcha Flavoured**：考虑过但改动太大（移饥饿、改升级路线），只可能取少量纯服务端可做的规则类部分
- **测试习惯**：用户常在 dev 服务器上实时测试找 bug（实机踩出过放置事件、dirt 标签两个 26.2 兼容 bug）；改代码后 `compileJava` → 重启 `runServer` → RCON 验证
- **当前 dev 服务器**：仍处**加速档**（`weathering rate 10` + 配置里高迁移率/minStayTicks 400），便于观察演化；恢复正常档 = `weathering rate 1` + 用默认资源覆盖 `config/weathering/ecosystem.json` 后 reload
- **已知差距**：树的生命周期、甜浆果动态/狐狸吃浆果、农田回收、岩石替换未做；Geyser、10 人性能还没在真实环境验证
