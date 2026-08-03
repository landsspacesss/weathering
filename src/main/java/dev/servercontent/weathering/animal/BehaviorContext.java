package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.WeatheringMod;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.MinecraftServer;

/** 从当前 runtime 取行为配置；服务器未启动或关闭时返回 null。 */
public final class BehaviorContext {
	private BehaviorContext() {
	}

	public static EcoSpec.BehaviorSpec get(MinecraftServer server) {
		if (server == null) {
			return null;
		}
		var runtime = WeatheringMod.runtime(server);
		if (runtime == null) {
			return null;
		}
		return runtime.spec().behavior;
	}

	/** 取完整 EcoSpec（含 ecology 昼夜段）。 */
	public static EcoSpec getSpec(MinecraftServer server) {
		if (server == null) {
			return null;
		}
		var runtime = WeatheringMod.runtime(server);
		if (runtime == null) {
			return null;
		}
		return runtime.spec();
	}
}
