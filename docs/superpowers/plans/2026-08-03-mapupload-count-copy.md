# MapUpload count + /map/copy 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给 mapupload 的 `/map` 接口加 `count` 份数参数（新建/刷新都按此交付），并新增 `POST /map/copy` 按已有照片槽位名转发多份（不重传图片、不刷新显示）。

**Architecture:** 改 `MapPhotoStore.Pending` 加 `count` 字段；`MapPhotoServer` 抽一个共享 `deliver(player, mapId, count, name)`（在线进背包/满则掉落，离线入队，count<=0 不吐），`/map` 与 `/map/copy` 与 `deliverPending` 共用。游戏态走主线程（`mc.execute`+`CompletableFuture`），HTTP worker 只解析/解码。

**Tech Stack:** Java 25, Fabric Loom (MC 26.2), `com.sun.net.httpserver`, Gson, JUnit 5。

**规格:** `docs/superpowers/specs/2026-08-03-mapupload-design.md`（契约已更新）

---

## 当前实现基线（读到的现状）

- `MapPhotoServer.java`：`handle(ex, mc)` 处理 `/map`；`apply(player, name, rendered, mc)` 建/刷地图并在线/离线交付（在线发 1 份，离线入 `Pending`）；`deliverPending(p)` 按 `pd.mapId` 各发 1 份；`mapStack(int mapId)` 建 count=1 地图栈；`giveItem`；`start()` 只注册 `/map` 上下文。
- `MapPhotoStore.Pending` 字段：`player/mapId/name/createdAt`（无 `count`）。
- 26.2 已验证 API：`new ItemStack(Items.FILLED_MAP, count)`（ItemStack(int) 设份数）、`stack.set(DataComponents.MAP_ID, new MapId(id))`、`p.getInventory().add(stack)` → boolean、`p.drop(stack,false,false)`、`mc.getPlayerList().getPlayerByName`、`level.getGameTime()`、`level.getMapData(MapId)`。

---

## Task 1: MapPhotoStore.Pending 加 count + 测试（TDD）

**Files:**
- Modify: `mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoStore.java:31-36`（Pending 类）
- Test: `mapupload/src/test/java/dev/servercontent/mapupload/MapPhotoStoreTest.java`

- [ ] **Step 1: 写失败测试**

在 `MapPhotoStoreTest` 里加两个测试（保持 `tmpDir()`/`newStore(dir)` helper 不变）：

```java
@Test void pendingCountRoundTripsAcrossReopen() throws Exception {
    Path dir = tmpDir();
    MapPhotoStore s1 = newStore(dir);
    MapPhotoStore.Pending p = new MapPhotoStore.Pending();
    p.player = "Steve";
    p.mapId = 5;
    p.name = "a";
    p.count = 5;
    p.createdAt = 1L;
    s1.enqueue(p);
    MapPhotoStore s2 = newStore(dir);
    List<MapPhotoStore.Pending> drained = s2.drainFor("Steve");
    assertEquals(1, drained.size());
    assertEquals(5, drained.get(0).count);
}

@Test void pendingWithoutCountDefaultsToZero() throws Exception {
    Path dir = tmpDir();
    Files.writeString(dir.resolve("pending.json"),
        "[{\"player\":\"Steve\",\"mapId\":5,\"name\":\"a\",\"createdAt\":1}]");
    MapPhotoStore s = newStore(dir);
    List<MapPhotoStore.Pending> drained = s.drainFor("Steve");
    assertEquals(1, drained.size());
    assertEquals(0, drained.get(0).count, "旧数据无 count 字段应反序列化为 0");
}
```

- [ ] **Step 2: 跑测试确认失败**

```bash
export JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapPhotoStoreTest"
```
Expected: FAIL（`Pending` 无 `count` 字段，编译错）。

- [ ] **Step 3: 给 Pending 加字段**

`MapPhotoStore.java` 的 `Pending` 类加一行：

```java
public static class Pending {
    public String player;
    public int mapId;
    public String name;
    public int count;
    public long createdAt;
}
```

- [ ] **Step 4: 跑测试确认通过**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapPhotoStoreTest"
```
Expected: PASS（原测试 + 2 个新测试）。

- [ ] **Step 5: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoStore.java mapupload/src/test/java/dev/servercontent/mapupload/MapPhotoStoreTest.java
git commit -m "feat(mapupload): Pending 加 count 字段 + 往返/向后兼容测试"
```

---

## Task 2: MapPhotoServer — count 参数 + /map/copy + 共享交付（实机验证）

**Files:**
- Modify: `mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoServer.java`

按顺序做以下修改：

- [ ] **Step 1: `start()` 注册 /map/copy 上下文**

把
```java
http.createContext("/map", ex -> handle(ex, mc));
```
改成
```java
http.createContext("/map", ex -> handle(ex, mc));
http.createContext("/map/copy", ex -> handleCopy(ex, mc));
```

- [ ] **Step 2: `mapStack` 支持 count，`deliverPending` 按 count 交付（旧数据按 1）**

把
```java
private static ItemStack mapStack(int mapId) {
    ItemStack stack = new ItemStack(Items.FILLED_MAP);
    stack.set(DataComponents.MAP_ID, new MapId(mapId));
    return stack;
}
```
改成
```java
private static ItemStack mapStack(int mapId, int count) {
    ItemStack stack = new ItemStack(Items.FILLED_MAP, count);
    stack.set(DataComponents.MAP_ID, new MapId(mapId));
    return stack;
}
```

把 `deliverPending` 里的 `giveItem(p, mapStack(pd.mapId));` 改成：
```java
int c = pd.count > 0 ? pd.count : 1; // 旧持久化数据无 count 按 1
giveItem(p, mapStack(pd.mapId, c));
```

- [ ] **Step 3: 抽共享 `deliver`，`apply` 走它并支持 count**

把 `apply` 的在线/离线分支（现在是 `if (online != null) { giveItem... } else { enqueue... }`）替换为统一调用 `deliver`，并给 `apply` 加 `int count` 参数。完整替换后的 `apply` + 新增 `deliver`：

```java
/** 主线程：建/刷地图 + 交付。 */
private Result apply(String player, String name, byte[] rendered, MinecraftServer mc, int count) {
    ServerLevel level = mc.overworld();
    ServerPlayer online = mc.getPlayerList().getPlayerByName(player);

    boolean hasName = name != null && !name.isBlank();
    MapPhotoStore.Photo existing = hasName ? store.get(name) : null;

    if (existing != null) {
        MapItemSavedData data = level.getMapData(new MapId(existing.mapId));
        if (data == null) {
            // 登记的照片其地图数据已失效（例如世界/进程重生成导致地图 ID 计数重置）。
            // 移除失效登记并落到下方重建，避免用户重传时得到 500。
            MapUploadMod.LOGGER.warn("照片 {} 的地图数据缺失（mapId={}），移除失效登记并重建", existing.name, existing.mapId);
            store.remove(existing.name);
        } else {
            writeColors(data, rendered);
            deliver(online, player, existing.mapId, count, existing.name, level.getGameTime());
            return new Result(existing.mapId, false);
        }
    }

    if (store.size() >= config.maxPhotos) {
        throw new IllegalStateException("照片数达上限 " + config.maxPhotos);
    }
    ItemStack stack = MapItem.create(level, 0, 0, (byte) 0, false, true);
    MapItemSavedData data = MapItem.getSavedData(stack, level);
    if (data == null) {
        throw new IllegalStateException("新建地图数据为空");
    }
    writeColors(data, rendered);
    int mapId = stack.get(DataComponents.MAP_ID).id();

    String slot = hasName ? name : "map-" + mapId;
    MapPhotoStore.Photo p = new MapPhotoStore.Photo();
    p.name = slot;
    p.mapId = mapId;
    p.owner = player;
    p.createdAt = level.getGameTime();
    store.put(p);

    deliver(online, player, mapId, count, slot, level.getGameTime());
    return new Result(mapId, true);
}

/** 交付 count 份地图：在线进背包/满则掉落；离线入补发队列；count<=0 不吐（只建/刷）。主线程调用。 */
private void deliver(ServerPlayer online, String player, int mapId, int count, String name, long createdAt) {
    if (count <= 0) {
        return;
    }
    if (online != null) {
        giveItem(online, mapStack(mapId, count));
    } else {
        MapPhotoStore.Pending pd = new MapPhotoStore.Pending();
        pd.player = player;
        pd.mapId = mapId;
        pd.name = name;
        pd.count = count;
        pd.createdAt = createdAt;
        store.enqueue(pd);
    }
}
```

- [ ] **Step 4: `handle` 解析 count 并传入、响应加 count**

在 `handle` 里，`String name = text(fields.get("name"));` 之后加：
```java
int count;
try {
    count = parseCount(text(fields.get("count")));
} catch (IllegalArgumentException e) {
    respond(ex, 400, error(e.getMessage()));
    return;
}
```
把 `fut.complete(apply(player, name, rendered, mc));` 改成 `fut.complete(apply(player, name, rendered, mc, count));`
把成功响应
```java
respond(ex, 200, gson.toJson(Map.of(
    "status", "ok",
    "mapId", r.mapId,
    "player", player,
    "created", r.created)));
```
改成
```java
respond(ex, 200, gson.toJson(Map.of(
    "status", "ok",
    "mapId", r.mapId,
    "player", player,
    "created", r.created,
    "count", count)));
```

- [ ] **Step 5: 加 `parseCount` 与 `/map/copy` 处理器**

在类里加 `parseCount`、`NoSuchPhotoException`、`handleCopy`（放在 `handle` 之后、`apply` 之前）：

```java
/** 解析 count：null/空 → 1；须为 [0,64] 整数。非法抛 IllegalArgumentException（调用方回 400）。 */
private static int parseCount(String raw) {
    if (raw == null || raw.isBlank()) {
        return 1;
    }
    int c;
    try {
        c = Integer.parseInt(raw.trim());
    } catch (NumberFormatException e) {
        throw new IllegalArgumentException("count 非法：" + raw);
    }
    if (c < 0 || c > 64) {
        throw new IllegalArgumentException("count 必须在 [0,64] 内：" + raw);
    }
    return c;
}

/** /map/copy 内部错误，映射为 400（区别于 500）。 */
private static final class NoSuchPhotoException extends RuntimeException {
    NoSuchPhotoException(String message) {
        super(message);
    }
}

/** 按已有照片槽位名转发 count 份（无文件、不刷新显示、不新建）。 */
private void handleCopy(HttpExchange ex, MinecraftServer mc) {
    try {
        long now = System.currentTimeMillis();
        if (now - lastUploadMs < config.cooldownMs) {
            respond(ex, 429, error("上传太频繁"));
            return;
        }
        byte[] body = readBodyBounded(ex, config.maxBytes);
        if (body == null) {
            respond(ex, 413, error("文件超过 " + config.maxBytes + " 字节"));
            return;
        }
        Map<String, byte[]> fields;
        try {
            fields = MultipartParser.parse(body, ex.getRequestHeaders().getFirst("Content-Type"));
        } catch (IllegalArgumentException e) {
            respond(ex, 400, error(e.getMessage()));
            return;
        }
        String player = text(fields.get("player"));
        String name = text(fields.get("name"));
        int count;
        try {
            count = parseCount(text(fields.get("count")));
        } catch (IllegalArgumentException e) {
            respond(ex, 400, error(e.getMessage()));
            return;
        }
        if (player == null || player.isBlank()) {
            respond(ex, 400, error("缺少 player"));
            return;
        }
        if (name == null || name.isBlank()) {
            respond(ex, 400, error("缺少 name"));
            return;
        }

        CompletableFuture<Result> fut = new CompletableFuture<>();
        mc.execute(() -> {
            try {
                ServerLevel level = mc.overworld();
                MapPhotoStore.Photo existing = store.get(name);
                if (existing == null) {
                    fut.completeExceptionally(new NoSuchPhotoException("无此照片槽位：" + name));
                    return;
                }
                MapItemSavedData data = level.getMapData(new MapId(existing.mapId));
                if (data == null) {
                    fut.completeExceptionally(new NoSuchPhotoException("照片 " + name + " 的地图数据已失效"));
                    return;
                }
                deliver(mc.getPlayerList().getPlayerByName(player), player, existing.mapId, count, name, level.getGameTime());
                fut.complete(new Result(existing.mapId, false));
            } catch (Exception e) {
                fut.completeExceptionally(e);
            }
        });
        Result r;
        try {
            r = fut.get(30, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof NoSuchPhotoException nsp) {
                respond(ex, 400, error(nsp.getMessage()));
            } else {
                MapUploadMod.LOGGER.error("主线程处理失败", e);
                respond(ex, 500, error("服务端处理失败"));
            }
            return;
        } catch (java.util.concurrent.TimeoutException | InterruptedException e) {
            MapUploadMod.LOGGER.error("主线程处理失败", e);
            respond(ex, 500, error("服务端处理失败"));
            return;
        }

        lastUploadMs = now;
        respond(ex, 200, gson.toJson(Map.of(
            "status", "ok",
            "mapId", r.mapId,
            "player", player,
            "count", count)));
    } catch (Exception e) {
        MapUploadMod.LOGGER.error("处理 /map/copy 失败", e);
        try {
            respond(ex, 500, error("内部错误"));
        } catch (IOException ioe) {
            MapUploadMod.LOGGER.error("回写错误响应失败", ioe);
        }
    }
}
```

- [ ] **Step 6: 编译 + 全量测试 + 打包**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat build
```
Expected: BUILD SUCCESSFUL（4 测试类全过，含 Task 1 新测试）。

- [ ] **Step 7: 实机验证（dev 服务器 + python/curl）**

启动 `cd /d/servercontent/mapupload && ../gradlew.bat runServer`（后台，日志等 `mapupload HTTP 服务已启动于 127.0.0.1:8765`）。用下面的 python 脚本验证：

```python
import struct, zlib, urllib.request, uuid, io, json

def png(w, h, rgb):
    raw = b''.join(b'\x00' + bytes(rgb) * w for _ in range(h))
    def ck(tag, d):
        c = tag + d
        return struct.pack('>I', len(d)) + c + struct.pack('>I', zlib.crc32(c))
    ihdr = struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)
    return b'\x89PNG\r\n\x1a\n' + ck(b'IHDR', ihdr) + ck(b'IDAT', zlib.compress(raw)) + ck(b'IEND', b'')

def req(path, fields, img=None, boundary=None):
    boundary = boundary or uuid.uuid4().hex
    body = io.BytesIO()
    for k, v in fields:
        body.write(b'--' + boundary.encode())
        body.write(b'\r\nContent-Disposition: form-data; name="%s"\r\n\r\n' % k.encode())
        body.write(v if isinstance(v, bytes) else v.encode())
        body.write(b'\r\n')
    if img is not None:
        body.write(b'--' + boundary.encode())
        body.write(b'\r\nContent-Disposition: form-data; name="file"; filename="p.png"\r\nContent-Type: image/png\r\n\r\n')
        body.write(img)
        body.write(b'\r\n')
    body.write(b'--' + boundary.encode() + b'--\r\n')
    r = urllib.request.Request('http://127.0.0.1:8765' + path, data=body.getvalue(), method='POST')
    r.add_header('Content-Type', 'multipart/form-data; boundary=' + boundary)
    try:
        resp = urllib.request.urlopen(r, timeout=30)
        return resp.status, resp.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()

# 1) 上传新照片 count=3 -> created:true, count:3
print('upload-count3:', req('/map', [('player','landspace'),('name','tri'),('count','3')], png(128,128,(255,0,0))))
# 2) 同名重传 count=2 -> created:false, count:2, 同 mapId
print('refresh-count2:', req('/map', [('player','landspace'),('name','tri'),('count','2')], png(128,128,(0,0,255))))
# 3) /map/copy 按名转发 count=4 -> created 无, count:4, 同 mapId（不刷新）
print('copy4:', req('/map/copy', [('player','landspace'),('name','tri'),('count','4')]))
# 4) /map/copy 不存在的名字 -> 400 无此照片槽位
print('copy-missing:', req('/map/copy', [('player','landspace'),('name','nope')]))
# 5) /map count 非法 -> 400
print('bad-count:', req('/map', [('player','landspace'),('name','tri'),('count','99')], png(128,128,(0,255,0))))
```

Expected：
- `upload-count3` → 200，`"created":true`，`"count":3`，一个 mapId
- `refresh-count2` → 200，`"created":false`，`"count":2`，与上同 mapId
- `copy4` → 200，`"count":4`，同 mapId（该 mapId 与前面一致）
- `copy-missing` → 400，`"status":"error"`，消息含「无此照片槽位」
- `bad-count` → 400

验证交付落盘：`mapupload/run/config/mapupload/pending-delivery.json` 应有 landspace 的多条（tri count 3 / tri count 2 / tri count 4，因无真实客户端在线）。确认含 `count` 字段。停服务器。

> 无法无头验证玩家真收到堆叠地图（需真实客户端）——留给用户手动验证：登录后背包应出现 mapId 相同的多张（可堆叠）地图。

- [ ] **Step 8: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoServer.java
git commit -m "feat(mapupload): /map 加 count 份数 + 新增 /map/copy 按名转发 + 共享交付 + 实机验证"
```

---

## 自检清单（对照 spec）

- [ ] `/map` 加 `count`（默认 1，clamp [0,64]），新建 & 同名重传都按 count 交付，count=0 不吐 → Task 2 Step 3/4
- [ ] 响应 JSON 含 `count` → Task 2 Step 4
- [ ] `/map/copy`（player+name+count，无文件，不刷新、不新建、不计 maxPhotos、受 cooldown）→ Task 2 Step 5
- [ ] `/map/copy` 名字不存在 → 400「无此照片槽位」→ Task 2 Step 5
- [ ] 共享 `deliver`：在线进背包/满则掉落、离线入 `Pending(count)` → Task 2 Step 3
- [ ] `deliverPending` 按 count 交付，旧数据（count=0）按 1 → Task 2 Step 2
- [ ] `Pending.count` 往返持久化 + 向后兼容 → Task 1
