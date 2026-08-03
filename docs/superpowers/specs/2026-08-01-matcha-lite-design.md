# Matcha Flavoured → Matcha Lite（保内容，改规则）

日期：2026-08-01

## Context

用户的 Minecraft 服务器想要 **休闲 + 好玩 + 闲逛有反馈**。原版 **Matcha Flavoured 1.03**（26.2 datapack + 自带 resource pack）是一个 50 项全面改动的休闲向大包。用户认为它"改的太多了"，但**不是嫌内容多，而是嫌它把原版基础规则改掉了**（没饥饿、没自然回血、石质工具没了、昼夜时间线怪异）。

经多轮头脑风暴收敛出的设计原则：

> **「保内容，改规则」——保留 Matcha 加的所有内容（装备、附魔、祝福书、音乐、宝石、植物、建筑经济、钓鱼、怪物、前期潜影盒），只把基础规则恢复原版（饥饿、回血、昼夜），删掉建在"无回血"上的假机制。**

用户明确**保留**的点（各轮已确认）：
- 原版工具 + 全部高阶装备线共存（青铜/钢/琥珀/铭/下界合金高级，用原版材料+宝石合成）
- 全部宝石矿物（琥珀/蛋白石/红宝石/黄玉）+ divine fragments
- 全部自定义附魔 + 祝福书 + 自定义音乐
- 全部植物/食材的**独特效果**（保留全部，营养值仅对齐原版）
- 建筑材料经济（村民批量卖方块 + 方块转换配方）
- **钓鱼大改**（生物群系特化 50 种鱼）
- **怪物刷新机制**（`spawn_mechanic`：弱化怪物 + 不爆武器）
- **hpdown 死亡扣心 + 可扩展生命值**（死亡不掉落 + 完全不扣心会太超模，故保留扣心）
- keep_inventory、弱化怪物、**前期潜影盒**（sack 配方）、全部 `assets/`

**要改的只有 4 处**（都在规则层）。

## 产出

在 `/tmp/matcha/unpacked/`（已解压的 1.03 副本）上做**原地修剪**，打包成 `Matcha_Lite.zip`（26.2 datapack + 自带 resource pack），交付到 `D:\servercontent\`。用户手动放入 datapack 和 resourcepack 文件夹（不使用 Modrinth 自动加载）。

## 改动清单

### 改动 1：删除假饥饿，恢复原版饥饿条
- **删除** `data/main/function/mechanic/manage_hunger.mcfunction`（Matcha 用低饱食给饱和/高饱食给饥饿效果来替代饥饿的机制）
- **编辑** `data/main/function/setup/ticking_functions.mcfunction`：移除 `function main:mechanic/manage_hunger` 行
- **批量编辑**自定义食物配方：`minecraft:food.nutrition` 从 `0` → 原版合理值（约 4–8），`saturation` 同步（约 0.3–0.6），`can_always_eat` 视情况保留
  - **`on_consume_effects`（每种植物的独特效果）全部不动** —— 这是用户核心诉求
  - 涉及 `data/food/recipe/` 以及散落在 `crafting/`/`smoking/`/`smelting/` 的料理
  - 两种食物结构：`custom_model_data.strings`（如 ramen）与 `item_model`（如 empanada），都要覆盖
- 原版饥饿条机制无需改动，恢复营养后自然生效

### 改动 2：恢复自然回血
- **编辑** `data/main/function/setup/gamerules.mcfunction`：`natural_health_regeneration false` → `true`

### 改动 3：恢复原版昼夜 + 睡眠；世界生成回归原版
- **编辑** `setup/gamerules.mcfunction`：删除 `advance_time false` 行
- **删除** 群系/时间线重写（世界生成完全原版）：
  - `data/minecraft/dimension_type/overworld.json`
  - `data/minecraft/timeline/`（day.json + moon.json）
  - `data/minecraft/worldgen/biome/`（群系重写：天空颜色/时间线/生成物）
  - `data/minecraft/worldgen/structure/village_beta/`（beta 村庄）
  - `data/minecraft/worldgen/structure_set/`、`template_pool/`（随 beta 村庄）
- **删除** 自定义睡眠 + 昼夜扩展：
  - `data/main/function/environmental/day_cycle_extender.mcfunction`
  - `data/main/function/environmental/load_day_cycle_extender.mcfunction`
  - `data/main/function/mechanic/sleep.mcfunction`（自定义 SleepTimer + `time add 120`，配合 `advance_time false`）
- **编辑** `setup/load.mcfunction`：移除 `function main:environmental/load_day_cycle_extender`
- **编辑** `setup/ticking_functions.mcfunction`：移除 `function main:mechanic/sleep`

### 注意：钓鱼与群系重写不冲突（保留钓鱼）
- 钓鱼的生物群系 tag 位于 **`data/minecraft/tags/worldgen/biome/`**（`freshwater_*`、`saltwater_*`、`swamps` 等），**引用原版群系 ID**（如 `minecraft:jagged_peaks`），不依赖群系重写
- 因此保留 `tags/worldgen/biome/` 的钓鱼 tag + `loot_table/gameplay/fishing/` + `fishing.json`，钓鱼照常生效
- **实现时核实** `deep_dark`/`pale_garden`/`sulfur_caves` 等特殊鱼 tag 的引用是否均为原版群系 ID，若是则无冲突

## 保留清单（不删，改动 1-3 未涉及即自动保留）

- **框架**：`data/minecraft/tags/function/load.json` + `tick.json`、`setup/load`、`setup/scoreboard`、`setup/ticking_functions`
- **可扩展生命值**：`set_max_hp`、`process/clear_heart_container`、`crystal_heart` 配方 + advancement、`kleis_items/crystal_heart` 掉落；**`hpdown` 保留**（死亡扣 2 心）
- **建筑材料经济**：`mason` villager_trade + trade_set + tags、方块转换 crafting、`smoking`/`blasting`/`stonecutting` 全套
- **装备**：原版工具基线 + 全部高阶装备线（青铜/钢/琥珀/铭/下界合金高级）、签名装备、全部合金配方 + 宝石矿物 + divine fragments
- **附魔/祝福书/音乐**：`main/enchantment/`、`blessings/`、`custom_music/`、`main/jukebox_song/`
- **钓鱼**：`loot_table/gameplay/fishing/` + `fishing.json` + `tags/worldgen/biome/` 鱼类 tag
- **怪物刷新**：`mechanic/spawn_mechanic/`
- **铁砧互动**：`mechanic/check_anvil_interaction.mcfunction` + `check_anvil_interaction_delayed.mcfunction`（铁砧互动触发 `set_xp`）、`anvil_interaction` 计分项
- **植物/食物**：全部料理配方 + 独特效果（营养对齐原版）
- **前期潜影盒**：`crafting/recipe/sack.json`（8 皮革 + 箱子 → 潜影盒）
- **gamerule**：keep_inventory、spawn_phantoms false、爆炸掉落不衰减、末影珍珠不掉落
- **全部 `assets/`** 资源包

## 验证（无法跑 MC，改为静态校验）

1. **JSON 合法性**：python 逐文件检查所有保留的 `.json` 能解析
2. **函数悬空引用**：扫描 `data/` 中所有 `function <name>` 引用的 mcfunction 目标必须存在（重点：`setup/ticking_functions`、`setup/load`）
3. **食物营养值抽查**：确认 `nutrition` 已改、`on_consume_effects` 未删
4. **tag 引用检查**：钓鱼 tag 引用的群系 ID 存在
5. **打包**：`zip -r Matcha_Lite.zip`，确认 `data/`、`assets/`、`pack.mcmeta` 均在 zip 根层
6. **交付说明**：提醒用户手动放入 datapack 与 resourcepack 文件夹，不要用 Modrinth 自动加载；首次加载应显示 "🍵 Matcha Flavoured is now loaded"（若保留该 hook）

## 明确不做（YAGNI）

- 不做装备属性再平衡（全部装备保留原样）
- 不做除营养值外的食物数值改动
- 不引入新的删除项或规则改动
- 不改动原 `Matcha_1.03.zip`，仅产出新的 `Matcha_Lite.zip`
