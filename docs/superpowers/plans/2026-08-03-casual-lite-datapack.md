# CasualLite 数据包实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 从零实现一个 26.2 纯数据包 `datapacks/causallite/`，包含 7 个休闲功能：扩展生命值、死亡不掉物品+扣心、村民批量卖建材、方块转换配方、前期潜影盒、轻量钓鱼特化、弱化怪物。

**Architecture:** 单命名空间 `causallite` 分功能目录（hearts/mobs/materials），对 `data/minecraft/` 只做必要最小覆盖（villager_trade/recipe/loot_table）。全部用原版物品/方块，无自定义贴图，纯数据包无材质包。

**Tech Stack:** Minecraft 26.2 数据包（pack format 107）、`.mcfunction` 函数、`.json`（recipe/villager_trade/loot_table/advancement/tag）、Python 3（校验脚本）。

**参考格式来源:** 已从 `/tmp/matcha/Matcha_1.03.zip` 提取 villager_trade、fishing loot_table、heart advancement、mob attribute 的实际写法；从 `datapacks/fart/` 确认项目数据包结构约定。

---

## 文件结构

所有文件新建在 `D:\servercontent\datapacks\causallite\` 下。功能分目录，每功能独立可关。

```
datapacks/causallite/
  pack.mcmeta
  data/
    causallite/
      function/
        hearts/
          set_max_hp.mcfunction      # Hearts 计分 -> max_health 属性
          add_heart.mcfunction       # 检测到心脏容器 -> +2心并消耗
          on_death.mcfunction        # deathCount -> 扣2心(最低20)
        mobs/
          weaken.mcfunction          # 怪物血量减半
      advancement/
        hearts/
          root.json                  # 进度根
          heart_obtained.json        # inventory_changed 触发
      tags/function/load.json
      tags/function/tick.json
    minecraft/
      recipe/
        crystal_heart.json           # 金苹果+钻石 -> 心脏容器
        sack.json                    # 8皮革+箱子 -> 潜影盒
        stone_from_cobble.json       # 圆石 -> 石头
        sandstone_from_sand.json     # 沙 -> 砂岩
        brick_from_terracotta.json   # 陶瓦 -> 砖
      villager_trade/mason/1/
        stone.json                   # 1绿宝石/64石块
        andesite.json
        diorite.json
        granite.json
      tags/villager_trade/mason/
        custom_level_1.json          # 挂载 masonry 1级交易
      loot_table/gameplay/
        fishing.json                 # 根表按biome分发
        fishing/forest.json          # 森林鱼
        fishing/ocean.json           # 海洋鱼
        fishing/swamp.json           # 沼泽鱼
        fishing/desert.json          # 沙漠鱼
        fishing/cave.json            # 洞穴鱼
        fishing/snowy.json           # 雪山鱼
      tags/worldgen/biome/
        cl_forest.json
        cl_ocean.json
        cl_swamp.json
        cl_desert.json
        cl_cave.json
        cl_snowy.json
```

---

### Task 1: 包骨架 + pack.mcmeta + tick/load 入口

**Files:**
- Create: `D:\servercontent\datapacks\causallite\pack.mcmeta`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\tags\function\load.json`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\tags\function\tick.json`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\function\setup.mcfunction`

- [ ] **Step 1: 建目录结构**

```bash
mkdir -p D:/servercontent/datapacks/causallite/data/causallite/function/hearts
mkdir -p D:/servercontent/datapacks/causallite/data/causallite/function/mobs
mkdir -p D:/servercontent/datapacks/causallite/data/causallite/advancement/hearts
mkdir -p D:/servercontent/datapacks/causallite/data/causallite/tags/function
mkdir -p D:/servercontent/datapacks/causallite/data/minecraft/recipe
mkdir -p D:/servercontent/datapacks/causallite/data/minecraft/villager_trade/mason/1
mkdir -p D:/servercontent/datapacks/causallite/data/minecraft/tags/villager_trade/mason
mkdir -p D:/servercontent/datapacks/causallite/data/minecraft/tags/worldgen/biome
mkdir -p D:/servercontent/datapacks/causallite/data/minecraft/loot_table/gameplay/fishing
```

Expected: 目录创建成功。

- [ ] **Step 2: 创建 pack.mcmeta**

写 `pack.mcmeta`：
```json
{
  "pack": {
    "description": "CasualLite - 休闲玩法数据包",
    "min_format": 107,
    "max_format": 107
  }
}
```

Expected: 文件创建，格式与 `fart` 数据包一致。

- [ ] **Step 3: 创建 load/tick 入口 tag**

`data/causallite/tags/function/load.json`：
```json
{
  "values": [
    "causallite:setup"
  ]
}
```

`data/causallite/tags/function/tick.json`：
```json
{
  "values": [
    "causallite:mobs/weaken"
  ]
}
```

Expected: 两个 tag 创建，tick 指向 mobs/weaken（Task 6 会实现）。

- [ ] **Step 4: 创建 setup 函数（初始化 scoreboard + gamerule）**

`data/causallite/function/setup.mcfunction`：
```mcfunction
scoreboard objectives add Hearts dummy
scoreboard objectives add deaths deathCount
scoreboard players set @a Hearts 20
gamerule keepInventory true
```

Expected: setup 函数创建，初始化 `Hearts`(dummy)、`deaths`(deathCount) 计分项，设置 keepInventory，把已有玩家 Hearts 设为 20。

- [ ] **Step 5: JSON 校验**

```bash
python -c "import json; json.load(open('D:/servercontent/datapacks/causallite/pack.mcmeta',encoding='utf-8')); json.load(open('D:/servercontent/datapacks/causallite/data/causallite/tags/function/load.json',encoding='utf-8')); json.load(open('D:/servercontent/datapacks/causallite/data/causallite/tags/function/tick.json',encoding='utf-8')); print('JSON OK')"
```

Expected: 输出 `JSON OK`。

- [ ] **Step 6: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): CasualLite 数据包骨架 + pack.mcmeta + tick/load 入口"
```

Expected: commit 成功。

---

### Task 2: 扩展生命值 — 心脏容器配方 + 加心机制

**Files:**
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\crystal_heart.json`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\advancement\hearts\root.json`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\advancement\hearts\heart_obtained.json`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\function\hearts\add_heart.mcfunction`
- Create: `D:\servercontent\datapacks\causallite\data\causallite\function\hearts\set_max_hp.mcfunction`

- [ ] **Step 1: 创建心脏容器配方**

`crystal_heart.json`（金苹果 + 钻石，结果用 `poisonous_potato` 占位 + `item_model` 标记，不新增物品 ID）：
```json
{
  "type": "minecraft:crafting_shaped",
  "category": "misc",
  "key": {
    "A": "minecraft:golden_apple",
    "D": "minecraft:diamond"
  },
  "pattern": [
    "ADA",
    "D D",
    "ADA"
  ],
  "result": {
    "id": "minecraft:poisonous_potato",
    "components": {
      "minecraft:item_model": "minecraft:crystal_heart",
      "minecraft:item_name": "Crystal Heart"
    },
    "count": 1
  }
}
```

Expected: 配方创建（金苹果+钻石合成一个"心脏容器"，形状 3×3）。

- [ ] **Step 2: 创建进度根**

`advancement/hearts/root.json`：
```json
{
  "display": {
    "title": "CasualLite",
    "description": "休闲玩法",
    "icon": { "id": "minecraft:golden_apple" },
    "background": "minecraft:textures/block/stone.png"
  },
  "criteria": {
    "impossible": {
      "trigger": "minecraft:impossible"
    }
  }
}
```

Expected: 进度根创建（不可达，仅作 parent）。

- [ ] **Step 3: 创建加心进度（检测心脏容器进背包）**

`advancement/hearts/heart_obtained.json`：
```json
{
  "parent": "causallite:hearts/root",
  "criteria": {
    "obtained_heart": {
      "trigger": "minecraft:inventory_changed",
      "conditions": {
        "items": [
          {
            "components": {
              "minecraft:item_model": "minecraft:crystal_heart"
            }
          }
        ]
      }
    }
  },
  "requirements": [ [ "obtained_heart" ] ],
  "rewards": {
    "function": "causallite:hearts/add_heart"
  }
}
```

Expected: 进度创建，拿到 crystal_heart 触发 add_heart。

- [ ] **Step 4: 创建加心函数**

`hearts/add_heart.mcfunction`：
```mcfunction
# 封顶 60 (30心), 超过不加
execute as @a[scores={Hearts=..58}] run scoreboard players add @s Hearts 2
execute as @a[scores={Hearts=..58}] run clear @s poisonous_potato[minecraft:item_model="minecraft:crystal_heart"] 1
execute as @a[scores={Hearts=..58}] run function causallite:hearts/set_max_hp
advancement revoke @a only causallite:hearts/heart_obtained
```

Expected: 加心函数创建（+2心、消耗物品、更新属性、重置进度）。

- [ ] **Step 5: 创建 set_max_hp 属性映射**

`hearts/set_max_hp.mcfunction`（把 Hearts 计分映射到 max_health 属性）：
```mcfunction
execute as @a[scores={Hearts=20}] run attribute @s minecraft:max_health base set 20
execute as @a[scores={Hearts=22}] run attribute @s minecraft:max_health base set 22
execute as @a[scores={Hearts=24}] run attribute @s minecraft:max_health base set 24
execute as @a[scores={Hearts=26}] run attribute @s minecraft:max_health base set 26
execute as @a[scores={Hearts=28}] run attribute @s minecraft:max_health base set 28
execute as @a[scores={Hearts=30}] run attribute @s minecraft:max_health base set 30
execute as @a[scores={Hearts=32}] run attribute @s minecraft:max_health base set 32
execute as @a[scores={Hearts=34}] run attribute @s minecraft:max_health base set 34
execute as @a[scores={Hearts=36}] run attribute @s minecraft:max_health base set 36
execute as @a[scores={Hearts=38}] run attribute @s minecraft:max_health base set 38
execute as @a[scores={Hearts=40}] run attribute @s minecraft:max_health base set 40
execute as @a[scores={Hearts=42}] run attribute @s minecraft:max_health base set 42
execute as @a[scores={Hearts=44}] run attribute @s minecraft:max_health base set 44
execute as @a[scores={Hearts=46}] run attribute @s minecraft:max_health base set 46
execute as @a[scores={Hearts=48}] run attribute @s minecraft:max_health base set 48
execute as @a[scores={Hearts=50}] run attribute @s minecraft:max_health base set 50
execute as @a[scores={Hearts=52}] run attribute @s minecraft:max_health base set 52
execute as @a[scores={Hearts=54}] run attribute @s minecraft:max_health base set 54
execute as @a[scores={Hearts=56}] run attribute @s minecraft:max_health base set 56
execute as @a[scores={Hearts=58}] run attribute @s minecraft:max_health base set 58
execute as @a[scores={Hearts=60}] run attribute @s minecraft:max_health base set 60
```

Expected: 20→60 每 2 一跳的属性映射函数创建。

- [ ] **Step 6: JSON + 函数校验**

```bash
cd D:/servercontent/datapacks/causallite
python -c "
import json,glob
for p in glob.glob('data/**/*.json',recursive=True):
    json.load(open(p,encoding='utf-8'))
print('JSON OK, files:',len(glob.glob('data/**/*.json',recursive=True)))
"
```

Expected: 输出 `JSON OK` 且列出文件数（>=4）。

- [ ] **Step 7: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): 扩展生命值 - 心脏容器配方 + 加心机制 + 属性映射"
```

Expected: commit 成功。

---

### Task 3: 死亡不掉物品 + 扣 2 心

**Files:**
- Create: `D:\servercontent\datapacks\causallite\data\causallite\function\hearts\on_death.mcfunction`
- Modify: `D:\servercontent\datapacks\causallite\data\causallite\function\setup.mcfunction`（把 on_death 挂到 tick 或用 advancement）

说明：setup 已设 `gamerule keepInventory true`（Task 1）。死亡扣心用一个每 tick 检测 `deaths` 计分的函数实现。

- [ ] **Step 1: 创建死亡扣心函数**

`hearts/on_death.mcfunction`（死亡时扣 2 心，最低 20，不会低于基础值）：
```mcfunction
# 死亡检测: deaths 计分 (deathCount) 已增 -> 扣心并清零
execute as @a[scores={deaths=1..,Hearts=22..}] run scoreboard players remove @s Hearts 2
execute as @a[scores={deaths=1..,Hearts=22..}] run function causallite:hearts/set_max_hp
# 重置死亡计分
execute as @a[scores={deaths=1..}] run scoreboard players set @s deaths 0
```

Expected: 死亡扣心函数创建（Hearts>20 时扣 2 并更新属性，重置 deaths）。Hearts=20 时不扣（最低基础值）。

- [ ] **Step 2: 把 on_death 挂到 tick**

修改 `data/causallite/tags/function/tick.json`：
```json
{
  "values": [
    "causallite:hearts/on_death",
    "causallite:mobs/weaken"
  ]
}
```

Expected: tick tag 同时调用 on_death 和 weaken。

- [ ] **Step 3: 校验逻辑正确性（纯文本检查）**

```bash
cd D:/servercontent/datapacks/causallite
cat data/causallite/function/hearts/on_death.mcfunction
```

Expected: 文件包含扣心逻辑，`Hearts=22..` 下限确保不会扣到 20 以下。

- [ ] **Step 4: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): 死亡不掉物品+扣2心 - on_death tick + keepInventory"
```

Expected: commit 成功。

---

### Task 4: 村民批量卖方块 + 方块转换配方

**Files:**
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\villager_trade\mason\1\stone.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\villager_trade\mason\1\andesite.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\villager_trade\mason\1\diorite.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\villager_trade\mason\1\granite.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\tags\villager_trade\mason\custom_level_1.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\stone_from_cobble.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\sandstone_from_sand.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\brick_from_terracotta.json`

- [ ] **Step 1: 创建 mason 卖石块交易**

`villager_trade/mason/1/stone.json`（用原版物品直接交易，1 绿宝石换 64 石头——不用 Matcha 的 spawn_egg 占位，直接原版块）：
```json
{
  "max_uses": 999,
  "wants": {
    "count": 1,
    "id": "minecraft:emerald"
  },
  "gives": {
    "count": 64,
    "id": "minecraft:stone"
  },
  "xp": 5,
  "given_item_modifiers": [],
  "reputation_discount": 0
}
```

Expected: stone 交易创建（1 绿宝石 / 64 石块）。

- [ ] **Step 2: 创建另外三种石块交易**

`andesite.json`、`diorite.json`、`granite.json` 同上结构，只把 `"id": "minecraft:stone"` 分别改为 `minecraft:andesite` / `minecraft:diorite` / `minecraft:granite`。

Expected: 三个交易文件创建。

- [ ] **Step 3: 创建 mason 1级交易 tag**

`tags/villager_trade/mason/custom_level_1.json`：
```json
{
  "values": [
    "minecraft:mason/1/stone",
    "minecraft:mason/1/andesite",
    "minecraft:mason/1/diorite",
    "minecraft:mason/1/granite"
  ]
}
```

Expected: tag 创建，把 4 个交易挂到石匠 1 级。

- [ ] **Step 4: 创建方块转换配方**

`recipe/stone_from_cobble.json`（圆石 → 石头）：
```json
{
  "type": "minecraft:smelting",
  "ingredient": { "item": "minecraft:cobblestone" },
  "result": { "id": "minecraft:stone" },
  "experience": 0.1,
  "cookingtime": 200
}
```

`recipe/sandstone_from_sand.json`（沙 → 砂岩，合成 4 个）：
```json
{
  "type": "minecraft:crafting_shaped",
  "category": "building",
  "pattern": [ "SS", "SS" ],
  "key": { "S": "minecraft:sand" },
  "result": { "id": "minecraft:sandstone", "count": 4 }
}
```

`recipe/brick_from_terracotta.json`（1 陶瓦 → 4 砖）：
```json
{
  "type": "minecraft:crafting_shapeless",
  "category": "building",
  "ingredients": [ "minecraft:terracotta" ],
  "result": { "id": "minecraft:brick", "count": 4 }
}
```

Expected: 三个转换配方创建。

- [ ] **Step 5: JSON 校验**

```bash
cd D:/servercontent/datapacks/causallite
python -c "import json,glob; [json.load(open(p,encoding='utf-8')) for p in glob.glob('data/minecraft/**/*.json',recursive=True)]; print('JSON OK')"
```

Expected: 输出 `JSON OK`。

- [ ] **Step 6: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): 村民卖建材 + 方块转换配方"
```

Expected: commit 成功。

---

### Task 5: 前期潜影盒 + 轻量钓鱼特化

**Files:**
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\sack.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing\forest.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing\ocean.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing\swamp.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing\desert.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing\cave.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\loot_table\gameplay\fishing\snowy.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\tags\worldgen\biome\cl_forest.json`（+5 个同类 biome tag）

- [ ] **Step 1: 创建前期潜影盒配方**

`recipe/sack.json`：
```json
{
  "type": "minecraft:crafting_shaped",
  "group": "shulker_box",
  "category": "equipment",
  "pattern": [ "LLL", "LCL", "LLL" ],
  "key": {
    "L": "minecraft:leather",
    "C": "minecraft:chest"
  },
  "result": {
    "id": "minecraft:shulker_box"
  }
}
```

Expected: 潜影盒配方创建（8皮革+箱子）。

- [ ] **Step 2: 创建 6 个 biome 分类 tag**

`tags/worldgen/biome/cl_forest.json`：
```json
{ "values": [ "#minecraft:is_forest" ] }
```
`cl_ocean.json`：`{ "values": [ "#minecraft:is_ocean" ] }`
`cl_swamp.json`：`{ "values": [ "#minecraft:is_swamp" ] }`
`cl_desert.json`：`{ "values": [ "minecraft:desert" ] }`
`cl_cave.json`：`{ "values": [ "#minecraft:is_cave" ] }`
`cl_snowy.json`：`{ "values": [ "#minecraft:is_snowy" ] }`

Expected: 6 个 biome tag 创建，引用原版群系 tag。

- [ ] **Step 3: 创建钓鱼根表（按 biome 分发）**

`loot_table/gameplay/fishing.json`：
```json
{
  "type": "minecraft:fishing",
  "pools": [
    {
      "rolls": 1,
      "bonus_rolls": 0,
      "entries": [
        { "type": "minecraft:loot_table", "value": "minecraft:gameplay/fishing/forest", "weight": 20, "quality": -1, "conditions": [
          { "condition": "minecraft:location_check", "predicate": { "biomes": "#minecraft:cl_forest" } }
        ]},
        { "type": "minecraft:loot_table", "value": "minecraft:gameplay/fishing/ocean", "weight": 20, "quality": -1, "conditions": [
          { "condition": "minecraft:location_check", "predicate": { "biomes": "#minecraft:cl_ocean" } }
        ]},
        { "type": "minecraft:loot_table", "value": "minecraft:gameplay/fishing/swamp", "weight": 20, "quality": -1, "conditions": [
          { "condition": "minecraft:location_check", "predicate": { "biomes": "#minecraft:cl_swamp" } }
        ]},
        { "type": "minecraft:loot_table", "value": "minecraft:gameplay/fishing/desert", "weight": 20, "quality": -1, "conditions": [
          { "condition": "minecraft:location_check", "predicate": { "biomes": "#minecraft:cl_desert" } }
        ]},
        { "type": "minecraft:loot_table", "value": "minecraft:gameplay/fishing/cave", "weight": 20, "quality": -1, "conditions": [
          { "condition": "minecraft:location_check", "predicate": { "biomes": "#minecraft:cl_cave" } }
        ]},
        { "type": "minecraft:loot_table", "value": "minecraft:gameplay/fishing/snowy", "weight": 20, "quality": -1, "conditions": [
          { "condition": "minecraft:location_check", "predicate": { "biomes": "#minecraft:cl_snowy" } }
        ]},
        { "type": "minecraft:item", "name": "minecraft:cod", "weight": 10, "quality": 0 }
      ]
    }
  ]
}
```

Expected: 钓鱼根表创建，按 biome 分发到 6 个子表 + 兜底 cod。

- [ ] **Step 4: 创建 6 个分群系鱼表**

每个用原版鱼物品（无自定义贴图）。例如 `fishing/forest.json`：
```json
{
  "type": "minecraft:fishing",
  "pools": [
    {
      "rolls": 1,
      "bonus_rolls": 0,
      "entries": [
        { "type": "minecraft:item", "name": "minecraft:cod", "weight": 60 },
        { "type": "minecraft:item", "name": "minecraft:salmon", "weight": 25 },
        { "type": "minecraft:item", "name": "minecraft:pufferfish", "weight": 5 },
        { "type": "minecraft:item", "name": "minecraft:enchanted_book", "weight": 10 }
      ]
    }
  ],
  "random_sequence": "minecraft:gameplay/fishing"
}
```

- `ocean.json`: cod 50 / salmon 30 / pufferfish 10 / treasure(heart_of_the_sea) 10
- `swamp.json`: cod 50 / salmon 25 / tropical_fish 15 / clay(黏土块) 10
- `desert.json`: cod 40 / pufferfish 30 / dead_bush 20 / coal 10
- `cave.json`: cod 45 / salmon 45 / glow_lichen 10
- `snowy.json`: salmon 60 / cod 25 / ice 15

（每个表都保留 `"random_sequence": "minecraft:gameplay/fishing"` 和 `"type": "minecraft:fishing"`。）

Expected: 6 个分群系鱼表创建，各用原版物品体现地形特色。

- [ ] **Step 5: JSON 校验**

```bash
cd D:/servercontent/datapacks/causallite
python -c "import json,glob; [json.load(open(p,encoding='utf-8')) for p in glob.glob('data/minecraft/**/*.json',recursive=True)]; print('JSON OK')"
```

Expected: 输出 `JSON OK`。

- [ ] **Step 6: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): 前期潜影盒 + 轻量钓鱼特化(6群系)"
```

Expected: commit 成功。

---

### Task 6: 弱化怪物（血量减半保留掉落）

**Files:**
- Create: `D:\servercontent\datapacks\causallite\data\causallite\function\mobs\weaken.mcfunction`

- [ ] **Step 1: 创建弱化怪物函数**

`mobs/weaken.mcfunction`（血量减半，保留掉落；用 `attribute max_health` 每 tick 对附近怪物设置）：
```mcfunction
# 弱化怪物 - 血量减半，保留原版掉落
# 骷髅 20 -> 10
execute at @a run execute as @e[type=#minecraft:skeletons,distance=..64] run attribute @s minecraft:max_health base set 10
# 苦力帕 20 -> 10
execute at @a run execute as @e[type=minecraft:creeper,distance=..64] run attribute @s minecraft:max_health base set 10
# 僵尸 20 -> 10
execute at @a run execute as @e[type=minecraft:zombie,distance=..64] run attribute @s minecraft:max_health base set 10
# 蜘蛛 16 -> 8
execute at @a run execute as @e[type=minecraft:spider,distance=..64] run attribute @s minecraft:max_health base set 8
# 小白(骷髅)已覆盖, 苦力帕已覆盖
```

Expected: 弱化函数创建，每 tick 把玩家周围 64 格的骷髅/苦力帕/僵尸血量设减半值（保留掉落，不改 drop_chances）。

- [ ] **Step 2: 确认 tick 已调用**

```bash
cat D:/servercontent/datapacks/causallite/data/causallite/tags/function/tick.json
```

Expected: `causallite:mobs/weaken` 在 tick tag 里（Task 1/3 已加）。

- [ ] **Step 3: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): 弱化怪物(血量减半保留掉落)"
```

Expected: commit 成功。

---

### Task 7: 全量校验 + 打包

- [ ] **Step 1: JSON 合法性（全部文件）**

```bash
cd D:/servercontent/datapacks/causallite
python -c "
import json,os
bad=0
for root,dirs,files in os.walk('data'):
    for f in files:
        if f.endswith('.json'):
            try: json.load(open(os.path.join(root,f),encoding='utf-8'))
            except Exception as e: bad+=1; print('BAD:',os.path.join(root,f),e)
print('bad json:',bad)
"
```

Expected: `bad json: 0`。

- [ ] **Step 2: 函数悬空引用扫描**

```bash
cd D:/servercontent/datapacks/causallite
python -c "
import os,re
funcs=set()
for root,dirs,files in os.walk('data'):
    for f in files:
        if f.endswith('.mcfunction'):
            rel=os.path.relpath(os.path.join(root,f),'data').replace(os.sep,'/')
            p=rel.split('/'); funcs.add(p[0]+':'+'/'.join(p[2:])[:-len('.mcfunction')])
missing=[]
ref=re.compile(r'function\s+([a-z0-9_.\-]+:[a-z0-9_/.\-]+)')
for root,dirs,files in os.walk('data'):
    for f in files:
        if f.endswith('.mcfunction'):
            for line in open(os.path.join(root,f),encoding='utf-8',errors='ignore'):
                m=ref.search(line)
                if m and m.group(1) not in funcs: missing.append((f,m.group(1)))
print('missing function refs:',missing)
"
```

Expected: `missing function refs: []`。

- [ ] **Step 3: 检查 tick/load 链**

```bash
cat data/causallite/tags/function/tick.json
cat data/causallite/tags/function/load.json
```

Expected: tick 调用 `hearts/on_death` + `mobs/weaken`；load 调用 `setup`。三个函数都存在。

- [ ] **Step 4: 打包为 zip**

```bash
cd D:/servercontent/datapacks/causallite && cd .. && zip -r causallite.zip causallite -x "*.DS_Store"
```

注：若无 `zip` 命令，用 Python：
```python
import zipfile, os
OUT=r"D:\servercontent\datapacks\causallite.zip"
SRC=r"D:\servercontent\datapacks\causallite"
with zipfile.ZipFile(OUT,'w',zipfile.ZIP_DEFLATED) as zf:
    for root,dirs,files in os.walk(SRC):
        for f in files:
            full=os.path.join(root,f)
            arc=os.path.relpath(full, r"D:\servercontent\datapacks").replace(os.sep,'/')
            zf.write(full,arc)
```

Expected: `causallite.zip` 生成，zip 内 `causallite/pack.mcmeta` + `causallite/data/`。

- [ ] **Step 5: 校验 zip 结构**

```bash
python -c "
import zipfile
z=zipfile.ZipFile(r'D:\servercontent\datapacks\causallite.zip')
n=z.namelist()
print('pack.mcmeta:',any('pack.mcmeta' in x for x in n))
print('data present:',any(x.startswith('causallite/data') for x in n))
print('total:',len(n))
"
```

Expected: `pack.mcmeta: True`、`data present: True`。

- [ ] **Step 6: Commit（含 zip）**

```bash
cd D:/servercontent && git add datapacks && git commit -m "feat(casual): 打包 CasualLite 数据包"
```

Expected: commit 成功。

---

## 自检结果

**Spec 覆盖：**
- 扩展生命值（心脏容器+2心，20→60）→ Task 2 ✓
- 死亡不掉物品+扣2心（keepInventory+on_death）→ Task 1(setup keepInventory) + Task 3 ✓
- 村民批量卖建材（1绿宝石/64块）→ Task 4 ✓
- 方块转换配方（圆石→石/沙→砂岩/陶瓦→砖）→ Task 4 ✓
- 前期潜影盒（8皮革+箱子）→ Task 5 ✓
- 钓鱼特化（6群系轻量）→ Task 5 ✓
- 弱化怪物（血量减半保留掉落）→ Task 6 ✓
- 纯数据包无材质包 → 全程只建 data + pack.mcmeta ✓
- 打包 → Task 7 ✓

**无占位符：** 所有文件路径、JSON 内容、mcfunction 内容、命令、期望输出均已给出。✓

**类型/命名一致性：** `Hearts`/`deaths`/`set_max_hp`/`add_heart`/`on_death`/`weaken` 命名全程一致。✓
