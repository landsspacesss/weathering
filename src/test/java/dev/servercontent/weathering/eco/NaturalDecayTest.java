package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NaturalDecayTest {
	private static EcoSpec specWithAnimals() {
		EcoSpec spec = new EcoSpec();
		spec.decay = new EcoSpec.DecaySpec();
		spec.decay.enabled = true;
		spec.decay.minMoistureStress = 0.6;
		spec.decay.rate = 0.02;
		spec.decay.maxRemovals = 5;
		spec.animals = new EcoSpec.AnimalsSpec();
		spec.animals.grazing = new EcoSpec.GrazingSpec();
		spec.animals.grazing.minStressToDecay = 0.3;
		spec.animals.grazing.eatRate = 0.1;
		spec.animals.grazing.maxRemovals = 3;
		return spec;
	}

	@Test
	void overgrazedTriggersEvenWhenDensityTargetZero() {
		EcoCell cell = new EcoCell();
		cell.grazingStress = 0.5;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 0);
		assertTrue(mode.active());
		assertEquals(0.1, mode.chance(), 1e-9);
		assertEquals(3, mode.maxRemovals());
	}

	@Test
	void overcrowdedTakesPriorityOverGrazed() {
		EcoCell cell = new EcoCell();
		cell.grazingStress = 0.5;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 10, 5);
		assertTrue(mode.active());
		assertEquals(0.2, mode.chance(), 1e-9);
		assertEquals(5, mode.maxRemovals());
	}

	@Test
	void droughtTriggersSingleRemoval() {
		EcoCell cell = new EcoCell();
		cell.moistureStress = 0.7;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 10);
		assertTrue(mode.active());
		assertEquals(0.02, mode.chance(), 1e-9);
		assertEquals(1, mode.maxRemovals());
	}

	@Test
	void noTriggerInactive() {
		EcoCell cell = new EcoCell();
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 10);
		assertFalse(mode.active());
	}

	@Test
	void ambientPerPlantChanceAppliesProtection() {
		EcoSpec.DecaySpec decay = new EcoSpec.DecaySpec();
		decay.ambientPerPlant = 0.05;
		EcoCell cell = new EcoCell();
		assertEquals(0.05, NaturalDecay.ambientPerPlantChance(decay, cell), 1e-9);
		cell.protectionHeat = 0.8;
		assertEquals(0.01, NaturalDecay.ambientPerPlantChance(decay, cell), 1e-9);
		assertEquals(0.0, NaturalDecay.ambientPerPlantChance(null, cell), 1e-9);
	}

	@Test
	void protectionHeatSuppressesGrazingChance() {
		EcoCell cell = new EcoCell();
		cell.grazingStress = 0.5;
		cell.protectionHeat = 0.8;
		NaturalDecay.DecayMode mode = NaturalDecay.evaluate(cell, specWithAnimals(), 0, 0);
		assertEquals(0.02, mode.chance(), 1e-9);
	}
}
