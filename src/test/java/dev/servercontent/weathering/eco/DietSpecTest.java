package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DietSpecTest {
	@Test
	void defaultDietForSheep() {
		EcoSpec spec = EcoSpec.fromJson("{}");
		EcoConfig.validate(spec);
		List<String> sheep = spec.behavior.diet.foods.get("minecraft:sheep");
		assertNotNull(sheep);
		assertTrue(sheep.contains("weathering:grass"));
	}

	@Test
	void jsonOverridesDiet() {
		EcoSpec spec = EcoSpec.fromJson(
			"{\"behavior\":{\"diet\":{\"foods\":{\"minecraft:fox\":[\"weathering:berry\"]}}}}");
		EcoConfig.validate(spec);
		assertNotNull(spec.behavior.diet.foods.get("minecraft:fox"));
		assertTrue(spec.behavior.diet.foods.get("minecraft:fox").contains("weathering:berry"));
		assertFalse(spec.behavior.diet.foods.containsKey("minecraft:sheep")); // 覆盖后默认无
	}
}
