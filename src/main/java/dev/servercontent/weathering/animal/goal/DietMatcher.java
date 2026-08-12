package dev.servercontent.weathering.animal.goal;

import java.util.Set;

/** 饮食标签匹配纯函数：weathering 伪标签（grass/berry）判定。原版标签用 BlockState.is(TagKey) 在 ForageGoal 侧判断。 */
public final class DietMatcher {
	private DietMatcher() {
	}

	private static final Set<String> GRASS_BLOCKS = Set.of(
		"minecraft:short_grass", "minecraft:tall_grass",
		"minecraft:fern", "minecraft:large_fern", "minecraft:moss_carpet");

	private static final Set<String> BERRY_BLOCKS = Set.of("minecraft:sweet_berry_bush");

	public static boolean matchesGrassKind(String blockId) {
		return GRASS_BLOCKS.contains(blockId);
	}

	public static boolean matchesBerryKind(String blockId) {
		return BERRY_BLOCKS.contains(blockId);
	}

	/** 该条目是否为 weathering 伪标签（非原版方块标签）。 */
	public static boolean isWeatheringPseudoTag(String entry) {
		return entry.startsWith("weathering:");
	}
}
