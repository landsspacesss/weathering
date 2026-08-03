package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 每只动物的持久数据：饱食 + 4 基因（各双等位）+ 好感度（按玩家）。 */
public final class AnimalData {
	public double satiety = 0.7;
	public double sizeA = 0.5, sizeB = 0.5;
	public double vitalityA = 0.5, vitalityB = 0.5;
	public double fecundityA = 0.5, fecundityB = 0.5;
	public double produceA = 0.5, produceB = 0.5;
	public Map<UUID, Double> favor = new HashMap<>();
	/** 所属羊群的头羊 UUID；null = 自己是头羊（自由游荡）。 */
	public UUID flockLeaderId;

	public double sizePhenotype() { return (sizeA + sizeB) / 2.0; }
	public double vitalityPhenotype() { return (vitalityA + vitalityB) / 2.0; }
	public double fecundityPhenotype() { return (fecundityA + fecundityB) / 2.0; }
	public double producePhenotype() { return (produceA + produceB) / 2.0; }

	public CompoundTag toNbt() {
		CompoundTag tag = new CompoundTag();
		tag.putDouble("satiety", satiety);
		tag.putDouble("sizeA", sizeA);
		tag.putDouble("sizeB", sizeB);
		tag.putDouble("vitalityA", vitalityA);
		tag.putDouble("vitalityB", vitalityB);
		tag.putDouble("fecundityA", fecundityA);
		tag.putDouble("fecundityB", fecundityB);
		tag.putDouble("produceA", produceA);
		tag.putDouble("produceB", produceB);
		CompoundTag favorTag = new CompoundTag();
		for (var entry : favor.entrySet()) {
			favorTag.putDouble(entry.getKey().toString(), entry.getValue());
		}
		tag.put("favor", favorTag);
		if (flockLeaderId != null) {
			tag.putString("flockLeaderId", flockLeaderId.toString());
		}
		return tag;
	}

	public static AnimalData fromNbt(CompoundTag tag) {
		AnimalData data = new AnimalData();
		data.satiety = tag.getDoubleOr("satiety", data.satiety);
		data.sizeA = tag.getDoubleOr("sizeA", data.sizeA);
		data.sizeB = tag.getDoubleOr("sizeB", data.sizeB);
		data.vitalityA = tag.getDoubleOr("vitalityA", data.vitalityA);
		data.vitalityB = tag.getDoubleOr("vitalityB", data.vitalityB);
		data.fecundityA = tag.getDoubleOr("fecundityA", data.fecundityA);
		data.fecundityB = tag.getDoubleOr("fecundityB", data.fecundityB);
		data.produceA = tag.getDoubleOr("produceA", data.produceA);
		data.produceB = tag.getDoubleOr("produceB", data.produceB);
		CompoundTag favorTag = tag.getCompoundOrEmpty("favor");
		for (String key : favorTag.keySet()) {
			UUID id = UUID.fromString(key);
			data.favor.put(id, favorTag.getDoubleOr(key, 0.0));
		}
		String leader = tag.getStringOr("flockLeaderId", "");
		if (!leader.isEmpty()) {
			data.flockLeaderId = UUID.fromString(leader);
		}
		return data;
	}
}
