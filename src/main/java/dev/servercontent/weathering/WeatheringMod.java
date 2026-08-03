package dev.servercontent.weathering;

import dev.servercontent.weathering.animal.AnimalDataStorage;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WeatheringMod implements ModInitializer {
	public static final String MOD_ID = "weathering";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	private static WeatheringRuntime runtime;

	@Override
	public void onInitialize() {
		EcoChunkStorage.register();
		AnimalDataStorage.register();
		WeatheringCommands.initialize();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			runtime = new WeatheringRuntime(server);
			LOGGER.info("风化生态系统已启动");
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			WeatheringRuntime current = runtime(server);
			if (current != null) {
				current.tick();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			WeatheringRuntime current = runtime(server);
			if (current != null) {
				current.stop();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> runtime = null);
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, spawnChunk) -> {
			if (level.dimension() != Level.OVERWORLD) {
				return;
			}
			WeatheringRuntime current = runtime(level.getServer());
			if (current != null) {
				current.onChunkLoad(chunk.getPos());
			}
		});
		ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
			if (level.dimension() != Level.OVERWORLD) {
				return;
			}
			WeatheringRuntime current = runtime(level.getServer());
			if (current != null) {
				current.onChunkUnload(chunk.getPos());
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel serverLevel) {
				WeatheringRuntime current = runtime(serverLevel.getServer());
				if (current != null) {
					current.recordActivity(serverLevel, pos, 8.0);
				}
			}
		});
		// 26.2 中注册 UseBlockCallback / ItemEvents.USE_ON 会干扰方块放置事务（即使返回 PASS），
		// 因此移除这两个事件；保护热度改由玩家停留（tick 内写入）与破坏事件提供。
		// UseBlockCallback.EVENT.register(...);
		// ItemEvents.USE_ON.register(...);
	}

	public static WeatheringRuntime runtime(MinecraftServer server) {
		WeatheringRuntime current = runtime;
		return current != null && server != null ? current : null;
	}
}
