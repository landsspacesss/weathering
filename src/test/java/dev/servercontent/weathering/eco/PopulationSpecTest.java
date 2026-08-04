package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationSpecTest {
	@Test
	void defaultsPresent() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec);
		EcoSpec.PopulationSpec p = spec.behavior.population;
		assertEquals(true, p.enabled);
		assertEquals(200, p.intervalTicks);
		assertEquals(true, p.wolfSpawnEnabled);
		assertTrue(p.wolfBiomes.contains("minecraft:plains"));
		assertEquals(2, p.wolfTargetPerArea);
		assertEquals(2, p.wolfRadiusChunks);
		assertEquals(0.05, p.wolfChancePerSample, 1e-9);
		assertEquals(0.9, p.herbivoreDensityThreshold, 1e-9);
		assertEquals(2, p.herbivoreMaxPerPass);
		assertEquals(4, p.predatorMaxPerArea);
		assertEquals(1, p.predatorMaxPerPass);
	}

	@Test
	void jsonOverrides() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"population\":{\"wolfTargetPerArea\":5,\"herbivoreDensityThreshold\":0.7}}}");
		EcoConfig.validate(spec);
		assertEquals(5, spec.behavior.population.wolfTargetPerArea);
		assertEquals(0.7, spec.behavior.population.herbivoreDensityThreshold, 1e-9);
		assertEquals(2, spec.behavior.population.wolfRadiusChunks); // 未覆盖保默认
	}
}
