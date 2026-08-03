package dev.servercontent.weathering.animal;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/**
 * 将 AnimalData 按实体存储到持久化数据中（键 weathering:animal_data）。
 *
 * <p>实体附件随实体存档序列化（Fabric 自动处理），无需像区块那样 markUnsaved。
 */
public final class AnimalDataStorage {
	private static final Identifier ANIMAL_DATA_ID = Identifier.fromNamespaceAndPath("weathering", "animal_data");
	private static boolean registered;
	private static AttachmentType<CompoundTag> animalData;

	private AnimalDataStorage() {
	}

	/** 注册持久化附件。幂等；须在 onInitialize 调用。 */
	public static synchronized void register() {
		if (!registered) {
			animalData = AttachmentRegistry.createPersistent(ANIMAL_DATA_ID, CompoundTag.CODEC);
			registered = true;
		}
	}

	private static AttachmentType<CompoundTag> type() {
		if (!registered) {
			register();
		}
		return animalData;
	}

	public static boolean contains(Entity entity) {
		return ((AttachmentTarget) entity).getAttached(type()) != null;
	}

	public static AnimalData get(Entity entity) {
		CompoundTag data = ((AttachmentTarget) entity).getAttached(type());
		return data != null ? AnimalData.fromNbt(data) : new AnimalData();
	}

	public static void put(Entity entity, AnimalData data) {
		((AttachmentTarget) entity).setAttached(type(), data.toNbt());
	}
}
