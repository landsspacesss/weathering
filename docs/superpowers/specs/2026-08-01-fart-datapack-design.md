# 放屁数据包设计（fart）

日期：2026-08-01
状态：待审阅

## 概述

一个纯 vanilla 数据包，为服务器加入「放屁」玩法。玩家蹲下时以一定概率放屁；放屁效果由**效果 / 声音 / 形状**三个维度各自独立掷稀有度，组合出千变万化的屁。管理员可全局开关，也可用命令让指定玩家放屁。

设计约束：
- 纯 vanilla（functions + scoreboard + predicate + macro + 原版音效/粒子/效果），**零 mod 依赖**
- 只用原版粒子 / 音效 / 效果状态，兼容 Geyser 基岩客户端
- 目标 Minecraft 版本：26.2（支持 macro）

## 触发与节奏

- **触发**：每 tick，对每个在线玩家，若处于蹲下状态且冷却为 0，掷 `1..16` 骰子；掷到 `16` 即放屁（1/16 概率）
- **冷却**：放屁后进入 80 tick（4 秒）冷却，期间不再触发，避免蹲着干活时连喷
- **命中后**：依次独立掷效果 / 声音 / 形状三个维度的稀有度骰子，组合成该次屁的表现

## 数据包结构

```
fart/
  pack.mcmeta
  data/fart/
    function/
      tick.mcfunction          # #tick 标签入口，含全局开关检查 + 冷却倒计时 + 蹲下检测
      roll.mcfunction          # 掷 1/16 触发骰子，命中则进 do_fart
      do_fart.mcfunction       # 主逻辑：掷三维稀有度 + 分发音效/形状/效果
      sound.mcfunction         # 声音维度：按档位选音效播放
      shape.mcfunction         # 形状维度：按档位放粒子
      effect.mcfunction        # 效果维度：按档位施加击退/中毒/点燃
      make.mcfunction          # 宏：命令控制指定玩家放屁 /function fart:make {target:"Steve"}
      toggle.mcfunction        # 全局开关命令切换
      config.mcfunction        # （可选）显示当前开关状态
    predicate/
      sneaking.json            # 检测 is_sneaking
    tags/function/tick.json    # 声明 #tick
```

## 计分板（scoreboard）

| 计分板 | 玩家/目标 | 用途 |
|---|---|---|
| `fart.roll` | 每玩家 | 1/16 触发骰子结果 |
| `fart.cooldown` | 每玩家 | 放屁冷却倒计时（0 表示可放） |
| `fart.config` | `#enabled` | 全局开关：1=开 0=关，默认 1 |

`fart.config` 的 `#enabled` 用虚名（以 `#` 开头）存全局开关，不会显示在真实玩家榜上。

## 每 tick 流程（tick.mcfunction）

1. 检查 `#enabled`：若为 0，直接 return（全局禁用）
2. 对所有在线玩家：`fart.cooldown` 减 1（下限 0）
3. `execute as @a if predicate fart:sneaking if score @s fart.cooldown matches 0 run function fart:roll`

## roll.mcfunction（触发掷骰）

1. `scoreboard players set @s fart.roll 0`（清零）
2. `execute store result score @s fart.roll run random value 1..16`
3. `execute if score @s fart.roll matches 16 run function fart:do_fart`
4. 若触发，将 `fart.cooldown` 设为 80

## 三维稀有度

每个维度独立掷骰，概率以「触发后该维度某档被选中」计。

### 效果维度（effect.mcfunction）

| 档位 | 稀有度 | 概率 | 行为 |
|---|---|---|---|
| 普通 | 常见 | 75% | 仅轻击退，无 debuff |
| 稀有 | 稀有 | 20% | 附近 2 格实体中毒 4s（`minecraft:poison`） |
| 极稀有 | 极稀有 | 5% | 附近实体点燃（`minecraft:fire` / set_on_fire） |

击退实现：对放屁者身后 3 格内的生物，用局部坐标 `^ ^ ^-1`（身后方向）给 `Motion` 推力。

### 声音维度（sound.mcfunction）

| 档位 | 稀有度 | 概率 | 音效 |
|---|---|---|---|
| 普通 | 常见 | 75% | `entity.player.burp`（打嗝） |
| 稀有 | 稀有 | 20% | `block.slime_block.break`（更响） |
| 极稀有 | 极稀有 | 5% | `entity.generic.explode`（爆炸音，与极稀有点燃效果相配） |

全部原版音效，Geyser 兼容。

### 形状维度（shape.mcfunction）

| 档位 | 稀有度 | 概率 | 粒子表现 |
|---|---|---|---|
| 白色小气团 | 常见 | 50% | `minecraft:cloud` 白色云团 |
| 白色气流 | 少见 | 15% | `minecraft:white_ash` 向后喷 |
| 棕色喷射 | 少见 | 15% | `minecraft:dust` 棕色（0.6,0.4,0.2）向后喷 |
| 烟圈 | 少见 | 10% | `minecraft:large_smoke` 环形，向后移动 + 扩大 |
| 烟幕 | 稀有 | 7% | `minecraft:campfire_signal_smoke` 烟雾弹持续 5s |
| 苦力怕形状 | 极稀有 | 3% | `minecraft:happy_villager` 绿色粒子按坐标摆出苦力怕 8×8 脸部图案 |

粒子位置默认从放屁者身后偏下（`~0.5 ~0.8 ~-0.6` 面向方向）喷出，体现「身后」。

## 全局开关

- 开关状态存 `fart.config` 的 `#enabled`（1/0）
- `tick.mcfunction` 第一步检查，关闭时跳过全部逻辑
- 命令：
  - 开启：`/function fart:toggle`（在 0/1 之间切换）或 `/scoreboard players set #enabled fart.config 1`
  - 关闭：`/scoreboard players set #enabled fart.config 0`
- `fart:toggle` 切换后可选输出当前状态到操作者

## 命令控制他人放屁

- **宏**：`/function fart:make {target:"Steve"}` —— 宏将 `target` 玩家名 `as` 到指定玩家后执行 `fart:do_fart`（可绕过蹲下/冷却，管理员专用）
- **execute 选择器**：`/execute as @p run function fart:do_fart` —— 让任意目标执行放屁，支持批量/按坐标（如 `/execute at @e[type=cow,distance=..5] as @e[type=cow] run function fart:do_fart`）
- 宏目标不存在时安全返回（空函数 / 选择器校验），不报错

## 可调点（全部集中在对应 mcfunction / 常量处）

- 触发概率：`roll.mcfunction` 的 `1..16`（改分母）
- 冷却：`roll.mcfunction` 设 `fart.cooldown` 的值
- 效果各档概率：`effect.mcfunction`
- 声音各档概率：`sound.mcfunction`
- 形状各档概率：`shape.mcfunction`
- 击退半径 / 推力大小：`effect.mcfunction`
- debuff 距离 / 时长：`effect.mcfunction`
- 全局开关默认值：`toggle.mcfunction` / 初始化

## 兼容与安全

- 只用原版方块 / 实体 / 音效 / 粒子 / 效果状态，无新增资源，Geyser 基岩端可正常显示
- 粒子 / 音效不依赖 mod 命名空间
- 宏仅用于管理员命令，不影响正常玩家触发
- 全开关可全局一键禁用，服务器运维可随时关闭
