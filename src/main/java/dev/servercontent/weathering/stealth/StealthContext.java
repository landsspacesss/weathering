package dev.servercontent.weathering.stealth;

import dev.servercontent.weathering.WeatheringMod;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.MinecraftServer;

/** 从当前 runtime 取隐蔽配置；服务器未启动时返回 null。 */
public final class StealthContext {
	private StealthContext() {
	}

	public static EcoSpec.StealthSpec get(MinecraftServer server) {
		if (server == null) {
			return null;
		}
		var runtime = WeatheringMod.runtime(server);
		if (runtime == null) {
			return null;
		}
		return runtime.spec().stealth;
	}
}
