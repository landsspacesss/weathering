package dev.servercontent.weathering.eco;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Terralith 群系映射验证：默认配置里 41 个显式 terralith:* 群系应解析到报告 §4 指定的原型。 */
class TerralithMappingTest {
	private static EcoSpec spec() throws Exception {
		String json;
		try (InputStream in = TerralithMappingTest.class.getResourceAsStream("/weathering/ecosystem-default.json")) {
			if (in == null) throw new IllegalStateException("默认生态配置资源缺失");
			json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		EcoSpec spec = EcoSpec.fromJson(json);
		assert EcoConfig.validate(spec).isEmpty() : "默认配置校验失败";
		return spec;
	}

	/** 报告 §4：显式映射的群系 ID → 期望原型。 */
	private static final Map<String, List<String>> EXPLICIT = Map.ofEntries(
		Map.entry("desert", List.of("terralith:ancient_sands", "terralith:desert_canyon", "terralith:desert_oasis",
			"terralith:desert_spires", "terralith:sandstone_valley", "terralith:lush_desert",
			"terralith:warped_mesa", "terralith:white_mesa")),
		Map.entry("savanna", List.of("terralith:brushland", "terralith:shrubland", "terralith:hot_shrubland",
			"terralith:steppe")),
		Map.entry("swamp", List.of("terralith:orchid_swamp", "terralith:ice_marsh")),
		Map.entry("snowy", List.of("terralith:alpha_islands_winter", "terralith:cold_shrubland",
			"terralith:frozen_cliffs", "terralith:glacial_chasm", "terralith:gravel_desert",
			"terralith:rocky_shrubland", "terralith:skylands_winter", "terralith:snowy_badlands",
			"terralith:snowy_cherry_grove", "terralith:snowy_maple_forest", "terralith:snowy_shield")),
		Map.entry("mountains", List.of("terralith:basalt_cliffs", "terralith:granite_cliffs", "terralith:white_cliffs",
			"terralith:yosemite_cliffs", "terralith:alpine_highlands", "terralith:yellowstone",
			"terralith:highlands")),
		Map.entry("plains", List.of("terralith:alpha_islands", "terralith:blooming_plateau", "terralith:shield_clearing",
			"terralith:valley_clearing", "terralith:mirage_isles", "terralith:lush_valley",
			"terralith:skylands_spring", "terralith:skylands_summer", "terralith:skylands_autumn"))
	);

	@Test
	void explicitTerralithBiomesResolveToReportedArchetype() throws Exception {
		EcoSpec spec = spec();
		int total = 0;
		for (Map.Entry<String, List<String>> entry : EXPLICIT.entrySet()) {
			for (String biome : entry.getValue()) {
				// 空标签 + 任意气候：显式 ID 应第一轮命中，与标签/气候无关
				EcoSpec.Archetype result = EcoBiomes.resolve(spec, biome, Set.of(), 0.5, 0.5);
				assertEquals(entry.getKey(), result.id,
					"群系 " + biome + " 应归入 " + entry.getKey() + "，实际 " + result.id);
				total++;
			}
		}
		assertEquals(41, total, "报告 §4 应覆盖 41 个显式群系");
	}

	/** 报告 §3.1：标签自动覆盖的群系在带标签时应归入正确原型（抽查）。 */
	@Test
	void tagAutoTerralithBiomesResolveViaTags() throws Exception {
		EcoSpec spec = spec();
		assertEquals("jungle", EcoBiomes.resolve(spec, "terralith:amethyst_rainforest",
			Set.of("minecraft:is_jungle"), 0.95, 0.9).id);
		assertEquals("forest", EcoBiomes.resolve(spec, "terralith:lavender_forest",
			Set.of("minecraft:is_forest"), 0.7, 0.8).id);
		assertEquals("taiga", EcoBiomes.resolve(spec, "terralith:siberian_taiga",
			Set.of("minecraft:is_taiga"), 0.13, 0.5).id);
		assertEquals("ocean", EcoBiomes.resolve(spec, "terralith:deep_warm_ocean",
			Set.of("minecraft:is_ocean", "minecraft:is_deep_ocean"), 0.5, 0.5).id);
	}
}
