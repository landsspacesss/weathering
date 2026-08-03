package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.animal.BehaviorContext;
import dev.servercontent.weathering.eco.EcoSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 掉落鸡蛋存活超过 minAgeTicks 无人拾取 → 概率孵化小鸡。require=0 软注入。 */
@Mixin(ItemEntity.class)
public abstract class EggHatchMixin {
	@Inject(method = "tick", at = @At("HEAD"), require = 0)
	private void weathering$maybeHatch(CallbackInfo ci) {
		ItemEntity item = (ItemEntity) (Object) this;
		if (item.isRemoved() || !item.getItem().is(Items.EGG)) {
			return;
		}
		EcoSpec.BehaviorSpec b = BehaviorContext.get(item.level().getServer());
		if (b == null || !b.enabled || b.eggHatch == null || !b.eggHatch.enabled) {
			return;
		}
		if (item.getAge() < b.eggHatch.minAgeTicks) {
			return;
		}
		// 到龄：概率孵化小鸡，鸡蛋总是消失
		if (item.level() instanceof ServerLevel level) {
			if (level.getRandom().nextDouble() < b.eggHatch.chance) {
				Chicken chick = EntityTypes.CHICKEN.create(level, EntitySpawnReason.NATURAL);
				if (chick != null) {
					chick.setBaby(true);
					chick.snapTo(item.getX(), item.getY(), item.getZ(), 0.0F, 0.0F);
					level.tryAddFreshEntityWithPassengers(chick);
				}
			}
		}
		item.discard();
	}
}
