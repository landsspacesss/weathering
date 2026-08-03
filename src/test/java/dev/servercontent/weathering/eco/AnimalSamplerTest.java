package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AnimalSamplerTest {
	private static EcoSpec.AnimalsSpec animals() {
		EcoSpec.AnimalsSpec spec = new EcoSpec.AnimalsSpec();
		spec.grazing = new EcoSpec.GrazingSpec();
		spec.fertilizing = new EcoSpec.FertilizingSpec();
		spec.pollination = new EcoSpec.PollinationSpec();
		return spec;
	}

	@Test
	void grazingAccumulatesUpToMax() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.grazing.entities.put("minecraft:sheep", 0.08);
		spec.grazing.maxStress = 0.2;
		EcoCell cell = new EcoCell();
		assertTrue(AnimalSampler.applyToCell(cell, Map.of("minecraft:sheep", 10), spec));
		assertEquals(0.2, cell.grazingStress, 1e-9);
	}

	@Test
	void cowPressureLerpsTowardTarget() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.fertilizing.entities.put("minecraft:cow", 0.1);
		spec.fertilizing.maxFertilityBonus = 0.5;
		EcoCell cell = new EcoCell();
		AnimalSampler.applyToCell(cell, Map.of("minecraft:cow", 3), spec);
		assertEquals(0.09, cell.cowPressure, 1e-9);
		AnimalSampler.applyToCell(cell, Map.of("minecraft:cow", 3), spec);
		assertEquals(0.09 + (0.3 - 0.09) * 0.3, cell.cowPressure, 1e-9);
	}

	@Test
	void pollinationAccumulatesAndCaps() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.pollination.entities.put("minecraft:bee", 0.1);
		spec.pollination.maxPollination = 0.25;
		EcoCell cell = new EcoCell();
		AnimalSampler.applyToCell(cell, Map.of("minecraft:bee", 10), spec);
		assertEquals(0.25, cell.pollination, 1e-9);
	}

	@Test
	void noAnimalsNoChange() {
		EcoSpec.AnimalsSpec spec = animals();
		EcoCell cell = new EcoCell();
		assertFalse(AnimalSampler.applyToCell(cell, Map.of(), spec));
	}

	@Test
	void cowPressurePullsDownWhenCowsLeave() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.fertilizing.entities.put("minecraft:cow", 0.1);
		spec.fertilizing.maxFertilityBonus = 0.5;
		EcoCell cell = new EcoCell();
		cell.cowPressure = 0.3;
		assertTrue(AnimalSampler.applyToCell(cell, Map.of(), spec));
		assertEquals(0.3 + (0.0 - 0.3) * 0.3, cell.cowPressure, 1e-9);
	}

	@Test
	void steadyStateReturnsFalse() {
		EcoSpec.AnimalsSpec spec = animals();
		spec.grazing.entities.put("minecraft:sheep", 0.08);
		spec.grazing.maxStress = 0.2;
		spec.pollination.entities.put("minecraft:bee", 0.1);
		spec.pollination.maxPollination = 0.25;
		Map<String, Integer> counts = Map.of("minecraft:sheep", 3, "minecraft:bee", 5);
		EcoCell cell = new EcoCell();
		assertTrue(AnimalSampler.applyToCell(cell, counts, spec));
		assertFalse(AnimalSampler.applyToCell(cell, counts, spec));
	}
}
