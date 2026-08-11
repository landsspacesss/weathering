package dev.servercontent.weathering.animal.goal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForageGoalScanTest {
	@Test
	void wrapOffsetStaysInRange() {
		int radius = 8;
		for (int v = -30; v <= 30; v++) {
			int o = ForageGoal.wrapOffset(v, radius);
			assertTrue(o >= -radius && o <= radius, "wrapOffset(" + v + ")=" + o + " 超出 [" + -radius + "," + radius + "]");
		}
	}

	@Test
	void wrapOffsetWrapsContiguously() {
		int radius = 2; // span = 5 → [-2,-1,0,1,2]
		assertEquals(-2, ForageGoal.wrapOffset(-2, 2));
		assertEquals(-1, ForageGoal.wrapOffset(-1, 2));
		assertEquals(0, ForageGoal.wrapOffset(0, 2));
		assertEquals(1, ForageGoal.wrapOffset(1, 2));
		assertEquals(2, ForageGoal.wrapOffset(2, 2));
		assertEquals(-2, ForageGoal.wrapOffset(3, 2)); // 环绕回起点
		assertEquals(2, ForageGoal.wrapOffset(-3, 2)); // 负向环绕
	}
}
