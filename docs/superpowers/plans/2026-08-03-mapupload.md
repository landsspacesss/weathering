# MapUpload 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 一个独立 Fabric 服务端小模组 `mapupload`，提供一个 `POST /map` HTTP 接口接收恰好 128×128 的图片，转成 `filled_map` 物品发给指定玩家，并支持同名重传就地刷新已放置展示框里的地图。

**Architecture:** 独立子项目（照 `fakeplayer/`、`civilization/` 模式，自带 build.gradle/settings.gradle/fabric.mod.json）。内嵌 JDK 自带 `com.sun.net.httpserver.HttpServer`（零依赖，已实测 classpath 下可访问）。HTTP worker 线程只做图片解码与色板转换（纯计算）；写 `MapItemSavedData` 与发物品这类非线程安全的游戏操作通过 `server.execute(...)` 提交主线程，用 `CompletableFuture` 等结果。地图色板经 `MapColor` 构建，纯转换逻辑抽成可 JUnit 测试的无游戏依赖函数。

**Tech Stack:** Java 25, Fabric Loom (MC 26.2), JDK `com.sun.net.httpserver`, Gson（MC 自带）, JUnit 5, AWT `BufferedImage`/`ImageIO`。

**规格文档:** `docs/superpowers/specs/2026-08-03-mapupload-design.md`

---

## 已确认的 26.2 API（实现时直接照用）

已用 javap 从 `minecraft-merged-deobf-26.2.jar` 确认：

- `net.minecraft.world.item.MapItem.create(ServerLevel, int x, int z, byte scale, boolean locked, boolean showItems)` → `ItemStack`（分配新 `MapId`、注册新 `MapItemSavedData`、返回 `filled_map` 物品栈）
- `MapItem.getSavedData(ItemStack, Level)` → `MapItemSavedData`；`getSavedData(MapId, Level)` 也重载存在
- `MapItemSavedData.colors` 是 **public `byte[]`**；`setColor(int x, int y, byte)` 会标记脏列（保证客户端收到更新包）；继承 `SavedData.setDirty()`
- `ServerLevel.getMapData(MapId)` → `MapItemSavedData`（按 id 查，用于刷新）；`new MapId(int)` 从存下的 int 重建
- 从物品取 id：`stack.get(DataComponents.MAP_ID)` → `MapId`（`MapItem` 无 `getMapId` 方法）
- `MapColor.byId(int)`、`mapColor.getPackedId(Brightness)` → byte（写入地图的 packed id）、`MapColor.getColorFromPackedId(int)` → int ARGB、`Brightness` 枚举含 `values()`（LOW/NORMAL/HIGH/LOWEST）
- 交付：`player.getInventory().add(ItemStack)` → boolean（满返回 false）；`player.drop(ItemStack, boolean, boolean)`；`mc.getPlayerList().getPlayerByName(String)` 判在线
- 物品：`Items.FILLED_MAP`；HTTP：`com.sun.net.httpserver.HttpServer.create(InetSocketAddress, backlog)`，classpath 下默认可用（已实测）

---

## 文件结构

```
mapupload/
  build.gradle
  gradle.properties
  settings.gradle
  src/main/java/dev/servercontent/mapupload/
    MapUploadMod.java         生命周期：SERVER_STARTED 起服务、STOPPED 关、JOIN 补发
    MapPhotoServer.java       HTTP 服务 + /map 处理器 + 线程编排 + 建/刷/交付
    MultipartParser.java      纯 multipart/form-data 解析（可单测）
    MapRenderer.java          convert 纯转换 + buildPalette（游戏耦合，运行时）
    MapPhotoStore.java        照片槽位注册表 + 离线补发队列（JSON 持久化）
    MapUploadConfig.java      配置读写/校验
    MapUploadCommands.java    /mapupload list、/mapupload delete
  src/main/resources/
    fabric.mod.json
  src/test/java/dev/servercontent/mapupload/
    MultipartParserTest.java
    MapRendererTest.java
    MapPhotoStoreTest.java
    MapUploadConfigTest.java
```

---

## Task 1: 子项目脚手架

**Files:**
- Create: `mapupload/build.gradle`
- Create: `mapupload/gradle.properties`
- Create: `mapupload/settings.gradle`
- Create: `mapupload/src/main/resources/fabric.mod.json`
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MapUploadMod.java`

- [ ] **Step 1: 写脚手架文件**

`mapupload/gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx2G
org.gradle.parallel=true
org.gradle.configuration-cache=false

minecraft_version=26.2
loader_version=0.19.3
loom_version=1.17-SNAPSHOT
fabric_api_version=0.154.2+26.2

mod_version=0.1.0
maven_group=dev.servercontent
archives_base_name=mapupload
```

`mapupload/settings.gradle`（照 civilization 的，加 mavenCentral 以便 AWT 相关无碍，实为保持一致）:
```gradle
pluginManagement {
	repositories {
		maven { url = "https://maven.fabricmc.net/" }
		gradlePluginPortal()
		mavenCentral()
	}
}

rootProject.name = "mapupload"
```

`mapupload/build.gradle`（照 civilization）:
```gradle
plugins {
	id "net.fabricmc.fabric-loom" version "${loom_version}"
	id "maven-publish"
}

version = project.mod_version
group = project.maven_group

base { archivesName = project.archives_base_name }

dependencies {
	minecraft "com.mojang:minecraft:${project.minecraft_version}"
	implementation "net.fabricmc:fabric-loader:${project.loader_version}"
	implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"
	testImplementation "net.fabricmc:fabric-loader-junit:${loader_version}"
	testImplementation "org.junit.jupiter:junit-jupiter:5.10.2"
	testRuntimeOnly "org.junit.platform:junit-platform-launcher"
}

processResources {
	inputs.property "version", project.version
	filesMatching("fabric.mod.json") { expand "version": project.version }
}

tasks.withType(JavaCompile).configureEach {
	options.encoding = "UTF-8"
	options.release = 25
}

java {
	withSourcesJar()
	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
}

test { useJUnitPlatform() }
```

`mapupload/src/main/resources/fabric.mod.json`:
```json
{
	"schemaVersion": 1,
	"id": "mapupload",
	"version": "${version}",
	"name": "MapUpload",
	"description": "网页上传 128x128 图片转游戏地图，发给指定玩家。",
	"authors": ["servercontent"],
	"license": "All-Rights-Reserved",
	"environment": "server",
	"entrypoints": { "main": ["dev.servercontent.mapupload.MapUploadMod"] },
	"depends": {
		"fabricloader": ">=0.19.3",
		"minecraft": "~26.2",
		"java": ">=25",
		"fabric-api": ">=0.154.2+26.2"
	}
}
```

`mapupload/src/main/java/dev/servercontent/mapupload/MapUploadMod.java`（先占位，后续任务填充）:
```java
package dev.servercontent.mapupload;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MapUploadMod implements ModInitializer {
	public static final String MOD_ID = "mapupload";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("mapupload 已加载");
	}
}
```

- [ ] **Step 2: 编译验证**

Windows bash，从仓库根，先设 JAVA_HOME（默认 PATH 是 JRE21 无编译器）：
```bash
cd /d/servercontent
export JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"
cd mapupload && ../gradlew.bat compileJava
```
Expected: `BUILD SUCCESSFUL`。首次会下载 loom 依赖（较久，属正常）。

- [ ] **Step 3: Commit**

```bash
cd /d/servercontent
git add mapupload
git commit -m "chore(mapupload): 脚手架 - 独立 Fabric 子项目 build.gradle/settings/fabric.mod.json/入口"
```

---

## Task 2: MapUploadConfig（纯逻辑，TDD）

**Files:**
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MapUploadConfig.java`
- Test: `mapupload/src/test/java/dev/servercontent/mapupload/MapUploadConfigTest.java`

- [ ] **Step 1: 写失败测试**

`MapUploadConfigTest.java`:
```java
package dev.servercontent.mapupload;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class MapUploadConfigTest {
	private Path tmpDir() throws Exception {
		return Files.createTempDirectory("mapuploadcfg");
	}

	@Test void writesDefaultWhenMissing() throws Exception {
		Path dir = tmpDir();
		Path f = dir.resolve("mapupload.json");
		MapUploadConfig c = MapUploadConfig.load(f);
		assertTrue(Files.isRegularFile(f), "缺失时应写出默认配置");
		assertEquals("127.0.0.1", c.bind);
		assertEquals(8765, c.port);
		assertEquals(2, c.workers);
	}

	@Test void roundTrips() throws Exception {
		Path dir = tmpDir();
		Path f = dir.resolve("mapupload.json");
		MapUploadConfig c = new MapUploadConfig();
		c.port = 9001;
		c.bind = "0.0.0.0";
		c.write(f);
		MapUploadConfig c2 = MapUploadConfig.load(f);
		assertEquals(9001, c2.port);
		assertEquals("0.0.0.0", c2.bind);
	}

	@Test void invalidValuesNormalized() throws Exception {
		Path dir = tmpDir();
		Path f = dir.resolve("mapupload.json");
		Files.writeString(f, new Gson().toJson(new java.util.HashMap<String, Object>() {{
			put("port", 99999);
			put("workers", 0);
			put("bind", "");
		}}));
		MapUploadConfig c = MapUploadConfig.load(f);
		assertEquals(8765, c.port, "越界 port 应回默认");
		assertEquals(2, c.workers, "非法 workers 应回默认");
		assertEquals("127.0.0.1", c.bind, "空白 bind 应回默认");
	}

	@Test void corruptIsolationFallsBackToDefault() throws Exception {
		Path dir = tmpDir();
		Path f = dir.resolve("mapupload.json");
		Files.writeString(f, "{ this is not json ");
		MapUploadConfig c = MapUploadConfig.load(f);
		assertEquals(8765, c.port, "损坏配置应回退默认");
	}
}
```

- [ ] **Step 2: 跑测试确认失败**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapUploadConfigTest"
```
Expected: FAIL（`MapUploadConfig` 类不存在 / 编译错）。

- [ ] **Step 3: 写实现**

`MapUploadConfig.java`:
```java
package dev.servercontent.mapupload;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MapUploadConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public String bind = "127.0.0.1";
	public int port = 8765;
	public int maxBytes = 2097152;
	public int cooldownMs = 1000;
	public int maxPhotos = 200;
	public int workers = 2;

	/** 读取；缺失写默认；损坏隔离并回退默认；非法值归一化。 */
	public static MapUploadConfig load(Path path) {
		if (!Files.isRegularFile(path)) {
			try {
				Files.createDirectories(path.getParent());
				Files.writeString(path, GSON.toJson(new MapUploadConfig()));
			} catch (IOException e) {
				MapUploadMod.LOGGER.error("无法写入默认配置 {}", path, e);
			}
		}
		try {
			MapUploadConfig c = GSON.fromJson(Files.readString(path), MapUploadConfig.class);
			if (c == null) {
				c = new MapUploadConfig();
			}
			c.normalize();
			return c;
		} catch (IOException | JsonParseException e) {
			Path corrupt = path.resolveSibling(path.getFileName() + ".corrupt-" + System.currentTimeMillis());
			try {
				Files.move(path, corrupt);
				MapUploadMod.LOGGER.error("配置损坏，已隔离到 {}", corrupt);
			} catch (IOException e2) {
				MapUploadMod.LOGGER.error("配置损坏且无法隔离 {}", path, e);
			}
			return new MapUploadConfig();
		}
	}

	public void write(Path path) {
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(this));
		} catch (IOException e) {
			MapUploadMod.LOGGER.error("无法写入配置 {}", path, e);
		}
	}

	private void normalize() {
		if (bind == null || bind.isBlank()) {
			bind = "127.0.0.1";
		}
		if (port <= 0 || port > 65535) {
			port = 8765;
		}
		if (maxBytes <= 0) {
			maxBytes = 2097152;
		}
		if (cooldownMs < 0) {
			cooldownMs = 1000;
		}
		if (maxPhotos <= 0) {
			maxPhotos = 200;
		}
		if (workers <= 0) {
			workers = 2;
		}
	}
}
```

- [ ] **Step 4: 跑测试确认通过**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapUploadConfigTest"
```
Expected: 4 个测试全 PASS。

- [ ] **Step 5: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MapUploadConfig.java mapupload/src/test/java/dev/servercontent/mapupload/MapUploadConfigTest.java
git commit -m "feat(mapupload): 配置读写/校验/归一化 + 单测"
```

---

## Task 3: MapRenderer.convert（纯转换，TDD）

**Files:**
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MapRenderer.java`
- Test: `mapupload/src/test/java/dev/servercontent/mapupload/MapRendererTest.java`

- [ ] **Step 1: 写失败测试**

`MapRendererTest.java`:
```java
package dev.servercontent.mapupload;

import org.junit.jupiter.api.Test;
import java.awt.image.BufferedImage;
import static org.junit.jupiter.api.Assertions.*;

class MapRendererTest {
	private BufferedImage solid(int argb) {
		BufferedImage img = new BufferedImage(MapRenderer.SIZE, MapRenderer.SIZE, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < MapRenderer.SIZE; y++) {
			for (int x = 0; x < MapRenderer.SIZE; x++) {
				img.setRGB(x, y, argb);
			}
		}
		return img;
	}

	@Test void outputLengthIs128x128() {
		int[] palette = new int[256];
		byte[] out = MapRenderer.convert(solid(0xFFFFFFFF), palette);
		assertEquals(128 * 128, out.length);
	}

	@Test void whiteMapsToPaletteIndexOne() {
		int[] palette = new int[256];
		palette[0] = 0xFF000000; // black
		palette[1] = 0xFFFFFFFF; // white
		byte[] out = MapRenderer.convert(solid(0xFFFFFFFF), palette);
		for (byte b : out) {
			assertEquals(1, b & 0xFF);
		}
	}

	@Test void blackMapsToPaletteIndexZero() {
		int[] palette = new int[256];
		palette[0] = 0xFF000000;
		palette[1] = 0xFFFFFFFF;
		byte[] out = MapRenderer.convert(solid(0xFF000000), palette);
		for (byte b : out) {
			assertEquals(0, b & 0xFF);
		}
	}

	@Test void nearestColorBySquaredDistance() {
		int[] palette = new int[256];
		palette[0] = 0xFF000000; // black
		palette[1] = 0xFF0000FF; // pure blue
		BufferedImage img = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, 0xFF0000FF); // exact blue -> index 1
		img.setRGB(1, 0, 0xFF000001); // near-black -> index 0
		byte[] out = MapRenderer.convert(img, palette);
		assertEquals(1, out[0] & 0xFF);
		assertEquals(0, out[1] & 0xFF);
	}

	@Test void rejectsNon128x128() {
		BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
		assertThrows(IllegalArgumentException.class, () -> MapRenderer.convert(img, new int[256]));
	}
}
```

- [ ] **Step 2: 跑测试确认失败**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapRendererTest"
```
Expected: FAIL（类不存在）。

- [ ] **Step 3: 写实现（convert 部分）**

`MapRenderer.java`：
```java
package dev.servercontent.mapupload;

import net.minecraft.world.level.material.MapColor;

import java.awt.image.BufferedImage;

public final class MapRenderer {
	public static final int SIZE = 128;

	private MapRenderer() {
	}

	/** 纯转换：128×128 图 → packed-id 字节数组（每字节 = 一个 packed MapColor id，写入 MapItemSavedData.colors）。 */
	public static byte[] convert(BufferedImage img, int[] palette) {
		if (img.getWidth() != SIZE || img.getHeight() != SIZE) {
			throw new IllegalArgumentException("图片必须恰好 128×128，实际 " + img.getWidth() + "×" + img.getHeight());
		}
		byte[] out = new byte[SIZE * SIZE];
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int argb = img.getRGB(x, y);
				int r = (argb >> 16) & 0xFF;
				int g = (argb >> 8) & 0xFF;
				int b = argb & 0xFF;
				int best = 0;
				long bestD = Long.MAX_VALUE;
				for (int pid = 0; pid < palette.length; pid++) {
					int pa = palette[pid];
					int pr = (pa >> 16) & 0xFF;
					int pg = (pa >> 8) & 0xFF;
					int pb = pa & 0xFF;
					long dr = pr - r;
					long dg = pg - g;
					long db = pb - b;
					long d = dr * dr + dg * dg + db * db;
					if (d < bestD) {
						bestD = d;
						best = pid;
					}
				}
				out[y * SIZE + x] = (byte) best;
			}
		}
		return out;
	}

	/** 构建色板：index = packed id，value = ARGB。依赖游戏 MapColor，须在运行时（注册表已引导后）调用。 */
	public static int[] buildPalette() {
		int[] palette = new int[256];
		java.util.Arrays.fill(palette, 0xFF000000);
		for (int c = 0; c < 256; c++) {
			MapColor mc = MapColor.byId(c);
			if (mc == null) {
				continue;
			}
			for (MapColor.Brightness b : MapColor.Brightness.values()) {
				byte packed = mc.getPackedId(b);
				palette[packed & 0xFF] = MapColor.getColorFromPackedId(packed);
			}
		}
		return palette;
	}
}
```

- [ ] **Step 4: 跑测试确认通过**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapRendererTest"
```
Expected: 5 个测试全 PASS。

- [ ] **Step 5: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MapRenderer.java mapupload/src/test/java/dev/servercontent/mapupload/MapRendererTest.java
git commit -m "feat(mapupload): MapRenderer 色板转换 + buildPalette + 单测"
```

---

## Task 4: MultipartParser（纯解析，TDD）

**Files:**
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MultipartParser.java`
- Test: `mapupload/src/test/java/dev/servercontent/mapupload/MultipartParserTest.java`

- [ ] **Step 1: 写失败测试**

`MultipartParserTest.java`:
```java
package dev.servercontent.mapupload;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class MultipartParserTest {
	@Test void parsesPlayerAndFile() {
		byte[] body = (
			"--BOUND\r\n" +
			"Content-Disposition: form-data; name=\"player\"\r\n\r\n" +
			"Steve\r\n" +
			"--BOUND\r\n" +
			"Content-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n" +
			"Content-Type: image/png\r\n\r\n" +
			"AB\r\nCD\r\n" +
			"--BOUND--\r\n"
		).getBytes(StandardCharsets.UTF_8);
		Map<String, byte[]> fields = MultipartParser.parse(body, "multipart/form-data; boundary=BOUND");
		assertEquals("Steve", new String(fields.get("player"), StandardCharsets.UTF_8));
		assertArrayEquals("AB\r\nCD".getBytes(StandardCharsets.UTF_8), fields.get("file"), "文件二进制内容应含内部换行");
	}

	@Test void rejectsMissingBoundary() {
		assertThrows(IllegalArgumentException.class,
			() -> MultipartParser.parse(new byte[0], "multipart/form-data"));
	}
}
```

- [ ] **Step 2: 跑测试确认失败**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MultipartParserTest"
```
Expected: FAIL（类不存在）。

- [ ] **Step 3: 写实现**

`MultipartParser.java`:
```java
package dev.servercontent.mapupload;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public final class MultipartParser {
	private static final byte[] CRLF = "\r\n".getBytes(StandardCharsets.UTF_8);

	private MultipartParser() {
	}

	/** 解析 multipart/form-data。返回 字段名 → 原始字节；文本字段用 UTF-8 转 String。 */
	public static Map<String, byte[]> parse(byte[] body, String contentType) {
		String boundary = boundary(contentType);
		if (boundary == null) {
			throw new IllegalArgumentException("Content-Type 缺少 boundary");
		}
		byte[] delim = ("--" + boundary).getBytes(StandardCharsets.UTF_8);
		Map<String, byte[]> fields = new HashMap<>();
		int idx = indexOf(body, delim, 0);
		while (idx >= 0) {
			int lineStart = idx + delim.length;
			int lineEnd = lineEnd(body, lineStart);
			// 结束标记 --boundary--
			if (lineStart < body.length && lineEnd - lineStart >= 2
					&& body[lineStart] == '-' && body[lineStart + 1] == '-') {
				break;
			}
			int contentStart = lineEnd(body, lineEnd); // 空行后是内容
			int next = indexOf(body, delim, contentStart);
			if (next < 0) {
				break;
			}
			int contentEnd = next;
			if (contentEnd >= contentStart + 2 && body[contentEnd - 2] == '\r' && body[contentEnd - 1] == '\n') {
				contentEnd -= 2;
			}
			String headerBlock = new String(body, lineStart, Math.max(0, lineEnd - lineStart), StandardCharsets.UTF_8);
			String name = fieldName(headerBlock);
			if (name != null) {
				fields.put(name, Arrays.copyOfRange(body, contentStart, contentEnd));
			}
			idx = next;
		}
		return fields;
	}

	private static String boundary(String contentType) {
		if (contentType == null) {
			return null;
		}
		int i = contentType.indexOf("boundary=");
		if (i < 0) {
			return null;
		}
		String b = contentType.substring(i + "boundary=".length()).trim();
		if (b.length() >= 2 && b.startsWith("\"") && b.endsWith("\"")) {
			b = b.substring(1, b.length() - 1);
		}
		return b;
	}

	private static String fieldName(String headerBlock) {
		int i = headerBlock.indexOf("name=\"");
		if (i < 0) {
			return null;
		}
		int s = i + "name=\"".length();
		int e = headerBlock.indexOf('"', s);
		return e < 0 ? null : headerBlock.substring(s, e);
	}

	private static int lineEnd(byte[] b, int from) {
		int i = indexOf(b, CRLF, from);
		return i < 0 ? b.length : i;
	}

	private static int indexOf(byte[] hay, byte[] needle, int from) {
		outer:
		for (int i = from; i <= hay.length - needle.length; i++) {
			for (int j = 0; j < needle.length; j++) {
				if (hay[i + j] != needle[j]) {
					continue outer;
				}
			}
			return i;
		}
		return -1;
	}
}
```

- [ ] **Step 4: 跑测试确认通过**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MultipartParserTest"
```
Expected: 2 个测试全 PASS。

- [ ] **Step 5: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MultipartParser.java mapupload/src/test/java/dev/servercontent/mapupload/MultipartParserTest.java
git commit -m "feat(mapupload): multipart/form-data 解析器 + 单测"
```

---

## Task 5: MapPhotoStore（注册表 + 补发队列，TDD）

**Files:**
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoStore.java`
- Test: `mapupload/src/test/java/dev/servercontent/mapupload/MapPhotoStoreTest.java`

- [ ] **Step 1: 写失败测试**

`MapPhotoStoreTest.java`:
```java
package dev.servercontent.mapupload;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MapPhotoStoreTest {
	private Path tmpDir() throws Exception {
		return Files.createTempDirectory("mapuploadstore");
	}

	private MapPhotoStore newStore(Path dir) {
		return new MapPhotoStore(dir.resolve("registry.json"), dir.resolve("pending.json"));
	}

	private MapPhotoStore.Photo photo(String name, int mapId, String owner) {
		MapPhotoStore.Photo p = new MapPhotoStore.Photo();
		p.name = name;
		p.mapId = mapId;
		p.owner = owner;
		p.createdAt = 1L;
		return p;
	}

	@Test void putGetContainsSize() {
		MapPhotoStore s = newStore(tmpDir());
		assertFalse(s.contains("a"));
		s.put(photo("a", 5, "Steve"));
		assertTrue(s.contains("a"));
		assertEquals(5, s.get("a").mapId);
		assertEquals("Steve", s.get("a").owner);
		assertEquals(1, s.size());
	}

	@Test void putSameNameReplaces() {
		MapPhotoStore s = newStore(tmpDir());
		s.put(photo("a", 5, "Steve"));
		s.put(photo("a", 9, "Alex"));
		assertEquals(1, s.size());
		assertEquals(9, s.get("a").mapId);
	}

	@Test void removeClearsRegistryAndPending() {
		MapPhotoStore s = newStore(tmpDir());
		s.put(photo("a", 5, "Steve"));
		MapPhotoStore.Pending p = new MapPhotoStore.Pending();
		p.player = "Steve";
		p.mapId = 5;
		p.name = "a";
		s.enqueue(p);
		s.remove("a");
		assertFalse(s.contains("a"));
		assertTrue(s.pendingAll().isEmpty());
	}

	@Test void persistsAcrossReopen() throws Exception {
		Path dir = tmpDir();
		MapPhotoStore s1 = newStore(dir);
		s1.put(photo("a", 5, "Steve"));
		MapPhotoStore s2 = newStore(dir);
		assertTrue(s2.contains("a"));
		assertEquals(5, s2.get("a").mapId);
	}

	@Test void enqueueAndDrainForPlayer() {
		MapPhotoStore s = newStore(tmpDir());
		MapPhotoStore.Pending p1 = new MapPhotoStore.Pending();
		p1.player = "Steve";
		p1.mapId = 5;
		p1.name = "a";
		MapPhotoStore.Pending p2 = new MapPhotoStore.Pending();
		p2.player = "Alex";
		p2.mapId = 6;
		p2.name = "b";
		s.enqueue(p1);
		s.enqueue(p2);
		List<MapPhotoStore.Pending> forSteve = s.drainFor("Steve");
		assertEquals(1, forSteve.size());
		assertEquals(5, forSteve.get(0).mapId);
		assertEquals(1, s.pendingAll().size(), "Steve 的已取出，只剩 Alex 的");
	}
}
```

- [ ] **Step 2: 跑测试确认失败**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapPhotoStoreTest"
```
Expected: FAIL（类不存在）。

- [ ] **Step 3: 写实现**

`MapPhotoStore.java`:
```java
package dev.servercontent.mapupload;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class MapPhotoStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type PHOTO_LIST = new TypeToken<List<Photo>>() {
	}.getType();
	private static final Type PENDING_LIST = new TypeToken<List<Pending>>() {
	}.getType();

	public static class Photo {
		public String name;
		public int mapId;
		public String owner;
		public long createdAt;
	}

	public static class Pending {
		public String player;
		public int mapId;
		public String name;
		public long createdAt;
	}

	private final Path registryPath;
	private final Path pendingPath;
	private final List<Photo> photos;
	private final List<Pending> pending;

	public MapPhotoStore(Path registryPath, Path pendingPath) {
		this.registryPath = registryPath;
		this.pendingPath = pendingPath;
		this.photos = read(registryPath, PHOTO_LIST);
		this.pending = read(pendingPath, PENDING_LIST);
	}

	public Photo get(String name) {
		for (Photo p : photos) {
			if (p.name.equals(name)) {
				return p;
			}
		}
		return null;
	}

	public boolean contains(String name) {
		return get(name) != null;
	}

	public int size() {
		return photos.size();
	}

	public List<Photo> all() {
		return photos;
	}

	public void put(Photo p) {
		photos.removeIf(x -> x.name.equals(p.name));
		photos.add(p);
		save(registryPath, photos);
	}

	public void remove(String name) {
		photos.removeIf(x -> x.name.equals(name));
		pending.removeIf(x -> name.equals(x.name));
		save(registryPath, photos);
		save(pendingPath, pending);
	}

	public void enqueue(Pending p) {
		pending.add(p);
		save(pendingPath, pending);
	}

	public List<Pending> drainFor(String player) {
		List<Pending> out = new ArrayList<>();
		pending.removeIf(p -> {
			if (p.player.equals(player)) {
				out.add(p);
				return true;
			}
			return false;
		});
		if (!out.isEmpty()) {
			save(pendingPath, pending);
		}
		return out;
	}

	public List<Pending> pendingAll() {
		return pending;
	}

	private static <T> List<T> read(Path path, Type type) {
		List<T> out = new ArrayList<>();
		if (!Files.isRegularFile(path)) {
			return out;
		}
		try {
			JsonElement el = JsonParser.parseString(Files.readString(path));
			if (el.isJsonArray()) {
				out.addAll(GSON.fromJson(el, type));
			}
		} catch (IOException | JsonParseException e) {
			MapUploadMod.LOGGER.warn("读取 {} 失败，忽略损坏数据", path);
		}
		return out;
	}

	private void save(Path path, Object list) {
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(list));
		} catch (IOException e) {
			MapUploadMod.LOGGER.error("写入 {} 失败", path, e);
		}
	}
}
```

> 注意：上面实现里 `JsonParser` 是 `com.google.gson.JsonParser`，需补 import：`import com.google.gson.JsonParser;`。把它加到 import 列表。

- [ ] **Step 4: 跑测试确认通过**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat test --tests "dev.servercontent.mapupload.MapPhotoStoreTest"
```
Expected: 6 个测试全 PASS。

- [ ] **Step 5: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoStore.java mapupload/src/test/java/dev/servercontent/mapupload/MapPhotoStoreTest.java
git commit -m "feat(mapupload): 照片槽位注册表 + 离线补发队列 + 单测"
```

---

## Task 6: MapPhotoServer + MapUploadMod 接线 + 命令

**Files:**
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoServer.java`
- Modify: `mapupload/src/main/java/dev/servercontent/mapupload/MapUploadMod.java`（填充生命周期 + JOIN 补发）
- Create: `mapupload/src/main/java/dev/servercontent/mapupload/MapUploadCommands.java`
- Verify: dev 服务器 + curl 实机验证

- [ ] **Step 1: 写 MapPhotoServer**

`MapPhotoServer.java`:
```java
package dev.servercontent.mapupload;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

public final class MapPhotoServer {
	private final MapUploadConfig config;
	private final MapPhotoStore store;
	private final int[] palette;
	private final Gson gson = new Gson();
	private HttpServer http;
	private volatile long lastUploadMs = 0L;

	private static final class Result {
		final int mapId;
		final boolean created;

		Result(int mapId, boolean created) {
			this.mapId = mapId;
			this.created = created;
		}
	}

	public MapPhotoServer(MapUploadConfig config, MapPhotoStore store, int[] palette) {
		this.config = config;
		this.store = store;
		this.palette = palette;
	}

	public void start(MinecraftServer mc) {
		try {
			http = HttpServer.create(new InetSocketAddress(config.bind, config.port), 0);
			http.createContext("/map", ex -> handle(ex, mc));
			http.setExecutor(Executors.newFixedThreadPool(config.workers));
			http.start();
			MapUploadMod.LOGGER.info("mapupload HTTP 服务已启动于 {}:{}", config.bind, config.port);
		} catch (IOException e) {
			MapUploadMod.LOGGER.error("无法启动 HTTP 服务（bind={} port={}）", config.bind, config.port, e);
		}
	}

	public void stop() {
		if (http != null) {
			http.stop(0);
			http = null;
		}
	}

	public MapPhotoStore store() {
		return store;
	}

	/** 玩家上线时补发离线队列里的地图。 */
	public void deliverPending(ServerPlayer p) {
		for (MapPhotoStore.Pending pd : store.drainFor(p.getScoreboardName())) {
			giveItem(p, mapStack(p.level(), pd.mapId));
		}
	}

	private void handle(HttpExchange ex, MinecraftServer mc) {
		try {
			long now = System.currentTimeMillis();
			if (now - lastUploadMs < config.cooldownMs) {
				respond(ex, 429, error("上传太频繁"));
				return;
			}
			byte[] body = ex.getRequestBody().readAllBytes();
			if (body.length > config.maxBytes) {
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
			byte[] file = fields.get("file");
			if (player == null || player.isBlank()) {
				respond(ex, 400, error("缺少 player"));
				return;
			}
			if (file == null || file.length == 0) {
				respond(ex, 400, error("缺少 file"));
				return;
			}

			BufferedImage img;
			try {
				img = ImageIO.read(new ByteArrayInputStream(file));
			} catch (Exception e) {
				respond(ex, 400, error("无法解码图片"));
				return;
			}
			if (img == null) {
				respond(ex, 400, error("图片格式不支持（仅 PNG/JPEG）"));
				return;
			}
			byte[] rendered;
			try {
				rendered = MapRenderer.convert(img, palette);
			} catch (IllegalArgumentException e) {
				respond(ex, 400, error(e.getMessage()));
				return;
			}

			CompletableFuture<Result> fut = new CompletableFuture<>();
			mc.execute(() -> {
				try {
					fut.complete(apply(player, name, rendered, mc));
				} catch (Exception e) {
					fut.completeExceptionally(e);
				}
			});
			Result r;
			try {
				r = fut.get(30, TimeUnit.SECONDS);
			} catch (Exception e) {
				MapUploadMod.LOGGER.error("主线程处理失败", e);
				respond(ex, 500, error("服务端处理失败"));
				return;
			}

			lastUploadMs = now;
			respond(ex, 200, gson.toJson(Map.of(
				"status", "ok",
				"mapId", r.mapId,
				"player", player,
				"created", r.created)));
		} catch (Exception e) {
			MapUploadMod.LOGGER.error("处理 /map 失败", e);
			respond(ex, 500, error("内部错误"));
		}
	}

	/** 主线程：建/刷地图 + 交付。 */
	private Result apply(String player, String name, byte[] rendered, MinecraftServer mc) {
		ServerLevel level = mc.overworld();
		ServerPlayer online = mc.getPlayerList().getPlayerByName(player);

		boolean hasName = name != null && !name.isBlank();
		MapPhotoStore.Photo existing = hasName ? store.get(name) : null;

		if (existing != null) {
			MapItemSavedData data = level.getMapData(new MapId(existing.mapId));
			if (data == null) {
				throw new IllegalStateException("地图数据缺失: " + existing.mapId);
			}
			writeColors(data, rendered);
			return new Result(existing.mapId, false);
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

		if (online != null) {
			giveItem(online, stack);
		} else {
			MapPhotoStore.Pending pd = new MapPhotoStore.Pending();
			pd.player = player;
			pd.mapId = mapId;
			pd.name = slot;
			pd.createdAt = level.getGameTime();
			store.enqueue(pd);
		}
		return new Result(mapId, true);
	}

	private static void writeColors(MapItemSavedData data, byte[] rendered) {
		for (int y = 0; y < MapRenderer.SIZE; y++) {
			for (int x = 0; x < MapRenderer.SIZE; x++) {
				data.setColor(x, y, rendered[y * MapRenderer.SIZE + x]);
			}
		}
		data.setDirty();
	}

	private static ItemStack mapStack(ServerLevel level, int mapId) {
		ItemStack stack = new ItemStack(net.minecraft.world.item.Items.FILLED_MAP);
		stack.set(DataComponents.MAP_ID, new MapId(mapId));
		return stack;
	}

	private static void giveItem(ServerPlayer p, ItemStack stack) {
		if (!p.getInventory().add(stack)) {
			p.drop(stack, false, false);
		}
	}

	private static String text(byte[] bytes) {
		return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8).trim();
	}

	private static String error(String message) {
		return gson().toJson(Map.of("status", "error", "message", message));
	}

	private static Gson gson() {
		return new Gson();
	}

	private void respond(HttpExchange ex, int code, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		ex.sendResponseHeaders(code, bytes.length);
		try (var os = ex.getResponseBody()) {
			os.write(bytes);
		}
	}
}
```

> 注：把 `static String error` 里用的 `gson()` 换成实例字段 `gson` 即可（去掉两个小方法，直接用 `this.gson`）。保持一个 Gson 实例即可。

- [ ] **Step 2: 填充 MapUploadMod 生命周期**

`MapUploadMod.java`（整体替换）:
```java
package dev.servercontent.mapupload;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public final class MapUploadMod implements ModInitializer {
	public static final String MOD_ID = "mapupload";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	private static MapPhotoServer server;

	@Override
	public void onInitialize() {
		MapUploadCommands.register();
		ServerLifecycleEvents.SERVER_STARTED.register(mc -> {
			Path cfgDir = mc.getServerDirectory().resolve("config/mapupload");
			server = new MapPhotoServer(
				MapUploadConfig.load(cfgDir.resolve("mapupload.json")),
				new MapPhotoStore(cfgDir.resolve("photo-registry.json"), cfgDir.resolve("pending-delivery.json")),
				MapRenderer.buildPalette());
			server.start(mc);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(mc -> {
			if (server != null) {
				server.stop();
				server = null;
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer p = handler.getPlayer();
			if (MapUploadMod.server != null) {
				MapUploadMod.server.deliverPending(p);
			}
		});
	}

	public static MapPhotoServer server() {
		return server;
	}
}
```

- [ ] **Step 3: 写命令**

`MapUploadCommands.java`:
```java
package dev.servercontent.mapupload;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgumentType;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class MapUploadCommands {
	private MapUploadCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, ctx, sel) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("mapupload")
				.requires(s -> s.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
				.then(Commands.literal("delete")
					.then(Commands.argument("name", StringArgumentType.word())
						.executes(ctx -> delete(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))
		);
	}

	private static int list(CommandSourceStack source) {
		MapPhotoServer s = MapUploadMod.server();
		if (s == null) {
			source.sendFailure(Component.literal("mapupload 尚未启动"));
			return 0;
		}
		for (MapPhotoStore.Photo p : s.store().all()) {
			source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
				"%s -> 地图 %d（%s）", p.name, p.mapId, p.owner)), false);
		}
		return 1;
	}

	private static int delete(CommandSourceStack source, String name) {
		MapPhotoServer s = MapUploadMod.server();
		if (s == null) {
			source.sendFailure(Component.literal("mapupload 尚未启动"));
			return 0;
		}
		if (!s.store().contains(name)) {
			source.sendFailure(Component.literal("无此照片槽位：" + name));
			return 0;
		}
		s.store().remove(name);
		source.sendSuccess(() -> Component.literal("已删除照片槽位：" + name), true);
		return 1;
	}
}
```

- [ ] **Step 4: 编译 + 单测 + 打包**

```bash
cd /d/servercontent
export JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"
cd mapupload && ../gradlew.bat build
```
Expected: `BUILD SUCCESSFUL`（编译 + 全量 JUnit 通过 + 产出 `mapupload/build/libs/mapupload-*.jar`）。

- [ ] **Step 5: 实机验证 HTTP 服务**

启动 dev 服务器（mapupload 子项目自己的 `run/` 目录）：
```bash
cd /d/servercontent/mapupload && ../gradlew.bat runServer
```
（后台运行；首次会建世界。等待日志出现 `mapupload HTTP 服务已启动于 127.0.0.1:8765`。）

另开一个 shell 测试接口。用 Python 构造一张 128×128 PNG 并 multipart 上传：
```bash
cd /d/servercontent
export JAVA_HOME="C:/Program Files/Java/jdk-26.0.1"
python -c "
import struct, zlib, urllib.request, uuid, io

def png(width, height, rgb):
    raw = b''.join(b'\x00' + bytes(rgb) * width for _ in range(height))
    def chunk(tag, data):
        c = tag + data
        return struct.pack('>I', len(data)) + c + struct.pack('>I', zlib.crc32(c))
    ihdr = struct.pack('>IIBBBBB', width, height, 8, 2, 0, 0, 0)
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr)
            + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b''))

img = png(128, 128, (255, 0, 0))
boundary = uuid.uuid4().hex
body = io.BytesIO()
body.write(b'--' + boundary.encode())
body.write(b'\r\nContent-Disposition: form-data; name=\"player\"\r\n\r\n')
body.write(b'landspace')
body.write(b'\r\n--' + boundary.encode())
body.write(b'\r\nContent-Disposition: form-data; name=\"name\"\r\n\r\n')
body.write(b'red-test')
body.write(b'\r\n--' + boundary.encode())
body.write(b'\r\nContent-Disposition: form-data; name=\"file\"; filename=\"r.png\"\r\nContent-Type: image/png\r\n\r\n')
body.write(img)
body.write(b'\r\n--' + boundary.encode() + b'--\r\n')
req = urllib.request.Request('http://127.0.0.1:8765/map', data=body.getvalue(), method='POST')
req.add_header('Content-Type', 'multipart/form-data; boundary=' + boundary)
print(urllib.request.urlopen(req).read().decode())
"
```
Expected 输出含 `"status":"ok"` 和 `"created":true`、一个 `mapId`。

再重传一次相同 `name=red-test`：
```bash
# 把上面脚本 name 改成另一张图（如蓝色 (0,0,255)），同 name=red-test 再跑一次
```
Expected: `"created":false`（刷新），`mapId` 与首次相同。

游戏内验证：以 `landspace` 登录，背包应出现红色 `filled_map`；放进展示框显示红图；重传刷新后展示框里的图变蓝。

- [ ] **Step 6: Commit**

```bash
cd /d/servercontent
git add mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoServer.java mapupload/src/main/java/dev/servercontent/mapupload/MapUploadMod.java mapupload/src/main/java/dev/servercontent/mapupload/MapUploadCommands.java
git commit -m "feat(mapupload): HTTP 服务/生命周期接线/运维命令 + 实机验证"
```

---

## Task 7: 离线补发 + 上限保护 + 收尾验证

**Files:**
- Modify: `mapupload/src/main/java/dev/servercontent/mapupload/MapPhotoServer.java`（若 Step 5 已含，跳过）

- [ ] **Step 1: 复核保护逻辑**

确认 `handle` 已覆盖：429 冷却、413 超字节、400 缺参/非 128×128/坏图、507（映射为 500 + 消息，见注）、400/404。若 `store.size() >= maxPhotos` 抛的 `IllegalStateException` 落到 500，属可接受（消息里有"达上限"）。如需更精确的 507，可在 `apply` 里改为返回带状态码的结果——**YAGNI，保持 500 + 消息即可**，不额外做。

- [ ] **Step 2: 离线补发实机验证**

1. 停掉之前占的号：确认 `landspace` 处于**离线**状态。
2. 上传一张新图（新 `name=offline-test`，`player=landspace`）。Expected: `"created":true`，且因玩家离线写入补发队列。
3. 查看 `mapupload/run/config/mapupload/pending-delivery.json` 有该项。
4. 用 `landspace` 登录游戏。Expected: 上线即收到该地图（`deliverPending` 触发）。

- [ ] **Step 3: 全量单测 + 打包终检**

```bash
cd /d/servercontent/mapupload && ../gradlew.bat build
```
Expected: `BUILD SUCCESSFUL`，全部 JUnit 通过。

- [ ] **Step 4: Commit（若改动）**

```bash
cd /d/servercontent
git add -A mapupload
git commit -m "chore(mapupload): 收尾验证（离线补发/上限保护）"
```

---

## 自检清单（对照规格文档）

- [ ] `POST /map` 契约：`player`/`name`/`file`、必须 128×128、JSON 响应、`created` 语义 → Task 6
- [ ] 同名刷新就地更新 `MapState`、不重发物品 → Task 6 `apply` 的 existing 分支
- [ ] 离线补发队列，JOIN 交付 → Task 5 / Task 6 / Task 7
- [ ] 线程正确性：worker 只解码，写地图/发物品走主线程 + `CompletableFuture` → Task 6
- [ ] 配置：bind(127.0.0.1)/port/maxBytes/cooldownMs/maxPhotos/workers → Task 2
- [ ] 上限保护：冷却/字节/照片数 → Task 6 / Task 7
- [ ] 独立子项目，无 mixin，仅原版物品 → Task 1 / 全计划
- [ ] 命令 `/mapupload list`、`/mapupload delete <name>` → Task 6
