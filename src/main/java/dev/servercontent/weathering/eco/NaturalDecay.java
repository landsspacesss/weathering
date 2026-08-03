package dev.servercontent.weathering.eco;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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

import java.util.Random;

/**
 * 自然腐化：久旱时野生植物枯萎凋零。
 * 只移除自然植物（矮花/高花/短草/蕨/苔藓地毯），受 protectionHeat 抑制。
 */
public final class NaturalDecay {
	private NaturalDecay() {
	}

	/** 腐化决策结果：是否触发、触发概率（已乘保护热抑制）、单次移除数。 */
	public record DecayMode(boolean active, double chance, int maxRemovals) {
	}

	/**
	 * 纯决策：根据状态/配置决定是否腐化。过密优先，其次过牧，再次干旱。
	 * 过密要求 densityTarget > 0；过牧即使目标被啃食压制到 0 也触发（用温和的 eatRate）。
	 */
	public static DecayMode evaluate(EcoCell cell, EcoSpec spec, int existing, int densityTarget) {
		EcoSpec.DecaySpec decay = spec.decay;
		if (decay == null || !decay.enabled) {
			return new DecayMode(false, 0.0, 0);
		}
		EcoSpec.GrazingSpec grazing = spec.animals != null ? spec.animals.grazing : null;
		boolean overcrowded = densityTarget > 0 && existing >= densityTarget;
		boolean drought = cell.moistureStress >= decay.minMoistureStress;
		boolean overgrazed = grazing != null && cell.grazingStress >= grazing.minStressToDecay;
		if (!overcrowded && !drought && !overgrazed) {
			return new DecayMode(false, 0.0, 0);
		}
		double protection = 1.0 - cell.protectionHeat;
		if (overcrowded) {
			return new DecayMode(true, decay.rate * 10.0 * protection, decay.maxRemovals);
		}
		if (overgrazed) {
			return new DecayMode(true, grazing.eatRate * protection, grazing.maxRemovals);
		}
		return new DecayMode(true, decay.rate * protection, 1);
	}

	/** 纯函数：ambient 单株腐化概率（已乘保护热抑制）；decay 为 null 时 0。 */
	public static double ambientPerPlantChance(EcoSpec.DecaySpec decay, EcoCell cell) {
		if (decay == null || !decay.enabled) {
			return 0.0;
		}
		return decay.ambientPerPlant * (1.0 - cell.protectionHeat);
	}

	/**
	 * 自然腐化：干旱或过密（existing ≥ densityTarget）或过牧时野生植物凋零。
	 * 过密时一次移除 maxRemovals 棵（比生长稍狠），形成「长满→腐化→再长」的荣枯振荡。
	 * 不适群系中的 alien 植物会被优先移除（腐化更快）。
	 * 无论条件腐化是否触发，最后都累加一次全局随机腐化（ambient）。
	 */
	public static int apply(ServerLevel level, LevelChunk chunk, EcoCell cell,
	                        EcoSpec spec, EcosystemEngine.Budget budget,
	                        EcoSpec.Archetype archetype,
	                        int existing, int densityTarget) {
		if (budget.spent()) {
			return 0;
		}
		int removed = 0;
		DecayMode mode = evaluate(cell, spec, existing, densityTarget);
		if (mode.active() && mode.chance() > 0.0 && level.getRandom().nextDouble() < mode.chance()) {
			Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ level.getGameTime());
			for (int i = 0; i < mode.maxRemovals() && !budget.spent(); i++) {
				BlockPos target = findVegetationToDecay(level, chunk, rng, archetype);
				if (target == null) {
					break;
				}
				removeVegetation(level, target);
				budget.add(1);
				removed++;
			}
		}
		removed += applyAmbient(level, chunk, cell, spec, budget);
		return removed;
	}

	/** ambient 腐化：每 pass roll ambientChance，命中则扫描地表带所有可腐化植物各 roll。 */
	private static int applyAmbient(ServerLevel level, LevelChunk chunk, EcoCell cell, EcoSpec spec,
	                                EcosystemEngine.Budget budget) {
		EcoSpec.DecaySpec decay = spec.decay;
		if (decay == null || !decay.enabled || decay.ambientChance <= 0.0 || budget.spent()) {
			return 0;
		}
		if (level.getRandom().nextDouble() >= decay.ambientChance) {
			return 0;
		}
		double perPlant = ambientPerPlantChance(decay, cell);
		if (perPlant <= 0.0) {
			return 0;
		}
		Random rng = new Random(EcosystemEngine.seed(chunk.getPos()) ^ level.getGameTime() ^ 0x0A7B1E57L);
		int removed = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16 && !budget.spent(); x++) {
			for (int z = 0; z < 16; z++) {
				if (budget.spent()) {
					return removed;
				}
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + x, minZ + z);
				for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
					cursor.set(minX + x, y, minZ + z);
					if (!isDecayable(level.getBlockState(cursor).getBlock())) {
						continue;
					}
					if (rng.nextDouble() < perPlant) {
						removeVegetation(level, cursor.immutable());
						budget.add(1);
						removed++;
					}
					break; // 每列最多移除一株
				}
			}
		}
		return removed;
	}

	private static BlockPos findVegetationToDecay(ServerLevel level, LevelChunk chunk, Random rng,
	                                              EcoSpec.Archetype archetype) {
		// 先找 alien 植物（不适群系中的外来者优先腐化）。
		if (!archetype.alienPlants.isEmpty()) {
			BlockPos alien = findMatching(level, chunk, rng,
				block -> archetype.alienPlants.contains(EcosystemEngine.plantCategory(block)));
			if (alien != null) {
				return alien;
			}
		}
		return findMatching(level, chunk, rng, NaturalDecay::isDecayable);
	}

	private static BlockPos findMatching(ServerLevel level, LevelChunk chunk, Random rng,
	                                     java.util.function.Predicate<Block> predicate) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int attempt = 0; attempt < 16; attempt++) {
			int x = minX + rng.nextInt(16);
			int z = minZ + rng.nextInt(16);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			for (int y = top + 1; y >= top - 5 && y >= level.getMinY(); y--) {
				cursor.set(x, y, z);
				if (predicate.test(level.getBlockState(cursor).getBlock())) {
					return cursor.immutable();
				}
			}
		}
		return null;
	}

	private static boolean isDecayable(Block block) {
		return EcosystemEngine.isSurfaceCategory(EcosystemEngine.plantCategory(block));
	}

	private static void removeVegetation(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		Block block = state.getBlock();
		if (block instanceof TallFlowerBlock) {
			DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
			BlockPos other = half == DoubleBlockHalf.UPPER ? pos.below() : pos.above();
			level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}
}
