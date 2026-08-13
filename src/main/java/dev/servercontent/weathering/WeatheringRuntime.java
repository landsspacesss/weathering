package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.AnimalEcology;
import dev.servercontent.weathering.eco.AnimalSampler;
import dev.servercontent.weathering.eco.EcoCell;
import dev.servercontent.weathering.eco.EcoConfig;
import dev.servercontent.weathering.eco.EcoSpec;
import dev.servercontent.weathering.eco.EcosystemEngine;
import dev.servercontent.weathering.eco.PopulationController;
import dev.servercontent.weathering.eco.TimeBudgetScheduler;
import dev.servercontent.weathering.stealth.StealthVegetation;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

public final class WeatheringRuntime {
	private static final int SAVE_INTERVAL_TICKS = 6_000;
	private static final long SETTLEMENT_SAMPLE_INTERVAL = 60L * 20L;
	private static final long DWELL_INTERVAL_TICKS = 20L;

	private final MinecraftServer server;
	private final WeatheringState state;
	private final EcoSpec spec;
	private final EcosystemEngine engine;
	private AnimalSampler animalSampler;
	private AnimalEcology animalEcology;
	private PopulationController population;
	private long lastAnimalSample;
	private long lastEcologySample;
	private long lastPopulationSample;
	private final TimeBudgetScheduler scheduler;
	private final Deque<PendingActivity> pendingActivity = new ArrayDeque<>();
	private long runtimeTicks;
	private long lastSettlementSample;
	private long lastDwellTick;

	/** 玩家活动暂存：事件线程只入队，tick 中统一写入，避免在放置事务中改区块附件。 */
	private record PendingActivity(ChunkPos pos, double amount) {
	}

	public WeatheringRuntime(MinecraftServer server) {
		this.server = server;
		this.state = WeatheringState.load(server);
		this.spec = EcoConfig.load(configPath());
		this.engine = new EcosystemEngine(spec);
		this.engine.setGlobalRate(state.settings.globalRate);
		this.scheduler = new TimeBudgetScheduler();
		this.animalSampler = new AnimalSampler(spec);
		this.animalEcology = new AnimalEcology(spec);
		this.population = new PopulationController(spec);
	}

	public void tick() {
		runtimeTicks++;
		ServerLevel overworld = server.getLevel(Level.OVERWORLD);
		if (overworld == null) {
			return;
		}
		sampleSettlements(overworld);
		sampleAnimals(overworld);
		sampleEcology(overworld);
		samplePopulation(overworld);
		drainActivity(overworld);
		recordDwell(overworld);
		if (state.settings.schedulerEnabled) {
			scheduler.tick(overworld, engine);
		}
		if (runtimeTicks % SAVE_INTERVAL_TICKS == 0) {
			state.save();
		}
	}

	public void recordActivity(ServerLevel level, BlockPos pos, double amount) {
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		pendingActivity.addLast(new PendingActivity(new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4), amount));
	}

	private void drainActivity(ServerLevel level) {
		while (!pendingActivity.isEmpty()) {
			PendingActivity activity = pendingActivity.pollFirst();
			if (activity == null) {
				break;
			}
			LevelChunk chunk = level.getChunkSource().getChunkNow(activity.pos.x(), activity.pos.z());
			if (chunk == null) {
				continue;
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			double newHeat = Math.min(1.0, cell.protectionHeat + activity.amount * 0.05);
			if (newHeat - cell.protectionHeat >= 0.005) {
				cell.protectionHeat = newHeat;
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	/** 玩家停留热度：每 DWELL_INTERVAL_TICKS 对玩家所在区块写一次保护热度（tick 上下文安全）。 */
	private void recordDwell(ServerLevel level) {
		if (level.getGameTime() - lastDwellTick < DWELL_INTERVAL_TICKS) {
			return;
		}
		lastDwellTick = level.getGameTime();
		for (var player : level.players()) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(player.chunkPosition().x(), player.chunkPosition().z());
			if (chunk == null) {
				continue;
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			double newHeat = Math.min(1.0, cell.protectionHeat + 0.01);
			if (newHeat - cell.protectionHeat >= 0.005) {
				cell.protectionHeat = newHeat;
				EcoChunkStorage.put(chunk, cell);
			}
		}
	}

	private void sampleSettlements(ServerLevel level) {
		if (level.getGameTime() - lastSettlementSample < SETTLEMENT_SAMPLE_INTERVAL) {
			return;
		}
		lastSettlementSample = level.getGameTime();
		for (var player : level.players()) {
			ChunkPos pos = player.chunkPosition();
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			EcoCell cell = EcoChunkStorage.get(chunk);
			AABB bounds = new AABB(
				pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
				pos.getMaxBlockX() + 1.0, level.getMaxY() + 1.0, pos.getMaxBlockZ() + 1.0
			);
			int villagers = level.getEntities(
				EntityTypeTest.forClass(Villager.class),
				bounds,
				ignored -> true
			).size();
			double target = Math.clamp((double) villagers * 0.25, 0.0, 1.0);
			cell.settlementHeat = cell.settlementHeat + (target - cell.settlementHeat) * 0.3;
			EcoChunkStorage.put(chunk, cell);
		}
	}

	/** 动物采样：按 animals 配置间隔触发，把附近区块的实体计数写入 EcoCell。 */
	private void sampleAnimals(ServerLevel level) {
		EcoSpec.AnimalsSpec animals = spec.animals;
		if (animals == null) {
			return;
		}
		if (level.getGameTime() - lastAnimalSample < animals.sampleIntervalTicks) {
			return;
		}
		lastAnimalSample = level.getGameTime();
		animalSampler.sample(level);
	}

	/** 动物生态信号采样：按 ecology 配置间隔触发，把捕食/密度/生态位信号写入附近区块 EcoCell。 */
	private void sampleEcology(ServerLevel level) {
		EcoSpec.EcologySpec ecology = spec.ecology;
		if (ecology == null) {
			return;
		}
		if (level.getGameTime() - lastEcologySample < ecology.sampleIntervalTicks) {
			return;
		}
		lastEcologySample = level.getGameTime();
		animalEcology.sample(level);
	}

	/** 种群自然控制：按 population 配置间隔触发刷狼 + 承载量清理。 */
	private void samplePopulation(ServerLevel level) {
		EcoSpec.PopulationSpec population = spec.behavior.population;
		if (population == null) {
			return;
		}
		int interval = Math.max(1, population.intervalTicks);
		if (level.getGameTime() - lastPopulationSample < interval) {
			return;
		}
		lastPopulationSample = level.getGameTime();
		this.population.sample(level);
	}

	public void onChunkLoad(ChunkPos pos) {
		scheduler.onChunkLoad(pos);
	}

	public void onChunkUnload(ChunkPos pos) {
		scheduler.onChunkUnload(pos);
	}

	public void stop() {
		state.save();
	}

	public WeatheringState state() {
		return state;
	}

	public EcoSpec spec() {
		return spec;
	}

	public TimeBudgetScheduler scheduler() {
		return scheduler;
	}

	public void setGlobalRate(double multiplier) {
		state.settings.globalRate = multiplier;
		engine.setGlobalRate(multiplier);
		state.changed();
		saveNow();
	}

	public boolean reloadConfig() {
		EcoSpec next = EcoConfig.load(configPath());
		if (EcoConfig.validate(next).isEmpty()) {
			spec.replaceWith(next);
			StealthVegetation.clearCache();
			animalSampler = new AnimalSampler(spec);
			animalEcology = new AnimalEcology(spec);
			population = new PopulationController(spec);
			return true;
		}
		return false;
	}

	public void saveNow() {
		state.save();
	}

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve("weathering").resolve("ecosystem.json");
	}
}
