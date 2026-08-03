package dev.servercontent.weathering.animal.goal;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 捕食者吃掉落肉：饱食低于阈值时找附近肉类吃掉，回饱食。 */
public final class EatMeatGoal extends Goal {
	private final Animal animal;
	private final Set<Item> meatItems = new HashSet<>();
	private ItemEntity target;
	private int scanTimer;

	public EatMeatGoal(Animal animal, List<String> meatItemIds) {
		this.animal = animal;
		// 优先用动物自己的食物标签（minecraft:<实体>_food，如 wolf_food/fox_food）
		String entityPath = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).getPath();
		Identifier ownTagId = Identifier.tryParse("minecraft:" + entityPath + "_food");
		boolean usedOwnTag = ownTagId != null && resolveTag(ownTagId);
		if (!usedOwnTag) {
			// 回退到配置的 items（支持 #标签 和 物品 ID）
			for (String id : meatItemIds) {
				if (id != null && id.startsWith("#")) {
					Identifier tagId = Identifier.tryParse(id.substring(1));
					if (tagId != null) {
						resolveTag(tagId);
					}
				} else {
					Identifier identifier = Identifier.tryParse(id);
					if (identifier != null && BuiltInRegistries.ITEM.containsKey(identifier)) {
						meatItems.add(BuiltInRegistries.ITEM.getValue(identifier));
					}
				}
			}
		}
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	/** 解析物品标签到 meatItems；返回是否加入了内容。 */
	private boolean resolveTag(Identifier tagId) {
		Registry<Item> registry = animal.level().registryAccess().lookupOrThrow(Registries.ITEM);
		int before = meatItems.size();
		for (Holder<Item> holder : registry.getTagOrEmpty(TagKey.create(Registries.ITEM, tagId))) {
			meatItems.add(holder.value());
		}
		return meatItems.size() > before;
	}

	@Override
	public boolean canUse() {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled || b.predatorMeat == null || !b.predatorMeat.enabled) {
			return false;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		if (data.satiety >= b.predatorMeat.eatSatiety) {
			return false;
		}
		if (--scanTimer > 0) {
			return target != null && target.isAlive();
		}
		scanTimer = b.predatorMeat.scanIntervalTicks;
		target = findMeat(b.predatorMeat.radius);
		return target != null;
	}

	@Override
	public void start() {
		moveTo();
	}

	@Override
	public void tick() {
		if (target == null || !target.isAlive()) {
			return;
		}
		double distSqr = animal.distanceToSqr(target);
		if (distSqr < 2.5) {
			eat();
			scanTimer = 0;
			target = null;
		} else if (animal.getNavigation().isDone()) {
			// 肉不可达（卡住）：清目标 + 冷却，避免立刻重锁同一块导致循环卡住
			EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
			target = null;
			scanTimer = b != null ? Math.max(b.predatorMeat.scanIntervalTicks * 2, 20) : 40;
		} else {
			moveTo();
		}
	}

	private void moveTo() {
		if (target != null) {
			animal.getNavigation().moveTo(target, 1.0);
		}
	}

	private void eat() {
		ServerLevel level = (ServerLevel) animal.level();
		EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
		AnimalData data = AnimalDataStorage.get(animal);
		if (b != null) {
			data.satiety = SatietyModel.restore(data.satiety, b.predatorMeat.eatRestore);
		}
		AnimalDataStorage.put(animal, data);
		// 肉在原位消失 + 嘴部啃食粒子（像叼着啃）
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.RED_MUSHROOM.defaultBlockState()),
			target.getX(), target.getY() + 0.2, target.getZ(), 3, 0.15, 0.1, 0.15, 0.05);
		target.discard();
		level.broadcastEntityEvent(animal, EntityEvent.EAT_GRASS);
		animal.playSound(SoundEvents.GENERIC_EAT.value(), 0.5F, 0.9F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.RED_MUSHROOM.defaultBlockState()),
			animal.getX(), animal.getEyeY() - 0.1, animal.getZ(), 4, 0.2, 0.1, 0.2, 0.1);
	}

	private ItemEntity findMeat(int radius) {
		if (meatItems.isEmpty()) {
			return null;
		}
		AABB box = animal.getBoundingBox().inflate(radius);
		List<ItemEntity> found = animal.level().getEntities(
			EntityTypeTest.forClass(ItemEntity.class), box,
			e -> meatItems.contains(e.getItem().getItem()));
		ItemEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (ItemEntity e : found) {
			double d = animal.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}
}
