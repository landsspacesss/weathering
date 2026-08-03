package dev.servercontent.weathering.animal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 好感度纯函数：按玩家累加/读取。v1 无实际效果，为猫狗系统预留。 */
public final class FavorModel {
	private FavorModel() {
	}

	public static Map<UUID, Double> addFavor(Map<UUID, Double> favor, UUID player, double amount) {
		Map<UUID, Double> copy = new HashMap<>(favor);
		copy.put(player, Math.clamp(copy.getOrDefault(player, 0.0) + amount, 0.0, 1.0));
		return copy;
	}

	public static double getFavor(Map<UUID, Double> favor, UUID player) {
		return favor.getOrDefault(player, 0.0);
	}

	public static double maxFavor(Map<UUID, Double> favor) {
		double max = 0.0;
		for (double v : favor.values()) {
			max = Math.max(max, v);
		}
		return max;
	}
}
