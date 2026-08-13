package dev.servercontent.weathering.mixin;

import dev.servercontent.weathering.stealth.MonsterStealth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 植被概率遮蔽：怪物锁敌玩家时，路径植被可能使其"本次看不见"，概率由 MonsterStealth 决定。 */
@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsMixin {

	@Inject(method = "test(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z",
			at = @At("HEAD"), cancellable = true)
	private void weathering$vegetationCamo(ServerLevel level, LivingEntity attacker, LivingEntity target,
			CallbackInfoReturnable<Boolean> cir) {
		if (!(target instanceof ServerPlayer player) || !(attacker instanceof Mob mob)) {
			return; // 非玩家目标/非 mob 攻击者：走原版，零开销
		}
		if (MonsterStealth.shouldBlockTarget(level, mob, player)) {
			cir.setReturnValue(false); // 本次被植被遮挡，怪物看不见
		}
	}
}
