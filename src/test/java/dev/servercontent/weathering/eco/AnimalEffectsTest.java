package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnimalEffectsTest {
	@Test
	void suppressedDensityReducesAndClampsAtZero() {
		assertEquals(80.0, AnimalEffects.suppressedDensity(100.0, 0.2, 1.0), 1e-9);
		assertEquals(100.0, AnimalEffects.suppressedDensity(100.0, 0.0, 1.0), 1e-9);
		assertEquals(0.0, AnimalEffects.suppressedDensity(100.0, 1.0, 1.0), 1e-9);
		assertEquals(100.0, AnimalEffects.suppressedDensity(100.0, 0.5, 0.0), 1e-9);
	}

	@Test
	void flowerBonusDensityScalesWithPollination() {
		assertEquals(100.0, AnimalEffects.flowerBonusDensity(100.0, 0.0, 1.5), 1e-9);
		assertEquals(150.0, AnimalEffects.flowerBonusDensity(100.0, 1.0, 1.5), 1e-9);
		assertEquals(125.0, AnimalEffects.flowerBonusDensity(100.0, 0.5, 1.5), 1e-9);
	}

	@Test
	void fertilityWithManureClampsToRange() {
		assertEquals(0.8, AnimalEffects.fertilityWithManure(0.6, 0.2), 1e-9);
		assertEquals(1.0, AnimalEffects.fertilityWithManure(0.9, 0.5), 1e-9);
		assertEquals(0.0, AnimalEffects.fertilityWithManure(0.1, -0.2), 1e-9);
	}

	@Test
	void decayStressNeverNegative() {
		assertEquals(0.0, AnimalEffects.decayStress(0.3, 0.1, 4.0), 1e-9);
		assertEquals(0.6, AnimalEffects.decayStress(0.8, 0.1, 2.0), 1e-9);
	}

	@Test
	void dungParticlesPerSampleScalesWithRateAndCows() {
		assertEquals(5, AnimalEffects.dungParticlesPerSample(0.5, 200, 1));
		assertEquals(10, AnimalEffects.dungParticlesPerSample(0.5, 200, 2));
		assertEquals(0, AnimalEffects.dungParticlesPerSample(0.0, 200, 5));
		assertEquals(0, AnimalEffects.dungParticlesPerSample(0.5, 200, 0));
	}
}
