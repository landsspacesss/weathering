package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EnclosedSpaceTest {
	private static EcoSpec.EnclosedSpaceSpec specWithPatterns() {
		EcoSpec.EnclosedSpaceSpec es = new EcoSpec.EnclosedSpaceSpec();
		es.minLight = 7;
		var brightDry = new EcoSpec.EnclosedSpaceSpec.PatternSpec();
		brightDry.id = "bright_dry";
		brightDry.minLight = 7;
		brightDry.maxHumidity = 0.5;
		brightDry.floor = List.of("grass", "flower", "fern");
		var brightWet = new EcoSpec.EnclosedSpaceSpec.PatternSpec();
		brightWet.id = "bright_wet";
		brightWet.minLight = 7;
		brightWet.minHumidity = 0.5;
		brightWet.floor = List.of("flower");
		var darkWet = new EcoSpec.EnclosedSpaceSpec.PatternSpec();
		darkWet.id = "dark_wet";
		darkWet.maxLight = 7;
		darkWet.minHumidity = 0.5;
		darkWet.floor = List.of("minecraft:red_mushroom", "minecraft:moss_block");
		darkWet.ceiling = List.of("minecraft:cave_vines");
		darkWet.wall = List.of("minecraft:glow_lichen");
		es.patterns = List.of(brightDry, brightWet, darkWet);
		return es;
	}

	@Test
	void selectorsMapToDefaultBlockIds() {
		assertEquals("minecraft:short_grass", EnclosedSpace.selectorBlock("grass"));
		assertEquals("minecraft:poppy", EnclosedSpace.selectorBlock("flower"));
		assertEquals("minecraft:fern", EnclosedSpace.selectorBlock("fern"));
		assertEquals("minecraft:vine", EnclosedSpace.selectorBlock("vine"));
		assertEquals("minecraft:cactus", EnclosedSpace.selectorBlock("cactus"));
		assertEquals("minecraft:moss_carpet", EnclosedSpace.selectorBlock("moss"));
	}

	@Test
	void concreteIdsAndUnknownSelectorsReturnNull() {
		assertNull(EnclosedSpace.selectorBlock("minecraft:red_mushroom"));
		assertNull(EnclosedSpace.selectorBlock("not-a-selector"));
	}

	@Test
	void enclosedHumidityAddsBonusAndClamps() {
		assertEquals(0.7, EnclosedSpace.enclosedHumidity(0.5, 0.2), 1e-9);
		assertEquals(1.0, EnclosedSpace.enclosedHumidity(0.9, 0.2), 1e-9);
		assertEquals(0.0, EnclosedSpace.enclosedHumidity(0.1, -0.2), 1e-9);
	}

	@Test
	void matchPatternBrightDry() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		EcoSpec.EnclosedSpaceSpec.PatternSpec p = EnclosedSpace.matchPattern(es, 10, 0.3);
		assertNotNull(p);
		assertEquals("bright_dry", p.id);
	}

	@Test
	void matchPatternBrightWet() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		EcoSpec.EnclosedSpaceSpec.PatternSpec p = EnclosedSpace.matchPattern(es, 10, 0.6);
		assertNotNull(p);
		assertEquals("bright_wet", p.id);
	}

	@Test
	void matchPatternDarkWet() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		EcoSpec.EnclosedSpaceSpec.PatternSpec p = EnclosedSpace.matchPattern(es, 3, 0.6);
		assertNotNull(p);
		assertEquals("dark_wet", p.id);
	}

	@Test
	void matchPatternDarkDryReturnsNull() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		assertNull(EnclosedSpace.matchPattern(es, 3, 0.3));
	}

	@Test
	void matchPatternLightBoundaryIsExclusiveMax() {
		EcoSpec.EnclosedSpaceSpec es = specWithPatterns();
		// light 7 = 亮（minLight 含）；dark_wet 的 maxLight 7 不含 → light 7 不进 dark_wet
		assertEquals("bright_dry", EnclosedSpace.matchPattern(es, 7, 0.3).id);
		assertEquals("bright_wet", EnclosedSpace.matchPattern(es, 7, 0.6).id);
		assertEquals("dark_wet", EnclosedSpace.matchPattern(es, 6, 0.6).id);
	}

	@Test
	void mossErodableIds() {
		assertTrue(EnclosedSpace.isMossErodableId("minecraft:stone"));
		assertTrue(EnclosedSpace.isMossErodableId("minecraft:cobblestone"));
		assertTrue(EnclosedSpace.isMossErodableId("minecraft:deepslate"));
		assertFalse(EnclosedSpace.isMossErodableId("minecraft:dirt"));
		assertFalse(EnclosedSpace.isMossErodableId("minecraft:oak_log"));
	}

	@Test
	void erosionChanceAppliesProtection() {
		assertEquals(0.02, EnclosedSpace.erosionChance(0.02, 0.0), 1e-9);
		assertEquals(0.01, EnclosedSpace.erosionChance(0.02, 0.5), 1e-9);
		assertEquals(0.0, EnclosedSpace.erosionChance(0.02, 1.0), 1e-9);
		assertEquals(0.0, EnclosedSpace.erosionChance(0.02, 1.5), 1e-9);
	}

	@Test
	void degradeChanceAppliesProtection() {
		assertEquals(1.0, EnclosedSpace.degradeChance(0.0), 1e-9);
		assertEquals(0.5, EnclosedSpace.degradeChance(0.5), 1e-9);
		assertEquals(0.0, EnclosedSpace.degradeChance(1.0), 1e-9);
	}
}
