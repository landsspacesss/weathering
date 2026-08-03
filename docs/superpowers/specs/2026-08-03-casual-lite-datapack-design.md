# CasualLite 数据包设计

日期：2026-08-03

## Context

用户服务器的定位是 **休闲 + 好玩 + 闲逛有反馈**。此前尝试精简第三方大改包 **Matcha Flavoured**，但因它内容深度耦合（配方/物品/贴图/函数/附魔全纠缠），精简过程痛苦且反复出问题（材质包难精简、数据侧删改易被覆盖）。用户决定**放弃精简，从零重写一个全新数据包**。

重写价值：**只写用户要的功能、彼此独立、不碰原版材质**，从根源避免"删这个牵连那个"的问题。

用户已确认的功能与偏好（brainstorming 逐项确认）：
- 纯数据包，全部用**原版物品/方块**，无自定义贴图 → 不需要材质包，避开材质问题
- 功能独立可关，结构清晰
- 沿用项目既有 `fart` 数据包的约定

## 产出

在项目 `datapacks/causallite/` 目录新建一个纯数据包（26.2，pack format 107）。与项目现有 `datapacks/fart/` 平级。打包为 `datapacks/causallite.zip` 供部署。

## 架构

单命名空间 `causallite`，按功能分目录；对 `data/minecraft/` 只做**必要的最小覆盖**（村民交易/配方/钓鱼），不动原版方块材质。

```
datapacks/causallite/
  pack.mcmeta                      # format 107，描述 CasualLite
  data/
    causallite/
      function/
        hearts/                    # 扩展生命 + 死亡扣心
        mobs/                      # 弱化怪物
      advancement/                 # 触发心跳/死亡
      tags/function/load.json      # 入口
      tags/function/tick.json      # tick 入口
    minecraft/
      villager_trade/mason/        # 村民批量卖石块
      tags/villager_trade/mason/   # mason 交易等级 tag
      loot_table/gameplay/fishing/ # 钓鱼
      recipe/                      # 转换配方 + 潜影盒 + 心脏容器
```

## 功能清单

### 1. 扩展生命值（hearts/）
- **心脏容器**：原版配方合成 `crystal_heart`（金苹果 + 钻石 → 1 个心脏容器，用 `minecraft:poisonous_potato` 作隐藏 id + `item_model`/`custom_model_data` 标记，**不新增物品 ID**）
- **触发**：advancement `inventory_changed` 检测到心脏容器 → `Hearts` 计分 +2，并消耗该物品
- **生效**：`set_max_hp` 用 `attribute minecraft:max_health base set <n>` 把 `Hearts` 计分映射到最大生命
- **数值**：基础 20（10 心），每容器 +2，封顶 60（30 心）
- **参考实现**：借鉴 Matcha `set_max_hp`/`process_heart_container` 的 attribute 写法，但重写为独立命名空间

### 2. 死亡不掉物品 + 扣 2 心（hearts/ + gamerule）
- `gamerule keepInventory true`：死亡不掉落物品
- `deathCount` 计分检测死亡 → 扣 2 心，**最低到 20 基础值**，不会扣到 0
- 与扩展生命值联动：用容器升心、死亡扣心，形成有意义循环
- **不设** keepInventory 完全无限（用户明确：死亡不掉落太超模，用扣心平衡）

### 3. 村民批量卖方块（minecraft/villager_trade/mason/）
- 石匠（mason）批量卖石块：**1 绿宝石 / 64 个**，`max_uses` 大
- 用 `tags/villager_trade/mason/custom_level_*` 分级挂载
- 卖：石块/圆石/砂岩/石砖/玻璃 等原版建材
- **覆盖原版 mason 交易，不动原版材质**（参考 Matcha 的 villager_trade 结构）

### 4. 方块转换配方（minecraft/recipe/）
- 纯配方，把常见物转成建材：
  - 圆石 → 石头
  - 沙 → 砂岩
  - 沙砾 → 圆石/沙
  - 原木 → 木板（强化）
  - 陶瓦 → 砖
- 只覆盖需要的原版配方路径，不新增物品

### 5. 前期潜影盒（minecraft/recipe/）
- **8 皮革 + 1 箱子 → 1 潜影盒**（`shulker_box`，group 同 `shulker_box`）
- 前期即可获得储物容器，不用打末地潜影贝
- 参考 Matcha `sack.json`，但独立、无其他耦合

### 6. 钓鱼特化（minecraft/loot_table/gameplay/fishing/）
- **轻量**：5-6 个生物群系类别（森林/海洋/沼泽/沙漠/洞穴/雪山），每类 1 种特色鱼
- 用 `tags/worldgen/biome/*` 分类（引用原版群系 ID）
- 覆盖原版 fishing loot_table
- 鱼用原版鱼物品（cod/salmon/pufferfish 等）或简单变体，不加新物品

### 7. 弱化怪物（mobs/）
- **血量减半，保留掉落**（用户选择；比 Matcha 的"不爆武器"更贴近原版）
- tick 函数或 spawn 时调整：骷髅/苦力帕/僵尸 等血量减半
- 保留原版武器/经验掉落

## 明确不做（YAGNI）

- 不做自定义物品/贴图/材质包（纯数据包）
- 不做自定义装备/附魔/祝福书（用户未选，复杂度高）
- 不改原版饥饿/回血/昼夜（保持原版基础规则）
- 不改原版方块材质（泥土/砂土等保持原版）
- 不做 Matcha 式的 50 种鱼、宝石矿物、合金等重系统

## 验证

1. **JSON 合法性**：python 逐文件检查所有 `.json`
2. **函数悬空引用**：扫描 `function ` 引用的 mcfunction 目标存在
3. **tick/load 链**：`load.json→setup/load`、`tick.json→tick`，无引用已删函数
4. **打包**：`causallite.zip` 确认 `data/`、`pack.mcmeta` 在根层
5. **实机（可选）**：放入 datapacks 后 `/reload` 确认无报错，测试各功能
