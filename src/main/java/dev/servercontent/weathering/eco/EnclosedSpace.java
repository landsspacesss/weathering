package dev.servercontent.weathering.eco;

import dev.servercontent.weathering.MicroClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 统一封闭空间生态 pass：密闭检测（洪泛）+ 环境（光/湿度）→ 生长图案 + 苔藓块演化。
 *  取代原 greenhousePattern（growGreenhouses）与 CaveLifecycle（cave_air 检测）。 */
public final class EnclosedSpace {
	/** 向下扫描深度：覆盖典型洞穴与地下房间（与旧 CaveLifecycle 一致）。 */
	private static final int SCAN_DEPTH = 64;
	/** 种源扩散半径：密闭空间内已有品种的检测范围（横向格数）。 */
	private static final int SEED_RADIUS = 4;
	/** 种源扩散高度：地板向上的检测高度。 */
	private static final int SEED_HEIGHT = 24;

	private EnclosedSpace() {
	}

	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                        EcosystemEngine.Budget budget, Random rng) {
		if (spec.reachability == null || !spec.reachability.enabled) {
			return 0; // 密闭检测依赖洪泛可达性；关闭即无密闭空间生态
		}
		EcoSpec.EnclosedSpaceSpec es = spec.enclosedSpace;
		if (es == null || !es.enabled || budget.spent()) {
			return 0;
		}
		int changes = 0;
		double sealedHumidity = -1.0; // 首个密闭地板采样到的湿度，供苔藓演化
		List<BlockPos> sealedFloors = new ArrayList<>();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		int attempts = Math.min(Math.max(es.maxPerChunk, 1), 16);
		for (int i = 0; i < attempts && !budget.spent(); i++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			BlockPos floor = findEnclosedFloor(level, x, z, spec);
			if (floor == null) {
				continue;
			}
			sealedFloors.add(floor);
			int light = Math.max(
				level.getBrightness(LightLayer.SKY, floor),
				level.getBrightness(LightLayer.BLOCK, floor)
			);
			double humidity = enclosedHumidity(
				MicroClimate.sample(level, floor, spec.climate).biomeHumidity(), es.humidityBonus);
			if (sealedHumidity < 0.0) {
				sealedHumidity = humidity;
			}
			EcoSpec.EnclosedSpaceSpec.PatternSpec pattern = matchPattern(es, light, humidity);
			if (pattern == null) {
				continue; // 暗干：不长
			}
			// 种源扩散：只长密闭空间内已存在的品种，不凭空产生（局部区域近似，非洪泛边界）
			Set<Block> present = scanSeedSpecies(level, floor);
			List<Block> floorSeeds = seedsFor(present, pattern.floor);
			List<Block> ceilingSeeds = seedsFor(present, pattern.ceiling);
			List<Block> wallSeeds = seedsFor(present, pattern.wall);
			if (floorSeeds.isEmpty() && ceilingSeeds.isEmpty() && wallSeeds.isEmpty()) {
				continue;
			}
			changes += growFloor(level, floor, floorSeeds, budget, rng);
			changes += growCeiling(level, floor, ceilingSeeds, budget, rng);
			changes += growWall(level, floor, wallSeeds, budget, rng);
		}
		if (sealedHumidity >= 0.0 && es.mossEvolution != null && es.mossEvolution.enabled) {
			changes += mossEvolution(level, chunk, sealedHumidity, es.mossEvolution, cell.protectionHeat, sealedFloors, budget, rng);
		}
		return changes;
	}

	/** 纯函数：密闭湿度 = 基础湿度 + bonus，clamp [0,1]。 */
	static double enclosedHumidity(double baseHumidity, double bonus) {
		return Math.clamp(baseHumidity + bonus, 0.0, 1.0);
	}

	/** 纯函数：按光/湿度匹配第一条命中的图案；无命中返回 null（暗干）。 */
	static EcoSpec.EnclosedSpaceSpec.PatternSpec matchPattern(EcoSpec.EnclosedSpaceSpec es, int light, double humidity) {
		if (es == null || es.patterns == null) {
			return null;
		}
		for (EcoSpec.EnclosedSpaceSpec.PatternSpec p : es.patterns) {
			if (p == null) {
				continue;
			}
			boolean lightOk = (p.minLight < 0 || light >= p.minLight)
				&& (p.maxLight < 0 || light < p.maxLight);
			boolean humOk = (p.minHumidity < 0 || humidity >= p.minHumidity)
				&& (p.maxHumidity < 0 || humidity < p.maxHumidity);
			if (lightOk && humOk) {
				return p;
			}
		}
		return null;
	}

	/** 纯函数：类选择器 → 默认方块 ID 字符串；具体 ID/未知返回 null。 */
	static String selectorBlock(String selector) {
		return switch (selector) {
			case "grass" -> "minecraft:short_grass";
			case "flower" -> "minecraft:poppy";
			case "fern" -> "minecraft:fern";
			case "vine" -> "minecraft:vine";
			case "cactus" -> "minecraft:cactus";
			case "moss" -> "minecraft:moss_carpet";
			default -> null;
		};
	}

	/** 纯函数：该块 ID 是否可被苔藓侵蚀（#minecraft:moss_replaceable 主要成员）。 */
	static boolean isMossErodableId(String blockId) {
		return switch (blockId) {
			case "minecraft:stone", "minecraft:cobblestone", "minecraft:deepslate",
			     "minecraft:andesite", "minecraft:diorite", "minecraft:granite",
			     "minecraft:tuff", "minecraft:mossy_cobblestone", "minecraft:mossy_stone_bricks" -> true;
			default -> false;
		};
	}

	/** 纯函数：苔藓侵蚀概率 = erosionRate × (1 - protectionHeat)，clamp [0,1]。 */
	static double erosionChance(double erosionRate, double protectionHeat) {
		return erosionRate * Math.clamp(1.0 - protectionHeat, 0.0, 1.0);
	}

	/** 纯函数：苔藓退化概率 = (1 - protectionHeat)，clamp [0,1]。 */
	static double degradeChance(double protectionHeat) {
		return Math.clamp(1.0 - protectionHeat, 0.0, 1.0);
	}

	/** 纯列扫描：从顶部向下找第一个「空气/可替换 + 下方实心 + 密闭」的 spot；找不到返回 null。
	 *  表面格经 isSkyOpen 快路径判可达（露天）后继续下钻，直到地下密闭腔体。 */
	private static BlockPos findEnclosedFloor(ServerLevel level, int x, int z, EcoSpec spec) {
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = top - 1; y >= top - SCAN_DEPTH && y >= level.getMinY(); y--) {
			cursor.set(x, y, z);
			BlockState state = level.getBlockState(cursor);
			if (!(state.isAir() || state.canBeReplaced()) || state.is(Blocks.SNOW)) {
				continue;
			}
			if (!state.getFluidState().isEmpty()) {
				continue; // 水下不算密闭地板
			}
			if (!level.getBlockState(cursor.below()).isSolid()) {
				continue;
			}
			if (Reachability.isReachable(level, cursor, spec.reachability.floodRadius)) {
				continue; // 露天 → 不属于密闭空间，继续往下找
			}
			return cursor.immutable();
		}
		return null;
	}

	/** 种源扩散：从密闭空间局部区域的现有品种集合中，筛出图案可放置的目标品种。
	 *  类选择器（flower/grass/fern/vine/cactus）按类别匹配现有品种——图案写 flower 时，区域内已有的任意花可扩散；
	 *  具体 ID（cave_vines/glow_lichen/moss_block 等）需该方块本身已存在。 */
	static List<Block> seedsFor(Set<Block> present, List<String> plants) {
		if (plants == null || plants.isEmpty()) {
			return List.of();
		}
		List<Block> seeds = new ArrayList<>();
		for (String id : plants) {
			java.util.function.Predicate<Block> selector = EcosystemEngine.floraFilter(id);
			if (selector != null) {
				for (Block block : present) {
					if (selector.test(block) && !seeds.contains(block)) {
						seeds.add(block);
					}
				}
			} else {
				Block block = resolveBlock(id);
				if (block != null && present.contains(block) && !seeds.contains(block)) {
					seeds.add(block);
				}
			}
		}
		return seeds;
	}

	/** 扫描密闭空间（地板所在腔体）内的植物品种集合。
	 *  3D BFS 从地板出发，沿空气/可替换/植物格遍历，实心墙阻断——只收集同一密闭腔体内的种源，
	 *  不越界到腔体外（薄墙外的植物不算种源）。 */
	private static Set<Block> scanSeedSpecies(ServerLevel level, BlockPos floor) {
		Set<Block> present = new HashSet<>();
		Set<Long> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(floor.immutable());
		visited.add(floor.asLong());
		int minX = floor.getX() - SEED_RADIUS;
		int maxX = floor.getX() + SEED_RADIUS;
		int minZ = floor.getZ() - SEED_RADIUS;
		int maxZ = floor.getZ() + SEED_RADIUS;
		int minY = floor.getY();
		int maxY = Math.min(floor.getY() + SEED_HEIGHT, level.getMaxY());
		while (!queue.isEmpty()) {
			BlockPos cur = queue.poll();
			for (Direction dir : Direction.values()) {
				BlockPos next = cur.relative(dir);
				if (next.getX() < minX || next.getX() > maxX) continue;
				if (next.getZ() < minZ || next.getZ() > maxZ) continue;
				if (next.getY() < minY || next.getY() > maxY) continue;
				if (!visited.add(next.asLong())) continue;
				BlockState state = level.getBlockState(next);
				Block block = state.getBlock();
				if (block != Blocks.AIR && EcosystemEngine.plantCategory(block) != null) {
					present.add(block);
				}
				if (state.isAir() || state.canBeReplaced() || EcosystemEngine.plantCategory(block) != null) {
					queue.add(next); // 空气/可替换/植物 → 属腔体，继续遍历；实心 → 墙，阻断
				}
			}
		}
		return present;
	}

	/** 放地板植物：单格或多格（DoublePlantBlock）目标，canSurvive 校验。 */
	private static int growFloor(ServerLevel level, BlockPos floor, List<Block> plants,
	                             EcosystemEngine.Budget budget, Random rng) {
		if (plants == null || plants.isEmpty()) {
			return 0;
		}
		Block plant = plants.get(rng.nextInt(plants.size()));
		if (plant instanceof DoublePlantBlock doublePlant) {
			BlockState aboveState = level.getBlockState(floor.above());
			boolean upperSpace = (aboveState.isAir() || aboveState.canBeReplaced())
				&& aboveState.getFluidState().isEmpty();
			if (!upperSpace) {
				return 0;
			}
			BlockState lower = doublePlant.defaultBlockState()
				.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
			BlockState upper = doublePlant.defaultBlockState()
				.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
			if (!lower.canSurvive(level, floor)) {
				return 0;
			}
			level.setBlock(floor, lower, Block.UPDATE_CLIENTS);
			level.setBlock(floor.above(), upper, Block.UPDATE_CLIENTS);
			budget.add(2);
			return 1;
		}
		BlockState state = plant.defaultBlockState();
		if (state.canSurvive(level, floor) && level.getBlockState(floor).isAir()) {
			level.setBlock(floor, state, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}

	/** 洞顶垂藤：从地板沿腔体上扫，找第一个实心格（洞顶/天花板），在其下方挂植物。 */
	private static int growCeiling(ServerLevel level, BlockPos floor, List<Block> plants,
	                               EcosystemEngine.Budget budget, Random rng) {
		if (plants == null || plants.isEmpty()) {
			return 0;
		}
		Block vine = plants.get(rng.nextInt(plants.size()));
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = floor.getY() + 1; y <= floor.getY() + SCAN_DEPTH; y++) {
			cursor.set(floor.getX(), y, floor.getZ());
			BlockState state = level.getBlockState(cursor);
			if (state.isAir() || state.canBeReplaced()) {
				continue; // 仍在腔体内
			}
			if (state.isSolid()) {
				BlockPos spot = cursor.below();
				BlockState vineState = vine.defaultBlockState();
				if (vineState.canSurvive(level, spot) && level.getBlockState(spot).isAir()) {
					level.setBlock(spot, vineState, Block.UPDATE_CLIENTS);
					budget.add(1);
					return 1;
				}
			}
			break; // 非空气非实心（如含水）→ 停
		}
		return 0;
	}

	/** 洞壁贴面：在腔体内找有实心邻面的格，放置 MultifaceBlock（如 glow_lichen）。 */
	private static int growWall(ServerLevel level, BlockPos floor, List<Block> plants,
	                            EcosystemEngine.Budget budget, Random rng) {
		if (plants == null || plants.isEmpty()) {
			return 0;
		}
		Block lichen = plants.get(rng.nextInt(plants.size()));
		BlockPos wall = findWallSpot(level, floor);
		if (wall == null) {
			return 0;
		}
		BlockState state = lichenStateOnWall(level, wall, lichen);
		if (state != null && level.getBlockState(wall).isAir()) {
			level.setBlock(wall, state, Block.UPDATE_CLIENTS);
			budget.add(1);
			return 1;
		}
		return 0;
	}

	/** 从地板沿腔体向上扫，找第一个有实心邻面的腔体格（含洞顶）；出腔体仍无则 null。 */
	private static BlockPos findWallSpot(ServerLevel level, BlockPos floor) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = floor.getY() + 1; y <= floor.getY() + SCAN_DEPTH; y++) {
			cursor.set(floor.getX(), y, floor.getZ());
			BlockState state = level.getBlockState(cursor);
			if (!(state.isAir() || state.canBeReplaced())) {
				return null; // 出了腔体（到洞顶/岩层），没找到壁面
			}
			for (Direction dir : Direction.values()) {
				if (MultifaceBlock.canAttachTo(level, cursor, dir)) {
					return cursor.immutable();
				}
			}
		}
		return null;
	}

	/** 计算洞壁贴面状态：找该格一个实心邻面，返回带该面的状态；无贴面返回 null。 */
	private static BlockState lichenStateOnWall(ServerLevel level, BlockPos pos, Block lichen) {
		for (Direction dir : Direction.values()) {
			if (MultifaceBlock.canAttachTo(level, pos, dir)) {
				return lichen.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(dir), true);
			}
		}
		return null;
	}

	/** 解析图案条目：类选择器 → 默认方块 ID → 注册表；具体 ID 直接走注册表。 */
	private static Block resolveBlock(String id) {
		String blockId = selectorBlock(id);
		if (blockId == null) {
			blockId = id;
		}
		Identifier identifier = Identifier.tryParse(blockId);
		if (identifier == null) {
			return null;
		}
		Block block = BuiltInRegistries.BLOCK.getValue(identifier);
		return block == Blocks.AIR ? null : block;
	}

	/** 苔藓块演化（骨粉式扩散，不凭空产生）：湿度≥erosionHumidity 时从现有 moss_block/moss_carpet
	 *  种源向相邻 moss_replaceable 暴露面扩散；湿度<degradeHumidity 时 moss_block → stone。
	 *  概率受 protectionHeat 抑制。无种源不产生新苔藓。 */
	private static int mossEvolution(ServerLevel level, LevelChunk chunk, double humidity,
	                                 EcoSpec.EnclosedSpaceSpec.MossEvolutionSpec moss,
	                                 double protectionHeat, java.util.List<BlockPos> sealedFloors,
	                                 EcosystemEngine.Budget budget, Random rng) {
		int changes = 0;
		double erosion = erosionChance(moss.erosionRate, protectionHeat);
		double degrade = degradeChance(protectionHeat);
		// 种源：从随机密封地板附近找现有 moss_block/moss_carpet
		BlockPos seed = sealedFloors.isEmpty()
			? null : findMossSeedNear(level, sealedFloors.get(rng.nextInt(sealedFloors.size())));
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < moss.maxPerPass && !budget.spent(); attempt++) {
			// 扩散（骨粉式）：有种源 + 湿度够 → 向相邻可侵蚀暴露面长一格
			if (seed != null && humidity >= moss.erosionHumidity) {
				BlockPos target = findAdjacentErodableSurface(level, seed);
				if (target != null && rng.nextDouble() < erosion) {
					level.setBlock(target, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					budget.add(1);
					changes++;
					seed = target.immutable(); // 新苔藓继续当种源
					continue;
				}
			}
			// 退化：随机列扫 moss_block → stone（干燥时苔藓死亡）
			if (humidity < moss.degradeHumidity) {
				int x = minX + rng.nextInt(16);
				int z = minZ + rng.nextInt(16);
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				for (int y = top; y > top - SCAN_DEPTH && y >= level.getMinY(); y--) {
					cursor.set(x, y, z);
					if (level.getBlockState(cursor).is(Blocks.MOSS_BLOCK) && rng.nextDouble() < degrade) {
						level.setBlock(cursor, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
						budget.add(1);
						changes++;
						break;
					}
				}
			}
		}
		return changes;
	}

	/** 从密封地板附近找现有 moss 种源（moss_block 或 moss_carpet）；找不到返回 null。 */
	private static BlockPos findMossSeedNear(ServerLevel level, BlockPos floor) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -SEED_RADIUS; dx <= SEED_RADIUS; dx++) {
			for (int dz = -SEED_RADIUS; dz <= SEED_RADIUS; dz++) {
				for (int dy = 0; dy <= SEED_HEIGHT; dy++) {
					cursor.set(floor.getX() + dx, floor.getY() + dy, floor.getZ() + dz);
					BlockState state = level.getBlockState(cursor);
					if (state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.MOSS_CARPET)) {
						return cursor.immutable();
					}
				}
			}
		}
		return null;
	}

	/** 从种源找相邻 moss_replaceable 且自身有暴露面（空气/苔藓/可替换朝外）的格，可被侵蚀成 moss_block。 */
	private static BlockPos findAdjacentErodableSurface(ServerLevel level, BlockPos seed) {
		for (Direction dir : Direction.values()) {
			BlockPos neighbor = seed.relative(dir);
			BlockState state = level.getBlockState(neighbor);
			boolean erodable = state.is(BlockTags.MOSS_REPLACEABLE)
				|| isMossErodableId(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
			if (!erodable) {
				continue;
			}
			for (Direction face : Direction.values()) {
				BlockState exposed = level.getBlockState(neighbor.relative(face));
				if (exposed.isAir() || exposed.is(Blocks.MOSS_BLOCK) || exposed.canBeReplaced()) {
					return neighbor;
				}
			}
		}
		return null;
	}
}
