# CasualLite 食物烧制效果设计

日期：2026-08-03

## Context

CasualLite 纯数据包已实现 7 个休闲功能。用户现在想补一个食物系统：**把食物烤制后，外观不变但效果变成独特的状态效果**（效果多样型）。机制已通过读取 26.2 jar 实测验证。

**已验证的技术结论（来自 26.2 jar 反编译）**：
- 26.2 **没有** `data/<ns>/item/<item>.json` 组件覆盖机制，无法全局修改原版物品组件
- **唯一可行方式**：通过**配方**的 `result.components` 加 `minecraft:consumable` + `minecraft:food` 组件
- 结果物品 ID 不变（如 `minecraft:carrot`），只是附加新组件 → **外观不变、效果变**
- 仅对"通过该配方获得的食物"生效，不影响原版途径获得的食物

**参考**：Matcha Flavoured 有 34 个 smelting 食物配方，效果已验证（如烤胡萝卜=夜视、烤苹果=回血）。但它用占位物品+item_model+材质包；我们**保持外观不变**（结果 ID = 原版食物），不引入材质包。

## 产出

在 `datapacks/causallite/data/minecraft/recipe/` 新增约 8 个 smelting 食物配方。每个配方：烤制原版食物 → 结果仍是该原版食物 ID，但带 `minecraft:consumable.on_consume_effects` 效果 + 合理营养值。

## 配方清单

用用户确认的效果分配，Matcha 做数值参考。每个配方类型 `minecraft:smelting`，熔炉/烟熏炉/篝火均可（原版烹饪行为）。

| 配方文件 | 输入 | 结果(ID不变) | 吃下效果 |
|---------|------|-------------|---------|
| `cooked_carrot.json` | carrot | carrot | 夜视 |
| `baked_apple.json` | apple | apple | 回血(再生) |
| `baked_golden_apple.json` | golden_apple | golden_apple | 力量+回血 |
| `cooked_beef.json` | beef | cooked_beef | 力量+抗性 |
| `cooked_cod.json` | cod | cooked_cod | 水下呼吸 |
| `baked_pumpkin.json` | pumpkin | pumpkin | 健康提升 |
| `cooked_beetroot.json` | beetroot | beetroot | 抗性提升 |
| `baked_potato.json` | potato | baked_potato | 速度 |

## 配方格式（以 cooked_carrot 为例）

`data/minecraft/recipe/cooked_carrot.json`：
```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:carrot",
  "result": {
    "id": "minecraft:carrot",
    "components": {
      "minecraft:food": {
        "nutrition": 6,
        "saturation": 0.6,
        "can_always_eat": true
      },
      "minecraft:consumable": {
        "on_consume_effects": [
          {
            "type": "minecraft:apply_effects",
            "effects": [
              {
                "id": "minecraft:night_vision",
                "duration": 600,
                "show_particles": false,
                "show_icon": true
              }
            ],
            "probability": 1.0
          }
        ]
      }
    }
  },
  "experience": 0.1,
  "cookingtime": 100
}
```

**效果组件要点**（26.2 已验证 schema）：
- `on_consume_effects` 内 `type: minecraft:apply_effects`，含 `effects[]`（标准 `MobEffectInstance`）+ `probability`
- 效果字段：`id`、`amplifier`（可选）、`duration`（tick）、`show_particles`/`show_icon`
- `minecraft:food`：`nutrition`（营养）、`saturation`（饱和度）、`can_always_eat`
- 时长参考 Matcha（如夜视 600tick=30s，回血短时再生）

## 关键设计约束

- **外观不变**：结果 `id` = 原版食物 ID，不加 item_model/item_name → 无需材质包
- **纯数据包**：无新物品、无自定义贴图
- **吃下触发**：`on_consume_effects`，与扩展生命/死亡系统无耦合
- **不覆盖原版**：新增的是"烤制"配方，烤出来的食物带效果；生吃原版食物仍原版

## 明确不做（YAGNI）

- 不做 Matcha 的占位物品 + item_model + 材质包方案
- 不做新增菜谱（拉面/咖喱等复杂料理）
- 不试图全局修改原版物品组件（26.2 无此机制）
- 不改原版饥饿/回血规则（CasualLite 保持原版生存）

## 验证

1. **JSON 合法性**：python 逐文件检查
2. **配方引用**：确认 ingredient/result 的物品 ID 存在
3. **打包**：重新打包 `causallite.zip`（根层 pack.mcmeta + data/）
4. **实机（可选）**：烤胡萝卜后吃，确认夜视效果触发、外观仍是胡萝卜
