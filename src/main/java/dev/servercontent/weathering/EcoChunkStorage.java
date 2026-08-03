package dev.servercontent.weathering;

import dev.servercontent.weathering.eco.EcoCell;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 将 EcoCell 按区块存储到持久化数据中（键 weathering:eco）。
 *
 * <p>MC 26.2 已移除 LevelChunk.getPersistentData()，改用 Fabric Attachment API
 * （LevelChunk 经 mixin 实现 AttachmentTarget）。附件值以 CompoundTag 持久化，
 * 随区块序列化时写入、加载时读回。
 */
public final class EcoChunkStorage {
	private static final Identifier ECO_CELL_ID = Identifier.fromNamespaceAndPath("weathering", "eco");
	private static boolean registered;
	private static AttachmentType<CompoundTag> ecoCell;

	private EcoChunkStorage() {
	}

	/** 注册持久化附件。幂等；须在 onInitialize 调用，确保 spawn 区块加载前附件类型已存在。 */
	public static synchronized void register() {
		if (!registered) {
			ecoCell = AttachmentRegistry.createPersistent(ECO_CELL_ID, CompoundTag.CODEC);
			registered = true;
		}
	}

	private static AttachmentType<CompoundTag> type() {
		if (!registered) {
			register();
		}
		return ecoCell;
	}

	public static EcoCell get(LevelChunk chunk) {
		CompoundTag data = ((AttachmentTarget) chunk).getAttached(type());
		if (data != null) {
			return EcoCell.fromNbt(data);
		}
		EcoCell cell = new EcoCell();
		cell.since = chunk.getLevel() == null ? 0L : chunk.getLevel().getGameTime();
		cell.lastPassTick = cell.since;
		return cell;
	}

	public static void put(LevelChunk chunk, EcoCell cell) {
		((AttachmentTarget) chunk).setAttached(type(), cell.toNbt());
		chunk.markUnsaved();
	}
}
