package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReachabilityTest {
	// 网格：0=可通行开放，1=墙，2=天空(可通行+露天)
	private static boolean inBounds(int[][] grid, int x, int z) {
		return x >= 0 && x < grid.length && z >= 0 && z < grid[0].length;
	}

	@Test
	void reachesSkyInOpenArea() {
		int[][] grid = { {0,0,0}, {0,2,0}, {0,0,0} };
		assertTrue(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			1, 1, 5));
	}

	@Test
	void sealedBoxIsUnreachable() {
		int[][] grid = { {1,1,1}, {1,0,1}, {1,1,1} };
		assertFalse(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			1, 1, 5));
	}

	@Test
	void radiusLimitsFlood() {
		int[][] grid = { {0,0,0,0}, {0,0,0,0}, {0,0,0,0}, {0,0,0,2} };
		assertFalse(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			0, 0, 2));
		assertTrue(Reachability.floodReachesSky(
			(x, z) -> inBounds(grid, x, z) && grid[x][z] != 1,
			(x, z) -> inBounds(grid, x, z) && grid[x][z] == 2,
			0, 0, 3));
	}

	@Test
	void enclosedBrightRequiresEnclosedAndLit() {
		assertTrue(Reachability.isEnclosedBright(false, 10, 7));
		assertFalse(Reachability.isEnclosedBright(false, 3, 7));
		assertFalse(Reachability.isEnclosedBright(true, 10, 7));
		assertFalse(Reachability.isEnclosedBright(true, 3, 7));
	}
}
