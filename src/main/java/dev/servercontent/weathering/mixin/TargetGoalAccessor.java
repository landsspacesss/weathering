package dev.servercontent.weathering.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 暴露 TargetGoal.mob（父类字段，@Shadow 对继承字段定位失败，改用 accessor）。 */
@Mixin(TargetGoal.class)
public interface TargetGoalAccessor {
	@Accessor("mob")
	Mob weathering$mob();
}
