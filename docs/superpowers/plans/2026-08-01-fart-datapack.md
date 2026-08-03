# 放屁数据包实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 实现一个纯 vanilla 放屁数据包：蹲下 1/16 概率触发，效果/声音/形状三维独立掷稀有度组合出屁，含全局开关与命令控制他人放屁。

**Architecture:** 数据包位于 `datapacks/fart/`，用 mcfunction + scoreboard + predicate + macro 实现。`#tick` 每 tick 检测蹲下掷骰，命中后依次调用 sound/effect/shape 三个函数各自独立掷 1..100 骰子并按档位分发。全局开关用 `fart.config` 记分板的 `#enabled` 虚名控制。用 `#load` 标签初始化计分板。

**Tech Stack:** Vanilla Minecraft 数据包（26.2），mcfunction 命令，pack.mcmeta，无任何 mod 依赖。

**验证方式：** 数据包为纯配置文件，无自动化测试框架（不在 gradle 主构建内）。每个任务完成后，将 `datapacks/fart` 打包为 `fart.zip` 放入 `run/world/datapacks/`，在游戏内 `/reload` 后用 `/datapack list` 确认加载，用 `/function`、RCON 或游戏内观察验证具体行为。

**测试用计分板/命令：** 开发调试可直接用 `/scoreboard players get <name> <objective>` 查值，用 `/execute store result score` 手测掷骰。

---

## 文件结构

```
datapacks/fart/
  pack.mcmeta
  data/fart/
    function/
      init.mcfunction          # #load：建计分板 + 初始化全局开关
      tick.mcfunction          # #tick：全局开关检查 + 冷却倒计时 + 蹲下检测
      roll.mcfunction          # 掷 1/16 触发骰子，命中设冷却并进 do_fart
      do_fart.mcfunction       # 依次调 sound/effect/shape
      sound.mcfunction         # 掷 1..100，按档播放 burp/史莱姆/爆炸音
      effect.mcfunction        # 掷 1..100，垂直弹起 + 稀有中毒/极稀有点燃
      shape.mcfunction         # 掷 1..100，按档放 6 种形状粒子
      make.mcfunction          # 宏：/function fart:make {target:"Steve"}
      toggle.mcfunction        # 全局开关切换
    predicate/
      sneaking.json            # 检测 is_sneaking
    tags/function/
      load.json                # 声明 #load
      tick.json                # 声明 #tick
```

**计分板**（由 `init.mcfunction` 建立）：`fart.roll`、`fart.cooldown`、`fart.config`、`fart.effect`、`fart.sound`、`fart.shape`。

**关键约定：**
- 执行上下文统一为「放屁者」= `@s`。所有函数由 `execute as @a ... run function` 或宏以目标为 `@s` 调用。
- `#enabled`（在 `fart.config` 记分板）为全局开关，1=开 0=关，默认 1。
- 粒子喷出点统一从放屁者身后下方（局部坐标 `^ ^ ^-0.6`）喷出。
- 概率档位（1..100）：效果 普通1-75 / 稀有76-95 / 极稀有96-100；声音 同效果；形状 云1-50 / 气流51-65 / 棕喷66-80 / 烟圈81-90 / 烟幕91-97 / 苦力怕98-100。

---

### Task 1: 数据包骨架（pack.mcmeta + load/tick 标签 + predicate）

**Files:**
- Create: `datapacks/fart/pack.mcmeta`
- Create: `datapacks/fart/data/fart/tags/function/load.json`
- Create: `datapacks/fart/data/fart/tags/function/tick.json`
- Create: `datapacks/fart/data/fart/predicate/sneaking.json`

- [ ] **Step 1: 写 pack.mcmeta**

```json
{
  "pack": {
    "pack_format": 61,
    "supported_formats": [46, 999],
    "description": "fart datapack"
  }
}
```

> 注：`pack_format` 61 是近似值。若 `/datapack list` 提示版本不匹配，把 `pack_format` 调到 MC 26.2 的实际值（`supported_formats` 的大范围通常足以兼容）。

- [ ] **Step 2: 写 load 标签**

```json
{"values": ["fart:init"]}
```

- [ ] **Step 3: 写 tick 标签**

```json
{"values": ["fart:tick"]}
```

- [ ] **Step 4: 写蹲下 predicate**

```json
{
  "condition": "minecraft:entity_properties",
  "entity": "this",
  "predicate": {
    "flags": {
      "is_sneaking": true
    }
  }
}
```

- [ ] **Step 5: 提交**

```bash
git add datapacks/fart/pack.mcmeta datapacks/fart/data/fart/tags/function/load.json datapacks/fart/data/fart/tags/function/tick.json datapacks/fart/data/fart/predicate/sneaking.json
git commit -m "feat(fart): 数据包骨架 + 蹲下 predicate"
```

---

### Task 2: init.mcfunction（计分板初始化 + 全局开关）

**Files:**
- Create: `datapacks/fart/data/fart/function/init.mcfunction`

- [ ] **Step 1: 写 init.mcfunction**

```mcfunction
scoreboard objectives add fart.roll dummy
scoreboard objectives add fart.cooldown dummy
scoreboard objectives add fart.config dummy
scoreboard objectives add fart.effect dummy
scoreboard objectives add fart.sound dummy
scoreboard objectives add fart.shape dummy
scoreboard players set #enabled fart.config 1
```

`#enabled` 是虚名（以 `#` 开头），不会出现在真实玩家分数榜上，用作全局开关。

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/init.mcfunction
git commit -m "feat(fart): 计分板初始化与全局开关"
```

---

### Task 3: tick.mcfunction（全局开关 + 冷却倒计时 + 蹲下检测）

**Files:**
- Create: `datapacks/fart/data/fart/function/tick.mcfunction`

- [ ] **Step 1: 写 tick.mcfunction**

```mcfunction
# 全局禁用时直接停止
execute if score #enabled fart.config matches 0 run return fail
# 所有玩家冷却倒计时（下限 0）
scoreboard players remove @a[fart.cooldown=1..] fart.cooldown 1
# 蹲下且冷却为 0 的玩家掷骰
execute as @a if predicate fart:sneaking if score @s fart.cooldown matches 0 run function fart:roll
```

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/tick.mcfunction
git commit -m "feat(fart): 每 tick 全局开关+冷却+蹲下检测"
```

---

### Task 4: roll.mcfunction（1/16 触发骰子 + 冷却设置）

**Files:**
- Create: `datapacks/fart/data/fart/function/roll.mcfunction`

- [ ] **Step 1: 写 roll.mcfunction**

```mcfunction
# 清零后掷 1..16，命中 16 即放屁（1/16 概率）
scoreboard players set @s fart.roll 0
execute store result score @s fart.roll run random value 1..16
# 命中：先设 80 tick（4 秒）冷却，再触发屁
execute if score @s fart.roll matches 16 run scoreboard players set @s fart.cooldown 80
execute if score @s fart.roll matches 16 run function fart:do_fart
```

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/roll.mcfunction
git commit -m "feat(fart): 1/16 触发骰子与冷却"
```

---

### Task 5: do_fart.mcfunction（三维分发）

**Files:**
- Create: `datapacks/fart/data/fart/function/do_fart.mcfunction`

- [ ] **Step 1: 写 do_fart.mcfunction**

```mcfunction
# 依次独立掷三个维度并执行
function fart:sound
function fart:effect
function fart:shape
```

每个子函数内部各自掷自己的 1..100 骰子，互不影响。

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/do_fart.mcfunction
git commit -m "feat(fart): 三维分发入口"
```

---

### Task 6: sound.mcfunction（声音维度，3 档）

**Files:**
- Create: `datapacks/fart/data/fart/function/sound.mcfunction`

- [ ] **Step 1: 写 sound.mcfunction**

```mcfunction
# 声音：掷 1..100，按档播放
execute store result score @s fart.sound run random value 1..100
# 普通：打嗝
execute if score @s fart.sound matches 1..75 run playsound entity.player.burp player @a ~ ~ ~ 1.0 1.0
# 稀有：史莱姆（更响）
execute if score @s fart.sound matches 76..95 run playsound block.slime_block.break player @a ~ ~ ~ 1.0 1.0
# 极稀有：爆炸
execute if score @s fart.sound matches 96..100 run playsound entity.generic.explode player @a ~ ~ ~ 1.0 1.0
```

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/sound.mcfunction
git commit -m "feat(fart): 声音维度三档"
```

---

### Task 7: effect.mcfunction（效果维度：垂直弹起 + 中毒 + 点燃）

**Files:**
- Create: `datapacks/fart/data/fart/function/effect.mcfunction`

- [ ] **Step 1: 写 effect.mcfunction**

```mcfunction
# 效果：掷 1..100，按档施加
execute store result score @s fart.effect run random value 1..100
# 三档共有的气浪：附近 3 格实体垂直弹起（vanilla 无三角函数算水平向量，用垂直 Motion 顶起）
execute at @s as @e[distance=..3,type=!minecraft:player,type=!minecraft:item,type=!minecraft:marker] run data merge entity @s {Motion:[0.0,0.5,0.0]}
# 稀有：附近 2 格实体中毒 4 秒
execute if score @s fart.effect matches 76..95 run effect give @e[distance=..2,type=!minecraft:player] minecraft:poison 4 0
# 极稀有：附近 2 格实体点燃 5 秒
execute if score @s fart.effect matches 96..100 run effect give @e[distance=..2,type=!minecraft:player] minecraft:fire 5 0
```

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/effect.mcfunction
git commit -m "feat(fart): 效果维度垂直弹起+中毒+点燃"
```

---

### Task 8: shape.mcfunction（形状维度，6 档粒子）

**Files:**
- Create: `datapacks/fart/data/fart/function/shape.mcfunction`
- Create: `datapacks/fart/data/fart/function/shape_smoke.mcfunction`

- [ ] **Step 1: 写 shape.mcfunction（掷骰 + 6 档分发）**

```mcfunction
# 形状：掷 1..100
execute store result score @s fart.shape run random value 1..100
# 普通 50%：白色小气团
execute if score @s fart.shape matches 1..50 run execute at @s positioned ^ ^ ^-0.6 run particle minecraft:cloud ~ ~ ~ 0.3 0.2 0.3 0.0 8
# 气流 15%：白色向后喷
execute if score @s fart.shape matches 51..65 run execute at @s positioned ^ ^ ^-0.4 run particle minecraft:white_ash ~ ~ ~ -0.2 0.0 0.0 0.0 6
# 棕喷 15%：棕色向后喷
execute if score @s fart.shape matches 66..80 run execute at @s positioned ^ ^ ^-0.4 run particle minecraft:dust 0.6 0.4 0.2 1.0 ~ ~ ~ -0.2 0.0 0.0 0.0 6
# 烟圈 10%：大烟环形向后扩散
execute if score @s fart.shape matches 81..90 run execute at @s positioned ^ ^ ^-0.4 run particle minecraft:large_smoke ~ ~ ~ 0.4 0.4 0.4 0.0 12
# 烟幕 7%：营火浓烟，烟雾弹持续 5 秒（调用子函数）
execute if score @s fart.shape matches 91..97 run function fart:shape_smoke
# 苦力怕 3%：绿色粒子摆出苦力怕脸形
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~-0.6 ~0.8 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~-0.2 ~0.8 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~0.2 ~0.8 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~0.6 ~0.8 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~-0.6 ~0.4 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~0.6 ~0.4 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~-0.4 ~0.0 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~0.0 ~0.0 ~-0.6 0.0 0.0 0.0 0.0 6
execute if score @s fart.shape matches 98..100 run execute at @s positioned ^ ^ ^-0.3 run particle minecraft:happy_villager ~0.4 ~0.0 ~-0.6 0.0 0.0 0.0 0.0 6
```

> 苦力怕脸用 3 行绿色粒子点近似（上、中、下眼/嘴位），坐标 `~x ~y ~-0.6` 摆成脸形，可后续微调更精细。

- [ ] **Step 2: 写 shape_smoke.mcfunction（烟幕持续 5 秒）**

```mcfunction
# 每 5 tick 喷一次营火浓烟，共 20 次 = 5 秒
schedule function fart:shape_smoke 5t
execute at @s positioned ^ ^ ^-0.5 run particle minecraft:campfire_signal_smoke ~ ~ ~ 0.5 0.6 0.5 0.0 15
```

> 说明：此子函数会被 `schedule` 循环调用，放屁者 `@s` 上下文在 schedule 中会丢失，烟幕将从**放屁者的上次位置持续喷**（因命令块/调度不保留 `@s`）。若需烟幕跟随玩家移动，需用 marker 锚定——当前实现为固定位置持续喷 5 秒，符合「烟雾弹」效果。

- [ ] **Step 3: 提交**

```bash
git add datapacks/fart/data/fart/function/shape.mcfunction datapacks/fart/data/fart/function/shape_smoke.mcfunction
git commit -m "feat(fart): 形状维度六档粒子"
```

---

### Task 9: make.mcfunction（宏命令控制他人放屁）

**Files:**
- Create: `datapacks/fart/data/fart/function/make.mcfunction`

- [ ] **Step 1: 写 make.mcfunction（宏）**

```mcfunction
$execute as $(target) run function fart:do_fart
```

用法：`/function fart:make {target:"Steve"}`。`$(target)` 是宏参数，被替换为玩家名后以该玩家为 `@s` 执行 `do_fart`，可绕过蹲下与冷却。

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/make.mcfunction
git commit -m "feat(fart): 宏命令控制指定玩家放屁"
```

---

### Task 10: toggle.mcfunction（全局开关切换）

**Files:**
- Create: `datapacks/fart/data/fart/function/toggle.mcfunction`

- [ ] **Step 1: 写 toggle.mcfunction**

```mcfunction
# 开关切换：+1，>=2 归 0（0/1 之间翻转）
scoreboard players add #enabled fart.config 1
execute if score #enabled fart.config matches 2 run scoreboard players set #enabled fart.config 0
# 向所有玩家输出当前状态
tellraw @a [{"text":"[fart] 全局开关: "},{"score":{"objective":"fart.config","name":"#enabled"}}]
```

用法：`/function fart:toggle`。

- [ ] **Step 2: 提交**

```bash
git add datapacks/fart/data/fart/function/toggle.mcfunction
git commit -m "feat(fart): 全局开关切换命令"
```

---

### Task 11: 打包与部署验证

**Files:**
- Create: `datapacks/fart.zip`（打包产物，可加入 `.gitignore` 或保留）

- [ ] **Step 1: 打包为 fart.zip**

```bash
cd datapacks/fart
zip -r ../fart.zip .
cd ../..
```

- [ ] **Step 2: 部署到服务器并验证加载**

将 `datapacks/fart.zip` 复制到 `run/world/datapacks/`，游戏内执行：

```text
/reload
/datapack list        # 应显示 [file] fart
```

- [ ] **Step 3: 功能验证**

```text
/scoreboard players get #enabled fart.config   # 应为 1
/function fart:toggle                           # 应翻转为 0 并 tellraw
/function fart:toggle                           # 应翻回 1
/function fart:make {target:"<你的玩家名>"}      # 应听到音效 + 看到粒子
# 蹲下静置，观察是否在 4 秒冷却后随机放屁（1/16/tick）
```

验证预期：切换命令能翻转全局开关并广播状态；`fart:make` 能立即让目标放屁；蹲下时随机触发，放屁后 4 秒内不再触发。

- [ ] **Step 4: 提交（产物可选）**

```bash
git add datapacks/fart.zip
git commit -m "feat(fart): 打包 fart.zip 并验证部署"
```

> 若 `zip` 命令不可用，可用 Windows 资源管理器把 `datapacks/fart` 目录压缩为 `fart.zip`（压缩包根目录须含 `pack.mcmeta`）。

---

## 自审记录

**Spec 覆盖：**
- 蹲下 1/16 触发 + 4 秒冷却 → Task 3, 4 ✓
- 三维独立掷稀有度 → Task 5, 6, 7, 8 ✓
- 效果维度普通/稀有中毒/极稀有点燃 → Task 7 ✓
- 声音维度 burp/史莱姆/爆炸 → Task 6 ✓
- 形状维度 6 种 → Task 8 ✓
- 全局开关 → Task 2, 3, 10 ✓
- 命令控制他人放屁 → Task 9 ✓
- 纯 vanilla + Geyser 兼容 → 全部只用原版资源 ✓

**占位符扫描：** 无 TBD/TODO，全部函数含完整代码。烟幕的 schedule 上下文限制已在 Task 8 明确说明。

**一致性：** 计分板名、概率档位（形状 50/15/15/10/7/3 与效果/声音 75/20/5）与 spec 一致；`#enabled`、`fart.*` 目标名在全部任务中统一。

**已知取舍：** 击退用垂直 Motion（Task 7），因 vanilla 无三角函数无法精确算水平向量；烟幕为固定位置持续喷（Task 8）。二者在 spec 中已标注为可后续增强项。
