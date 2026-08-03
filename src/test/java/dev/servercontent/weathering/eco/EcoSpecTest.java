package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EcoSpecTest {
	@Test
	void parsesMinimalConfigFromJson() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [
			    {"id": "grassland", "display": "草原", "targetDensity": 0.4, "targetPattern": ["minecraft:short_grass"]}
			  ],
			  "transitions": [
			    {"from": "grassland", "to": "meadow", "priority": 10,
			     "requires": {"minSunEnergy": 8.0, "minHumidityEnergy": 8.0},
			     "archetypes": ["plains"], "rate": 0.02, "minStayTicks": 48000}
			  ],
			  "removedStateFallback": "grassland",
			  "performance": {"tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
			                  "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0}
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertEquals(1, spec.schemaVersion);
		assertEquals(1, spec.states.size());
		assertEquals("grassland", spec.states.get(0).id);
		assertEquals(1, spec.transitions.size());
		assertEquals("meadow", spec.transitions.get(0).to);
		assertEquals(500.0, spec.performance.tickBudgetMicros);
		assertNull(spec.moss, "缺省的可选节应为 null");
		assertNull(spec.animals, "缺省的可选节应为 null");
		assertNull(spec.climate, "缺省的可选节应为 null");
		assertNull(spec.enclosedSpace, "缺省的可选节应为 null");
	}

	@Test
	void parsesMossDecayConfig() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [{"id": "grassland", "display": "草原"}],
			  "removedStateFallback": "grassland",
			  "moss": {
			    "blocks": ["minecraft:moss_carpet"],
			    "growthRate": 0.02, "maxCoverage": 0.6,
			    "minHumidityEnergy": 5.0, "minLight": 7,
			    "decayRate": 0.02, "decayMinStress": 0.7
			  }
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.moss);
		assertEquals(0.02, spec.moss.decayRate, 1e-9);
		assertEquals(0.7, spec.moss.decayMinStress, 1e-9);
	}

	@Test
	void parsesAmbientDecayConfig() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [{"id": "grassland", "display": "草原"}],
			  "removedStateFallback": "grassland",
			  "decay": {
			    "enabled": true, "minMoistureStress": 0.6, "rate": 0.02, "maxRemovals": 5,
			    "ambientChance": 0.03, "ambientPerPlant": 0.02
			  }
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.decay);
		assertEquals(0.03, spec.decay.ambientChance, 1e-9);
		assertEquals(0.02, spec.decay.ambientPerPlant, 1e-9);
	}

	@Test
	void parsesReachabilityConfig() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [{"id": "grassland", "display": "草原"}],
			  "removedStateFallback": "grassland",
			  "reachability": { "enabled": true, "floodRadius": 12 }
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.reachability);
		assertTrue(spec.reachability.enabled);
		assertEquals(12, spec.reachability.floodRadius);
	}

	@Test
	void parsesCactusConfig() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [{"id": "grassland", "display": "草原"}],
			  "removedStateFallback": "grassland",
			  "cactus": {
			    "enabled": true, "maxPerChunk": 24,
			    "growthChance": 0.02, "flowerChance": 0.01,
			    "maxFlowersPerChunk": 6, "maxHeight": 3
			  }
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.cactus);
		assertTrue(spec.cactus.enabled);
		assertEquals(24, spec.cactus.maxPerChunk);
		assertEquals(0.02, spec.cactus.growthChance, 1e-9);
		assertEquals(0.01, spec.cactus.flowerChance, 1e-9);
		assertEquals(6, spec.cactus.maxFlowersPerChunk);
		assertEquals(3, spec.cactus.maxHeight);
	}

	@Test
	void parsesAnimalsConfigFromJson() {
		String json = """
			{
			  "schemaVersion": 1,
			  "states": [{"id": "grassland", "display": "草原"}],
			  "removedStateFallback": "grassland",
			  "animals": {
			    "sampleRadiusChunks": 2,
			    "sampleIntervalTicks": 100,
			    "grazing": {"entities": {"minecraft:sheep": 0.08}, "maxStress": 0.7},
			    "fertilizing": {"entities": {"minecraft:cow": 0.1}, "dungRate": 2.0},
			    "pollination": {"entities": {"minecraft:bee": 0.1}, "flowerDensityBonus": 2.0}
			  }
			}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.animals);
		assertEquals(2, spec.animals.sampleRadiusChunks);
		assertEquals(100, spec.animals.sampleIntervalTicks);
		assertEquals(0.08, spec.animals.grazing.entities.get("minecraft:sheep"), 1e-9);
		assertEquals(0.7, spec.animals.grazing.maxStress, 1e-9);
		assertEquals(0.1, spec.animals.fertilizing.entities.get("minecraft:cow"), 1e-9);
		assertEquals(2.0, spec.animals.fertilizing.dungRate, 1e-9);
		assertEquals(2.0, spec.animals.pollination.flowerDensityBonus, 1e-9);
	}

	@Test
	void parsesEcologySection() {
		EcoSpec spec = EcoSpec.fromJson("{\"ecology\":{\"sampleRadiusChunks\":2,\"predators\":{\"predators\":{\"minecraft:wolf\":0.5},\"prey\":{\"minecraft:sheep\":1.0}},\"density\":{\"carryingCapacity\":10.0},\"niche\":{\"rooting\":{\"minecraft:pig\":1.0}},\"pasture\":{\"eatRate\":0.03},\"circadian\":{\"diurnal\":[\"minecraft:sheep\"],\"nocturnal\":[\"minecraft:fox\"]}}}");
		EcoSpec.EcologySpec e = spec.ecology;
		assertEquals(2, e.sampleRadiusChunks);
		assertEquals(10.0, e.density.carryingCapacity, 1e-9);
		assertEquals(0.5, e.predators.predators.get("minecraft:wolf"), 1e-9);
		assertTrue(e.circadian.diurnal.contains("minecraft:sheep"));
	}

	@Test
	void parsesClimateConfig() {
		String json = """
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "reachability": {"enabled": true, "floodRadius": 10},
			 "climate": {"heatTags": ["#minecraft:campfires"], "heatBonus": 0.2,
			             "waterPerBlockHumidity": 0.1, "waterRadius": 6}}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertEquals("#minecraft:campfires", spec.climate.heatTags.get(0));
		assertEquals(0.2, spec.climate.heatBonus, 1e-9);
		assertEquals(0.1, spec.climate.waterPerBlockHumidity, 1e-9);
		assertEquals(6, spec.climate.waterRadius);
	}

	@Test
	void parsesEnclosedSpaceConfig() {
		String json = """
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "enclosedSpace": {
			   "enabled": true, "minLight": 7, "maxPerChunk": 16, "humidityBonus": 0.2,
			   "patterns": [
			     {"id": "bright_dry", "minLight": 7, "maxHumidity": 0.5,
			      "floor": ["grass", "flower", "fern"]},
			     {"id": "dark_wet", "maxLight": 7, "minHumidity": 0.5,
			      "floor": ["minecraft:red_mushroom", "minecraft:moss_block"],
			      "ceiling": ["minecraft:cave_vines"],
			      "wall": ["minecraft:glow_lichen"]}
			   ],
			   "mossEvolution": {"enabled": true, "erosionHumidity": 0.5,
			                     "degradeHumidity": 0.3, "erosionRate": 0.02, "maxPerPass": 4}
			 }}
			""";
		EcoSpec spec = EcoSpec.fromJson(json);
		assertNotNull(spec.enclosedSpace);
		assertTrue(spec.enclosedSpace.enabled);
		assertEquals(7, spec.enclosedSpace.minLight);
		assertEquals(16, spec.enclosedSpace.maxPerChunk);
		assertEquals(0.2, spec.enclosedSpace.humidityBonus, 1e-9);
		assertEquals(2, spec.enclosedSpace.patterns.size());
		assertEquals("bright_dry", spec.enclosedSpace.patterns.get(0).id);
		assertEquals(7, spec.enclosedSpace.patterns.get(0).minLight);
		assertEquals(0.5, spec.enclosedSpace.patterns.get(0).maxHumidity, 1e-9);
		assertEquals(3, spec.enclosedSpace.patterns.get(0).floor.size());
		assertEquals(7, spec.enclosedSpace.patterns.get(1).maxLight);
		assertEquals(0.5, spec.enclosedSpace.patterns.get(1).minHumidity, 1e-9);
		assertEquals("minecraft:cave_vines", spec.enclosedSpace.patterns.get(1).ceiling.get(0));
		assertEquals("minecraft:glow_lichen", spec.enclosedSpace.patterns.get(1).wall.get(0));
		assertEquals(0.5, spec.enclosedSpace.mossEvolution.erosionHumidity, 1e-9);
		assertEquals(0.02, spec.enclosedSpace.mossEvolution.erosionRate, 1e-9);
	}

	@Test
	void parsesBehaviorSection() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{"
			+ "\"predation\":{\"minecraft:wolf\":[\"minecraft:sheep\"]},"
			+ "\"foragers\":[\"minecraft:sheep\"],\"herders\":[\"minecraft:cow\"],"
			+ "\"autoBreed\":{\"satietyThreshold\":0.8},\"genetics\":{\"mutationRate\":0.2}}}");
		EcoSpec.BehaviorSpec b = spec.behavior;
		assertEquals(0.8, b.autoBreed.satietyThreshold, 1e-9);
		assertEquals(0.2, b.genetics.mutationRate, 1e-9);
		assertEquals(1, b.predatorsOf("minecraft:sheep").size());
		assertTrue(b.canAutoBreed("minecraft:sheep"));
		assertTrue(b.isForager("minecraft:sheep"));
	}

	@Test
	void predatorCanAutoBreedAndCooldownMultiplier() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{"
			+ "\"predation\":{\"minecraft:wolf\":[\"minecraft:sheep\"]},"
			+ "\"breeders\":[\"minecraft:bee\"],"
			+ "\"autoBreed\":{\"cooldownMultiplier\":1.5,\"speciesCooldownMultiplier\":{\"minecraft:wolf\":2.0}}}}");
		EcoSpec.BehaviorSpec b = spec.behavior;
		assertTrue(b.canAutoBreed("minecraft:wolf")); // 捕食者也自然生育
		assertTrue(b.canAutoBreed("minecraft:bee")); // 无捕食/觅食的物种走 breeders 列表
		assertEquals(1.5, b.autoBreed.cooldownMultiplier, 1e-9);
		assertEquals(2.0, b.autoBreed.cooldownMultiplierFor("minecraft:wolf"), 1e-9);
		assertEquals(1.5, b.autoBreed.cooldownMultiplierFor("minecraft:sheep"), 1e-9); // 物种覆盖 > 全局
	}

	@Test
	void parsesBeeSwarm() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"beeSwarm\":{"
			+ "\"enabled\":true,\"minBees\":8,\"radius\":32,\"chancePerSample\":0.1,\"maxNests\":4,\"migrateCount\":3}}}");
		EcoSpec.BeeSwarmSpec s = spec.behavior.beeSwarm;
		assertTrue(s.enabled);
		assertEquals(8, s.minBees);
		assertEquals(32, s.radius);
		assertEquals(0.1, s.chancePerSample, 1e-9);
		assertEquals(4, s.maxNests);
		assertEquals(3, s.migrateCount);
	}
}
