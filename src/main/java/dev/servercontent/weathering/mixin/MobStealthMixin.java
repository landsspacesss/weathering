package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.eco.EcoSpec;
import dev.servercontent.weathering.stealth.StealthContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 受击后 searchTicks 内无目标时，朝攻击者方向警戒张望（找不到就不追，超时自然恢复游荡）。 */
@Mixin(Mob.class)
public abstract class MobStealthMixin {

	@Inject(method = "tick()V", at = @At("HEAD"))
	private void weathering$hurtAwareness(CallbackInfo ci) {
		Mob mob = (Mob) (Object) this;
		if (mob.getTarget() != null) {
			return; // 已有目标，交给正常追击
		}
		EcoSpec.StealthSpec s = StealthContext.get(mob.level().getServer());
		if (s == null || !s.enabled || !s.hurtSearchEnabled) {
			return;
		}
		LivingEntity last = mob.getLastHurtByMob();
		if (!(last instanceof net.minecraft.server.level.ServerPlayer player)) {
			return;
		}
		Level level = mob.level();
		if (level.getGameTime() - mob.getLastHurtByMobTimestamp() > s.searchTicks) {
			return; // 超过警戒时长，恢复游荡
		}
		mob.getLookControl().setLookAt(player); // 原地警戒转向攻击者方向
	}
}
