package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalEcologyHooks;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TallFlowerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.EnumSet;
import java.util.List;

/** 觅食：饱食低于阈值时找附近草/花走过去吃，真实消费植物、扣 pastureHealth、回饱食。 */
public final class ForageGoal extends Goal {
	private final Animal animal;
	private BlockPos target;
	private int scanTimer;
	private int cooldown;

	public ForageGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return false;
		}
		if (animal.level().getOverworldClockTime() % 24000L >= 13000L) {
			return false; // 夜晚不觅食
		}
		String speciesId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString();
		if (!b.isForager(speciesId)) {
			return false;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		double eatThreshold = b.forage.eatThreshold;
		if (b.genetics.enabled) {
			eatThreshold = AnimalGenetics.appetiteThreshold(
				data.appetitePhenotype(), b.genetics.appetiteMin, b.genetics.appetiteMax);
		}
		if (data.satiety >= eatThreshold) {
			return false;
		}
		if (cooldown > 0) {
			cooldown--;
			return false;
		}
		if (--scanTimer > 0) {
			return target != null;
		}
		scanTimer = b.forage.scanIntervalTicks;
		int radius = b.forage.radius;
		if (b.genetics.enabled) {
			radius += AnimalGenetics.sensesBonus(data.sensesPhenotype(), b.genetics.sensesRadiusMax);
		}
		List<String> diet = (b.diet != null && b.diet.enabled) ? b.diet.foods.get(speciesId) : null;
		target = findPlant(radius, b.forage.eatsMoss, diet);
		return target != null;
	}

	@Override
	public void start() {
		moveTo();
	}

	@Override
	public void tick() {
		if (target == null) {
			return;
		}
		if (animal.level().getBlockState(target).isAir()) {
			target = null;
			return;
		}
		double distSqr = animal.distanceToSqr(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
		if (distSqr < 2.5) {
			eat();
			EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
			cooldown = b != null ? b.forage.cooldownTicks : 100;
			target = null;
		} else {
			moveTo();
		}
	}

	private void moveTo() {
		if (target != null) {
			animal.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
		}
	}

	private void eat() {
		ServerLevel level = (ServerLevel) animal.level();
		BlockState state = level.getBlockState(target);
		Block block = state.getBlock();
		if (!matches(state, PlantKind.MOSS) && !matches(state, PlantKind.GRASS)
			&& !matches(state, PlantKind.FLOWER) && !matches(state, PlantKind.BERRY)
			&& !isCrop(state)) {
			return;
		}
		if (isCrop(state)) {
			// 吃作物：降到 AGE 0（非破坏，保留农田方块）
			level.setBlock(target, state.setValue(net.minecraft.world.level.block.CropBlock.AGE, 0), Block.UPDATE_CLIENTS);
		} else if (block == Blocks.SWEET_BERRY_BUSH) {
			// 狐狸吃甜浆果：丛保留，降到 age 1（不摧毁）
			level.setBlock(target, state.setValue(SweetBerryBushBlock.AGE, 1), Block.UPDATE_CLIENTS);
		} else {
			if (block instanceof DoublePlantBlock) {
				DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
				BlockPos other = half == DoubleBlockHalf.UPPER ? target.below() : target.above();
				level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			level.setBlock(target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
		AnimalData data = AnimalDataStorage.get(animal);
		if (b != null) {
			data.satiety = SatietyModel.restore(data.satiety, b.forage.eatRestore);
		}
		AnimalDataStorage.put(animal, data);
		if (block != Blocks.SWEET_BERRY_BUSH) {
			AnimalEcologyHooks.onForageEat(level, target); // 浆果不算牧场
		}
		// 吃草动画 + 音效 + 被吃方块破碎粒子（同原版吃草）
		level.broadcastEntityEvent(animal, EntityEvent.EAT_GRASS);
		animal.playSound(SoundEvents.GENERIC_EAT.value(), 0.5F, 0.9F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
			target.getX() + 0.5, target.getY() + 0.3, target.getZ() + 0.5,
			5, 0.2, 0.1, 0.2, 0.1);
	}

	private BlockPos findPlant(int radius, boolean eatsMoss, List<String> diet) {
		ServerLevel level = (ServerLevel) animal.level();
		BlockPos origin = animal.blockPosition();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		// 有物种饮食配置：只找该物种可食的食物方块（原版标签或 weathering 伪标签），
		// 按条目顺序依次扫描，首个命中的条目命中即返回。
		if (diet != null && !diet.isEmpty()) {
			for (String entry : diet) {
				BlockPos found = scanForDiet(level, cursor, origin, radius, entry);
				if (found != null) {
					return found;
				}
			}
			return null;
		}
		// 狐狸：只吃成熟甜浆果丛（仅当饮食配置省略 fox 时才会走到这里；
		// 默认配置里 fox 有 diet（weathering:berry + minecraft:small_flowers），走上面的饮食路径）
		if (animal instanceof Fox) {
			return scan(level, cursor, origin, radius, PlantKind.BERRY);
		}
		if (eatsMoss) {
			BlockPos found = scan(level, cursor, origin, radius, PlantKind.MOSS);
			if (found != null) {
				return found;
			}
		}
		BlockPos found = scan(level, cursor, origin, radius, PlantKind.GRASS);
		if (found != null) {
			return found;
		}
		return scan(level, cursor, origin, radius, PlantKind.FLOWER);
	}

	private BlockPos scan(ServerLevel level, BlockPos.MutableBlockPos cursor, BlockPos origin, int radius, PlantKind kind) {
		// 随机化扫描起点并环绕：让不同动物选中不同食物方块，
		// 避免所有 forager 都挤同一个「首匹配」方块（跨物种扎堆）。
		int span = radius * 2 + 1;
		int startX = animal.getRandom().nextInt(span) - radius;
		int startZ = animal.getRandom().nextInt(span) - radius;
		for (int i = 0; i < span; i++) {
			int dx = wrapOffset(startX + i, radius);
			for (int j = 0; j < span; j++) {
				int dz = wrapOffset(startZ + j, radius);
				for (int dy = -2; dy <= 2; dy++) {
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					BlockState state = level.getBlockState(cursor);
					if (matches(state, kind)) {
						return cursor.immutable();
					}
				}
			}
		}
		return null;
	}

	/** 按单个饮食条目扫描周围立方体：随机化起点 + 环绕（同 scan），返回首个匹配方块。 */
	private BlockPos scanForDiet(ServerLevel level, BlockPos.MutableBlockPos cursor, BlockPos origin, int radius, String entry) {
		int span = radius * 2 + 1;
		int startX = animal.getRandom().nextInt(span) - radius;
		int startZ = animal.getRandom().nextInt(span) - radius;
		for (int i = 0; i < span; i++) {
			int dx = wrapOffset(startX + i, radius);
			for (int j = 0; j < span; j++) {
				int dz = wrapOffset(startZ + j, radius);
				for (int dy = -2; dy <= 2; dy++) {
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					BlockState state = level.getBlockState(cursor);
					if (matchesDiet(state, entry)) {
						return cursor.immutable();
					}
				}
			}
		}
		return null;
	}

	/** 饮食条目匹配：weathering 伪标签（grass/berry）按方块 ID 判定；其余按原版方块标签判定。 */
	private static boolean matchesDiet(BlockState state, String entry) {
		String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		if (DietMatcher.isWeatheringPseudoTag(entry)) {
			if ("weathering:grass".equals(entry)) {
				return DietMatcher.matchesGrassKind(id);
			}
			if ("weathering:berry".equals(entry)) {
				return DietMatcher.matchesBerryKind(id)
					&& state.getValue(SweetBerryBushBlock.AGE) >= 3;
			}
			return false;
		}
		// 原版方块标签
		TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, Identifier.parse(entry));
		return state.is(tagKey);
	}

	private static boolean isCrop(BlockState state) {
		return state.getBlock() instanceof net.minecraft.world.level.block.CropBlock;
	}

	static int wrapOffset(int v, int radius) {
		int span = radius * 2 + 1;
		int offset = ((v + radius) % span + span) % span;
		return offset - radius;
	}

	private static boolean matches(BlockState state, PlantKind kind) {
		Block block = state.getBlock();
		switch (kind) {
			case BERRY: return block == Blocks.SWEET_BERRY_BUSH && state.getValue(SweetBerryBushBlock.AGE) >= 3;
			case MOSS: return block == Blocks.MOSS_BLOCK || block == Blocks.MOSS_CARPET;
			case GRASS: return block == Blocks.SHORT_GRASS || block == Blocks.TALL_GRASS
				|| block == Blocks.FERN || block == Blocks.LARGE_FERN;
			case FLOWER: return block instanceof FlowerBlock || block instanceof TallFlowerBlock;
			default: return false;
		}
	}

	private enum PlantKind {
		MOSS, GRASS, FLOWER, BERRY
	}
}
