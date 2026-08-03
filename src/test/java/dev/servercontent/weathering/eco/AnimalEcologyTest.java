package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimalEcologyTest {
	private static EcoSpec.EcologySpec ecology() {
		EcoSpec spec = EcoSpec.fromJson("{\"ecology\":{"
			+ "\"predators\":{\"predators\":{\"minecraft:wolf\":0.5},\"prey\":{\"minecraft:sheep\":1.0},\"maxPressure\":1.0},"
			+ "\"density\":{\"herbivores\":{\"minecraft:sheep\":1.0,\"minecraft:cow\":1.0},\"carryingCapacity\":2.0,\"maxDensity\":1.0},"
			+ "\"niche\":{\"trampling\":{\"minecraft:cow\":0.5},\"rooting\":{\"minecraft:pig\":1.0},\"maxTrampling\":1.0,\"maxRooting\":1.0},"
			+ "\"circadian\":{\"enabled\":false}}}");
		return spec.ecology;
	}

	@Test
	void predatorPressureNeedsBothPredatorAndPrey() {
		Map<String, Integer> counts = new HashMap<>();
		counts.put("minecraft:wolf", 1);
		EcoCell cell = new EcoCell();
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		assertEquals(0.0, cell.predatorPressure, 1e-9);

		counts.put("minecraft:sheep", 2);
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		assertTrue(cell.predatorPressure > 0.0);
	}

	@Test
	void herdDensityClampsOverCapacity() {
		Map<String, Integer> counts = new HashMap<>();
		counts.put("minecraft:sheep", 5);
		counts.put("minecraft:cow", 3);
		EcoCell cell = new EcoCell();
		// lerp 收敛：目标 (8-2)/2 = 3 → clamp 到 maxDensity 1.0；多次采样后逼近 1.0。
		// applyToCell 的 1e-9 变更阈值使每步增量 (target-current)*0.3 降到 1e-9 以下时停止，
		// 稳态残差 ≈ 3.3e-9，故断言容差用 1e-6。
		for (int i = 0; i < 60; i++) {
			AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		}
		// (8-2)/2 = 3 → clamp to maxDensity 1.0
		assertEquals(1.0, cell.herdDensity, 1e-6);
	}

	@Test
	void nicheLerpsTowardTargets() {
		Map<String, Integer> counts = new HashMap<>();
		counts.put("minecraft:cow", 1);
		counts.put("minecraft:pig", 1);
		EcoCell cell = new EcoCell();
		AnimalEcology.applyToCell(cell, counts, ecology(), 6000);
		assertTrue(cell.trampling > 0.0);
		assertTrue(cell.rooting > 0.0);
	}
}
