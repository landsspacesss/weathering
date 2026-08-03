# Matcha Lite 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 Matcha Flavoured 1.03 精简为「保内容，改规则」版——删假饥饿、恢复自然回血与原版昼夜，保留全部内容，产出 `Matcha_Lite.zip`。

**Architecture:** 在解压副本 `/tmp/matcha/unpacked/` 上做原地修剪：删除少量规则层文件（`manage_hunger`、昼夜时间线、群系重写、beta村庄、自定义睡眠）、编辑 4 个框架函数、用 Python 脚本批量把 108 个料理配方营养值从 0 对齐原版（保留独特效果）。然后静态校验并重新打包为 `Matcha_Lite.zip`。

**Tech Stack:** Minecraft 26.2 数据包（.json 配方 / .mcfunction 函数 / 标签）、Python 3（校验 + 批量编辑脚本）、`zip` 打包。

**来源数据包:** 已解压在 `/tmp/matcha/unpacked/`（Matcha Flavoured 1.03，来自 Modrinth 下载 `Matcha_1.03.zip`）。原 zip 不动。

---

## 工作目录与备份

所有改动在 `/tmp/matcha/unpacked/` 副本上进行。若中途出错，重新解压 `Matcha_1.03.zip` 即可恢复，无需 git。

---

### Task 1: 删除假饥饿机制 `manage_hunger`

**Files:**
- Delete: `/tmp/matcha/unpacked/data/main/function/mechanic/manage_hunger.mcfunction`
- Modify: `/tmp/matcha/unpacked/data/main/function/setup/ticking_functions.mcfunction`（移除 `manage_hunger` 行）

- [ ] **Step 1: 删除 manage_hunger 函数**

```bash
rm /tmp/matcha/unpacked/data/main/function/mechanic/manage_hunger.mcfunction
```

Expected: 文件被删除。

- [ ] **Step 2: 查看当前 ticking_functions 内容**

```bash
cat /tmp/matcha/unpacked/data/main/function/setup/ticking_functions.mcfunction
```

Expected: 列出若干 `function main:mechanic/...` 行，含 `function main:mechanic/manage_hunger`。

- [ ] **Step 3: 编辑 ticking_functions，移除 manage_hunger 行**

用 Edit 工具删除该行：
```
function main:mechanic/manage_hunger
```

Expected: 该行从文件中消失，其余行保持不变。

- [ ] **Step 4: 校验没有悬空引用 manage_hunger**

```bash
grep -rn "manage_hunger" /tmp/matcha/unpacked/data/
```

Expected: 无输出（没有任何文件再引用它）。

- [ ] **Step 5: Commit（如该目录在 git 管理下）或记录进度**

本步骤产生的改动在 `/tmp/matcha/unpacked/`（非 git 仓库），无需 commit。若实现时选择了 git 管理副本，则 `git add` + `git commit`。

---

### Task 2: 恢复自然回血 gamerule

**Files:**
- Modify: `/tmp/matcha/unpacked/data/main/function/setup/gamerules.mcfunction`

- [ ] **Step 1: 查看当前 gamerules**

```bash
cat /tmp/matcha/unpacked/data/main/function/setup/gamerules.mcfunction
```

Expected: 含 `gamerule natural_health_regeneration false` 和 `gamerule advance_time false` 两行（后者在 Task 3 处理）。

- [ ] **Step 2: 把自然回血改为 true**

用 Edit 工具将：
```
gamerule natural_health_regeneration false
```
改为：
```
gamerule natural_health_regeneration true
```

Expected: 该行现在为 `true`。

- [ ] **Step 3: 校验**

```bash
grep "natural_health_regeneration" /tmp/matcha/unpacked/data/main/function/setup/gamerules.mcfunction
```

Expected: 输出 `gamerule natural_health_regeneration true`。

---

### Task 3: 恢复原版昼夜 + 睡眠，世界生成回归原版

**Files:**
- Modify: `/tmp/matcha/unpacked/data/main/function/setup/gamerules.mcfunction`（删 `advance_time false` 行）
- Modify: `/tmp/matcha/unpacked/data/main/function/setup/ticking_functions.mcfunction`（移除 `mechanic/sleep` 行）
- Modify: `/tmp/matcha/unpacked/data/main/function/setup/load.mcfunction`（移除 `load_day_cycle_extender` 行）
- Delete: `data/minecraft/dimension_type/overworld.json`
- Delete: `data/minecraft/timeline/`（day.json + moon.json）
- Delete: `data/minecraft/worldgen/biome/`
- Delete: `data/minecraft/worldgen/structure/village_beta/`
- Delete: `data/minecraft/worldgen/structure_set/`
- Delete: `data/minecraft/worldgen/template_pool/`
- Delete: `data/main/function/environmental/day_cycle_extender.mcfunction`
- Delete: `data/main/function/environmental/load_day_cycle_extender.mcfunction`
- Delete: `data/main/function/mechanic/sleep.mcfunction`

⚠️ **保留** `data/minecraft/tags/worldgen/biome/`（钓鱼 tag，含 `freshwater_*`/`saltwater_*`/`swamps` 等）——它引用原版群系 ID，不依赖被删的群系重写。

- [ ] **Step 1: 删除世界生成/时间线/beta村庄目录**

```bash
cd /tmp/matcha/unpacked
rm -f data/minecraft/dimension_type/overworld.json
rm -rf data/minecraft/timeline
rm -rf data/minecraft/worldgen/biome
rm -rf data/minecraft/worldgen/structure/village_beta
rm -rf data/minecraft/worldgen/structure_set
rm -rf data/minecraft/worldgen/template_pool
```

Expected: 这些路径不再存在。

- [ ] **Step 2: 删除昼夜扩展与自定义睡眠函数**

```bash
rm -f data/main/function/environmental/day_cycle_extender.mcfunction
rm -f data/main/function/environmental/load_day_cycle_extender.mcfunction
rm -f data/main/function/mechanic/sleep.mcfunction
```

Expected: 三个文件被删除。

- [ ] **Step 3: 编辑 gamerules，删除 advance_time false 行**

用 Edit 工具删除：
```
gamerule advance_time false
```

Expected: 该行从文件中消失。

- [ ] **Step 4: 编辑 ticking_functions，移除 mechanic/sleep 行**

用 Edit 工具删除：
```
function main:mechanic/sleep
```

Expected: 该行消失。

- [ ] **Step 5: 编辑 load.mcfunction，移除 load_day_cycle_extender 行**

```bash
cat /tmp/matcha/unpacked/data/main/function/setup/load.mcfunction
```

用 Edit 工具删除：
```
function main:environmental/load_day_cycle_extender
```

Expected: 该行消失，保留 `scoreboard`/`gamerules`/`tellraw` 调用。

- [ ] **Step 6: 校验无悬空引用**

```bash
cd /tmp/matcha/unpacked
grep -rn "day_cycle_extender\|mechanic/sleep\|load_day_cycle" data/
```

Expected: 无输出（ticking/load 都不再引用已删函数）。

- [ ] **Step 7: 确认钓鱼 tag 仍在**

```bash
ls /tmp/matcha/unpacked/data/minecraft/tags/worldgen/biome/
```

Expected: `freshwater_cold.json`、`saltwater_*.json`、`swamps.json` 等仍在（未被 Task 3 误删）。

---

### Task 4: 批量把料理营养值对齐原版（保留独特效果）

**Files:**
- Modify: `/tmp/matcha/unpacked/data/food/recipe/*.json`（108 个 `nutrition:0` 配方，tab 缩进）
- Create（临时校验脚本，用后删除）: `/tmp/matcha/fix_nutrition.py`

**背景：** 108 个料理配方 `minecraft:food.nutrition: 0`、`saturation: 0`。要改成原版合理值（营养 4、饱和度 0.4），同时**绝不动** `on_consume_effects`（独特效果）。crafting 里的 `golden_pie`（6/7）和 `stuffed_mushrooms`（2/0.5）已非 0，不处理。

- [ ] **Step 1: 确认待改文件清单与计数**

```bash
cd /tmp/matcha/unpacked
grep -rl '"nutrition": *0' data/food/recipe/ | wc -l
```

Expected: `108`。

- [ ] **Step 2: 写 Python 脚本批量修改**

创建 `/tmp/matcha/fix_nutrition.py`：

```python
import json, glob, os

BASE = "/tmp/matcha/unpacked/data/food/recipe"
count = 0
for path in glob.glob(os.path.join(BASE, "*.json")):
    with open(path, encoding="utf-8") as fh:
        data = json.load(fh)
    food = data.get("result", {}).get("components", {}).get("minecraft:food")
    if not food or food.get("nutrition", 0) != 0:
        continue
    food["nutrition"] = 4
    food["saturation"] = 0.4
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(data, fh, ensure_ascii=False, indent="\t")
        fh.write("\n")
    count += 1
print(f"updated {count} recipes")
```

- [ ] **Step 3: 运行脚本**

```bash
python /tmp/matcha/fix_nutrition.py
```

Expected: 输出 `updated 108 recipes`。

- [ ] **Step 4: 校验营养已改、效果未删**

```bash
cd /tmp/matcha/unpacked
echo "仍为0的: $(grep -rl '\"nutrition\": *0' data/food/recipe/ | wc -l)"
echo "改为4的: $(grep -rl '\"nutrition\": *4' data/food/recipe/ | wc -l)"
echo "独特效果仍存在抽查:"
grep -l "on_consume_effects" data/food/recipe/ramen.json data/food/recipe/golden_apple_empanada.json
```

Expected:
- 仍为0的: `0`
- 改为4的: `108`
- 两个抽查文件都输出文件名（`on_consume_effects` 仍在）

- [ ] **Step 5: 删除临时脚本**

```bash
rm /tmp/matcha/fix_nutrition.py
```

Expected: 脚本被删除。

- [ ] **Step 6: 抽查一个文件确认 JSON 合法 + tab 缩进**

```bash
python -c "import json; json.load(open('/tmp/matcha/unpacked/data/food/recipe/ramen.json',encoding='utf-8')); print('ramen OK')"
```

Expected: 输出 `ramen OK`（JSON 可解析）。

---

### Task 5: 全量静态校验

- [ ] **Step 1: JSON 合法性检查（保留的全部 .json）**

```bash
cd /tmp/matcha/unpacked
python -c "
import json, os, sys
bad = []
for root, dirs, files in os.walk('data'):
    for f in files:
        if f.endswith('.json'):
            p = os.path.join(root, f)
            try:
                json.load(open(p, encoding='utf-8'))
            except Exception as e:
                bad.append((p, str(e)))
print('bad json count:', len(bad))
for p, e in bad[:20]:
    print(p, e)
"
```

Expected: `bad json count: 0`。

- [ ] **Step 2: 函数悬空引用扫描**

```bash
cd /tmp/matcha/unpacked
python -c "
import os, re
missing = []
# 收集所有已存在的 .mcfunction 相对路径（无扩展、无前缀）
funcs = set()
for root, dirs, files in os.walk('data'):
    for f in files:
        if f.endswith('.mcfunction'):
            rel = os.path.relpath(os.path.join(root, f), 'data')
            parts = rel.split(os.sep)
            ns = parts[0]
            rest = '/'.join(parts[1:])[:-len('.mcfunction')]
            funcs.add(f'{ns}:{rest}')
# 扫描所有 mcfunction 里的 function 调用
ref = re.compile(r'function\s+([a-z0-9_.\-]+:[a-z0-9_/.\-]+)')
for root, dirs, files in os.walk('data'):
    for f in files:
        if f.endswith('.mcfunction'):
            p = os.path.join(root, f)
            for line in open(p, encoding='utf-8', errors='ignore'):
                m = ref.search(line)
                if m and m.group(1) not in funcs:
                    missing.append((p, m.group(1)))
print('missing function refs:', len(missing))
for p, t in missing[:30]:
    print(p, '->', t)
"
```

Expected: `missing function refs: 0`（重点确认 `ticking_functions`、`load` 不再引用已删函数）。

- [ ] **Step 3: 确认删除范围外的关键机制都在**

```bash
cd /tmp/matcha/unpacked
ls data/main/function/mechanic/hpdown.mcfunction
ls data/main/function/mechanic/spawn_mechanic/ 2>/dev/null | head -1
ls data/main/function/mechanic/check_anvil_interaction.mcfunction
ls data/crafting/recipe/sack.json
ls data/main/function/mechanic/set_max_hp.mcfunction
ls data/minecraft/loot_table/gameplay/fishing.json
ls data/minecraft/tags/worldgen/biome/freshwater_cold.json
```

Expected: 每个 `ls` 都输出对应文件（全部保留机制仍在）。

---

### Task 6: 重新打包为 Matcha_Lite.zip

**Files:**
- Create: `D:\servercontent\Matcha_Lite.zip`

- [ ] **Step 1: 打包**

```bash
cd /tmp/matcha/unpacked
zip -r /d/servercontent/Matcha_Lite.zip . -x "*.DS_Store"
```

注：Git Bash 下 `/d/servercontent/` 映射 `D:\servercontent\`。

- [ ] **Step 2: 校验 zip 根层结构**

```bash
python -c "
import zipfile
z = zipfile.ZipFile(r'D:\servercontent\Matcha_Lite.zip')
names = z.namelist()
print('data/ 存在:', any(n.startswith('data/') for n in names))
print('assets/ 存在:', any(n.startswith('assets/') for n in names))
print('pack.mcmeta 存在:', 'pack.mcmeta' in names)
print('文件总数:', len(names))
"
```

Expected: `data/ 存在: True`、`assets/ 存在: True`、`pack.mcmeta 存在: True`。

---

### Task 7: 交付说明

- [ ] **Step 1: 告知用户安装方式**

向用户说明：
- 将 `Matcha_Lite.zip` 放入世界的 `datapacks` 文件夹（世界创建时"More"→"Datapacks"→"Open Pack Folder"，或编辑世界→"Open World Folder"→`datapacks`）
- 将同一文件放入 resourcepack 文件夹（如需自定义贴图/模型生效）
- 不要用 Modrinth 自动加载，需手动放入并移动到"Selected"列
- 首次加载若显示 "🍵 Matcha Flavoured is now loaded" 即安装成功
- 建议新世界使用；若用于已有世界，先备份

---

## 自检结果

**Spec 覆盖：**
- 改动 1（删假饥饿 + 食物营养对齐原版，保留独特效果）→ Task 1 + Task 4 ✓
- 改动 2（恢复自然回血）→ Task 2 ✓
- 改动 3（恢复昼夜/睡眠，删群系重写/时间线/beta村庄）→ Task 3 ✓
- 保留钓鱼（不删 biome tag）→ Task 3 Step 7 校验 ✓
- 保留怪物机制 / hpdown / 铁砧 / 前期潜影盒 / set_max_hp → Task 5 Step 3 校验 ✓
- 产出 `Matcha_Lite.zip` → Task 6 ✓

**无占位符：** 所有文件路径、命令、代码、期望输出均已给出。✓

**类型/命名一致性：** 文件名（`manage_hunger`、`day_cycle_extender`、`mechanic/sleep`、`sack.json`、`set_max_hp` 等）均来自实际 `ls` 验证。✓
