package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.AnimalBehavior;
import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.animal.BehaviorGoals;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 懒注册行为 Goal + 饱食衰减 + 活力属性（Mob.tick HEAD，服务端）。 */
@Mixin(Mob.class)
public abstract class AnimalBehaviorMixin {
	@Shadow
	protected GoalSelector goalSelector;
	@Shadow
	protected GoalSelector targetSelector;

	@Unique
	private boolean weathering$goalsRegistered;
	@Unique
	private int weathering$tickCounter;

	@Inject(method = "tick", at = @At("HEAD"))
	private void weathering$onTick(CallbackInfo ci) {
		Mob mob = (Mob) (Object) this;
		if (mob.level().isClientSide() || !(mob instanceof Animal animal)) {
			return;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(mob.level().getServer());
		if (b == null || !b.enabled) {
			return;
		}
		if (!weathering$goalsRegistered) {
			weathering$goalsRegistered = true;
			AnimalBehavior.initialize(animal);
			// 宠物也走注册（狗能吃地上肉）；宠物内部野生行为由 BehaviorGoals 跳过
			BehaviorGoals.add(this.goalSelector, this.targetSelector, animal);
		}
		if (++weathering$tickCounter >= 20) {
			weathering$tickCounter = 0;
			AnimalBehavior.tick(animal, b);
		}
	}
}
