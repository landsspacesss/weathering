package dev.servercontent.weathering.animal;

import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 每只动物的持久数据：饱食 + 11 基因（各双等位）+ 好感度（按玩家）。 */
public final class AnimalData {
	public double satiety = 0.7;
	public double sizeA = 0.5, sizeB = 0.5;
	public double vitalityA = 0.5, vitalityB = 0.5;
	public double fecundityA = 0.5, fecundityB = 0.5;
	public double produceA = 0.5, produceB = 0.5;
	public double speedA = 0.5, speedB = 0.5;
	public double jumpA = 0.5, jumpB = 0.5;
	public double growthA = 0.5, growthB = 0.5;
	public double colorA = 0.5, colorB = 0.5;
	public double appetiteA = 0.5, appetiteB = 0.5;
	public double sensesA = 0.5, sensesB = 0.5;
	public double longevityA = 0.5, longevityB = 0.5;
	/** 已存活 tick（寿命计数）。 */
	public double lifeTicks = 0.0;
	public Map<UUID, Double> favor = new HashMap<>();
	/** 所属羊群的头羊 UUID；null = 自己是头羊（自由游荡）。 */
	public UUID flockLeaderId;

	public double sizePhenotype() { return (sizeA + sizeB) / 2.0; }
	public double vitalityPhenotype() { return (vitalityA + vitalityB) / 2.0; }
	public double fecundityPhenotype() { return (fecundityA + fecundityB) / 2.0; }
	public double producePhenotype() { return (produceA + produceB) / 2.0; }
	public double speedPhenotype() { return (speedA + speedB) / 2.0; }
	public double jumpPhenotype() { return (jumpA + jumpB) / 2.0; }
	public double growthPhenotype() { return (growthA + growthB) / 2.0; }
	public double colorPhenotype() { return (colorA + colorB) / 2.0; }
	public double appetitePhenotype() { return (appetiteA + appetiteB) / 2.0; }
	public double sensesPhenotype() { return (sensesA + sensesB) / 2.0; }
	public double longevityPhenotype() { return (longevityA + longevityB) / 2.0; }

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
		tag.putDouble("speedA", speedA);
		tag.putDouble("speedB", speedB);
		tag.putDouble("jumpA", jumpA);
		tag.putDouble("jumpB", jumpB);
		tag.putDouble("growthA", growthA);
		tag.putDouble("growthB", growthB);
		tag.putDouble("colorA", colorA);
		tag.putDouble("colorB", colorB);
		tag.putDouble("appetiteA", appetiteA);
		tag.putDouble("appetiteB", appetiteB);
		tag.putDouble("sensesA", sensesA);
		tag.putDouble("sensesB", sensesB);
		tag.putDouble("longevityA", longevityA);
		tag.putDouble("longevityB", longevityB);
		tag.putDouble("lifeTicks", lifeTicks);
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
		data.speedA = tag.getDoubleOr("speedA", data.speedA);
		data.speedB = tag.getDoubleOr("speedB", data.speedB);
		data.jumpA = tag.getDoubleOr("jumpA", data.jumpA);
		data.jumpB = tag.getDoubleOr("jumpB", data.jumpB);
		data.growthA = tag.getDoubleOr("growthA", data.growthA);
		data.growthB = tag.getDoubleOr("growthB", data.growthB);
		data.colorA = tag.getDoubleOr("colorA", data.colorA);
		data.colorB = tag.getDoubleOr("colorB", data.colorB);
		data.appetiteA = tag.getDoubleOr("appetiteA", data.appetiteA);
		data.appetiteB = tag.getDoubleOr("appetiteB", data.appetiteB);
		data.sensesA = tag.getDoubleOr("sensesA", data.sensesA);
		data.sensesB = tag.getDoubleOr("sensesB", data.sensesB);
		data.longevityA = tag.getDoubleOr("longevityA", data.longevityA);
		data.longevityB = tag.getDoubleOr("longevityB", data.longevityB);
		data.lifeTicks = tag.getDoubleOr("lifeTicks", data.lifeTicks);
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
