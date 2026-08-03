package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EcoConfigTest {
	@Test
	void invalidReferenceFailsValidation(@TempDir Path dir) throws Exception {
		String bad = """
			{"schemaVersion": 1, "states": [],
			 "transitions": [{"from": "ghost", "to": "meadow", "archetypes": ["plains"],
			                  "rate": 0.1, "minStayTicks": 100}],
			 "removedStateFallback": "grassland",
			 "performance": {"tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
			                 "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0}}
			""";
		Path file = dir.resolve("ecosystem.json");
		Files.writeString(file, bad);
		EcoSpec spec = EcoSpec.fromJson(bad);
		List<String> errors = EcoConfig.validate(spec);
		assertFalse(errors.isEmpty(), "迁移引用了不存在的状态，必须报错");
	}

	@Test
	void explicitNullsDoNotThrow() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": null,
			 "performance": null}
			""");
		assertDoesNotThrow(() -> EcoConfig.validate(spec));
	}

	@Test
	void validConfigPasses(@TempDir Path dir) {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "performance": {"tickBudgetMicros": 500.0, "maxChunksPerTick": 8, "maxBlocksPerTick": 32,
			                 "mspPauseThreshold": 35.0, "mspResumeThreshold": 30.0}}
			""");
		assertTrue(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void nullRuleFieldsFailValidation() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}, {"id": "meadow", "display": "花海"}],
			 "transitions": [{"from": "grassland", "to": "meadow", "requires": null, "archetypes": null,
			                  "rate": 0.1, "minStayTicks": 100}],
			 "removedStateFallback": "grassland"}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
		assertDoesNotThrow(() -> EcoConfig.validate(spec));
	}

	@Test
	void validAnimalsPasses() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 200,
			   "grazing": {"entities": {"minecraft:sheep": 0.08}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertTrue(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidAnimalsConfigFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 0,
			   "grazing": {"entities": {"minecraft:sheep": -0.1}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void negativeDungRateFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 200,
			   "grazing": {"entities": {"minecraft:sheep": 0.08}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}, "dungRate": -1.0},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void negativeMossDecayFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "moss": {
			   "blocks": ["minecraft:moss_carpet"],
			   "growthRate": 0.02, "maxCoverage": 0.6,
			   "minHumidityEnergy": 5.0, "minLight": 7,
			   "decayRate": -0.1, "decayMinStress": 0.7
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void floodRadiusZeroFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "reachability": { "enabled": true, "floodRadius": 0 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidAmbientDecayFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "decay": { "enabled": true, "minMoistureStress": 0.6, "rate": 0.02, "maxRemovals": 5,
			            "ambientChance": 0.03, "ambientPerPlant": 1.5 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidEntityIdFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "animals": {
			   "sampleIntervalTicks": 200,
			   "grazing": {"entities": {"not-a-valid-id": 0.08}},
			   "fertilizing": {"entities": {"minecraft:cow": 0.1}},
			   "pollination": {"entities": {"minecraft:bee": 0.1}}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidCactusFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "cactus": { "enabled": true, "maxPerChunk": 24, "growthChance": 1.5,
			             "flowerChance": 0.01, "maxFlowersPerChunk": 6, "maxHeight": 3 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void negativeCategoryScaleFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "archetypes": [{"id": "test", "biomes": ["minecraft:plains"],
			   "allowedStates": ["grassland"], "naturalDefault": "grassland",
			   "scale": {"growth": 1.0, "flower": -0.1}}]}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidClimateFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "climate": {"heatBonus": -0.1}}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void validEnclosedSpacePasses() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "enclosedSpace": {
			   "enabled": true, "minLight": 7, "maxPerChunk": 16, "humidityBonus": 0.2,
			   "patterns": [{"id": "dark_wet", "maxLight": 7, "minHumidity": 0.5,
			                 "floor": ["minecraft:red_mushroom"]}],
			   "mossEvolution": {"erosionHumidity": 0.5, "erosionRate": 0.02}
			 }}
			""");
		assertTrue(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void invalidEnclosedSpaceFails() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland",
			 "enclosedSpace": {
			   "enabled": true, "minLight": 16, "maxPerChunk": -1, "humidityBonus": 1.5,
			   "patterns": [{"id": "bad", "maxLight": 20, "minHumidity": 1.5}],
			   "mossEvolution": {"erosionRate": 1.5}
			 }}
			""");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void rejectsBadEcologyValues() {
		EcoSpec spec = EcoSpec.fromJson("{\"states\":[{\"id\":\"grassland\",\"display\":\"草原\"}],\"removedStateFallback\":\"grassland\",\"ecology\":{\"density\":{\"carryingCapacity\":-1}}}");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void acceptsValidEcologyWithNullDefaults() {
		EcoSpec spec = EcoSpec.fromJson("{\"states\":[{\"id\":\"grassland\",\"display\":\"草原\"}],\"removedStateFallback\":\"grassland\",\"ecology\":{}}");
		assertTrue(EcoConfig.validate(spec).isEmpty());
		assertNotNull(spec.ecology.density);
		assertNotNull(spec.ecology.pasture);
	}

	@Test
	void missingEnclosedSpaceMaterializesDefaults() {
		EcoSpec spec = EcoSpec.fromJson("""
			{"schemaVersion": 1,
			 "states": [{"id": "grassland", "display": "草原"}],
			 "removedStateFallback": "grassland"}
			""");
		assertTrue(EcoConfig.validate(spec).isEmpty());
		assertNotNull(spec.enclosedSpace);
		assertEquals(7, spec.enclosedSpace.minLight);
		assertTrue(spec.enclosedSpace.mossEvolution.enabled);
	}

	@Test
	void acceptsValidBehaviorWithNullDefaults() {
		EcoSpec spec = EcoSpec.fromJson("{\"states\":[{\"id\":\"grassland\",\"display\":\"草原\"}],\"removedStateFallback\":\"grassland\",\"behavior\":{}}");
		assertTrue(EcoConfig.validate(spec).isEmpty());
		assertNotNull(spec.behavior.forage);
		assertNotNull(spec.behavior.genetics);
	}

	@Test
	void explicitNullBehaviorSubspecDoesNotThrow() {
		EcoSpec spec = EcoSpec.fromJson("{\"states\":[{\"id\":\"grassland\",\"display\":\"草原\"}],\"removedStateFallback\":\"grassland\",\"behavior\":{\"forage\":null,\"foragers\":null}}");
		assertTrue(EcoConfig.validate(spec).isEmpty());
		assertNotNull(spec.behavior.forage);
	}

	@Test
	void rejectsBadBehaviorValues() {
		EcoSpec spec = EcoSpec.fromJson("{\"states\":[{\"id\":\"grassland\",\"display\":\"草原\"}],\"removedStateFallback\":\"grassland\",\"behavior\":{\"autoBreed\":{\"maxHerdDensity\":2.0}}}");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}

	@Test
	void rejectsBadQueryItem() {
		EcoSpec spec = EcoSpec.fromJson("{\"states\":[{\"id\":\"grassland\",\"display\":\"草原\"}],\"removedStateFallback\":\"grassland\",\"behavior\":{\"queryItem\":\"not-a-valid-id\"}}");
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
}