package dev.servercontent.weathering;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class WeatheringState {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String FILE_NAME = "weathering-state.json";

	public int dataVersion = 2;
	public WeatheringSettings settings = new WeatheringSettings();

	private transient Path file;
	private transient boolean dirty;

	public static WeatheringState load(MinecraftServer server) {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
		WeatheringState state = null;
		if (Files.isRegularFile(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				state = GSON.fromJson(reader, WeatheringState.class);
			} catch (IOException | JsonParseException exception) {
				WeatheringMod.LOGGER.error("无法读取风化状态，将使用默认设置：{}", file, exception);
			}
		}
		if (state == null) {
			state = new WeatheringState();
		}
		if (state.dataVersion < 2) {
			// v1 旧格式：Gson 会自动忽略旧的每区块字段（chunks/ChunkActivity），
			// 标记 dataVersion=2 并在下次保存时重写文件。
			state.dataVersion = 2;
			state.dirty = true;
		}
		state.file = file;
		state.sanitize();
		return state;
	}

	public void save() {
		if (!dirty || file == null) {
			return;
		}
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		try {
			Files.createDirectories(file.getParent());
			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
			try {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException ignored) {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			}
			dirty = false;
		} catch (IOException exception) {
			WeatheringMod.LOGGER.error("无法保存风化状态：{}", file, exception);
		}
	}

	public void changed() {
		dirty = true;
	}

	private void sanitize() {
		if (settings == null) {
			settings = new WeatheringSettings();
		}
		settings.normalize();
	}
}
