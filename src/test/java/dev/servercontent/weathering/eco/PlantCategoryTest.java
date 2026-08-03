package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlantCategoryTest {
	@Test
	void caveBlocksMapToCaveCategory() {
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:red_mushroom"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:brown_mushroom"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:cave_vines"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:cave_vines_plant"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:glow_lichen"));
		assertEquals("cave", EcosystemEngine.plantCategoryId("minecraft:moss_block"));
	}

	@Test
	void unknownBlockIsNotCave() {
		assertNull(EcosystemEngine.plantCategoryId("minecraft:stone"));
		assertNull(EcosystemEngine.plantCategoryId("minecraft:oak_log"));
	}

	@Test
	void caveCategoryIsNotSurface() {
		// cave 类别属地下生态，不算表面植被：不过本土过滤、不参与自然腐化
		// （修复林下蘑菇回归：red_mushroom/brown_mushroom 映射 cave 后不再被 nativePlants 滤掉/被腐化）。
		assertFalse(EcosystemEngine.isSurfaceCategory("cave"));
		assertTrue(EcosystemEngine.isSurfaceCategory("flower"));
		assertTrue(EcosystemEngine.isSurfaceCategory("grass"));
		assertTrue(EcosystemEngine.isSurfaceCategory("moss"));
		assertFalse(EcosystemEngine.isSurfaceCategory(null));
	}
}
