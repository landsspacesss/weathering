package dev.servercontent.weathering.animal;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FavorModelTest {
	private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void addFavorAccumulatesAndClamps() {
		Map<UUID, Double> favor = new HashMap<>();
		favor = FavorModel.addFavor(favor, P1, 0.05);
		favor = FavorModel.addFavor(favor, P1, 0.05);
		assertEquals(0.1, favor.get(P1), 1e-9);
		favor = FavorModel.addFavor(favor, P1, 0.99);
		assertEquals(1.0, favor.get(P1), 1e-9);
	}

	@Test
	void favorIsPerPlayer() {
		Map<UUID, Double> favor = new HashMap<>();
		favor = FavorModel.addFavor(favor, P1, 0.3);
		assertEquals(0.0, FavorModel.getFavor(favor, P2), 1e-9);
		assertEquals(0.3, FavorModel.getFavor(favor, P1), 1e-9);
	}

	@Test
	void maxFavorAcrossPlayers() {
		Map<UUID, Double> favor = new HashMap<>();
		favor.put(P1, 0.2);
		favor.put(P2, 0.7);
		assertEquals(0.7, FavorModel.maxFavor(favor), 1e-9);
	}
}
