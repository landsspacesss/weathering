package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Random;

public final class CoverLayers {
	private CoverLayers() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget, long now, long dt,
	                        EcoSpec.Archetype archetype, java.util.Map<Long, Boolean> reachCache) {
		int changes = 0;
		if (spec.moss != null) {
			changes += applyMoss(level, chunk, cell, spec.moss, spec, reachCache, budget, now, dt, archetype);
		}
		if (spec.aquatic != null) {
			changes += applyAquatic(level, chunk, cell, spec.aquatic, budget, now);
		}
		if (spec.vine != null) {
			changes += applyVines(level, chunk, cell, spec.vine, budget, archetype);
		}
		return changes;
	}

	/** 苔藓地毯：在 MOTION_BLOCKING 表面上放置 MOSS_CARPET，要求下方为可替换苔藓的方块（含泥土）。按原型 moss scale 缩放。 */
	private static int applyMoss(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                             EcoSpec.CoverLayerSpec mossSpec, EcoSpec spec,
	                             java.util.Map<Long, Boolean> reachCache,
	                             EcosystemEngine.Budget budget, long now, long dt,
	                             EcoSpec.Archetype archetype) {
		double mossScale = archetype.scale.getOrDefault("moss", 1.0);
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ now ^ 0x9E3779B9L);
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int changes = 0;
		// 生长门控：要求原型 moss scale > 0、未达覆盖上限、预算未耗尽。
		// 湿度门控移到每个 spot 内判断——露天 spot 用区块能量（原行为，表面苔藓不受影响）；
		// 温室 spot（密闭+亮）改用「局部湿度」：区块湿 或 附近有水 → 湿温室长苔藓；
		// 干温室（无水且区块干旱）不长，由下方 decayMinStress 消退逻辑负责枯萎。
		boolean chunkWet = cell.humidityEnergy >= mossSpec.minHumidityEnergy;
		if (mossScale > 0.0 && cell.mossCoverage < mossSpec.maxCoverage && !budget.spent()) {
			int attempts = Math.max(1, (int) (6 * mossScale));
			for (int attempt = 0; attempt < attempts && !budget.spent(); attempt++) {
				int x = minX + rng.nextInt(16);
				int z = minZ + rng.nextInt(16);
				BlockPos spot = EcosystemEngine.findGrowthSpot(level, x, z, state -> state.is(BlockTags.MOSS_REPLACEABLE));
				if (spot == null) {
					continue;
				}
				if (!mossHumidityAllowed(level, spot, spec, reachCache, chunkWet)) {
					continue;
				}
				BlockState carpet = Blocks.MOSS_CARPET.defaultBlockState();
				if (carpet.canSurvive(level, spot)) {
					level.setBlock(spot, carpet, Block.UPDATE_CLIENTS);
					cell.mossCoverage = Math.min(1.0, cell.mossCoverage + 0.01);
					budget.add(1);
					changes++;
				}
			}
		}
		// 干旱衰退：独立于生长门控（潮湿不足/已满覆盖时同样枯萎），高 moistureStress 时
		// 苔藓随机枯萎一片（按秒计，保护热抑制）。
		if (!budget.spent() && cell.mossCoverage > 0 && cell.moistureStress >= mossSpec.decayMinStress) {
			double decayChance = mossSpec.decayRate * (dt / 20.0) * (1.0 - cell.protectionHeat);
			if (decayChance > 0.0 && rng.nextDouble() < decayChance) {
				BlockPos victim = findMossCarpet(level, chunk, rng);
				if (victim != null) {
					level.setBlock(victim, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					cell.mossCoverage = Math.max(0.0, cell.mossCoverage - 0.01);
					budget.add(1);
					changes++;
				}
			}
		}
		return changes;
	}

	/** 在地表带随机找一片 moss_carpet；找不到返回 null。 */
	private static BlockPos findMossCarpet(ServerLevel level, LevelChunk chunk, Random rng) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int attempt = 0; attempt < 16; attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				if (level.getBlockState(cursor).is(Blocks.MOSS_CARPET)) {
					return cursor.immutable();
				}
			}
		}
		return null;
	}

	/** 苔藓湿度门控（含密闭空间局部湿度）：
	 * - 未启用可达性：仅区块湿度能量门控。
	 * - 露天可达 spot：仅区块湿度能量门控（原行为）。
	 * - 密闭 spot：enclosedSpace 启用且密闭亮（minLight）→ 局部湿度足够（区块湿 或 附近有水）才长；
	 *   否则拦截（密封暗室不长）。同列结果在 pass 内缓存复用。 */
	private static boolean mossHumidityAllowed(ServerLevel level, BlockPos spot, EcoSpec spec,
	                                           java.util.Map<Long, Boolean> reachCache, boolean chunkWet) {
		EcoSpec.ReachabilitySpec reachability = spec.reachability;
		if (reachability == null || !reachability.enabled) {
			return chunkWet;
		}
		long key = Reachability.key(spot.getX(), spot.getZ());
		Boolean cached = reachCache.get(key);
		boolean reachable;
		if (cached != null) {
			reachable = cached;
		} else {
			reachable = Reachability.isReachable(level, spot, reachability.floodRadius);
			reachCache.put(key, reachable);
		}
		if (reachable) {
			return chunkWet;
		}
		EcoSpec.EnclosedSpaceSpec es = spec.enclosedSpace;
		if (es == null || !es.enabled || es.minLight <= 0) {
			return false;
		}
		int light = Math.max(
			level.getBrightness(LightLayer.SKY, spot),
			level.getBrightness(LightLayer.BLOCK, spot)
		);
		if (!Reachability.isEnclosedBright(reachable, light, es.minLight)) {
			return false;
		}
		return chunkWet || waterNearby(level, spot);
	}

	/** 温室局部湿度近似：spot 周围 3 格内出现水方块视为湿温室（水是温室保湿最直接的来源）。 */
	private static boolean waterNearby(ServerLevel level, BlockPos spot) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int r = 3;
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					cursor.set(spot.getX() + dx, spot.getY() + dy, spot.getZ() + dz);
					if (level.getFluidState(cursor).is(FluidTags.WATER)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** 藤蔓：湿润原型（vine scale > 0）在荫蔽墙壁上蔓延。 */
	private static int applyVines(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                              EcoSpec.CoverLayerSpec vineSpec, EcosystemEngine.Budget budget,
	                              EcoSpec.Archetype archetype) {
		double vineScale = archetype.scale.getOrDefault("vine", 0.0);
		if (vineScale <= 0.0 || cell.humidityEnergy < vineSpec.minHumidityEnergy || budget.spent()) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ level.getGameTime() ^ 0x5F3759DFL);
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int changes = 0;
		int attempts = Math.max(1, (int) (6 * vineScale));
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < attempts && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top; y > top - 8 && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				if (!level.getBlockState(cursor).isAir()) {
					continue;
				}
				for (Direction dir : Direction.Plane.HORIZONTAL) {
					BlockPos wall = cursor.relative(dir);
					if (level.getBlockState(wall).isSolid()) {
						BlockState vine = Blocks.VINE.defaultBlockState()
							.setValue(VineBlock.getPropertyForFace(dir.getOpposite()), true);
						if (vine.canSurvive(level, cursor)) {
							level.setBlock(cursor, vine, Block.UPDATE_CLIENTS);
							budget.add(1);
							changes++;
						}
						break;
					}
				}
			}
		}
		return changes;
	}

	/**
	 * 水生覆盖层：仅放置睡莲（v1 不含海草），且只在水深 ≥ 2 时放置（避免 1 格小水洼被睡莲替换后
	 * 水源消失）。WORLD_SURFACE 高度图对水柱返回最上方水方块位置 pos；睡莲占据该水方块（替换水面，
	 * 非含水）。MC 26.2 中 lily.canSurvive(level, pos) 在方块本身仍是水时恒为 false（mayPlaceOn 要求
	 * 睡莲所在格流体为空），因此生存检查放在 pos.above()（水面上的空气格，下方为水、所在格流体为空），
	 * 再回填到水面 pos。
	 */
	private static int applyAquatic(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                                EcoSpec.CoverLayerSpec aquaticSpec, EcosystemEngine.Budget budget, long now) {
		if (cell.humidityEnergy < aquaticSpec.minHumidityEnergy || budget.spent()) {
			return 0;
		}
		if (cell.aquaticCoverage >= aquaticSpec.maxCoverage) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ now ^ 0x85EBCA6BL);
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int changes = 0;
		for (int attempt = 0; attempt < 6 && !budget.spent(); attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			BlockPos pos = new BlockPos(x, top, z);
			BlockState here = level.getBlockState(pos);
			if (here.is(Blocks.WATER) && level.getBlockState(pos.above()).isAir()
					&& level.getBlockState(pos.below()).is(Blocks.WATER)) {
				BlockState lily = Blocks.LILY_PAD.defaultBlockState();
				if (lily.canSurvive(level, pos.above())) {
					level.setBlock(pos, lily, Block.UPDATE_CLIENTS);
					cell.aquaticCoverage = Math.min(1.0, cell.aquaticCoverage + 0.01);
					budget.add(1);
					changes++;
				}
			}
		}
		return changes;
	}
}
