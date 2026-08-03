# 动态生态引擎设计文档（数据驱动版 · v2 修订）

- 日期：2026-07-31
- 模块：`weathering`（风化）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容原版 Java 客户端与 Geyser 基岩客户端（仅使用原版方块/物品/实体）
- 修订说明：v2 吸收设计评审意见，重构为正交数据模型、时间预算调度、区块 NBT 持久化、默认只加不改的安全策略，并收缩 v1 范围。

## 1. 背景与目标

现有生态引擎（`EcologyEngine`）只做细微局部变化，玩家感知不到世界在动。本设计将生态重做为**数据驱动的动态小植物生态系统**：

- v1 聚焦**小植物**（草地植物、苔藓覆盖、水生植物、作物联动），树的生命周期、动物互动在 v1.1
- 世界在玩家不干预时**肉眼可见地演化**：草原→花海→长期少雨干旱→返青，苔藓地毯蔓延，水下植物生长
- 群系是生态的「包络」，热度是文明压力，两者共同决定演化方向
- **所有生态规则都是数据**（`config/weathering/ecosystem.json`），平衡调整与扩展无需改代码
- **v1 安全红线**：默认只做「添加型」变化，绝不替换/破坏玩家方块与功能方块

## 2. 架构

```
config/weathering/ecosystem.json   ← 生态规则数据（状态、群系原型、迁移、覆盖层、作物、性能）
        ↓ 读取 + 完整校验 + 原子替换（非法则保留上一份有效配置）
EcoSpec（内存规范模型）
        ↓ 驱动
EcoEngine（通用引擎：按数据遍历迁移规则、按覆盖层规格应用变化）
        ↓ 受控
调度器（时间预算）/ 热度 / 群系原型（性能与平衡机制）
        ↓ 持久化
区块 NBT（EcoCell 随区块存/读/卸载）
```

新增/替换组件：

- `EcoSpec` / `EcoBiomes` / `EcoCell` / `EcosystemEngine`（替换 `EcologyEngine`）
- `WeatheringState` 瘦身为设置 + 调度统计，生态数据迁往区块 NBT
- `MicroClimate` 增强（海拔温度修正、群系气候参数、长期气候期望值）
- 调度器重写为时间预算模型，删除强制加载 + `.mca` 直读

## 3. 正交数据模型（EcoCell）

`EcoChunk`/`EcoCell` **取代**现有 `WeatheringState.ChunkActivity`。每区块一份，存于区块 NBT。

```
EcoCell {
  vegetationState    : String  （barren | grassland | meadow | understory，配置定义）
  transitionProgress : 0~1     迁移进度（新旧状态交叉淡入淡出）
  moistureStress     : 0~1     干旱/湿度压力（连续值）
  grazingStress      : 0~1     啃食压力（v1.1 动物接入后填充，v1 恒为 0）
  sunEnergy          : float   阳光能量积累
  humidityEnergy     : float   湿度能量积累（原 lastRainTick 并入）
  mossCoverage       : 0~1     苔藓覆盖层（独立维度）
  aquaticCoverage    : 0~1     水生覆盖层（独立生境维度）
  protectionHeat     : 0~1     建造/破坏/容器使用（玩家活动）
  settlementHeat     : 0~1     村民/床/工作站聚落影响
  fertility          : 0~1     肥力（气候 + 状态推导；v1.1 加入动物施肥）
  since              : long    进入当前 vegetationState 的时刻
  lastPassTick       : long    上次演算时刻
  rngSeed            : long    确定性随机种子 = hash(chunkPos) ⊕ worldSeed（派生值，不持久化）
}
```

**正交原则**：`vegetationState` 是唯一离散维度（4 态）；干旱是 `moistureStress`（可同时作用于草原/花海/林下），苔藓是 `mossCoverage` 覆盖层（可存在于林下或河岸），水生是 `aquaticCoverage` 独立生境层。**不**制造 `DROUGHT_MEADOW`、`MOSSY_UNDERSTORY` 之类的组合状态。`DROUGHT`/`MOSSY`/`AQUATIC` 不再出现在主状态集合。

## 4. 植被状态机（v1：4 态）

| stateId | 视觉特征 | 典型触发 |
|---------|---------|---------|
| `barren` 荒芜 | 光秃、无植物 | 太干/高海拔/高 moistureStress |
| `grassland` 草原 | 短草 + 零星小花 | 基础态，湿润后恢复 |
| `meadow` 花海 | 密集花朵 + 高草 | 阳光 + 湿润 + 能量累积 |
| `understory` 林下 | 蕨 + 蘑菇 | 树冠遮阴 + 湿润 |

**林下判定**：由**树冠/天空光/叶片覆盖率**决定（`sunEnergy` 低），不是由花海密度决定。

**迁移规则（数据）**：

```
transitions: [
  { from: "grassland", to: "meadow", priority: 10,
    requires: { minSunEnergy: 8, minHumidityEnergy: 8, maxMoistureStress: 0.4 },
    archetypes: ["plains", "forest"], rate: 0.02, minStayTicks: 48000 },
  { from: "meadow", to: "grassland", priority: 10,
    requires: { minMoistureStress: 0.6 }, rate: 0.02, minStayTicks: 48000 },
  ...
]
```

**规则执行**：
- 每个 pass 累加 `sunEnergy`/`humidityEnergy`（下雨/近水时湿度能量高，树荫下阳光能量低，长期无雨推高 `moistureStress`）
- 只有累积能量跨过阈值且满足 `minStayTicks` 才评估迁移
- **多条规则同时满足**：按 `priority` 排序，同级按权重归一化，用 `rngSeed` 确定性随机——同一世界同一种子结果可复现
- **transitionProgress 交叉淡入淡出**：迁移时 `transitionProgress = 0`，按 `progress = 1 − exp(−rate×elapsed)` 增长；旧状态块权重 `1−progress` 逐步移除，新状态块权重 `progress` 逐步添加。方块密度目标与迁移进度分开存储，避免「旧强度 0.95 直接继承给新状态」
- 方块铺设按强度增量逐步修改，不瞬间整块置换

## 5. 群系绑定（兼容 Terralith/Tectonic）

每个群系归入「生态原型」，原型定义 `allowedStates`、`naturalDefault`（长期趋向态）、迁移缩放。

**三级匹配解析**（按优先级）：
1. 显式群系 ID（`"biomes": ["minecraft:plains"]`）
2. 群系标签（`"tags": ["#minecraft:is_forest"]`）——Terralith 等群系 mod 的群系通常正确继承原版标签
3. 气候兜底——用 `getBaseTemperature()` + `getDownfall()` 按质心距离归入最近原型

`EcoBiomes` 在服务器启动时对**所有已注册群系**预解析建 `biomeID → archetype` 映射，运行期查表零成本。Tectonic 改变地形起伏：`MicroClimate` 按海拔修正温度、检测岩面暴露度，高山偏 `barren`、裸露岩壁偏苔藓覆盖。管理员可在配置中为 `terralith:xxx` 单独加覆盖条目。

**措辞约定**：`naturalDefault` 是「长期趋向态」（吸引态），**不**声称完成演替顶极——v1 无树木生命周期，森林群系的林下依赖现有树冠。

## 6. 热度模型（拆分职责）

heat 不再是一个万能数字，拆成三个独立字段，**分别计算、按不同规则用不同权重**：

| 字段 | 来源 | 作用 |
|------|------|------|
| `protectionHeat` | 玩家破块/放置/容器使用（Fabric 事件）+ 停留，随时间衰减 | 抑制侵蚀：`侵蚀概率 ×= (1 − protectionHeat)` |
| `settlementHeat` | 村民/床/工作站采样（每 60 秒），随时间衰减 | 参与作物滋养的「活动热」分量 |
| `fertility` | 气候（湿度/温度）+ 植被状态推导；v1.1 加入动物施肥 | 作物滋养的「肥力」分量 |

作物滋养：`nourish = 0.5 × (settlementHeat + protectionHeat) + 0.5 × fertility`，超过阈值的区块作物获得滋养。

**效果**：玩家基地周边稳定（protectionHeat 抑制侵蚀）、村庄农田庄稼茂盛、荒野全自由演替。热度是概率梯度，无硬边界。

## 7. 生态平衡机制

- **逻辑斯蒂增长**：`增长速度 = 基础速率 × (1 − 密度/承载上限)`，覆盖层与植被密度天然收敛不爆炸
- **负反馈配对**：苔藓依赖湿度能量，长期干旱覆盖层收缩；花海需要持续阳光+湿度，`moistureStress` 上升即回归草原；水生覆盖层受光照与水域容量约束
- **回归路径**：每个前向迁移都有反向规则（干旱、遮阴、过牧）
- **防全图单态化（v2 新增）**：
  - 区块环境噪声：每个区块有确定性随机偏移（`rngSeed`），同一群系内各区块阈值不同，避免整片同步翻转
  - 迁移稳定平衡：前后向规则速率配平，状态在群系内共存而非单态收敛
  - 扩散强度上限：覆盖层蔓延受区块承载上限 + 空间距离限制
  - 扰动事件：强降雨、雷暴、玩家活动等临时扰动打断单一趋势
- **v1 无全局方块总上限**（避免扫描/计数漂移）：改用**每区块覆盖上限 + 每维度速率限制**（每维度每分钟最大方块变更数）+ `/weathering stats` 抽样统计

## 8. 覆盖层与植物微机制（v1：只加不改）

**v1 安全红线**：
- 只做**添加型**变化：在空气/可替换自然表面**添加**草、花、苔藓地毯、藤蔓、蘑菇、睡莲、海草、海带
- **绝不**替换容器、功能方块、结构材料、道路、农田；**不修改玩家放置过的方块**
- 破坏型变化（石头→苔藓块等岩石替换）为管理员可选配置（`destructive.enabled=false` 默认关，开启时用自然方块白名单）

**覆盖层/微机制**（每 tick 预算内，逻辑斯蒂增长，数据配置）：

| 机制 | v1 行为 |
|------|---------|
| 苔藓覆盖层 | 湿润表面添加 `moss_carpet`（附着型）；`mossCoverage` 受湿度能量驱动，上限内增长、长期干旱收缩 |
| 水生覆盖层 | 水面添加睡莲、水下添加海草/海带；`aquaticCoverage` 受光照（水深）与水域容量约束 |
| 藤蔓 | 荫蔽墙壁附着攀爬（添加型，绑定林下/苔藓覆盖层条件） |
| 蘑菇 | 林下阴暗湿润处添加红/棕蘑菇；低概率蘑菇环彩蛋（不扩散） |
| 草长高 | 短草→高草随时间生长（添加/替换短草为高草，两者皆自然草类） |
| 花朵 | `meadow`/`grassland` 按密度目标添加花朵（花瓣散落成片） |

## 9. 作物生长联动（v1：基础农业联动）

- **滋养**：`nourish ≥ 阈值`（默认 0.5）的区块，每 pass 挑最多 N 株（默认 6）作物推进 1 个生长阶段（等效骨粉，不消耗物品）。`nourish = 0.5×活动热 + 0.5×肥力`
- **农业豁免**：添加型规则天然不触碰农田/作物（只往空气/可替换处添加），农田安全
- **废弃农田回收**：v1.1（需逐块空置记录，v1 不做）

## 10. 调度与补演算（时间预算模型）

**活跃模拟**（时间预算，替代旧「每 100tick 4 区块」）：
- 候选区块：玩家模拟距离内**已加载**区块
- 选择：按玩家轮询，再按区块等待时间轮询
- 硬限制：每 tick 消耗 ≤ `tickBudgetMicros`（默认 500µs）
- 软限制：每 tick 检查 ≤ `maxChunksPerTick`（默认 8）、修改 ≤ `maxBlocksPerTick`（默认 32）
- 过载处理：**降低采样数与补算权重**，而非全开/全停
- **MSPT 迟滞**：平均 tick ≥ 35ms 暂停、恢复 < 30ms 才恢复；另有**单 tick 截止时间**，防止单 tick 尖峰（平均值未升高前生态任务也会被单 tick 截止砍断）

**离线补演算**（世界「一直活着」的观感）：
- 区块加载时若 `now − lastPassTick > 5 分钟`，进入补算队列
- 补算**不用加载时天气代表过去**：用**群系长期气候期望值**（该群系平均降水/温度）+ **固定步长有限模拟**（默认 1 游戏日/步，最多 3 步）
- 「尽力完成」，不设硬性时限保证：队列**去重**、**长度上限**、区块卸载即**取消待应用变化**、补算**永不挤占活跃预算**
- 所有方块修改在服务器线程执行

## 11. 持久化

- **EcoCell 存区块 NBT**（`chunk.getPersistentData()` 键 `weathering:eco`）：随区块存/读/卸载，无全局 Map 膨胀
- `config/weathering/ecosystem.json`：生态规则（校验后原子加载）
- `WeatheringState` 瘦身：设置 + 调度统计（存档版本号 +1）
- **旧存档迁移**：旧全局生态 JSON（activity/rain 等临时数据）**丢弃**，EcoCell 初始值按群系原型 + 默认值重算；设置项保留迁移

## 12. 命令

| 命令 | 用途 |
|------|------|
| `/weathering`（现有） | 速率开关、调度预算（保留） |
| `/weathering reload` | 原子热重载 `ecosystem.json`（完整校验通过才替换，否则保留上一份并报错） |
| `/weathering status [pos]` | 查看区块 EcoCell：状态/进度/能量/压力/覆盖层/热度/肥力/群系原型 |
| `/weathering force <pos> <state>` | 管理员强制设置植被状态（测试 + 修复） |
| `/weathering stats` | 抽样统计：每维度速率、覆盖层总量、队列长度 |

## 13. 配置热重载与错误处理

- **原子替换**：完整校验通过后才替换生效；失败则保留上一份有效配置并输出明确错误（不做逐条回退，避免半新半旧混合规则）
- **删除状态迁移**：热重载若删除了仍被区块引用的状态，该区块迁移到 `removedStateFallback`（配置字段）或群系 `naturalDefault`
- **损坏文件隔离**：状态/配置文件损坏时**备份/隔离**（重命名 `.corrupt-<时间戳>`），输出明确错误，再以默认值启动——不静默自愈丢数据
- **确定性**：所有随机决策用 `rngSeed = hash(chunkPos) ⊕ worldSeed`

## 14. v1.1 范围（明确延后）

- 动物互动：羊/兔啃食（填充 `grazingStress`）、牛施肥（肥力）、狐狸吃浆果、蜜蜂授粉；动物冷却持久化字段
- 废弃农田回收（需逐块空置记录）
- 破坏型岩石替换（石头→苔藓块，白名单 + 管理员可选）
- 全局统计/全局上限细化
- 树的生命周期
- 可选：缓慢季节相位

## 15. 测试与验收

**单元测试**（`src/test/java/dev/servercontent/weathering/`，`*Test.java`）：
- 迁移表纯函数：`(状态, 群系原型, 能量, 压力, rngSeed) → 下一状态` 断言；多规则优先级/权重归一化
- transitionProgress 交叉淡入淡出公式
- 逻辑斯蒂增长：密度趋近上限时增长趋零
- 热度衰减、补算钳制（步长上限、队列去重/上限）
- 群系三级匹配：显式 ID/标签/气候兜底
- 配置校验原子替换：合法替换成功、非法保留旧配置
- EcoCell NBT 往返：序列化→反序列化→相等
- 确定性：同一种子同配置结果可复现

**GameTest**（Fabric GameTest 框架）：
- 玩家建筑不被替换、不被修改
- 区块边界/已卸载区块不被修改
- 配置重载时待执行任务行为正确
- 多群系区块、水陆交界、雪地、洞穴、不同维度
- `/time set`、服务器重启、存档回滚后时间差不为负/不异常巨大

**手动冒烟测试**（按 AGENTS.md）：
- `.\gradlew.bat runServer`，两个入口点无异常
- 跑图观察：花海形成、苔藓地毯蔓延、长期少雨干旱、水下植物生长
- `/weathering status / reload / force / stats` 均正常
- Geyser 基岩客户端连接正常，全原版方块无缺贴图
- **在真实 mod 环境（Terralith + Tectonic + 现有 mod）跑冒烟**，确认各群系原型正确归类

**量化验收标准**（生态开 vs 关对比）：
- 场景：10 名玩家、模拟距离默认值、指定硬件（测试机：待记录）
- p95 tick 开销 ≤ 0.5ms，p99 ≤ 1ms
- 单 tick 方块更新 ≤ `maxBlocksPerTick`
- 连续运行 24 小时，补算队列不持续增长
- 存档大小随已加载区块数线性且在预计范围内
- 同一种子与配置下结果可复现

## 16. 明确不做（v1 范围外）

- 树的生命周期、动物互动、农田回收、破坏型岩石替换（→ v1.1）
- 新增物品/方块/纹理（保持纯服务端、全原版资产，Geyser 兼容）
- 玩家可操作的新道具或仪式
- 破坏性地形改动
