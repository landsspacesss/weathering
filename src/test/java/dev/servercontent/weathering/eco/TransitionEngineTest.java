package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class TransitionEngineTest {
	private static EcoSpec spec() {
		EcoSpec spec = new EcoSpec();
		EcoSpec.EcoState grassland = new EcoSpec.EcoState();
		grassland.id = "grassland";
		EcoSpec.EcoState meadow = new EcoSpec.EcoState();
		meadow.id = "meadow";
		spec.states.add(grassland);
		spec.states.add(meadow);

		EcoSpec.TransitionRule toMeadow = new EcoSpec.TransitionRule();
		toMeadow.from = "grassland";
		toMeadow.to = "meadow";
		toMeadow.priority = 10;
		toMeadow.requires.minSunEnergy = 8.0;
		toMeadow.requires.minHumidityEnergy = 8.0;
		toMeadow.rate = 1.0;
		toMeadow.minStayTicks = 48_000L;
		toMeadow.archetypes.add("plains");
		spec.transitions.add(toMeadow);

		EcoSpec.TransitionRule toGrassland = new EcoSpec.TransitionRule();
		toGrassland.from = "meadow";
		toGrassland.to = "grassland";
		toGrassland.priority = 10;
		toGrassland.requires.minMoistureStress = 0.6;
		toGrassland.rate = 1.0;
		toGrassland.minStayTicks = 48_000L;
		toGrassland.archetypes.add("plains");
		spec.transitions.add(toGrassland);
		return spec;
	}

	@Test
	void meadowRequiresAccumulatedEnergy() {
		String result = TransitionEngine.evaluate(spec(), "grassland", "plains",
			8.0, 8.0, 0.0, 50_000L, new Random(1));
		assertEquals("meadow", result);
	}

	@Test
	void insufficientEnergyDoesNotTransition() {
		String result = TransitionEngine.evaluate(spec(), "grassland", "plains",
			3.0, 3.0, 0.0, 50_000L, new Random(1));
		assertNull(result);
	}

	@Test
	void minStayTicksGateHolds() {
		String result = TransitionEngine.evaluate(spec(), "grassland", "plains",
			8.0, 8.0, 0.0, 1_000L, new Random(1));
		assertNull(result);
	}

	@Test
	void droughtPushesMeadowBackToGrassland() {
		String result = TransitionEngine.evaluate(spec(), "meadow", "plains",
			8.0, 8.0, 0.8, 50_000L, new Random(1));
		assertEquals("grassland", result);
	}

	@Test
	void deterministicGivenSameSeed() {
		Random a = new Random(42);
		Random b = new Random(42);
		String ra = TransitionEngine.evaluate(spec(), "grassland", "plains", 9, 9, 0, 60_000L, a);
		String rb = TransitionEngine.evaluate(spec(), "grassland", "plains", 9, 9, 0, 60_000L, b);
		assertEquals(ra, rb);
	}

	@Test
	void unknownArchetypeDoesNotTransition() {
		String result = TransitionEngine.evaluate(spec(), "grassland", "desert",
			9.0, 9.0, 0.0, 60_000L, new Random(1));
		assertNull(result);
	}

	@Test
	void higherPriorityWinsOverLower() {
		EcoSpec spec = new EcoSpec();
		EcoSpec.EcoState grassland = new EcoSpec.EcoState();
		grassland.id = "grassland";
		EcoSpec.EcoState meadow = new EcoSpec.EcoState();
		meadow.id = "meadow";
		EcoSpec.EcoState understory = new EcoSpec.EcoState();
		understory.id = "understory";
		spec.states.add(grassland);
		spec.states.add(meadow);
		spec.states.add(understory);

		EcoSpec.TransitionRule low = new EcoSpec.TransitionRule();
		low.from = "grassland"; low.to = "meadow"; low.priority = 5;
		low.rate = 1.0; low.minStayTicks = 0L; low.archetypes.add("plains");
		spec.transitions.add(low);

		EcoSpec.TransitionRule high = new EcoSpec.TransitionRule();
		high.from = "grassland"; high.to = "understory"; high.priority = 10;
		high.rate = 0.5; high.minStayTicks = 0L; high.archetypes.add("plains");
		spec.transitions.add(high);

		String result = TransitionEngine.evaluate(spec, "grassland", "plains",
			9.0, 9.0, 0.0, 60_000L, new Random(4096));
		assertEquals("understory", result);
	}

	@Test
	void stochasticDecisionIsDeterministicForSameSeed() {
		EcoSpec spec = new EcoSpec();
		EcoSpec.EcoState grassland = new EcoSpec.EcoState();
		grassland.id = "grassland";
		EcoSpec.EcoState meadow = new EcoSpec.EcoState();
		meadow.id = "meadow";
		spec.states.add(grassland);
		spec.states.add(meadow);

		EcoSpec.TransitionRule rule = new EcoSpec.TransitionRule();
		rule.from = "grassland"; rule.to = "meadow"; rule.priority = 10;
		rule.rate = 0.5; rule.minStayTicks = 0L; rule.archetypes.add("plains");
		spec.transitions.add(rule);

		Random a = new Random(7);
		Random b = new Random(7);
		String ra = TransitionEngine.evaluate(spec, "grassland", "plains", 9.0, 9.0, 0.0, 60_000L, a);
		String rb = TransitionEngine.evaluate(spec, "grassland", "plains", 9.0, 9.0, 0.0, 60_000L, b);
		assertEquals(ra, rb);
	}
}
