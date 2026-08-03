package dev.servercontent.weathering.animal;

import dev.servercontent.weathering.EcoChunkStorage;
import dev.servercontent.weathering.eco.EcoCell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** 行为层 → 信号层桥：真实吃草扣区块 pastureHealth。 */
public final class AnimalEcologyHooks {
	private AnimalEcologyHooks() {
	}

	/** 每吃一棵草扣除少量牧场丰度（≈1 秒自然恢复量）。 */
	public static void onForageEat(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkAt(pos);
		EcoCell cell = EcoChunkStorage.get(chunk);
		double before = cell.pastureHealth;
		cell.pastureHealth = Math.max(0.0, before - 0.01);
		if (cell.pastureHealth != before) {
			EcoChunkStorage.put(chunk, cell);
		}
	}
}
