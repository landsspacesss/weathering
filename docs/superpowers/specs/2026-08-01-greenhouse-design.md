# 温室设计文档

- 日期：2026-08-01
- 模块：`weathering`（生态引擎）
- 目标版本：Minecraft 26.2 / Fabric 服务端，兼容 Geyser 基岩端（仅原版方块/实体）
- 前置：动态生态 v1 + 动物互动 v1.1（`eco-v1.1` tag），`Reachability` 可达性检查已存在

## 1. 背景与目标

生态引擎的可达性检查（`Reachability`）会阻止密封结构（房子）内生长植被。玩家想要「温室」——密闭但可调气候的种植区：在里面放发光源/水源/热源，调整这个小空间的「气候类别」，让状态机自然迁移决定长什么。

目标：
- **温室判定**：密闭 + 有光 = 温室，允许植物生长（户外不受影响）
- **类别调整**：温室内部的光照（发光源）→ `sunEnergy`、水源（表面积）→ `humidityEnergy`、热源（MC tag）→ 温度 → 湿度 ↓，状态机按能量迁移决定生长——生长随温湿度变化，不改变群系大分类

**明确不做（本轮）**：动态群系类别（区块的群系大分类随气候迁移——用户喜欢的未来方向但本轮不做）、洞穴生态、树生命周期。

## 2. 核心机制

### 2.1 温室判定（可达性豁免）

`reachabilityBlocked`（EcosystemEngine）流程扩展：

```
1. floodReachable = Reachability.isReachable(level, spot, floodRadius)   // 现有洪泛
2. if (floodReachable) → 不拦截（户外/通外部，正常生长，永不当温室）
3. else（密闭）→ isGreenhouse = light(spot) ≥ greenhouseMinLight
4. isGreenhouse → 不拦截（温室，允许生长）
5. else → 拦截（密闭暗屋）
```

- `light(spot) = max(skyLight, blockLight)`——天空光（透过玻璃/开口）**或**人工光（火把/萤石）
- `greenhouseMinLight` 默认 7，**0 = 关闭**（回到纯洪泛行为）
- 纯函数：`isGreenhouseSpot(floodReachable, light, minLight) = !floodReachable && light >= minLight`

**为什么这样不会把户外当温室**：户外 spot 的洪泛成功（连通外部），走第 2 步直接不拦截——光不是判据，密闭才是。温室豁免只作用于**密闭且亮**的空间。

### 2.2 温室绕过状态机（方案 C，2026-08-01 实机确认）

实机发现：温室 spot 即使被豁免（密闭+亮），若所在区块状态是 `barren`（干旱导致），`applyVegetation` 用区块状态的空图案 → 什么都不长。修法：**温室 spot 绕过状态机**——

- 温室 spot（密闭+亮）生长用 `greenhousePattern`（配置，默认 `["grass","flower","fern"]`），**忽略区块状态**（barren 也长）
- 实现：`applyVegetation` 生长循环里每个 spot 判断是否温室；是则用 `greenhousePattern` 解析的目标列表，否则用区块状态的目标列表
- 后续可叠加「局部气候调图案」（水→林下、火→偏干），先做默认图案

### 2.2 生长随温湿度变化（接能量/状态机）

沿用现有能量模型（`EcosystemEngine.processChunk`）：

```java
cell.humidityEnergy += climate.biomeHumidity() * ENERGY_PER_TICK * dt * globalRate;
cell.sunEnergy += (climate.light() / 15.0) * ENERGY_PER_TICK * dt * globalRate;
```

状态机（`TransitionEngine`）按 `sunEnergy`/`humidityEnergy` 迁移，决定区块生长（barren/grassland/meadow/understory）。

**温室内部设施 → 能量的接线**：
- **发光源**（火把/萤石/灯/发光浆果）→ `climate.light()` 含方块光照 → `sunEnergy` 升 → 状态偏亮（grassland/meadow）
- **水源**（表面积）→ `climate.biomeHumidity()` 含水面加成 → `humidityEnergy` 升 → 状态偏湿（understory）
- **热源**（营火/岩浆/萤石）→ `climate.temperature()` 升 → 湿度公式 `湿度 -= max(0, 温度-0.9)×0.18` → 变干 → 状态偏草原

玩家用「水 vs 火 vs 光」调出干湿亮暗组合，状态机自动响应。受地表原型 `allowedStates` 限制（温室的类别不脱离地表群系原型）。

## 3. 温度调整（热源，MC 大类）

`MicroClimate` 增加热源检测：

- `heatTags`：MC 块 tag 列表（`#` 前缀），也接受直接块 ID（`minecraft:magma_block` 等无现成 tag 时兜底）。引擎解析后检测半径内匹配方块
- 温度公式：
  ```
  heatBonus = min(heatBonusMax, 半径内热源数 × heatBonus)
  temperature = clamp(群系基础温 - 海拔降温 + heatBonus, -0.5, 2.0)
  ```
- 纯函数：`heatBonusTotal(heatCount, heatBonus, heatBonusMax) = min(heatBonusMax, heatCount × heatBonus)`

## 4. 水源只算表面积

`MicroClimate` 的 `hasNearbyWater`（现有，布尔 3D 检测）改为 **`waterSurfaceArea`**：

- 统计半径内「暴露的水面格」：水方块且上方是空气（`(x,z)` 列的表面水）
- 大湖表面积大 → 湿度贡献高；深水潭与浅水潭表面积一样 → 湿度贡献一样
- 湿度加成：`min(waterHumidityMax, 表面积 × waterPerBlockHumidity)`
- 纯函数：`waterHumidity(surfaceArea, perBlock, max) = min(max, surfaceArea × perBlock)`

## 5. 配置 schema

```json
"reachability": {
  "enabled": true, "floodRadius": 10,
  "greenhouseMinLight": 7,
  "greenhousePattern": ["grass", "flower", "fern"]
},
"climate": {
  "heatTags": ["#minecraft:campfires", "#minecraft:fire", "#minecraft:lanterns", "#minecraft:torches"],
  "heatBonus": 0.15, "heatBonusMax": 0.6, "heatRadius": 4,
  "waterPerBlockHumidity": 0.05, "waterHumidityMax": 0.30, "waterRadius": 4
}
```

**EcoSpec 新增**：
- `ReachabilitySpec.greenhouseMinLight`（int，默认 7）、`greenhousePattern`（List<String>，默认 ["grass","flower","fern"]）
- 新 `ClimateSpec`：`heatTags`（List<String>）、`heatBonus`（double 0.15）、`heatBonusMax`（0.6）、`heatRadius`（int 4）、`waterPerBlockHumidity`（0.05）、`waterHumidityMax`（0.30）、`waterRadius`（int 4）

## 6. 配置校验（EcoConfig.validate 扩展）

- `greenhouseMinLight` ∈ [0, 15]；`greenhousePattern` 每项非空
- `heatBonus` ≥ 0；`heatBonusMax` ≥ 0；`heatRadius` ≥ 1
- `waterPerBlockHumidity` ≥ 0；`waterHumidityMax` ≥ 0；`waterRadius` ≥ 1
- `heatTags` 每项非空（`#tag` 或块 ID；运行时解析，未知 tag 跳过并告警）

## 7. 引擎接线

- `MicroClimate.sample(level, pos, ClimateSpec)`：签名加 `ClimateSpec`；内部 `nearHeat`（热源）与 `waterSurfaceArea`（水面表面积）替代现有 `hasNearbyWater`
- `EcosystemEngine.processChunk`：调用 `MicroClimate.sample(level, samplePos, spec.climate)`；`reachabilityBlocked` 加温室豁免（第 2.1 节）
- `Reachability` 不变（洪泛逻辑原样）；温室判定在引擎的 `reachabilityBlocked` 内，用 `level.getBrightness` 读光

## 8. 测试与验收

**单元测试**（纯逻辑）：
- `isGreenhouseSpot`：密闭+亮=温室、密闭+暗=拦截、洪泛成功=非温室（无论亮度）
- `heatBonusTotal`：0 源=0、多源封顶、负值钳制
- `waterHumidity`：表面积 0=0、线性、封顶
- `EcoSpecTest`：`reachability.greenhouseMinLight` 与 `climate` 段解析
- `EcoConfigTest`：非法（greenhouseMinLight > 15 / heatBonus < 0 / radius 0）报错

**实机冒烟**（dev 服务器，RCON）：
- 用玻璃围一个小屋 → 里面放火把 → 确认能长草/花（温室豁免生效）
- 密封小黑屋（无光）→ 确认不长（仍被拦截）
- 温室里放水 → `humidityEnergy` 升 → 状态偏湿
- 温室里放营火/岩浆 → 温度升 → 湿度降 → 状态偏干
- 户外确认不被当温室（正常生长）

## 9. 明确不做（本轮）

- 动态群系类别（大分类随气候迁移）——未来方向
- 洞穴生态整合
- 温室专用植物/作物（沿用状态机既有图案）
- 树生命周期
