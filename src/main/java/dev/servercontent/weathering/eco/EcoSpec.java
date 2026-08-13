package dev.servercontent.weathering.eco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EcoSpec {
	public int schemaVersion = 1;
	public List<EcoState> states = new ArrayList<>();
	public List<Archetype> archetypes = new ArrayList<>();
	public List<TransitionRule> transitions = new ArrayList<>();
	public CoverLayerSpec moss;
	public CoverLayerSpec aquatic;
	public CoverLayerSpec vine;
	public CropSpec crops;
	public DestructiveSpec destructive;
	public DecaySpec decay;
	public AnimalsSpec animals;
	public EcologySpec ecology;
	public BehaviorSpec behavior;
	public ClimateSpec climate;
	public ReachabilitySpec reachability;
	public CactusSpec cactus;
	public EnclosedSpaceSpec enclosedSpace;
	public String removedStateFallback = "grassland";
	public PerformanceSpec performance = new PerformanceSpec();
	public StealthSpec stealth = new StealthSpec();

	public static EcoSpec fromJson(String json) {
		Gson gson = new GsonBuilder().create();
		EcoSpec spec = gson.fromJson(json, EcoSpec.class);
		if (spec == null) {
			spec = new EcoSpec();
		}
		return spec;
	}

	public void replaceWith(EcoSpec next) {
		this.schemaVersion = next.schemaVersion;
		this.states = next.states;
		this.archetypes = next.archetypes;
		this.transitions = next.transitions;
		this.moss = next.moss;
		this.aquatic = next.aquatic;
		this.vine = next.vine;
		this.crops = next.crops;
		this.destructive = next.destructive;
		this.decay = next.decay;
		this.animals = next.animals;
		this.ecology = next.ecology;
		this.behavior = next.behavior;
		this.climate = next.climate;
		this.reachability = next.reachability;
		this.cactus = next.cactus;
		this.enclosedSpace = next.enclosedSpace;
		this.removedStateFallback = next.removedStateFallback;
		this.performance = next.performance;
		this.stealth = next.stealth;
	}

	public static final class EcoState {
		public String id;
		public String display;
		public double targetDensity = 0.5;
		public List<String> targetPattern = new ArrayList<>();
	}

	public static final class Archetype {
		public String id;
		public List<String> biomes = new ArrayList<>();
		public List<String> tags = new ArrayList<>();
		public ClimateFallback climateFallback;
		public List<String> allowedStates = new ArrayList<>();
		public String naturalDefault;
		public Map<String, Double> scale = new java.util.HashMap<>();
		/** 本土植物类别（flower/grass/fern/vine/cactus/moss），只扩散这些；空 = 不限。 */
		public List<String> nativePlants = new ArrayList<>();
		/** 不适植物类别：出现在该群系时腐化概率提高。 */
		public List<String> alienPlants = new ArrayList<>();
	}

	public static final class ClimateFallback {
		public double minTemp;
		public double minDownfall;
	}

	public static final class TransitionRule {
		public String from;
		public String to;
		public int priority = 0;
		public Requirement requires = new Requirement();
		public List<String> archetypes = new ArrayList<>();
		public double rate = 0.01;
		public long minStayTicks = 48_000L;
	}

	public static final class Requirement {
		public double minSunEnergy = 0.0;
		public double minHumidityEnergy = 0.0;
		public double maxMoistureStress = -1.0;
		public double minMoistureStress = -1.0;
	}

	public static final class CoverLayerSpec {
		public List<String> blocks = new ArrayList<>();
		public double growthRate = 0.02;
		public double maxCoverage = 0.6;
		public double minHumidityEnergy = 5.0;
		public int minLight = 7;
		/** 干旱衰退速率（每秒概率基数）；仅 moss 使用。 */
		public double decayRate = 0.01;
		/** 触发衰退的最低 moistureStress。 */
		public double decayMinStress = 0.6;
	}

	public static final class CropSpec {
		public boolean enabled = true;
		public int maxPerPass = 6;
		public double minNourish = 0.5;
		public List<String> blocks = new ArrayList<>();
	}

	public static final class DestructiveSpec {
		public boolean enabled = false;
		public List<String> whitelist = new ArrayList<>();
	}

	public static final class DecaySpec {
		public boolean enabled = true;
		public double minMoistureStress = 0.6;
		public double rate = 0.02;
		public int maxRemovals = 5;
		/** 全局随机腐化：每 pass 触发概率（整体 roll）。 */
		public double ambientChance = 0.02;
		/** 全局随机腐化：命中后每株的腐化概率（已乘保护热抑制）。 */
		public double ambientPerPlant = 0.01;
	}

	public static final class AnimalsSpec {
		public int sampleRadiusChunks = 1;
		public int sampleIntervalTicks = 200;
		public GrazingSpec grazing;
		public FertilizingSpec fertilizing;
		public PollinationSpec pollination;
	}

	public static final class GrazingSpec {
		public Map<String, Double> entities = new java.util.HashMap<>();
		public double maxStress = 0.8;
		public double decayRate = 0.004;
		public double growthSuppression = 1.0;
		public double minStressToDecay = 0.3;
		public double eatRate = 0.1;
		public int maxRemovals = 3;
	}

	public static final class FertilizingSpec {
		public Map<String, Double> entities = new java.util.HashMap<>();
		public double maxFertilityBonus = 0.5;
		/** 牛粪粒子速率：每头牛每秒粒子数（0 = 关闭），只影响粒子不影响肥力。 */
		public double dungRate = 0.5;
	}

	public static final class PollinationSpec {
		public Map<String, Double> entities = new java.util.HashMap<>();
		public double maxPollination = 1.0;
		public double decayRate = 0.01;
		public double flowerDensityBonus = 1.5;
	}

	/** 动物生态被动层（v1.2）：区块级"场"信号。 */
	public static final class EcologySpec {
		public int sampleRadiusChunks = 1;
		public int sampleIntervalTicks = 200;
		public PredatorSpec predators;
		public DensitySpec density;
		public NicheSpec niche;
		public PastureSpec pasture;
		public CircadianSpec circadian;
	}

	/** 食物链：捕食者在场 → 猎物停食 → 植物恢复（营养级联）。 */
	public static final class PredatorSpec {
		public Map<String, Double> predators = new java.util.HashMap<>();
		public Map<String, Double> prey = new java.util.HashMap<>();
		public double maxPressure = 1.0;
		public double decayRate = 0.004;
		public double grazeSuppression = 0.6;
		public double panicTrampling = 0.3;
	}

	/** 密度依赖：草食兽数量超承载量 → 抢食 + 牧场枯竭。 */
	public static final class DensitySpec {
		public Map<String, Double> herbivores = new java.util.HashMap<>();
		public double carryingCapacity = 8.0;
		public double maxDensity = 1.0;
		public double decayRate = 0.01;
		public double competitionStress = 0.5;
	}

	/** 生态位：马/羊/牛踏草退化，猪拱土翻土。 */
	public static final class NicheSpec {
		public Map<String, Double> trampling = new java.util.HashMap<>();
		public Map<String, Double> rooting = new java.util.HashMap<>();
		public double maxTrampling = 1.0;
		public double maxRooting = 1.0;
		public double tramplingSuppression = 0.5;
		public double rootingFertility = 0.3;
		public double rootingMossErosion = 0.2;
		public double decayRate = 0.004;
	}

	/** 牧场再生（借鉴 Hungry Animals）：啃食消耗，随时间恢复。 */
	public static final class PastureSpec {
		public double eatRate = 0.02;
		public double recoverRate = 0.01;
		public double maxHealth = 1.0;
		public double minHealth = 0.0;
	}

	/** 昼夜节律：物种 → 活跃时段。 */
	public static final class CircadianSpec {
		public boolean enabled = true;
		public Set<String> diurnal = new java.util.HashSet<>();
		public Set<String> nocturnal = new java.util.HashSet<>();
		public Set<String> crepuscular = new java.util.HashSet<>();
	}

	/** 动物行为层：四行为包 + 饱食 + 遗传 + 自主繁殖 + 好感度。 */
	public static final class BehaviorSpec {
		public boolean enabled = true;
		/** 捕食关系：捕食者 ID → 猎物 ID 列表。 */
		public Map<String, List<String>> predation = new java.util.HashMap<>();
		/** 会觅食的物种。 */
		public List<String> foragers = new ArrayList<>();
		/** 会群居的物种。 */
		public List<String> herders = new ArrayList<>();
		/** 会自然繁殖但无觅食/群居行为的物种（如蜜蜂，靠采蜜回饱食）。 */
		public List<String> breeders = new ArrayList<>();
		/** 是否夜晚休息（全部动物）。 */
		public boolean restAtNight = true;
		public ForageSpec forage = new ForageSpec();
		public FleeSpec flee = new FleeSpec();
		public FlockSpec flock = new FlockSpec();
		public AutoBreedSpec autoBreed = new AutoBreedSpec();
		public BeeSwarmSpec beeSwarm = new BeeSwarmSpec();
		public SatietySpec satiety = new SatietySpec();
		public GeneticsSpec genetics = new GeneticsSpec();
		public FavorSpec favor = new FavorSpec();
		public PopulationSpec population = new PopulationSpec();
		/** 寿命系统：老死 + 老年期扣血。 */
		public LifespanSpec lifespan = new LifespanSpec();
		/** 物种饮食分化：每物种 → 可食食物条目（原版方块标签 或 weathering 伪标签）。 */
		public DietSpec diet = new DietSpec();
		/** 查询基因用的右键物品。 */
		public String queryItem = "minecraft:amethyst_shard";
		/** 捕食者按饱食捕猎并吃掉落肉。 */
		public PredatorMeatSpec predatorMeat = new PredatorMeatSpec();
		/** 掉落鸡蛋长时间无人拾取 → 概率孵化小鸡。 */
		public EggHatchSpec eggHatch = new EggHatchSpec();
		/** 群体狩猎：狼群触发时通知同类一起追同一猎物。 */
		public boolean huntHerding = true;

		/** 该猎物的天敌列表（从 predation 反查）。 */
		public List<String> predatorsOf(String preyId) {
			List<String> result = new ArrayList<>();
			for (var entry : predation.entrySet()) {
				if (entry.getValue() != null && entry.getValue().contains(preyId)) {
					result.add(entry.getKey());
				}
			}
			return result;
		}

		/** 是否参与野生自主繁殖（forager/herder/breeder/猎物/捕食者）。 */
		public boolean canAutoBreed(String id) {
			if (foragers.contains(id) || herders.contains(id) || breeders.contains(id)) {
				return true;
			}
			if (predation.containsKey(id)) {
				return true; // 捕食者也自然生育（狼）
			}
			for (List<String> preyList : predation.values()) {
				if (preyList != null && preyList.contains(id)) {
					return true;
				}
			}
			return false;
		}

		public boolean isForager(String id) { return foragers.contains(id); }
		public boolean isHerder(String id) { return herders.contains(id); }
	}

	public static final class ForageSpec {
		public int scanIntervalTicks = 20;
		public int radius = 8;
		public double eatThreshold = 0.9;
		public double eatRestore = 0.15;
		public int cooldownTicks = 100;
		/** 是否把苔藓块当食物（Terralith 苔藓地形会被啃出坑，默认关）。 */
		public boolean eatsMoss = false;
	}

	public static final class FleeSpec {
		public int scanIntervalTicks = 10;
		public int radius = 24;
		public double walkSpeed = 1.2;
		public double sprintSpeed = 1.4;
		public double safeDistance = 26.0;
	}

	public static final class FlockSpec {
		public int scanIntervalTicks = 40;
		public int radius = 6;
		public double minDist = 2.0;
		public double maxDist = 3.5;
	}

	public static final class AutoBreedSpec {
		public double satietyThreshold = 0.7;
		public int scanIntervalTicks = 40;
		public int radius = 8;
		/** 本区块 herdDensity ≥ 此值时停止自主繁殖。 */
		public double maxHerdDensity = 0.7;
		/** 野生生育冷却倍率（乘在原版 6000 tick 上；1.5 = 约 7.5 分钟）。 */
		public double cooldownMultiplier = 1.0;
		/** 按物种覆盖冷却倍率（如狼产子稀）。 */
		public Map<String, Double> speciesCooldownMultiplier = new HashMap<>();

		/** 该物种的野生生育冷却倍率（物种覆盖 > 全局）。 */
		public double cooldownMultiplierFor(String id) {
			return speciesCooldownMultiplier.getOrDefault(id, cooldownMultiplier);
		}
	}

	public static final class BeeSwarmSpec {
		/** 是否启用蜂群分蜂（蜜蜂自己建新蜂巢）。 */
		public boolean enabled = false;
		/** 区域内至少几只飞着的蜜蜂才考虑分蜂。 */
		public int minBees = 6;
		/** 以锚点蜜蜂为中心找树/数巢的半径。 */
		public int radius = 24;
		/** 每次采样触发分蜂的概率（采样 ≈ 每 10 秒一次）。 */
		public double chancePerSample = 0.04;
		/** 半径内已有蜂巢数 ≥ 此值则不分蜂（每巢约住 3 只蜂，限制种群）。 */
		public int maxNests = 3;
		/** 分蜂时改挂到新巢的飞蜂数（≤3，留 1 空位给巢内繁殖）。 */
		public int migrateCount = 2;
	}

	public static final class SatietySpec {
		public double initial = 0.7;
		public double decayPerSecond = 0.0005;
		public double breedingCost = 0.3;
		public double feedRestore = 0.2;
		public double lowParticleSatiety = 0.25;
		public double lowSpeedSatiety = 0.5;
		public double growthSpeedMin = 0.8;
		public double growthSpeedMax = 1.2;
		/** 饿死开关：饱食降到 0 后持续扣血直至死亡。 */
		public boolean starvationEnabled = true;
		/** 饿死扣血速率（HP/秒）。 */
		public double starvationDamagePerSecond = 0.5;
	}

	public static final class GeneticsSpec {
		public boolean enabled = true;
		public double mutationRate = 0.1;
		public double mutationMagnitude = 0.05;
		public double wildAlleleMin = 0.2;
		public double wildAlleleMax = 0.8;
		public double sizeLootMin = 0.7;
		public double sizeLootMax = 1.6;
		public double vitalityMaxHearts = 6.0;
		public double cooldownMin = 0.6;
		public double cooldownMax = 1.4;
		public boolean produceSheep = true;
		public boolean produceChicken = true;
		public boolean produceCow = true;
		public double speedMin = 0.8;
		public double speedMax = 1.3;
		public double jumpMin = 0.5;
		public double jumpMax = 1.5;
		public double growthMin = 1.0;
		public double growthMax = 2.0;
		public double appetiteMin = 0.8;
		public double appetiteMax = 1.0;
		public int sensesRadiusMax = 8;
		/** 体型可见缩放倍率下界（0.5 基因 → 中间值）。 */
		public double sizeScaleMin = 0.8;
		/** 体型可见缩放倍率上界（1.0 基因 → 1.2x、0.0 基因 → 0.8x）。 */
		public double sizeScaleMax = 1.2;
		public boolean colorEnabled = true;
		/** 稀有/传说基因概率（本次预留，暂不消费）。 */
		public double legendChance = 0.0;
	}

	/** 种群自然控制：草原刷狼 + 承载量清理。 */
	public static final class PopulationSpec {
		public boolean enabled = true;
		/** 周期（tick）。 */
		public int intervalTicks = 200;
		/** 草原自然刷狼。 */
		public boolean wolfSpawnEnabled = true;
		public java.util.List<String> wolfBiomes = new java.util.ArrayList<>(java.util.List.of(
			"minecraft:plains", "minecraft:meadow", "minecraft:sunflower_plains"));
		/** 每区域狼目标数（超出即清理）。 */
		public int wolfTargetPerArea = 2;
		/** 刷狼与承载量清理的扫描半径（区块数），两者共用。 */
		public int wolfRadiusChunks = 2;
		public double wolfChancePerSample = 0.05;
		/** 食草动物承载量清理：herdDensity 达阈值则清。 */
		public double herbivoreDensityThreshold = 0.9;
		public int herbivoreMaxPerPass = 2;
		/** 捕食者数量清理：区域内狼数超上限则清。 */
		public int predatorMaxPerArea = 4;
		public int predatorMaxPerPass = 1;
	}

	/** 寿命系统。 */
	public static final class LifespanSpec {
		public boolean enabled = true;
		/** 通用基础寿命（tick，约 50 分钟现实）。 */
		public long baseTicks = 60000;
		public double longevityMin = 0.5;
		public double longevityMax = 1.5;
		/** 驯服宠物豁免老死。 */
		public boolean tamedExempt = true;
		/** 存活超此比例入老年期。 */
		public double oldFraction = 0.8;
		/** 老年期每秒掉血。 */
		public double oldHpDrainPerSecond = 0.2;
		/** 老年期减产系数（羊毛/蛋/奶 乘此倍率，0~1）。 */
		public double oldProduceFactor = 0.3;
	}

	/** 物种饮食分化：每物种 → 可食食物条目（原版方块标签 或 weathering 伪标签）。 */
	public static final class DietSpec {
		public boolean enabled = true;
		public Map<String, List<String>> foods = new java.util.HashMap<>();
		{
			foods.put("minecraft:cow", List.of("weathering:grass", "minecraft:flowers"));
			foods.put("minecraft:sheep", List.of("weathering:grass", "minecraft:small_flowers"));
			foods.put("minecraft:pig", List.of("weathering:grass", "minecraft:crops", "minecraft:moss_blocks"));
			foods.put("minecraft:chicken", List.of("minecraft:crops"));
			foods.put("minecraft:rabbit", List.of("weathering:grass", "minecraft:small_flowers"));
			foods.put("minecraft:horse", List.of("weathering:grass", "minecraft:crops"));
			foods.put("minecraft:donkey", List.of("weathering:grass", "minecraft:crops"));
			foods.put("minecraft:mule", List.of("weathering:grass", "minecraft:crops"));
			foods.put("minecraft:llama", List.of("weathering:grass"));
			foods.put("minecraft:trader_llama", List.of("weathering:grass"));
			foods.put("minecraft:goat", List.of("weathering:grass", "minecraft:flowers"));
			foods.put("minecraft:camel", List.of("weathering:grass"));
			foods.put("minecraft:fox", List.of("weathering:berry", "minecraft:small_flowers"));
		}
	}

	public static final class FavorSpec {
		public double feedAmount = 0.05;
	}

	/** 捕食者按饱食捕猎并吃掉落肉。 */
	public static final class PredatorMeatSpec {
		public boolean enabled = true;
		/** 捕食者可吃的肉类掉落。 */
		public List<String> items = new ArrayList<>();
		/** 饱食低于此值才捕猎。 */
		public double huntSatiety = 0.6;
		/** 饱食低于此值会吃附近肉块（补食）；1.0 = 只要没满就吃（驯服狗也能捡肉）。 */
		public double eatSatiety = 1.0;
		/** 吃一块肉恢复的饱食。 */
		public double eatRestore = 0.5;
		/** 找肉的半径。 */
		public int radius = 8;
		public int scanIntervalTicks = 20;
	}

	/** 掉落鸡蛋长时间无人拾取 → 概率孵化小鸡。 */
	public static final class EggHatchSpec {
		public boolean enabled = true;
		/** 鸡蛋存活超过此 tick 数（6000 = 5 分钟）触发孵化判定。 */
		public int minAgeTicks = 6000;
		/** 孵化概率。 */
		public double chance = 0.5;
	}

	/** 温室气候：热源（火）与水源（水/湿方块）对能量的增益规则。 */
	public static final class ClimateSpec {
		/** 热源方块/标签列表（如 #minecraft:campfires），周围 heatRadius 格提供热量。 */
		public List<String> heatTags = new ArrayList<>();
		/** 每个热源的能量增益倍率。 */
		public double heatBonus = 0.15;
		/** 热量累积上限（能量增益的封顶值）。 */
		public double heatBonusMax = 0.6;
		/** 热源作用的横向半径。 */
		public int heatRadius = 4;
		/** 每格水源对湿度的增益倍率。 */
		public double waterPerBlockHumidity = 0.05;
		/** 湿度累积上限。 */
		public double waterHumidityMax = 0.30;
		/** 水源作用的横向半径。 */
		public int waterRadius = 4;
	}

	/** 统一封闭空间生态：密闭检测 + 环境（光/湿度）→ 生长图案 + 苔藓块演化。 */
	public static final class EnclosedSpaceSpec {
		public boolean enabled = true;
		/** 密闭亮判定阈值（天空或方块光）：≥ 该值视为密闭亮空间，驱动苔藓密闭门控与调试输出；
		 *  实际生长图案的光照阈值以各 pattern 的 minLight/maxLight 为准（默认配置下与此值一致）。 */
		public int minLight = 7;
		/** 每区块每 pass 的密闭生长放置数上限（也作为随机列尝试次数上限）。 */
		public int maxPerChunk = 16;
		/** 密闭空间湿度加成（模拟密闭蓄湿），叠加到微气候湿度。 */
		public double humidityBonus = 0.2;
		/** 生长图案规则（按顺序第一条命中）。 */
		public List<PatternSpec> patterns = new ArrayList<>();
		/** 苔藓块演化规则。 */
		public MossEvolutionSpec mossEvolution = new MossEvolutionSpec();

		/** 生长图案：light/humidity 阈值 + 三类放置位。 */
		public static final class PatternSpec {
			public String id;
			/** 光照下界（含）：light ≥ minLight 命中；<0 不限。 */
			public int minLight = -1;
			/** 光照上界（不含）：light < maxLight 命中；<0 不限。 */
			public int maxLight = -1;
			/** 湿度下界（含）；<0 不限。 */
			public double minHumidity = -1.0;
			/** 湿度上界（不含）；<0 不限。 */
			public double maxHumidity = -1.0;
			/** 地板植物：类选择器（grass/flower/fern/...）或具体方块 ID。 */
			public List<String> floor = new ArrayList<>();
			/** 洞顶/天花板往下挂的植物（cave_vines 等）。 */
			public List<String> ceiling = new ArrayList<>();
			/** 洞壁贴面的植物（MultifaceBlock，glow_lichen 等）。 */
			public List<String> wall = new ArrayList<>();
		}

		/** 苔藓块演化：潮湿侵蚀、干旱退化。 */
		public static final class MossEvolutionSpec {
			public boolean enabled = true;
			public double erosionHumidity = 0.5;
			public double degradeHumidity = 0.3;
			public double erosionRate = 0.02;
			public int maxPerPass = 4;
		}
	}

	public static final class ReachabilitySpec {
		/** 是否启用生长点可达性检查；关闭则回到无检查的行为。 */
		public boolean enabled = true;
		/** 洪泛搜索半径（切比雪夫距离）：密封结构内向外找露天格的最大横向步数。 */
		public int floodRadius = 10;
	}

	/** 仙人掌生命周期：严格控量繁殖/腐化/开花。仅 cactus-native 群系原型生效。 */
	public static final class CactusSpec {
		public boolean enabled = true;
		/** 每区块仙人掌方块（含多层整株）数量上限。 */
		public int maxPerChunk = 24;
		/** 每 pass 低于上限时触发一株生长的概率。 */
		public double growthChance = 0.02;
		/** 每 pass 触发一次开花的概率。 */
		public double flowerChance = 0.01;
		/** 每区块开花数上限（仅计 cactus_flower 方块）。 */
		public int maxFlowersPerChunk = 6;
		/** 预留：整株最大高度（当前实现不主动长高，仅作配置约束）。 */
		public int maxHeight = 3;
	}

	public static final class PerformanceSpec {
		public double tickBudgetMicros = 500.0;
		public int maxChunksPerTick = 8;
		public int maxBlocksPerTick = 32;
		/** 玩家周围 ±N 区块主动补算（让附近区块提前演化，植物不突然出现）。 */
		public int processingRadiusChunks = 2;
		public double mspPauseThreshold = 35.0;
		public double mspResumeThreshold = 30.0;
	}

	/** 怪物索敌改进：植被概率遮蔽 + 受击搜索（玩家 vs 怪物，纯服务端行为）。 */
	public static final class StealthSpec {
		public boolean enabled = true;
		public boolean vegetationCamoEnabled = true;
		public double minDetectChance = 0.15;
		public double camoStrength = 0.85;
		public double closeLockRange = 3.0;
		public double noiseImpact = 0.4;
		public int pathSampleStep = 2;
		public java.util.List<String> vegetationBlocks = new java.util.ArrayList<>();
		public boolean hurtSearchEnabled = true;
		public int searchTicks = 80;
		public String targetScope = "hostile";
	}
}
