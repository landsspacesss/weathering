package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CactusLifecycleTest {
	@Test
	void removalsOverCapIsExcess() {
		assertEquals(0, CactusLifecycle.removalsOverCap(10, 24));
		assertEquals(5, CactusLifecycle.removalsOverCap(29, 24));
		assertEquals(0, CactusLifecycle.removalsOverCap(0, 0));
	}

	@Test
	void shouldGrowUnderCap() {
		assertTrue(CactusLifecycle.shouldGrow(10, 24));
		assertFalse(CactusLifecycle.shouldGrow(24, 24));
		assertFalse(CactusLifecycle.shouldGrow(30, 24));
	}
}
