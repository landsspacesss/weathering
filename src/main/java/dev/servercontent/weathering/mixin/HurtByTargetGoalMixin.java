package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.eco.EcoSpec;
import dev.servercontent.weathering.stealth.MonsterStealth;
import dev.servercontent.weathering.stealth.StealthContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 受击搜索：怪物被玩家攻击后不虚空锁敌，先转向警戒，由主动索敌（带植被遮蔽）决定是否追击。 */
@Mixin(HurtByTargetGoal.class)
public abstract class HurtByTargetGoalMixin {

	@Inject(method = "start()V", at = @At("HEAD"), cancellable = true)
	private void weathering$hurtSearch(CallbackInfo ci) {
		Mob mob = ((TargetGoalAccessor) (Object) this).weathering$mob();
		LivingEntity last = mob.getLastHurtByMob();
		if (!(last instanceof ServerPlayer player)) {
			return; // 非玩家攻击者：走原版复仇
		}
		EcoSpec.StealthSpec s = StealthContext.get(mob.level().getServer());
		if (s == null || !s.enabled || !s.hurtSearchEnabled) {
			return;
		}
		if (!MonsterStealth.inScope(mob, s.targetScope)) {
			return;
		}
		ServerLevel level = (ServerLevel) mob.level();
		// 只有植被遮挡导致怪物"看不见"攻击者时才进入警戒搜索；看得见/近身 → 走原版复仇锁定
		if (!MonsterStealth.shouldBlockTarget(level, mob, player)) {
			return;
		}
		// 惊动：停下 + 转向攻击者方向（"在找"的视觉表现），但不虚空锁定
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(player);
		ci.cancel(); // 不调用原 start() 的 setTarget(lastHurtByMob)
	}
}
