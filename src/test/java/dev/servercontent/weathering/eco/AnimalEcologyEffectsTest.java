package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.eco.AnimalEcologyEffects.PeriodKind;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AnimalEcologyEffectsTest {
	@Test
	void trophicGrazingSuppressesWhenPredatorPresent() {
		assertEquals(0.5, AnimalEcologyEffects.trophicGrazing(0.5, 0.0, 0.6), 1e-9);
		assertEquals(0.2, AnimalEcologyEffects.trophicGrazing(0.5, 1.0, 0.6), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.trophicGrazing(0.5, 1.0, 1.0), 1e-9);
	}

	@Test
	void pastureMultiplierIsClamped() {
		assertEquals(1.0, AnimalEcologyEffects.pastureMultiplier(1.0), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.pastureMultiplier(0.0), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.pastureMultiplier(1.5), 1e-9);
	}

	@Test
	void tramplingSuppressionReducesAndFloorsAtZero() {
		assertEquals(80.0, AnimalEcologyEffects.tramplingSuppression(100.0, 0.2, 1.0), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.tramplingSuppression(100.0, 1.0, 1.0), 1e-9);
	}

	@Test
	void fertilityWithRootingClamps() {
		assertEquals(0.6, AnimalEcologyEffects.fertilityWithRooting(0.5, 0.2, 0.5), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.fertilityWithRooting(0.9, 0.5, 0.5), 1e-9);
	}

	@Test
	void stepPastureConsumesAndRecovers() {
		// no grazing → recovers
		assertEquals(0.5 + 0.01 * 10.0, AnimalEcologyEffects.stepPasture(0.5, 0, 0, 0, 0.5, 0.3, 0, 0.02, 0.01, 10.0), 1e-9);
		// heavy grazing → depletes
		assertEquals(0.0, AnimalEcologyEffects.stepPasture(0.5, 1.0, 1.0, 1.0, 0.5, 0.3, 1.0, 0.02, 0.01, 10.0), 1e-9);
		// clamps at max
		assertEquals(1.0, AnimalEcologyEffects.stepPasture(0.99, 0, 0, 0, 0.5, 0.3, 0, 0.02, 0.01, 10.0), 1e-9);
	}

	@Test
	void circadianFactorDayNightCrepuscular() {
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(6000, PeriodKind.DIURNAL), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.circadianFactor(18000, PeriodKind.DIURNAL), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(18000, PeriodKind.NOCTURNAL), 1e-9);
		assertEquals(0.0, AnimalEcologyEffects.circadianFactor(6000, PeriodKind.NOCTURNAL), 1e-9);
		assertEquals(1.0, AnimalEcologyEffects.circadianFactor(6000, PeriodKind.ALWAYS), 1e-9);
		assertEquals(0.5, AnimalEcologyEffects.circadianFactor(300, PeriodKind.CREPUSCULAR), 1e-9);
	}
}
