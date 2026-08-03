package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.MicroClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.TallFlowerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public final class EcosystemEngine {
	private static final double ENERGY_PER_TICK = 1.0 / 20.0;
	private static final double DROUGHT_RISE_RATE = 0.002;
	private static final double DROUGHT_DECAY_RATE = 0.004;
	/** 热度半衰期：6 个游戏小时（与旧 ChunkActivity 一致）。 */
	private static final long HEAT_HALF_LIFE_TICKS = 432_000L;

	private final EcoSpec spec;
	private double globalRate = 1.0;

	/** 由调用方在每次 tick 注入的预算计数器。 */
	public record Budget(int maxBlocks, int[] used) {
		public boolean spent() {
			return used[0] >= maxBlocks;
		}

		public void add(int n) {
			used[0] += n;
		}
	}

	/** 扩散生长模式：未超上限正常生长（ADD）；超上限且目标格有植物则替换（REPLACE）；空格跳过（SKIP）。 */
	public enum GrowthMode {
		ADD, REPLACE, SKIP
	}

	/** 扩散替换决策：未超上限→ADD（正常生长）；超上限→有植物可 REPLACE，空格 SKIP。 */
	static GrowthMode decideGrowth(int existing, int densityTarget, boolean spotHasFlora) {
		if (existing >= densityTarget) {
			return spotHasFlora ? GrowthMode.REPLACE : GrowthMode.SKIP;
		}
		return GrowthMode.ADD;
	}

	/** 按类别倍率加权随机选一个目标品种；无类别方块权重 1.0。 */
	static Block pickTarget(List<Block> targets, java.util.Map<String, Double> scale, Random rng) {
		int idx = pickWeighted(weightList(targets, scale), rng);
		return targets.get(idx);
	}

	/** 计算各目标权重（类别倍率，无类别=1.0）。 */
	static double[] weightList(List<Block> targets, java.util.Map<String, Double> scale) {
		double[] weights = new double[targets.size()];
		for (int i = 0; i < targets.size(); i++) {
			String cat = plantCategory(targets.get(i));
			weights[i] = cat == null ? 1.0 : scale.getOrDefault(cat, 1.0);
		}
		return weights;
	}

	/** 纯加权随机选索引（可单测，不触注册表）。 */
	static int pickWeighted(double[] weights, Random rng) {
		double total = 0.0;
		for (double w : weights) total += w;
		if (total <= 0.0) return 0;
		double roll = rng.nextDouble() * total;
		double acc = 0.0;
		for (int i = 0; i < weights.length; i++) {
			acc += weights[i];
			if (roll < acc) return i;
		}
		return weights.length - 1;
	}

	public EcosystemEngine(EcoSpec spec) {
		this.spec = spec;
	}

	public EcoSpec spec() {
		return spec;
	}

	public void setGlobalRate(double rate) {
		this.globalRate = Math.clamp(rate, 0.0, 10.0);
	}

	/** 补算用：区块中心生物群系的长期湿度期望值。 */
	public double longTermHumidity(LevelChunk chunk) {
		var level = (ServerLevel) chunk.getLevel();
		BlockPos center = new BlockPos(chunk.getPos().getMiddleBlockX(), level.getSeaLevel(), chunk.getPos().getMiddleBlockZ());
		return MicroClimate.sample(level, center, spec.climate).longTermHumidity();
	}

	/** 对区块执行一次 pass。返回执行的方块修改数（计入预算）。 */
	public int processChunk(ServerLevel level, LevelChunk chunk, EcoCell cell, Budget budget, long now) {
		if (budget.spent()) {
			return 0;
		}
		long dt = now - cell.lastPassTick;
		if (dt <= 0) {
			cell.lastPassTick = now;
			return 0;
		}
		dt = Math.min(dt, 24_000L);
		cell.lastPassTick = now;
		cell.protectionHeat = LogisticGrowth.halfLifeDecay(cell.protectionHeat, dt, HEAT_HALF_LIFE_TICKS);
		cell.settlementHeat = LogisticGrowth.halfLifeDecay(cell.settlementHeat, dt, HEAT_HALF_LIFE_TICKS);
		double seconds = dt / 20.0;
		if (spec.ecology != null) {
			EcoSpec.EcologySpec ecology = spec.ecology;
			cell.predatorPressure = Math.max(0.0, cell.predatorPressure - ecology.predators.decayRate * seconds);
			cell.herdDensity = Math.max(0.0, cell.herdDensity - ecology.density.decayRate * seconds);
			cell.trampling = Math.max(0.0, cell.trampling - ecology.niche.decayRate * seconds);
			cell.rooting = Math.max(0.0, cell.rooting - ecology.niche.decayRate * seconds);
			cell.mossCoverage = Math.max(0.0, cell.mossCoverage - cell.rooting * ecology.niche.rootingMossErosion * seconds);
			cell.pastureHealth = AnimalEcologyEffects.stepPasture(cell.pastureHealth, cell.grazingStress, cell.trampling,
				cell.herdDensity, ecology.density.competitionStress, ecology.predators.panicTrampling,
				cell.predatorPressure, ecology.pasture.eatRate, ecology.pasture.recoverRate, seconds);
		}
		if (spec.animals != null && spec.animals.grazing != null) {
			cell.grazingStress = AnimalEffects.decayStress(cell.grazingStress, spec.animals.grazing.decayRate, seconds);
		}
		if (spec.animals != null && spec.animals.pollination != null) {
			cell.pollination = AnimalEffects.decayStress(cell.pollination, spec.animals.pollination.decayRate, seconds);
		}
		ChunkPos pos = chunk.getPos();
		int sx = pos.getMiddleBlockX();
		int sz = pos.getMiddleBlockZ();
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, sx, sz);
		BlockPos center = new BlockPos(sx, y, sz);
		MicroClimate climate = MicroClimate.sample(level, center, spec.climate);

		EcoSpec.Archetype archetype = archetypeAt(level, center, climate);
		double humidityFactor = climate.biomeHumidity();
		cell.humidityEnergy += humidityFactor * ENERGY_PER_TICK * dt * globalRate;
		cell.sunEnergy += (climate.light() / 15.0) * ENERGY_PER_TICK * dt * globalRate;
		if (humidityFactor < 0.30) {
			cell.moistureStress = Math.min(1.0, cell.moistureStress + DROUGHT_RISE_RATE * (dt / 20.0));
		} else {
			cell.moistureStress = Math.max(0.0, cell.moistureStress - DROUGHT_DECAY_RATE * (dt / 20.0));
		}
		double baseFertility = Math.clamp(
			0.6 * climate.biomeHumidity() + 0.4 * (1.0 - cell.moistureStress),
			0.0, 1.0
		);
		double cowPressure = spec.animals != null && spec.animals.fertilizing != null ? cell.cowPressure : 0.0;
		double baseWithManure = AnimalEffects.fertilityWithManure(baseFertility, cowPressure);
		cell.fertility = spec.ecology != null
			? AnimalEcologyEffects.fertilityWithRooting(baseWithManure, cell.rooting, spec.ecology.niche.rootingFertility)
			: baseWithManure;

		long stayTicks = now - cell.since;
		Random rng = new Random(seed(pos) ^ now);
		String next = TransitionEngine.evaluate(
			spec, cell.state, archetype.id, cell.sunEnergy, cell.humidityEnergy,
			cell.moistureStress, stayTicks, rng
		);
		if (next != null && !next.equals(cell.state)) {
			cell.state = next;
			cell.transitionProgress = 0.0;
			cell.since = now;
		}
		cell.transitionProgress = LogisticGrowth.step(cell.transitionProgress, 1.0, 0.01, dt / 20.0);

		// 本 pass 的列级可达性缓存：同一列多次生长/苔藓尝试复用 BFS 结果，避免超时预算。
		java.util.Map<Long, Boolean> reachCache = new java.util.HashMap<>();
		VegetationResult vegetation = applyVegetation(level, chunk, cell, budget, rng, archetype, reachCache);
		int changes = vegetation.changes;
		changes += CoverLayers.apply(level, chunk, cell, spec, budget, now, dt, archetype, reachCache);
		changes += CropNourishment.apply(level, chunk, cell, spec, budget, now, archetype);
		changes += NaturalDecay.apply(level, chunk, cell, spec, budget, archetype, vegetation.existing, vegetation.densityTarget);
		changes += CactusLifecycle.apply(level, chunk, cell, spec, budget, archetype, rng);
		changes += EnclosedSpace.apply(level, chunk, cell, spec, budget, rng);
		return changes;
	}

	private VegetationResult applyVegetation(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                                         Budget budget, Random rng, EcoSpec.Archetype archetype,
	                                         java.util.Map<Long, Boolean> reachCache) {
		EcoSpec.EcoState target = stateById(cell.state);
		if (target == null || target.targetPattern.isEmpty() || budget.spent()) {
			return new VegetationResult(0, 0, 0);
		}
		double densityFactor = cell.transitionProgress * target.targetDensity;
		java.util.function.Predicate<Block> floraFilter = buildFloraFilter(target.targetPattern);
		List<Block> targets = resolveTargets(target.targetPattern, level, chunk);
		if (!targets.isEmpty() && !archetype.nativePlants.isEmpty()) {
			// 只扩散该群系的本土植物类别；无类别方块（蘑菇/特定 ID）不受过滤。
			targets.removeIf(block -> {
				String category = plantCategory(block);
				return isSurfaceCategory(category) && !archetype.nativePlants.contains(category);
			});
		}
		if (targets.isEmpty()) {
			return new VegetationResult(0, 0, 0); // 本地无本土种子，暂不生长
		}
		// 密度上限：花/草模式用表面带扫描统计总数，普通模式统计各目标方块之和。
		int existing = floraFilter != null ? countFloraInChunk(level, chunk, floraFilter) : 0;
		if (floraFilter == null) {
			for (Block block : targets) {
				existing += countStateBlocks(chunk, block);
			}
		}
		// 区域性群系影响（雪地）与原型 scale（growth/flora）共同缩放生长上限。
		double snowiness = snowinessScale(level, chunk.getPos(), 1);
		double growthScale = archetype.scale.getOrDefault("growth", 1.0)
			* archetype.scale.getOrDefault("flora", 1.0);
		double density = densityFactor * 64.0 * snowiness * growthScale;
		if (spec.animals != null && spec.animals.grazing != null) {
			double effectiveGrazing = spec.ecology != null
				? AnimalEcologyEffects.trophicGrazing(cell.grazingStress, cell.predatorPressure, spec.ecology.predators.grazeSuppression)
				: cell.grazingStress;
			density = AnimalEffects.suppressedDensity(density, effectiveGrazing, spec.animals.grazing.growthSuppression);
		}
		if (spec.ecology != null) {
			density *= AnimalEcologyEffects.pastureMultiplier(cell.pastureHealth);
			density = AnimalEcologyEffects.tramplingSuppression(density, cell.trampling, spec.ecology.niche.tramplingSuppression);
		}
		if (spec.animals != null && spec.animals.pollination != null && target.targetPattern.contains("flower")) {
			density = AnimalEffects.flowerBonusDensity(density, cell.pollination, spec.animals.pollination.flowerDensityBonus);
		}
		int densityTarget = (int) density;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int changes = 0;
		// 26.2 的 #minecraft:dirt 不含 grass_block（grass_block 在 #grass_blocks），两者都要匹配。
		java.util.function.Predicate<BlockState> dirtSurface =
			state -> state.is(BlockTags.DIRT) || state.is(BlockTags.GRASS_BLOCKS);
		// 超上限（含等于）→ 只替换现有植物（荣枯振荡上限）；未超上限 → 正常生长。
		boolean overBudget = existing >= densityTarget;
		for (int attempt = 0; attempt < 8 && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			// 超上限时找现有植物格（可替换），否则找安全生长位。
			BlockPos spot = overBudget
				? findExistingFlora(level, chunk, x, z, floraFilter)
				: findGrowthSpot(level, x, z, dirtSurface);
			if (spot == null) {
				continue;
			}
			if (reachabilityBlocked(level, spot, reachCache)) {
				continue;
			}
			// overBudget 的 spot 来自 findExistingFlora 必含植物；ADD 的 spot 来自 findGrowthSpot 视为无 flora。
			boolean spotHasFlora = overBudget;
			GrowthMode mode = decideGrowth(existing, densityTarget, spotHasFlora);
			if (mode == GrowthMode.SKIP) {
				continue;
			}
			cursor.set(spot);
			// 按类别倍率加权随机选一种放置（同一种子可复现）。
			Block targetBlock = pickTarget(targets, archetype.scale, rng);
			if (placeTarget(level, cursor, targetBlock, budget)) {
				if (mode == GrowthMode.ADD) {
					existing++;
				}
				if (existing >= densityTarget) {
					overBudget = true;
				}
				changes++;
			}
		}
		return new VegetationResult(changes, existing, densityTarget);
	}

	/**
	 * 放置目标植物：两格高植物需要 spot 和 spot.above() 都是可放置空间；成功返回 true。
	 * ADD 与 REPLACE 共用——REPLACE 时 cursor 处已有现有植物，setBlock 直接覆盖它。
	 */
	private static boolean placeTarget(ServerLevel level, BlockPos.MutableBlockPos cursor, Block targetBlock, Budget budget) {
		if (targetBlock instanceof DoublePlantBlock doublePlant) {
			BlockState aboveState = level.getBlockState(cursor.above());
			boolean upperSpace = (aboveState.isAir() || aboveState.canBeReplaced())
				&& aboveState.getFluidState().isEmpty();
			if (!upperSpace) {
				return false;
			}
			BlockState lower = doublePlant.defaultBlockState()
				.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
			BlockState upper = doublePlant.defaultBlockState()
				.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
			if (!lower.canSurvive(level, cursor)) {
				return false;
			}
			level.setBlock(cursor, lower, Block.UPDATE_CLIENTS);
			level.setBlock(cursor.above(), upper, Block.UPDATE_CLIENTS);
			budget.add(2);
			return true;
		} else {
			BlockState placed = targetBlock.defaultBlockState();
			if (!placed.canSurvive(level, cursor)) {
				return false;
			}
			level.setBlock(cursor, placed, Block.UPDATE_CLIENTS);
			budget.add(1);
			return true;
		}
	}

	/** 找该列地表带中一个现有自然植物格（跳过两格高植物，防替换留下半截）。 */
	private static BlockPos findExistingFlora(ServerLevel level, LevelChunk chunk, int x, int z,
	                                          java.util.function.Predicate<Block> floraFilter) {
		if (floraFilter == null) {
			return null; // 纯具体方块 ID 模式没有类别过滤器，无处定位现有植物，跳过替换。
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
			cursor.set(minX + (x & 15), y, minZ + (z & 15));
			Block block = level.getBlockState(cursor).getBlock();
			if (floraFilter.test(block) && !(block instanceof DoublePlantBlock)) {
				return cursor.immutable();
			}
		}
		return null;
	}

	/** applyVegetation 结果：本轮放置数、密度现状、密度目标（供腐化判断过密）。 */
	private record VegetationResult(int changes, int existing, int densityTarget) {
	}

	/**
	 * 解析 targetPattern：支持具体方块 ID（如 "minecraft:poppy"）与类选择器 "flower"/"grass"。
	 * 类选择器不是放任意花/草，而是检测本区块+邻区块地表已有的对应品种（原版类识别），
	 * 只长本地已有的品种（种子传播模型）。
	 */
	static List<Block> resolveTargets(List<String> pattern, ServerLevel level, LevelChunk chunk) {
		List<Block> result = new ArrayList<>();
		java.util.function.Predicate<Block> flora = buildFloraFilter(pattern);
		if (flora != null) {
			result.addAll(detectLocalFlora(level, chunk, flora));
		}
		for (String id : pattern) {
			if ("flower".equals(id) || "grass".equals(id)) {
				continue;
			}
			Identifier identifier = Identifier.tryParse(id);
			if (identifier != null) {
				Block block = BuiltInRegistries.BLOCK.getValue(identifier);
				if (block != Blocks.AIR) {
					result.add(block);
				}
			}
		}
		return result;
	}

	/** 植物类别："flower"/"grass"/"fern"/"vine"/"cactus"/"moss"/"cave"，非植物返回 null。 */
	static String plantCategory(Block block) {
		if (block instanceof FlowerBlock || block instanceof TallFlowerBlock) {
			return "flower";
		}
		if (block == Blocks.SHORT_GRASS || block == Blocks.TALL_GRASS) {
			return "grass";
		}
		if (block == Blocks.FERN || block == Blocks.LARGE_FERN) {
			return "fern";
		}
		if (block == Blocks.VINE) {
			return "vine";
		}
		if (block == Blocks.CACTUS) {
			return "cactus";
		}
		if (block == Blocks.MOSS_CARPET) {
			return "moss";
		}
		return plantCategoryId(BuiltInRegistries.BLOCK.getKey(block).toString());
	}

	/** 纯函数：按块 ID 判类别（洞穴植物统一 cave）。 */
	static String plantCategoryId(String blockId) {
		return switch (blockId) {
			case "minecraft:red_mushroom", "minecraft:brown_mushroom",
			     "minecraft:cave_vines", "minecraft:cave_vines_plant",
			     "minecraft:glow_lichen", "minecraft:moss_block" -> "cave";
			default -> null;
		};
	}

	/** 表面植被类别：参与本土过滤/腐化；null 或 "cave"（地下生态）不算表面植被。 */
	static boolean isSurfaceCategory(String category) {
		return category != null && !"cave".equals(category);
	}

	/** "flower"/"grass"/"fern"/"vine"/"cactus" 选择器的品种过滤器；其余返回 null。 */
	static java.util.function.Predicate<Block> floraFilter(String selector) {
		return switch (selector) {
			case "flower", "grass", "fern", "vine", "cactus" -> block -> selector.equals(plantCategory(block));
			default -> null;
		};
	}

	/** 合并 pattern 中所有类选择器的过滤器；无类选择器返回 null。 */
	private static java.util.function.Predicate<Block> buildFloraFilter(List<String> pattern) {
		java.util.function.Predicate<Block> combined = null;
		for (String id : pattern) {
			java.util.function.Predicate<Block> filter = floraFilter(id);
			if (filter != null) {
				combined = combined == null ? filter : combined.or(filter);
			}
		}
		return combined;
	}

	/** 检测本区块 + 8 邻区块地表已有的对应品种集合。 */
	static java.util.Set<Block> detectLocalFlora(ServerLevel level, LevelChunk chunk, java.util.function.Predicate<Block> filter) {
		java.util.Set<Block> flora = new HashSet<>();
		ChunkPos center = chunk.getPos();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				LevelChunk neighbor = level.getChunkSource().getChunkNow(center.x() + dx, center.z() + dz);
				if (neighbor == null) {
					continue;
				}
				scanSurfaceFlora(level, neighbor, flora, filter);
			}
		}
		return flora;
	}

	/** 扫描单个区块地表带（高度图向下 6 格）收集符合过滤器的品种。 */
	private static void scanSurfaceFlora(ServerLevel level, LevelChunk chunk, java.util.Set<Block> flora,
	                                     java.util.function.Predicate<Block> filter) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					Block block = level.getBlockState(cursor).getBlock();
					if (filter.test(block)) {
						flora.add(block);
					}
				}
			}
		}
	}

	/** 统计区块地表带符合过滤器的植物数量（密度上限用，含两格高植物两半）。 */
	static int countFloraInChunk(ServerLevel level, LevelChunk chunk, java.util.function.Predicate<Block> filter) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					if (filter.test(level.getBlockState(cursor).getBlock())) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/**
	 * 区域性群系影响：统计以 center 为中心 (2*range+1)² 邻区块中「已加载」的雪地群系占比，
	 * 返回生长上限缩放系数（1 = 无雪地，0 = 全是雪地）。雪地越多上限越低。
	 */
	static double snowinessScale(ServerLevel level, ChunkPos center, int range) {
		int total = 0;
		int snowy = 0;
		for (int dx = -range; dx <= range; dx++) {
			for (int dz = -range; dz <= range; dz++) {
				ChunkPos pos = new ChunkPos(center.x() + dx, center.z() + dz);
				if (level.getChunkSource().getChunkNow(pos.x(), pos.z()) == null) {
					continue;
				}
				int bx = pos.getMinBlockX() + 8;
				int bz = pos.getMinBlockZ() + 8;
				int by = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
				BlockPos sample = new BlockPos(bx, by, bz);
				Biome biome = level.getBiome(sample).value();
				total++;
				if (biome.getPrecipitationAt(sample, by) == Biome.Precipitation.SNOW) {
					snowy++;
				}
			}
		}
		if (total == 0) {
			return 1.0;
		}
		return Math.max(0.0, 1.0 - (double) snowy / total);
	}

	/**
	 * 评估某个(x,z)列的安全生长位：从 MOTION_BLOCKING 高度向下扫描（最多 16 格）找第一个满足
	 * support 的表面；目标格必须是空气或可替换且无流体（排除水下/洞穴深处/树冠）。返回目标格位置，找不到返回 null。
	 */
	static BlockPos findGrowthSpot(ServerLevel level, int x, int z, java.util.function.Predicate<BlockState> support) {
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockPos.MutableBlockPos scan = new BlockPos.MutableBlockPos();
		for (int y = top; y > top - 16 && y >= level.getMinY(); y--) {
			scan.set(x, y, z);
			if (!support.test(level.getBlockState(scan))) {
				continue;
			}
			BlockPos target = scan.above();
			BlockState targetState = level.getBlockState(target);
			// 目标格可以是空气、可替换方块（短草/蕨），或苔藓地毯（植物可盖过苔藓生长）；
			// 无流体（排除水下），且不能是雪（雪地上不长植物）。
			boolean overgrowable = (targetState.isAir() || targetState.canBeReplaced()
				|| targetState.is(Blocks.MOSS_CARPET))
				&& !targetState.is(Blocks.SNOW);
			if (overgrowable && targetState.getFluidState().isEmpty()) {
				return target.immutable();
			}
			break; // 找到支撑但目标不安全（水下/雪/被占）→ 停止本列，避免深入
		}
		return null;
	}

	/** 可达性检查：密闭空间（洪泛失败）统一交给 EnclosedSpace pass，表面植被不在密闭处生长。
	 *  同列洪泛结果 pass 内缓存复用。 */
	private boolean reachabilityBlocked(ServerLevel level, BlockPos spot, java.util.Map<Long, Boolean> reachCache) {
		if (spec.reachability == null || !spec.reachability.enabled) {
			return false;
		}
		long key = Reachability.key(spot.getX(), spot.getZ());
		Boolean cached = reachCache.get(key);
		boolean reachable;
		if (cached != null) {
			reachable = cached;
		} else {
			reachable = Reachability.isReachable(level, spot, spec.reachability.floodRadius);
			reachCache.put(key, reachable);
		}
		return !reachable;
	}

	private EcoSpec.EcoState stateById(String id) {
		for (EcoSpec.EcoState state : spec.states) {
			if (state.id.equals(id)) {
				return state;
			}
		}
		return null;
	}

	private int countStateBlocks(LevelChunk chunk, Block block) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int y = chunk.getMinY(); y < chunk.getMinY() + chunk.getHeight(); y++) {
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					if (chunk.getBlockState(cursor.set(minX + x, y, minZ + z)).is(block)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 用区块中心地表生物群系解析原型（含标签与气候兜底）。 */
	private EcoSpec.Archetype archetypeAt(ServerLevel level, BlockPos pos, MicroClimate climate) {
		Holder<Biome> holder = level.getBiome(pos);
		Biome biome = holder.value();
		String id = holder.unwrapKey().map(k -> k.identifier().toString()).orElse("minecraft:plains");
		Set<String> tags = new HashSet<>();
		holder.tags().forEach(tagKey -> tags.add(tagKey.location().toString()));
		return EcoBiomes.resolve(spec, id, tags, biome.getBaseTemperature(), climate.longTermHumidity());
	}

	static long seed(ChunkPos pos) {
		long h = pos.x() * 341873128712L + pos.z() * 132897987541L;
		return h;
	}
}
