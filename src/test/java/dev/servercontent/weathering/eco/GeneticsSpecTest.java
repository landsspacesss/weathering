package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GeneticsSpecTest {
	@Test
	void newGeneDefaultsPresent() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec); // 归一化 behavior.genetics 为默认实例
		assertEquals(0.8, spec.behavior.genetics.speedMin, 1e-9);
		assertEquals(1.3, spec.behavior.genetics.speedMax, 1e-9);
		assertEquals(0.5, spec.behavior.genetics.jumpMin, 1e-9);
		assertEquals(1.5, spec.behavior.genetics.jumpMax, 1e-9);
		assertEquals(1.0, spec.behavior.genetics.growthMin, 1e-9);
		assertEquals(2.0, spec.behavior.genetics.growthMax, 1e-9);
		assertEquals(0.8, spec.behavior.genetics.appetiteMin, 1e-9);
		assertEquals(1.0, spec.behavior.genetics.appetiteMax, 1e-9);
		assertEquals(8, spec.behavior.genetics.sensesRadiusMax);
		assertEquals(0.8, spec.behavior.genetics.sizeScaleMin, 1e-9);
		assertEquals(1.2, spec.behavior.genetics.sizeScaleMax, 1e-9);
		assertEquals(true, spec.behavior.genetics.colorEnabled);
		assertEquals(0.0, spec.behavior.genetics.legendChance, 1e-9);
	}

	@Test
	void jsonOverridesNewGenes() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"genetics\":{\"speedMax\":1.7,\"sensesRadiusMax\":16}}}");
		EcoConfig.validate(spec); // 未覆盖项保默认
		assertEquals(1.7, spec.behavior.genetics.speedMax, 1e-9);
		assertEquals(16, spec.behavior.genetics.sensesRadiusMax);
		assertEquals(0.8, spec.behavior.genetics.speedMin, 1e-9); // 未覆盖的保默认
	}

	@Test
	void jsonOverridesSizeScale() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"genetics\":{\"sizeScaleMax\":1.5}}}");
		EcoConfig.validate(spec); // 覆盖 sizeScaleMax，sizeScaleMin 保默认
		assertEquals(1.5, spec.behavior.genetics.sizeScaleMax, 1e-9);
		assertEquals(0.8, spec.behavior.genetics.sizeScaleMin, 1e-9);
	}

	@Test
	void invalidSizeScaleRangeFailsValidation() {
		EcoSpec spec = EcoSpec.fromJson("{\"behavior\":{\"genetics\":{\"sizeScaleMin\":1.5,\"sizeScaleMax\":0.8}}}");
		// 与 EcoConfigTest 一致：非法区间必须报错（非空错误列表）
		assertFalse(EcoConfig.validate(spec).isEmpty());
	}
}
