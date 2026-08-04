package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalBehavior;
import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.AnimalQuery;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.FavorModel;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.animal.goal.AutoBreedGoal;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 喂食回饱食+好感、繁殖遗传注入+冷却缩放+父母扣饱食、紫水晶片查询。 */
@Mixin(Animal.class)
public abstract class AnimalBreedingMixin {
	@Inject(method = "setInLove", at = @At("HEAD"))
	private void weathering$onSetInLove(@Nullable Player player, CallbackInfo ci) {
		Animal animal = (Animal) (Object) this;
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		data.satiety = SatietyModel.restore(data.satiety, b.satiety.feedRestore);
		if (player != null) {
			data.favor = FavorModel.addFavor(data.favor, player.getUUID(), b.favor.feedAmount);
		}
		AnimalDataStorage.put(animal, data);
	}

	@Inject(method = "finalizeSpawnChildFromBreeding", at = @At("HEAD"))
	private void weathering$onBreed(ServerLevel level, Animal partner, @Nullable AgeableMob offspring, CallbackInfo ci) {
		EcoSpec.BehaviorSpec b = BehaviorContext.get(level.getServer());
		if (b == null || !b.enabled || offspring == null) {
			return;
		}
		Animal mother = (Animal) (Object) this;
		AnimalData motherData = AnimalDataStorage.get(mother);
		AnimalData fatherData = AnimalDataStorage.get(partner);
		AnimalData childData = AnimalDataStorage.get(offspring);
		if (b.genetics.enabled) {
			AnimalGenetics.inherit(childData, motherData, fatherData, level.getRandom(),
				b.genetics.mutationRate, b.genetics.mutationMagnitude);
		}
		childData.satiety = SatietyModel.clamp01((motherData.satiety + fatherData.satiety) / 2.0);
		AnimalBehavior.applyColor((Animal) offspring, b);
		AnimalDataStorage.put(offspring, childData);

		motherData.satiety = SatietyModel.afterBreeding(motherData.satiety, b.satiety.breedingCost);
		fatherData.satiety = SatietyModel.afterBreeding(fatherData.satiety, b.satiety.breedingCost);
		AnimalDataStorage.put(mother, motherData);
		AnimalDataStorage.put(partner, fatherData);
	}

	@Redirect(method = "finalizeSpawnChildFromBreeding",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/Animal;setAge(I)V"))
	private void weathering$scaleCooldown(Animal mob, int age) {
		if (age != 6000) {
			mob.setAge(age);
			return;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled || !b.genetics.enabled) {
			mob.setAge(age);
			return;
		}
		AnimalData data = AnimalDataStorage.get(mob);
		double scale = AnimalGenetics.cooldownScale(data.fecundityPhenotype(), b.genetics.cooldownMin, b.genetics.cooldownMax);
		// 野生自然生育（AutoBreedGoal 发情）按物种冷却倍率再缩放；玩家喂食繁殖不受影响
		if (AutoBreedGoal.consumeWildBreeding(mob.getUUID(), mob.level().getGameTime())) {
			String id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
			scale *= b.autoBreed.cooldownMultiplierFor(id);
		}
		mob.setAge((int) (6000 * scale));
	}

	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void weathering$onMobInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Animal animal = (Animal) (Object) this;
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		ItemStack stack = player.getItemInHand(hand);
		Item queryItem = queryItem(b.queryItem);
		if (queryItem == null || !stack.is(queryItem)) {
			return;
		}
		if (player instanceof ServerPlayer sp) {
			AnimalQuery.send(sp, animal);
			cir.setReturnValue(InteractionResult.SUCCESS);
		}
	}

	/** 解析查询物品；非法/未知 ID 返回 null（查询禁用）。 */
	private static Item queryItem(String id) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier == null || !BuiltInRegistries.ITEM.containsKey(identifier)) {
			return null;
		}
		return BuiltInRegistries.ITEM.getValue(identifier);
	}
}
