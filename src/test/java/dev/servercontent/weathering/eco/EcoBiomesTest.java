package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class EcoBiomesTest {
	private static EcoSpec spec() {
		EcoSpec spec = new EcoSpec();
		EcoSpec.Archetype plains = new EcoSpec.Archetype();
		plains.id = "plains";
		plains.biomes.add("minecraft:plains");
		plains.naturalDefault = "grassland";
		spec.archetypes.add(plains);

		EcoSpec.Archetype forest = new EcoSpec.Archetype();
		forest.id = "forest";
		forest.tags.add("minecraft:is_forest");
		forest.naturalDefault = "understory";
		spec.archetypes.add(forest);

		EcoSpec.Archetype exotic = new EcoSpec.Archetype();
		exotic.id = "hot_dry";
		exotic.climateFallback = new EcoSpec.ClimateFallback();
		exotic.climateFallback.minTemp = 1.5;
		exotic.climateFallback.minDownfall = 0.1;
		exotic.naturalDefault = "grassland";
		spec.archetypes.add(exotic);
		return spec;
	}

	@Test
	void explicitBiomeIdWins() {
		EcoSpec spec = spec();
		EcoSpec.Archetype result = EcoBiomes.resolve(spec, "minecraft:plains", Set.of(), 0.7, 0.5);
		assertEquals("plains", result.id);
	}

	@Test
	void tagMatchFindsArchetype() {
		EcoSpec spec = spec();
		EcoSpec.Archetype result = EcoBiomes.resolve(spec, "terralith:alpine_forest",
			Set.of("minecraft:is_forest"), 0.5, 0.6);
		assertEquals("forest", result.id);
	}

	@Test
	void climateFallbackForUnknownBiome() {
		EcoSpec spec = spec();
		EcoSpec.Archetype result = EcoBiomes.resolve(spec, "terralith:desert_canyon",
			Set.of(), 1.8, 0.05);
		assertEquals("hot_dry", result.id);
	}

	@Test
	void defaultArchetypeWhenNothingMatches() {
		EcoSpec spec = spec();
		EcoSpec.Archetype result = EcoBiomes.resolve(spec, "minecraft:weird_thing", Set.of(), 0.4, 0.4);
		assertEquals(EcoBiomes.DEFAULT_ARCHETYPE, result);
	}

	@Test
	void nearestQualifyingClimateWins() {
		EcoSpec spec = new EcoSpec();
		EcoSpec.Archetype coldClose = new EcoSpec.Archetype();
		coldClose.id = "cold_close";
		coldClose.climateFallback = new EcoSpec.ClimateFallback();
		coldClose.climateFallback.minTemp = 0.2;
		coldClose.climateFallback.minDownfall = 0.1;
		spec.archetypes.add(coldClose);

		EcoSpec.Archetype warmFar = new EcoSpec.Archetype();
		warmFar.id = "warm_far";
		warmFar.climateFallback = new EcoSpec.ClimateFallback();
		warmFar.climateFallback.minTemp = 1.0;
		warmFar.climateFallback.minDownfall = 0.9;
		spec.archetypes.add(warmFar);

		EcoSpec.Archetype result = EcoBiomes.resolve(spec, "test:unknown", Set.of(), 1.2, 0.8);
		assertEquals("warm_far", result.id);
	}

	@Test
	void coldButCloseArchetypeSkippedByGate() {
		EcoSpec spec = new EcoSpec();
		EcoSpec.Archetype coldClose = new EcoSpec.Archetype();
		coldClose.id = "cold_close";
		coldClose.climateFallback = new EcoSpec.ClimateFallback();
		coldClose.climateFallback.minTemp = 1.5;
		coldClose.climateFallback.minDownfall = 0.1;
		spec.archetypes.add(coldClose);

		EcoSpec.Archetype warmFar = new EcoSpec.Archetype();
		warmFar.id = "warm_far";
		warmFar.climateFallback = new EcoSpec.ClimateFallback();
		warmFar.climateFallback.minTemp = 0.5;
		warmFar.climateFallback.minDownfall = 0.9;
		spec.archetypes.add(warmFar);

		// temp 0.8 < cold_close.minTemp 1.5 → cold_close gated out;
		// warm_far qualifies and wins even though cold_close is physically closer.
		EcoSpec.Archetype result = EcoBiomes.resolve(spec, "test:unknown", Set.of(), 0.8, 0.2);
		assertEquals("warm_far", result.id);
	}
}
