package dev.servercontent.weathering.stealth;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class StealthVegetationTest {

	@Test
	void tagEntryParsedAsTag() {
		assertTrue(StealthVegetation.isTagEntry("#minecraft:flowers"));
		assertFalse(StealthVegetation.isTagEntry("minecraft:tall_grass"));
	}

	@Test
	void idEntryKeepsId() {
		assertEquals("minecraft:tall_grass", StealthVegetation.idOf("minecraft:tall_grass"));
		assertEquals("minecraft:crops", StealthVegetation.idOf("#minecraft:crops"));
	}
}
