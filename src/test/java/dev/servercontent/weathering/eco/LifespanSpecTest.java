package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LifespanSpecTest {
	@Test
	void defaultsPresent() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec);
		assertEquals(true, spec.behavior.lifespan.enabled);
		assertEquals(60000L, spec.behavior.lifespan.baseTicks);
		assertEquals(0.5, spec.behavior.lifespan.longevityMin, 1e-9);
		assertEquals(1.5, spec.behavior.lifespan.longevityMax, 1e-9);
		assertEquals(true, spec.behavior.lifespan.tamedExempt);
		assertEquals(0.8, spec.behavior.lifespan.oldFraction, 1e-9);
		assertEquals(0.2, spec.behavior.lifespan.oldHpDrainPerSecond, 1e-9);
	}

	@Test
	void jsonOverrides() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"lifespan\":{\"baseTicks\":120000,\"longevityMax\":2.0}}}");
		EcoConfig.validate(spec);
		assertEquals(120000L, spec.behavior.lifespan.baseTicks);
		assertEquals(2.0, spec.behavior.lifespan.longevityMax, 1e-9);
		assertEquals(0.5, spec.behavior.lifespan.longevityMin, 1e-9); // 未覆盖保默认
	}
}
