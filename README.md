# 风化（Weathering）

面向 Minecraft 26.2 Fabric 服务端的轻量生态演替 Mod。它只使用原版方块和物品，
因此原版 Java 客户端与通过 Geyser 连接的基岩版客户端都不需要安装客户端 Mod。

## 功能

- **生态演替**：数据驱动（`config/weathering/ecosystem.json`），阳光/湿度能量 → 状态迁移 → 植被扩散与荣枯
- **本地品种模型**：只扩散区块及邻区块已有的草/花/蕨/藤等品种（种子传播），外来品种优先被腐化
- **群系气候原型**：14 个原型覆盖主世界群系（含 Terralith 映射），按气候/降雪梯度缩放生长密度
- **密闭空间生态**：温室/洞穴/地下室按内部光照与湿度、结合 3D 种源扩散苔藓、洞穴藤蔓、发光地衣
- **动物行为层**：饱食度、觅食/逃避天敌/夜息/群居/捕食/野生自主繁殖，四基因双等位遗传（体型/活力/繁殖力/产量），蜂群自然分蜂建巢
- **基因编辑器**：纯服务端箱子 UI，基因以原版物品显示，无需客户端 Mod
- **安全生长**：默认只加不改，不破坏玩家建筑；玩家活动区有持久保护

## 开发环境

- Java 25+
- Minecraft 26.2
- Fabric Loader 0.19.3
- Fabric API 0.154.2+26.2

## 安装

1. 服务端安装 Fabric Loader 0.19.3+ 与 Fabric API
2. 把 `weathering-<version>.jar` 放进服务端 `mods/` 目录（仅服务端，客户端无需安装）
3. 首次启动生成 `config/weathering/ecosystem.json`，修改后可 `/weathering reload` 热重载

## 构建

```powershell
./gradlew.bat build
```

产物：`build/libs/weathering-<version>.jar`。

## 命令（管理员）

```
/weathering status [x y z]   # 查看区块生态状态
/weathering force <x> <z>    # 立即对区块运行一次演化
/weathering rate [N]         # 全局速率 0-10
/weathering reload           # 热重载生态配置
/weathering genes ...        # 查询动物基因
```

## 基因编辑器（管理员）

纯服务端箱子 UI，不要求 Java 客户端或 Geyser 基岩客户端安装 Mod。

```mcfunction
/gene
/gene animal
/gene entity <目标选择器>
/gene plant
/gene plant <x> <y> <z>
/gene help
```

`/genetics` 是 `/gene` 的完整别名。基因以原版物品显示，堆叠数量代表
I—V 级；可在上方区域拿起、移动、拆分和合并。只有点击右下角绿色
"保存并应用"才会写入目标，直接关闭界面会撤销本次修改。

管理员也可以手持紫水晶碎片右键原版动物或支持的植物，直接打开对应
目标的基因编辑器。

## AI 辅助开发

本项目在 [Claude Code](https://claude.com/claude-code)（Anthropic Claude）协助下完成设计、
实现与测试，所有改动均经人工审阅并在真实服务器环境中实机验证。

## 许可

All-Rights-Reserved（见 `fabric.mod.json`）。如需其他许可方式请联系作者。
