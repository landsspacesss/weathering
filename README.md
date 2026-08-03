# 风化（Weathering）

面向 Minecraft 26.2 Fabric 服务端的轻量生态演替 Mod。它只使用原版方块和物品，
因此原版 Java 客户端与通过 Geyser 连接的基岩版客户端都不需要安装客户端 Mod。

## 开发环境

- Java 25+
- Minecraft 26.2
- Fabric Loader 0.19.3
- Fabric API 0.154.2+26.2

## 构建

```powershell
./gradlew.bat build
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
“保存并应用”才会写入目标，直接关闭界面会撤销本次修改。

管理员也可以手持紫水晶碎片右键原版动物或支持的植物，直接打开对应
目标的基因编辑器。
