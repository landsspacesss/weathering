package dev.servercontent.weathering.animal;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;

/** 原版驯服宠物：跳过全部野生行为，保留原版宠物系统。 */
public final class BehaviorExempt {
	private BehaviorExempt() {
	}

	public static boolean isVanillaPet(Mob mob) {
		if (mob instanceof Wolf wolf && wolf.isTame()) return true;
		if (mob instanceof Cat cat && cat.isTame()) return true;
		if (mob instanceof Parrot parrot && parrot.isTame()) return true;
		if (mob instanceof AbstractHorse horse && horse.isTamed()) return true;
		if (mob instanceof Llama llama && llama.isTamed()) return true;
		return false;
	}
}
