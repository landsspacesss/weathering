# 封闭空间生态（温室=洞穴统一）设计文档

- 日期：2026-08-02
- 模块：`weathering`（生态引擎）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容 Geyser 基岩端（仅原版方块）
- 前置：`eco-v1.2`（温室 + 动物互动 + 平衡改动）、`Reachability` 密闭检测已存在

## 1. 背景与目标

温室和洞穴生态分开实现（温室=greenhousePattern、洞穴=cave_air 检测）后，用户指出应**统一**：
- 洞穴和温室都是**密闭空间**——用同一套检测（洪泛密闭，不用 cave_air——cave_air 按深度生成不可靠）
- **长什么完全看内部环境**（光照/湿度/温度）
- 洞穴可以直接改造成温室（加土壤+光 → 环境变亮 → 长表面植物）
- 最终区块系统（地表群系）也应对齐这个环境驱动模型（后话）

## 2. 范围

**本轮做**：统一封闭空间生态——密闭检测 + 环境采样 + 环境→生长图案 + 特殊放置（洞顶藤蔓/洞壁地衣）+ 苔藓块演化。取代现有 `growGreenhouses`（greenhousePattern）与 `CaveLifecycle`（cave_air）。

**明确不做**：区块系统（地表群系）环境驱动对齐（后话）、树、狐狸吃浆果。

## 3. 统一模型

### 3.1 密闭检测

密闭 = `Reachability` 洪泛失败（到不了露天）。洞穴、温室、地下室都是密闭空间——同一检测，不区分类型。

### 3.2 环境采样（每 spot）

- **光照** `light` = max(天空光, 方块光) 在 spot
- **湿度** `humidity` = 微气候湿度 + 附近水加成（`caveHumidity` 思路，含 `humidityBonus`）
- **温度** `temperature` = 微气候温度 + 热源加成（已实现）

### 3.3 环境 → 生长图案（配置规则，按光/湿度阈值匹配）

```json
"enclosedSpace": {
  "enabled": true,
  "minLight": 7,
  "maxPerChunk": 16,
  "humidityBonus": 0.2,
  "patterns": [
    { "id": "bright_dry", "minLight": 7, "maxHumidity": 0.5,
      "floor": ["grass", "flower", "fern"] },
    { "id": "bright_wet", "minLight": 7, "minHumidity": 0.5,
      "floor": ["flower"] },
    { "id": "dark_wet", "maxLight": 7, "minHumidity": 0.5,
      "floor": ["minecraft:red_mushroom", "minecraft:brown_mushroom", "minecraft:moss_block"],
      "ceiling": ["minecraft:cave_vines"],
      "wall": ["minecraft:glow_lichen"] }
  ],
  "mossEvolution": {
    "enabled": true, "erosionHumidity": 0.5, "degradeHumidity": 0.3,
    "erosionRate": 0.02, "maxPerPass": 4
  }
}
```

匹配规则（按顺序第一条命中）：
- **亮干**（light ≥ minLight，humidity < 0.5）→ 草原（草/花/蕨）
- **亮湿**（light ≥ minLight，humidity ≥ 0.5）→ 花海（花）
- **暗湿**（light < minLight，humidity ≥ 0.5）→ 洞穴/林下（蘑菇/苔藓块 + 洞顶 cave_vines + 洞壁 glow_lichen）
- **暗干** → 不长

**洞穴→温室改造**：往洞穴加土壤 + 发光源 → light 升 → 从「暗湿」变「亮湿/亮干」→ 长表面植物。

### 3.4 特殊放置

- 地板植物 → 密闭空间地板（蘑菇/苔藓块/草/花）
- `cave_vines` → **洞顶**往下挂（找 spot 上方的实心格）
- `glow_lichen` → **洞壁**贴（`MultifaceBlock.canAttachTo` 找横向实心面）

### 3.5 苔藓块演化（保留）

- **侵蚀**：湿度 ≥ `erosionHumidity` 时，`#minecraft:moss_replaceable`（骨粉催熟苔藓的全部方块）→ `moss_block`。数据驱动原版 tag
- **退化**：湿度 < `degradeHumidity` 时，`moss_block` → 石头
- 受 `protectionHeat` 抑制（玩家区域安全）

### 3.6 plantCategory

`"cave"` 类别保留（蘑菇/cave_vines/glow_lichen/moss_block）——统一模型里 `isSurfaceCategory` 判定不变（cave 不算表面植被），腐化不误删洞穴植物。

## 4. EcoSpec 变更

- `ReachabilitySpec.greenhouseMinLight`/`greenhousePattern` **移除**（被 `enclosedSpace` 取代）
- `CaveSpec`/`MossEvolutionSpec` **移除**（并入 `EnclosedSpaceSpec`）
- 新 `EnclosedSpaceSpec`：
  - `enabled`、`minLight`（7）、`maxPerChunk`（16）、`humidityBonus`（0.2）
  - `patterns`：List<PatternSpec>（id/minLight/maxLight/minHumidity/maxHumidity/floor/ceiling/wall）
  - `mossEvolution`：子配置（enabled/erosionHumidity/degradeHumidity/erosionRate/maxPerPass）
- 顶层 `enclosedSpace` 字段 + `replaceWith`

## 5. 引擎接线

- 新 `EnclosedSpace` pass（取代 `growGreenhouses` + `CaveLifecycle`）：
  - 每 pass 扫区块找密闭 spot（洪泛失败 + 有土壤/可放置格）
  - 采样 spot 环境（光/湿度）
  - 匹配 `patterns` → 生长图案 → 放置（地板/洞顶/洞壁）
  - 苔藓块演化（湿度驱动 + protectionHeat 抑制）
- `plantCategory` 的 `"cave"` 类别保留；`isSurfaceCategory` 保留
- 移除 `greenhousePattern` 相关逻辑（`resolveGreenhouseTargets`/`growGreenhouses` 可删或保留为内部辅助）

## 6. 测试与验收

**单元测试**（纯逻辑）：
- `patternMatch`：按 light/humidity 匹配到正确图案（纯函数）
- `caveHumidity`：clamp
- `isMossErodableId`：`#moss_replaceable` 成员
- `EnclosedSpaceSpec` 解析与校验
- `plantCategoryId`：cave 类别保留

**实机冒烟**：
- 天然洞穴（暗湿）→ 蘑菇/苔藓块地板、cave_vines 洞顶、glow_lichen 洞壁
- 洞穴加光+土壤 → 变亮 → 长表面植物（改造成温室）
- 亮温室（原温室测试）→ 草/花
- 苔藓块侵蚀/退化 + protectionHeat 抑制

## 7. 明确不做（本轮）

- 区块系统（地表群系）环境驱动对齐（后话）
- 树生命周期、狐狸吃浆果
