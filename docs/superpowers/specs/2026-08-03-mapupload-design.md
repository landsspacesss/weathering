# MapUpload — 网页上传转游戏地图（独立小模组）

日期：2026-08-03
状态：已批准（brainstorming 完成）

## 目标

把玩家/外部前端上传的 **128×128 图片**转成 Minecraft 的 `filled_map` 物品，发给指定玩家。支持**同名重传刷新**已放置展示框里的地图（轻量"动态显示器"）。

这是一个**独立小模组**，不是 `weathering` 的一部分——照 `fakeplayer/`、`civilization/` 的子项目模式，自带 gradle 工程。

## 范围 / 非目标

**范围内**
- 一个 `POST /map` 接口接收 multipart 上传（图片 + 目标玩家 + 可选槽位名 + 可选份数）
- 图片必须**恰好 128×128**（尺寸不符直接 400，mod 不缩放不裁剪）
- 转成 `filled_map` 物品，发给指定玩家（在线进背包/满则掉落，离线补发）；支持一次发多份（`count`）
- 同名重传 = 就地刷新 `MapState`（已摆展示框即时更新，并按 `count` 交付）
- 一个 `POST /map/copy` 接口：按已有照片槽位名直接转发多份（不用重传图片，不刷新显示）
- 纯服务端，只绑本机回环（可配置）

**范围外**
- 不做任何前端/上传页/鉴权——全部由外部系统负责，外部系统再把 128×128 图转发到本接口
- 不做多地图拼接（每张图 = 单张 128×128 地图）
- 不做动态周期刷新（只支持手动同名重传刷新）

## 接口契约

`POST /map`，`multipart/form-data`：

| 字段 | 必填 | 说明 |
|------|------|------|
| `player` | 是 | 目标 Minecraft 玩家名 |
| `name` | 否 | 照片槽位名。同名再次上传 = 刷新这张图；缺省 = 每次新建一张 |
| `file` | 是 | 图片文件，**必须恰好 128×128** PNG/JPEG |
| `count` | 否 | 交付的地图份数，默认 1，须为 `[0,64]` 整数（越界 400）。新建与同名重传都按此交付；`count=0` 只刷新/新建、不吐地图 |

响应（JSON）：
- 成功：`{"status":"ok","mapId":123,"player":"...","created":false,"count":3}`（`created=true` 表示新建槽位，`false` 表示刷新已有槽位；两条路径都按 `count` 交付）
- 失败：`{"status":"error","message":"..."}`，配合适当状态码：
  - `400` 参数缺失 / `count` 非法（非数字 / `<0` / `>64`）/ 图片非 128×128 / 格式不支持
  - `413` 文件超 `maxBytes`
  - `429` 上传太频繁（`cooldownMs` 内）
  - `500` 内部错误（含 `maxPhotos` 达上限）

**交付语义**：地图同 mapId 可堆叠，`count` 份 = 单个物品栈 `count=N`。`count` 缺省 = 1：新建发 1 份；同名重传也发 1 份（覆盖原"重传不发"规则，`count=0` 才不吐地图）。离线时入补发队列记 `count`，上线按 count 交付。

**`POST /map/copy`**（按已有照片槽位名转发，无文件，`multipart/form-data`）：
| 字段 | 必填 | 说明 |
|------|------|------|
| `player` | 是 | 目标 Minecraft 玩家名 |
| `name` | 是 | 指向已注册照片槽位名 |
| `count` | 否 | 交付份数，默认 1，须为 `[0,64]` 整数（越界 400） |

- 查 store 里 `name` → 存在则发 `count` 份该已有地图给玩家（**不刷新显示、不新建**，不计入 `maxPhotos`）；不存在 → `400`「无此照片槽位」。
- 受同一 `cooldownMs` 冷却约束。
- 响应 `{"status":"ok","mapId":N,"player":"...","count":N}`（`created:false`）。

> **玩家名不做存在性校验**（因此无 404）：离线补发需要接受"离线但在册"的玩家，服务端不做档案查询。未知玩家名会照常入队但永不交付（玩家不存在则没有上线事件）——由外部前端负责校验玩家名。`maxPhotos` 达上限时经 `apply` 抛异常落到 500 + 消息（不单独用 507，YAGNI）。

## 地图生成 `MapRenderer`

1. `ImageIO.read` 解码（服务端无头模式可用）。支持 PNG/JPEG。
2. **校验** `width == 128 && height == 128`，否则 400。
3. 建一次性色板缓存 `ColorCache`：遍历游戏 `MapColor` 色板（基础色 × 4 档明暗），用 `ColorUtil`/`MapColor` 预计算每个 packed id 的 RGB。实现时读 26.2 实际类名（`MapColor`/`ColorPalette`/`ColorUtil`）。
4. 逐像素取 ARGB → 忽略 alpha → 在 ColorCache 里找最近色（平方距离），得到 packed id。
5. 写入目标 `MapState.colors`（128×128 字节数组），标脏。

> 26.2 具体类名/方法在实现阶段读实际反编译代码确认，不在此固化。

## 注册表 + 交付 `MapPhotoStore`

- 持久化 `config/mapupload/photo-registry.json`：`[{name, mapId, owner, createdAt}]`。
- `name → mapId + owner` 映射，用于刷新定位与运维。
- 地图像素数据本身由原版 MapData 随存档保存，mod 只存这个"槽位 → 地图 ID"薄索引。

**交付**（`/map` 与 `/map/copy` 共用同一 `deliver(player, mapId, count)`）
- 在线玩家：`filled_map`（count=N 的堆叠物品栈）进背包；背包满则掉落在玩家位置。
- 离线玩家：写入补发队列（`config/mapupload/pending-delivery.json`，`Pending` 含 `count` 字段），`ServerPlayConnectionEvents.JOIN` 时按 count 交付后移除。旧持久化数据无 `count`（反序列化为 0）在交付时按 1 处理（向后兼容）。

## 线程正确性（关键）

Minecraft 的 `MapState` 与发物品**非线程安全**。划分：
- HTTP worker 线程：只做图片解码、尺寸校验、色板转换（纯计算，可并发）。
- 主线程（`server.execute(...)`）：建/刷地图、写 `MapState`、发物品。
- 用 `CompletableFuture` 把任务提交到主线程，worker 阻塞等待结果后再返回 HTTP 响应。

HTTP worker 线程数由配置限制（默认 2），防资源耗尽。

## 配置 `config/mapupload/mapupload.json`

| 键 | 默认 | 说明 |
|----|------|------|
| `bind` | `127.0.0.1` | 绑定地址（无认证，靠本机回环 + 外部前端做鉴权转发） |
| `port` | `8765` | 监听端口 |
| `maxBytes` | `2097152` | 最大上传字节数（2MB） |
| `cooldownMs` | `1000` | 两次上传最小间隔 |
| `maxPhotos` | `200` | 注册表照片槽位数上限 |
| `workers` | `2` | HTTP worker 线程数 |

## 生命周期

- `SERVER_STARTED`：加载配置 + 注册表 → 启动 HTTP 服务。
- `SERVER_STOPPED`：关闭 HTTP 服务，flush 注册表与补发队列。

## 命令（运维）

- `/mapupload list`：列出所有照片槽位（`name` / `mapId` / `owner`）。
- `/mapupload delete <name>`：删除槽位（含补发队列里同名待交付项）。

不需要 mixin，不需要新的方块/物品/纹理（地图是原版物品，Geyser 基岩端兼容）。

## 打包结构（独立子项目 `mapupload/`）

照 `fakeplayer/`、`civilization/` 模式：
- `mapupload/build.gradle`、`mapupload/gradle.properties`、`mapupload/settings.gradle`
- `mapupload/src/main/java/dev/servercontent/mapupload/`
  - `MapUploadMod.java`（入口，生命周期）
  - `MapPhotoServer.java`（HTTP 服务 + `/map` 处理器）
  - `MapRenderer.java`（色板缓存 + 逐像素转换）
  - `MapPhotoStore.java`（槽位注册表 + 补发队列持久化）
  - `MapUploadConfig.java`（配置读写）
- `mapupload/src/main/resources/fabric.mod.json`（`id: mapupload`，`environment: server`）
- 独立构建：`mapupload/build/libs/mapupload-*.jar`

## 测试

- 纯逻辑单测：`MapRenderer`（已知 128×128 纯色输入 → 期望 packed id / 色板最近色）、`MapPhotoStore`（序列化往返、刷新定位、补发队列）、`MapUploadConfig`（读写/默认值/越界校验）。色板相关拆纯字符串/纯函数，避免 JUnit 里触发 `ExceptionInInitializerError`（参考 weathering 的做法）。
- 实机：起 dev 服务器 → curl 上传一张 128×128 PNG → 验证地图进背包、放展示框显示图、同名重传刷新。
