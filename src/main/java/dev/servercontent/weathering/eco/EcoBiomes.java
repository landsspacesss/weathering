package dev.servercontent.weathering.eco;

import java.util.Set;

public final class EcoBiomes {
	public static final EcoSpec.Archetype DEFAULT_ARCHETYPE = new EcoSpec.Archetype();

	static {
		DEFAULT_ARCHETYPE.id = "temperate";
		DEFAULT_ARCHETYPE.naturalDefault = "grassland";
	}

	private EcoBiomes() {
	}

	/** 三级匹配：显式 ID → 标签 → 气候兜底。返回配置中的原型实例；都不中返回 DEFAULT_ARCHETYPE。 */
	public static EcoSpec.Archetype resolve(
		EcoSpec spec,
		String biomeId,
		Set<String> biomeTags,
		double temperature,
		double downfall
	) {
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			if (archetype.biomes.contains(biomeId)) {
				return archetype;
			}
		}
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			for (String tag : archetype.tags) {
				if (biomeTags.contains(tag)) {
					return archetype;
				}
			}
		}
		EcoSpec.Archetype best = null;
		double bestDistance = Double.MAX_VALUE;
		for (EcoSpec.Archetype archetype : spec.archetypes) {
			if (archetype.climateFallback == null) {
				continue;
			}
			if (temperature < archetype.climateFallback.minTemp) {
				continue;
			}
			double dTemp = temperature - archetype.climateFallback.minTemp;
			double dDown = downfall - archetype.climateFallback.minDownfall;
			double distance = dTemp * dTemp + dDown * dDown;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = archetype;
			}
		}
		return best == null ? DEFAULT_ARCHETYPE : best;
	}
}
