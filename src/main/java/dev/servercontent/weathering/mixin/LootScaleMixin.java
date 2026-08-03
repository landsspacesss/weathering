package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.AnimalGenetics;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Consumer;

/** 体型基因 → 死亡掉落量乘子（仅 Animal + 有基因）。require=0 软注入。 */
@Mixin(LivingEntity.class)
public abstract class LootScaleMixin {
	@ModifyArg(
		method = "dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;ZLnet/minecraft/resources/ResourceKey;Ljava/util/function/Consumer;)V",
		at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;JLjava/util/function/Consumer;)V"),
		index = 2,
		require = 0)
	private Consumer<ItemStack> weathering$scaleLoot(Consumer<ItemStack> consumer) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!(self instanceof Animal animal)) {
			return consumer;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(animal.level().getServer());
		if (b == null || !b.enabled || !b.genetics.enabled) {
			return consumer;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		double multiplier = AnimalGenetics.sizeLootMultiplier(data.sizePhenotype(), b.genetics.sizeLootMin, b.genetics.sizeLootMax);
		if (Math.abs(multiplier - 1.0) < 1e-6) {
			return consumer;
		}
		return stack -> {
			if (stack == null || stack.isEmpty()) {
				consumer.accept(stack);
				return;
			}
			int count = (int) Math.round(stack.getCount() * multiplier);
			if (count > 0) {
				consumer.accept(stack.copyWithCount(count));
			}
		};
	}
}
