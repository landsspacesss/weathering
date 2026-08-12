package dev.servercontent.weathering.animal;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 将 AnimalData 按实体存储到持久化数据中（键 weathering:animal_data）。
 *
 * <p>性能优化：get/put 走内存缓存，避免每 20 tick 每只动物的 NBT 序列化/反序列化往返
 * （11 基因 + satiety + lifeTicks + favor 图，全量 toNbt/fromNbt 开销大）。
 * 仅每 {@link #FLUSH_INTERVAL} 次 put 才把缓存落盘到持久化附件（崩溃最多丢几秒运行时状态，可接受）。
 */
public final class AnimalDataStorage {
	private static final Identifier ANIMAL_DATA_ID = Identifier.fromNamespaceAndPath("weathering", "animal_data");
	/** 每几次 put 落盘一次 NBT（约 5 秒，tick 每秒 1 次 put）。 */
	private static final int FLUSH_INTERVAL = 5;
	private static boolean registered;
	private static AttachmentType<CompoundTag> animalData;

	/** 实体 → 内存中的 AnimalData（避免每 tick NBT 解析）。弱键，实体回收自动清。 */
	private static final Map<Entity, AnimalData> CACHE = new WeakHashMap<>();
	/** 实体 → 距上次落盘的 put 次数。 */
	private static final Map<Entity, Integer> PUT_COUNT = new WeakHashMap<>();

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
		return CACHE.containsKey(entity) || ((AttachmentTarget) entity).getAttached(type()) != null;
	}

	public static AnimalData get(Entity entity) {
		AnimalData cached = CACHE.get(entity);
		if (cached != null) {
			return cached;
		}
		CompoundTag data = ((AttachmentTarget) entity).getAttached(type());
		AnimalData result = data != null ? AnimalData.fromNbt(data) : new AnimalData();
		CACHE.put(entity, result);
		return result;
	}

	public static void put(Entity entity, AnimalData data) {
		CACHE.put(entity, data);
		Integer n = PUT_COUNT.get(entity);
		int count = n == null ? 1 : n + 1;
		if (count >= FLUSH_INTERVAL) {
			PUT_COUNT.put(entity, 0);
			((AttachmentTarget) entity).setAttached(type(), data.toNbt());
		} else {
			PUT_COUNT.put(entity, count);
		}
	}
}
