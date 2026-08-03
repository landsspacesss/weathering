# CasualLite 食物烧制效果实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给 CasualLite 数据包新增 8 个烤制食物配方，烤制后外观不变但吃下触发独特状态效果。

**Architecture:** 在 `datapacks/causallite/data/minecraft/recipe/` 新增 8 个 `minecraft:smelting` 配方，结果仍是原版食物 ID（外观不变），通过 `result.components` 的 `minecraft:consumable.on_consume_effects` 加效果 + `minecraft:food` 加营养。纯数据包，无新物品、无材质包。

**Tech Stack:** Minecraft 26.2 数据包（pack format 107）、`.json` smelting 配方、Python 3（校验脚本）。

**参考格式:** Matcha Flavoured 的 `data/food/recipe/cooked_beef.json`（已验证 26.2 的 smelting + consumable + food 组件结构）。我们**不加** Matcha 的 `item_model`/`lore`/`item_name`（那是它的占位物品方案），保持原版外观。

**现有 recipe 目录:** `datapacks/causallite/data/minecraft/recipe/` 已有 5 个文件（brick_from_terracotta/crystal_heart/sack/sandstone_from_sand/stone_from_cobble），本次 8 个新配方不冲突。

---

## 配方文件结构

8 个文件全部新建在 `D:\servercontent\datapacks\causallite\data\minecraft\recipe\`：

| 文件 | 输入 | 结果(ID) | 效果 | nutrition/sat |
|------|------|---------|------|--------------|
| `cooked_carrot.json` | carrot | carrot | 夜视 30s | 6 / 0.6 |
| `baked_apple.json` | apple | apple | 再生 10s | 6 / 0.6 |
| `baked_golden_apple.json` | golden_apple | golden_apple | 力量II 30s + 再生 20s | 8 / 0.8 |
| `cooked_beef.json` | beef | cooked_beef | 力量 30s + 抗性 30s | 8 / 0.8 |
| `cooked_cod.json` | cod | cooked_cod | 水下呼吸 60s | 6 / 0.6 |
| `baked_pumpkin.json` | pumpkin | pumpkin | 健康提升 30s | 6 / 0.6 |
| `cooked_beetroot.json` | beetroot | beetroot | 抗性提升 30s | 6 / 0.6 |
| `baked_potato.json` | potato | baked_potato | 速度 30s | 6 / 0.6 |

---

### Task 1: 8 个烤制食物配方

**Files:**
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\cooked_carrot.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\baked_apple.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\baked_golden_apple.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\cooked_beef.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\cooked_cod.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\baked_pumpkin.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\cooked_beetroot.json`
- Create: `D:\servercontent\datapacks\causallite\data\minecraft\recipe\baked_potato.json`

- [ ] **Step 1: 创建 cooked_carrot.json（烤胡萝卜→夜视）**

写 `cooked_carrot.json`：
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

Expected: 文件创建。烤胡萝卜 → 还是 carrot 外观，吃下触发夜视 30s。

- [ ] **Step 2: 创建 baked_apple.json（烤苹果→再生）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:apple",
  "result": {
    "id": "minecraft:apple",
    "components": {
      "minecraft:food": { "nutrition": 6, "saturation": 0.6, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:regeneration", "duration": 200, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.1,
  "cookingtime": 100
}
```

Expected: 文件创建。烤苹果 → 苹果外观，吃下再生 10s。

- [ ] **Step 3: 创建 baked_golden_apple.json（烤金苹果→力量II+再生）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:golden_apple",
  "result": {
    "id": "minecraft:golden_apple",
    "components": {
      "minecraft:food": { "nutrition": 8, "saturation": 0.8, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:strength", "amplifier": 1, "duration": 600, "show_particles": false, "show_icon": true },
              { "id": "minecraft:regeneration", "duration": 400, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.2,
  "cookingtime": 100
}
```

Expected: 文件创建。烤金苹果 → 金苹果外观，吃下力量II 30s + 再生 20s。

- [ ] **Step 4: 创建 cooked_beef.json（烤牛肉→力量+抗性）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:beef",
  "result": {
    "id": "minecraft:cooked_beef",
    "components": {
      "minecraft:food": { "nutrition": 8, "saturation": 0.8, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:strength", "duration": 600, "show_particles": false, "show_icon": true },
              { "id": "minecraft:resistance", "duration": 600, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.35,
  "cookingtime": 200
}
```

Expected: 文件创建。烤牛肉 → 熟牛肉外观，吃下力量 30s + 抗性 30s。

- [ ] **Step 5: 创建 cooked_cod.json（烤鱼→水下呼吸）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:cod",
  "result": {
    "id": "minecraft:cooked_cod",
    "components": {
      "minecraft:food": { "nutrition": 6, "saturation": 0.6, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:water_breathing", "duration": 1200, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.35,
  "cookingtime": 200
}
```

Expected: 文件创建。烤鱼 → 熟鳕鱼外观，吃下水下呼吸 60s。

- [ ] **Step 6: 创建 baked_pumpkin.json（烤南瓜→健康提升）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:pumpkin",
  "result": {
    "id": "minecraft:pumpkin",
    "components": {
      "minecraft:food": { "nutrition": 6, "saturation": 0.6, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:health_boost", "duration": 600, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.1,
  "cookingtime": 100
}
```

Expected: 文件创建。烤南瓜 → 南瓜外观，吃下健康提升 30s。

- [ ] **Step 7: 创建 cooked_beetroot.json（烤甜菜→抗性提升）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:beetroot",
  "result": {
    "id": "minecraft:beetroot",
    "components": {
      "minecraft:food": { "nutrition": 6, "saturation": 0.6, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:resistance", "duration": 600, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.1,
  "cookingtime": 100
}
```

Expected: 文件创建。烤甜菜 → 甜菜外观，吃下抗性 30s。

- [ ] **Step 8: 创建 baked_potato.json（烤土豆→速度）**

```json
{
  "type": "minecraft:smelting",
  "category": "food",
  "ingredient": "minecraft:potato",
  "result": {
    "id": "minecraft:baked_potato",
    "components": {
      "minecraft:food": { "nutrition": 6, "saturation": 0.6, "can_always_eat": true },
      "minecraft:consumable": {
        "on_consume_effects": [
          { "type": "minecraft:apply_effects", "effects": [
              { "id": "minecraft:speed", "duration": 600, "show_particles": false, "show_icon": true }
          ], "probability": 1.0 }
        ]
      }
    }
  },
  "experience": 0.35,
  "cookingtime": 200
}
```

Expected: 文件创建。烤土豆 → 烤土豆外观，吃下速度 30s。

- [ ] **Step 9: JSON 校验（全部 8 个新配方 + 已有配方）**

```bash
python -c "import json,glob; [json.load(open(p,encoding='utf-8')) for p in glob.glob('D:/servercontent/datapacks/causallite/data/**/*.json',recursive=True)]; print('JSON OK, total:',len(glob.glob('D:/servercontent/datapacks/causallite/data/**/*.json',recursive=True)))"
```

Expected: 输出 `JSON OK` 且列出文件数（应为 35：原 27 + 新 8）。

- [ ] **Step 10: 确认每个配方结果 ID 是原版物品（外观不变）**

```bash
cd D:/servercontent/datapacks/causallite
python -c "
import json
for f in ['cooked_carrot','baked_apple','baked_golden_apple','cooked_beef','cooked_cod','baked_pumpkin','cooked_beetroot','baked_potato']:
    d=json.load(open(f'data/minecraft/recipe/{f}.json',encoding='utf-8'))
    rid=d['result']['id']; eff=d['result']['components']['minecraft:consumable']['on_consume_effects'][0]['effects'][0]['id']
    print(f'{f}: result={rid} effect={eff}')
"
```

Expected: 8 行，每行显示结果 ID 是原版食物、效果正确。

- [ ] **Step 11: Commit**

```bash
cd D:/servercontent && git add datapacks/causallite && git commit -m "feat(casual): 8种烤制食物效果 - 外观不变吃下触发独特效果"
```

Expected: commit 成功。

---

### Task 2: 全量校验 + 重新打包

- [ ] **Step 1: 函数悬空引用扫描（确认没破坏现有功能）**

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

- [ ] **Step 2: 重新打包（根层 pack.mcmeta + data/）**

```bash
cd D:/servercontent/datapacks && rm -f causallite.zip && python -c "
import zipfile, os
SRC=r'D:\servercontent\datapacks\causallite'
OUT=r'D:\servercontent\datapacks\causallite.zip'
count=0
with zipfile.ZipFile(OUT,'w',zipfile.ZIP_DEFLATED) as zf:
    for root,dirs,files in os.walk(SRC):
        for f in files:
            full=os.path.join(root,f)
            arc=os.path.relpath(full, SRC).replace(os.sep,'/')
            zf.write(full,arc); count+=1
print('files zipped:',count)
"
```

Expected: `files zipped: 41`（原 33 + 新 8）。

- [ ] **Step 3: 校验 zip 根层结构**

```bash
python -c "
import zipfile
z=zipfile.ZipFile(r'D:\servercontent\datapacks\causallite.zip')
n=z.namelist()
print('pack.mcmeta:', 'pack.mcmeta' in n)
print('data/:', any(x.startswith('data/') for x in n))
print('carrot recipe:', 'data/minecraft/recipe/cooked_carrot.json' in n)
print('total:',len(n))
"
```

Expected: `pack.mcmeta: True`、`data/: True`、`carrot recipe: True`。

- [ ] **Step 4: Commit（含 zip）**

```bash
cd D:/servercontent && git add datapacks && git commit -m "feat(casual): 打包食物效果版数据包"
```

Expected: commit 成功。

---

## 自检结果

**Spec 覆盖：**
- 8 种烤制食物（烤胡萝卜=夜视/烤苹果=再生/烤金苹果=力量II+再生/烤牛肉=力量+抗性/烤鱼=水下呼吸/烤南瓜=健康提升/烤甜菜=抗性/烤土豆=速度）→ Task 1 Step 1-8 ✓
- 外观不变（结果 ID = 原版食物）→ Step 10 校验 ✓
- 纯数据包、无新物品/材质包 → 全程只加 recipe JSON ✓
- 打包根层正确 → Task 2 Step 2-3 ✓

**无占位符：** 8 个配方的完整 JSON 全部给出。✓

**类型/命名一致性：** 配方文件名、效果 ID、nutrition 值一致。✓
