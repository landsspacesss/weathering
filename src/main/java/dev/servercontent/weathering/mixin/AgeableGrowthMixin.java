package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalData;
import dev.servercontent.weathering.animal.AnimalDataStorage;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.SatietyModel;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 喂幼崽生长速度随饱食缩放（饿 → 长得慢）。 */
@Mixin(AgeableMob.class)
public abstract class AgeableGrowthMixin {
	@ModifyVariable(method = "ageUp(IZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private int weathering$scaledSeconds(int seconds) {
		if (seconds <= 0) {
			return seconds;
		}
		AgeableMob mob = (AgeableMob) (Object) this;
		if (!(mob instanceof Animal animal)) {
			return seconds;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled) {
			return seconds;
		}
		AnimalData data = AnimalDataStorage.get(animal);
		double factor = SatietyModel.growthFactor(data.satiety, b.satiety.growthSpeedMin, b.satiety.growthSpeedMax);
		return (int) (seconds * factor);
	}
}
