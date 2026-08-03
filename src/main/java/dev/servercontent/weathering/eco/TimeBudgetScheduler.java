package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.EcoChunkStorage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

public final class TimeBudgetScheduler {
	public static final int MAX_CATCH_UP_QUEUE = 512;
	private static final long CATCH_UP_TRIGGER_TICKS = 5L * 60L * 20L;
	private static final long CATCH_UP_MAX_ELAPSED_TICKS = 3L * 24_000L;
	private static final long ACTIVE_PASS_INTERVAL = 100L;

	private final Set<Long> queued = new HashSet<>();
	private final ArrayDeque<ChunkPos> catchUpQueue = new ArrayDeque<>();
	private boolean paused;

	public void tick(ServerLevel level, EcosystemEngine engine) {
		double msp = level.getServer().getCurrentSmoothedTickTime();
		if (msp >= engine.spec().performance.mspPauseThreshold) {
			paused = true;
			return;
		}
		if (paused) {
			if (msp < engine.spec().performance.mspResumeThreshold) {
				paused = false;
			} else {
				return;
			}
		}
		long deadline = System.nanoTime() + (long) (engine.spec().performance.tickBudgetMicros * 1000.0);
		int maxChunks = engine.spec().performance.maxChunksPerTick;
		EcosystemEngine.Budget budget = new EcosystemEngine.Budget(
			engine.spec().performance.maxBlocksPerTick, new int[1]
		);

		int chunks = 0;
		int radius = Math.max(0, engine.spec().performance.processingRadiusChunks);
		for (var player : level.players()) {
			ChunkPos center = player.chunkPosition();
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (chunks >= maxChunks || budget.spent() || System.nanoTime() > deadline) {
						break;
					}
					ChunkPos pos = new ChunkPos(center.x() + dx, center.z() + dz);
					LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
					if (chunk == null) {
						continue;
					}
					EcoCell cell = EcoChunkStorage.get(chunk);
					if (level.getGameTime() - cell.lastPassTick >= ACTIVE_PASS_INTERVAL) {
						engine.processChunk(level, chunk, cell, budget, level.getGameTime());
						EcoChunkStorage.put(chunk, cell);
						chunks++;
					}
				}
				if (chunks >= maxChunks || budget.spent() || System.nanoTime() > deadline) {
					break;
				}
			}
		}

		drainCatchUp(level, engine, budget, deadline);
	}

	private void drainCatchUp(ServerLevel level, EcosystemEngine engine,
	                          EcosystemEngine.Budget budget, long deadline) {
		while (!catchUpQueue.isEmpty() && !budget.spent() && System.nanoTime() < deadline) {
			ChunkPos pos = catchUpQueue.poll();
			queued.remove(pos.pack());
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue; // 已卸载：取消
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			long dt = level.getGameTime() - cell.lastPassTick;
			if (dt >= CATCH_UP_TRIGGER_TICKS) {
				long step = Math.min(dt, CATCH_UP_MAX_ELAPSED_TICKS);
				long simulated = 0;
				while (simulated < step && !budget.spent() && System.nanoTime() < deadline) {
					double h = engine.longTermHumidity(chunk);
					cell.humidityEnergy += h * 60.0;                       // matches processChunk humidityFactor * 60
					cell.sunEnergy += 30.0;                                // nominal (7.5/15)*60 ≈ 50% sky light
					if (h < 0.30) {
						cell.moistureStress = Math.min(1.0, cell.moistureStress + 0.12);   // DROUGHT_RISE_RATE*60
					} else {
						cell.moistureStress = Math.max(0.0, cell.moistureStress - 0.24);   // DROUGHT_DECAY_RATE*60
					}
					cell.transitionProgress = LogisticGrowth.step(cell.transitionProgress, 1.0, 0.01, 60.0);  // dt/20 = 60
					simulated += 20L * 60L;    // one game minute per step
				}
				cell.lastPassTick = level.getGameTime() - (step - simulated);
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	public void onChunkLoad(ChunkPos pos) {
		if (queued.size() >= MAX_CATCH_UP_QUEUE) {
			return;
		}
		if (queued.add(pos.pack())) {
			catchUpQueue.addLast(pos);
		}
	}

	public void onChunkUnload(ChunkPos pos) {
		if (queued.remove(pos.pack())) {
			catchUpQueue.remove(pos);
		}
	}

	public int queueSize() {
		return catchUpQueue.size();
	}
}
