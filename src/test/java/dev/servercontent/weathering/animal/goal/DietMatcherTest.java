package dev.servercontent.weathering.animal.goal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DietMatcherTest {
	@Test
	void grassKindIncludesPlantsAndMossCarpet() {
		assertTrue(DietMatcher.matchesGrassKind("minecraft:short_grass"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:tall_grass"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:fern"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:large_fern"));
		assertTrue(DietMatcher.matchesGrassKind("minecraft:moss_carpet")); // 归草
		assertFalse(DietMatcher.matchesGrassKind("minecraft:moss_block"));  // 不归草
	}

	@Test
	void berryKindIsSweetBerryBush() {
		assertTrue(DietMatcher.matchesBerryKind("minecraft:sweet_berry_bush"));
		assertFalse(DietMatcher.matchesBerryKind("minecraft:short_grass"));
	}

	@Test
	void entryClassifies() {
		assertTrue(DietMatcher.isWeatheringPseudoTag("weathering:grass"));
		assertFalse(DietMatcher.isWeatheringPseudoTag("minecraft:flowers"));
	}
}
