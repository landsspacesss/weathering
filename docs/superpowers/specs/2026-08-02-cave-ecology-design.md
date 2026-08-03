# 洞穴生态 + 苔藓块演化 设计文档

- 日期：2026-08-02
- 模块：`weathering`（生态引擎）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容 Geyser 基岩端（仅原版方块）
- 前置：`eco-v1.2`（温室 + 动物互动 + 平衡改动），`Reachability` 密闭检测已存在

## 1. 背景与目标

地下生态是生态引擎缺失的一环。用户要求：
- 洞穴（地下密闭空间）成为生态区——符合条件（湿度高）时长出洞穴植物
- 苔藓块演化（侵蚀/退化）加回来（原设计「石头→苔藓块」破坏型选项）
- 温室苔藓生长由湿度决定（补充）

关键洞察（用户提出）：**洞穴里是 `minecraft:cave_air`（洞穴空气）方块**，只有天然洞穴有——直接检测 cave_air 识别洞穴，**不需要洪泛密闭检测**（更便宜更准，玩家建筑没有 cave_air）。

## 2. 范围

**本轮做**：cave_air 洞穴检测、洞穴湿度加成、洞穴植物（统一 `cave` 类别 + 特殊放置）、苔藓块演化（侵蚀/退化）、温室苔藓湿度补充。

**明确不做**：洞穴大分类/状态机、树、狐狸吃浆果。

## 3. 洞穴检测（cave_air）

- 扫描区块找 `minecraft:cave_air` 方块 → 洞穴空间
- **洞穴地板** = cave_air 下方的实心方块（stone 等）
- `findCaveFloorSpot(level, chunk, x, z)`：该列向下扫，找第一个 cave_air，其下方实心格即洞穴地板候选
- 不需要 `Reachability` 洪泛（cave_air 本身标记了洞穴）

## 4. 洞穴湿度（caveHumidityBonus）

现状：地下无降雨（`isRainingAt` false），湿度 = 地表群系基础（`biome.hasPrecipitation`）+ 附近水——可能偏低。

方案：洞穴 spot 加**基础湿度加成** `cave.humidityBonus`（默认 +0.2），加上附近水：
```
洞穴湿度 = 微气候湿度 + caveHumidityBonus
```
湿度高 → 触发洞穴植物生长 + 苔藓茂盛。

## 5. 洞穴植物（统一 `cave` 类别）

`plantCategory(Block)` 增加 `"cave"` 类别，统一处理洞穴植物：

| 植物 | 方块 | 类别 | 放置位置 |
|------|------|------|---------|
| 蘑菇 | `minecraft:red_mushroom` / `brown_mushroom` | cave | **地板** |
| 苔藓块 | `minecraft:moss_block` | cave | **地板** |
| 发光浆果 | `minecraft:cave_vines` / `cave_vines_plant` | cave | **洞顶**往下挂 |
| 发光地衣 | `minecraft:glow_lichen` | cave | **洞壁**贴 |

**洞穴 pass**（湿度 ≥ `cave.minHumidity` 时）：符合条件就长所有洞穴植物：
- 蘑菇/苔藓块 → 洞穴地板（stone 上有 cave_air 的格）
- cave_vines → 洞顶（在 cave_air 上方找实心顶，往下挂）
- glow_lichen → 洞壁（找横向实心面贴）

`cave` 类别参与计数/腐化/放置（像 flower/grass 一样），但腐化频率低于表面植物（洞穴生态稳定）。

## 6. 苔藓块演化（侵蚀/退化）

原设计「石头→苔藓块」破坏型选项，加回来：

- **侵蚀**：湿度 ≥ `mossEvolution.erosionHumidity` 时，`#minecraft:moss_replaceable` 方块（骨粉催熟苔藓能转化的所有方块：石头/圆石/深板岩/安山岩/闪长岩/花岗岩/凝灰岩等）→ `moss_block`。**数据驱动用原版 tag，不硬编码白名单**。
- **退化**：湿度 < `mossEvolution.degradeHumidity` 时，`moss_block` → 变回石头变种（或消失）。
- **洞穴特别处理**：洞穴湿度高 → 苔藓更茂盛、侵蚀更快。
- 受 `protectionHeat` 抑制（玩家区域安全）+ `maxPerPass` 限界。

## 7. 温室苔藓补充

温室里苔藓（moss_carpet）生长/消退由**温室湿度**决定：
- 湿（湿度 ≥ 阈值）→ 苔藓长
- 干 → 苔藓消退
- 复用现有 `moss.decayRate`/`decayMinStress`（Task 14），但温室用局部湿度判定

## 8. 配置 schema

```json
"cave": {
  "enabled": true,
  "humidityBonus": 0.2,
  "minHumidity": 0.5,
  "maxPerChunk": 16,
  "floorPlants": ["minecraft:red_mushroom", "minecraft:brown_mushroom", "minecraft:moss_block"],
  "ceilingPlants": ["minecraft:cave_vines"],
  "wallPlants": ["minecraft:glow_lichen"]
},
"mossEvolution": {
  "enabled": true,
  "erosionHumidity": 0.5,
  "degradeHumidity": 0.3,
  "erosionRate": 0.02,
  "maxPerPass": 4
}
```

**EcoSpec 新增**：`CaveSpec`（enabled/humidityBonus/minHumidity/maxPerChunk/floorPlants/ceilingPlants/wallPlants）、`MossEvolutionSpec`（enabled/erosionHumidity/degradeHumidity/erosionRate/maxPerPass）+ 顶层 `cave`/`mossEvolution` 字段 + `replaceWith`。

## 9. 配置校验

- `humidityBonus` ∈ [0,1]；`minHumidity` ∈ [0,1]；`maxPerChunk` ≥ 0
- `erosionHumidity`/`degradeHumidity` ∈ [0,1]；`erosionRate` ∈ [0,1]；`maxPerPass` ≥ 0
- 植物列表每项非空（`#tag` 或块 ID，运行时解析）

## 10. 引擎接线

- `CaveLifecycle`（新组件，类似 `CactusLifecycle`）：每 pass 对区块扫 cave_air → 湿度达标 → 放洞穴植物（特殊放置）+ 苔藓块侵蚀/退化
- `plantCategory` 增加 `"cave"`（蘑菇/cave_vines/glow_lichen/moss_block）
- `MicroClimate`：洞穴 spot 加 `caveHumidityBonus`（需判断是否洞穴——用附近 cave_air 或 spot 在 cave_air 环境）
- 温室苔藓：`CoverLayers.applyMoss` 用局部湿度（温室 spot）

## 11. 测试与验收

**单元测试**（纯逻辑）：
- `plantCategory`：蘑菇/cave_vines/glow_lichen/moss_block → "cave"
- `mossErosionEligible`：`#moss_replaceable` 判定（纯函数，块 ID → 是否可被苔藓侵蚀）
- `CaveSpec`/`MossEvolutionSpec` 解析与校验
- `caveHumidity`：微气候湿度 + bonus，clamp

**实机冒烟**（dev 服务器）：
- 找到一个天然洞穴 → 确认苔藓/蘑菇长出（湿度达标）
- 洞顶长出 cave_vines、洞壁贴 glow_lichen
- 干洞 → 不长
- 苔藓块侵蚀石头（`#moss_replaceable` → moss_block）、干时退化
- 温室放水 → 苔藓长；干温室 → 苔藓退

## 12. 明确不做（本轮）

- 洞穴状态机/大分类（洞穴直接用湿度判定生长）
- 树生命周期
- 狐狸吃浆果
