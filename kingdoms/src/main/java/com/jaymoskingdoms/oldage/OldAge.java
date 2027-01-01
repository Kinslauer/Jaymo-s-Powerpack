package com.jaymoskingdoms.oldage;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

/**
 * (medieval picks: Lost peoples) The old age's peoples (Lore: the old age's peoples) and what is left of them: their
 * cities ({@link OldRuins}), their sleeping rulers and guard ({@link OldRuler}, {@link TombGuard}) behind the tomb seals
 * ({@link #TOMB_SEAL}: breaking one wakes the tomb), their temples' altars ({@link OldAltarBlock}, {@link OldTemples}),
 * their descendants ({@link RuinFolk}) and their relics ({@link #relic}: the sands' sun scarab, the plains' marble bust,
 * the north's barrow brooch, Blossom's jade seal), which collectors in rich towns buy ({@code Currencies}). Their chests
 * keep the old money (emeralds); a tomb's now and then its people's arms too (Jaymo's Powers' {@code OldAgeArms}). The
 * Pillared folk's chests also keep their banner patterns ({@link #PILLARED_BANNERS}: the owl, the horse-man and the
 * legion chevron, drawn by {@code tools/gen_bronze_banners.py}).
 */
public final class OldAge {
	// ---- tuning ----
	/** How far round a broken seal the tomb wakes (blocks). */
	static final double SEAL_WAKES = 28.0;
	/** The chance a tomb chest holds its people's arms, and an old relic of the realms' ({@code Relics}); a house chest its arms. */
	static final float TOMB_ARMS = 0.5F, TOMB_RELIC = 0.2F, HOUSE_ARMS = 0.06F;
	/** The chance a Pillared tomb chest, or house chest, holds one of their banner patterns. */
	static final float TOMB_BANNER = 0.3F, HOUSE_BANNER = 0.08F;

	public static Block TOMB_SEAL, ALTAR;
	public static EntityType<OldRuler> RULER;
	public static EntityType<TombGuard> GUARD;
	static final Map<People, Item> RELICS = new EnumMap<>(People.class);
	public static final List<Item> PILLARED_BANNERS = new java.util.ArrayList<>();

	private OldAge() {
	}

	public static void register() {
		TOMB_SEAL = block("tomb_seal", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).requiresCorrectToolForDrops()
			.strength(4.0F, 9.0F).sound(SoundType.DEEPSLATE_BRICKS).pushReaction(PushReaction.IMMOVEABLE));
		ALTAR = block("old_altar", OldAltarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1.0F, 3600000.0F)
			.sound(SoundType.STONE).noLootTable().pushReaction(PushReaction.IMMOVEABLE).randomTicks()
			.lightLevel(s -> s.getValue(OldAltarBlock.LIT) ? 11 : 0));
		relic(People.SUNSTEP, "sun_scarab");
		relic(People.PILLARED, "marble_bust");
		relic(People.MOUND, "barrow_brooch");
		relic(People.COURT, "jade_seal");
		relic(People.ANVIL, "forge_token");
		relic(People.DEEP_FOLK, "tide_token");
		relic(People.GROVE, "antler_token");
		relic(People.TRUTH_FOLK, "truth_token");
		for (String pattern : List.of("owl", "horseman", "legion_chevron")) {
			PILLARED_BANNERS.add(bannerPattern(pattern));
		}
		RULER = Beasts.type("old_ruler", EntityType.Builder.of(OldRuler::new, MobCategory.MONSTER).sized(0.75F, 2.45F).clientTrackingRange(10),
			OldRuler.createAttributes());
		GUARD = Beasts.type("tomb_guard", EntityType.Builder.of(TombGuard::new, MobCategory.MONSTER).sized(0.6F, 1.95F).clientTrackingRange(8),
			TombGuard.createAttributes());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> output.accept(TOMB_SEAL));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(ALTAR));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> RELICS.values().forEach(output::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> PILLARED_BANNERS.forEach(output::accept));

		OldRuins.register();
		OldTemples.register();
		ProvingGrounds.register();
		RuinFolk.register();
		JaymosKingdoms.LOGGER.debug("ruin folk attachments: {} {}", RuinFolk.FOLK, RuinFolk.PEOPLED);
		// a broken seal wakes the tomb behind it
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (state.is(TOMB_SEAL) && level instanceof ServerLevel server) {
				AABB round = new AABB(pos).inflate(SEAL_WAKES);
				server.playSound(null, pos, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 0.5F, 1.6F);
				for (OldRuler r : server.getEntitiesOfClass(OldRuler.class, round)) {
					r.wake(server);
				}
				for (TombGuard g : server.getEntitiesOfClass(TombGuard.class, round)) {
					g.wake(server);
				}
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<net.minecraft.world.level.storage.loot.LootTable> key = table.unwrapKey().orElse(null);
			if (key == null || !key.identifier().getNamespace().equals(JaymosKingdoms.MOD_ID) || !key.identifier().getPath().startsWith("chests/old_age/")) {
				return;
			}
			String path = key.identifier().getPath().substring("chests/old_age/".length());
			int cut = path.indexOf('_');
			if (cut < 0) {
				return;
			}
			People p = People.byName(path.substring(0, cut));
			boolean tomb = path.endsWith("_tomb");
			RandomSource random = context.getRandom();
			if (random.nextFloat() < (tomb ? TOMB_ARMS : HOUSE_ARMS)) {
				ItemStack arms = p == People.PILLARED ? pillaredArms(context.getLevel().registryAccess(), random)
					: com.jaymoskingdoms.Spoils.powers(random.nextBoolean() ? p.weapon : p.weapon2);
				if (!arms.isEmpty()) {
					drops.add(arms);
				}
			}
			if (p == People.PILLARED && random.nextFloat() < (tomb ? TOMB_BANNER : HOUSE_BANNER)) {
				drops.add(new ItemStack(PILLARED_BANNERS.get(random.nextInt(PILLARED_BANNERS.size()))));
			}
			if (tomb && random.nextFloat() < TOMB_RELIC) {
				ItemStack found = com.jaymoskingdoms.player.gear.Relics.found(context.getLevel(), random);
				if (!found.isEmpty()) {
					drops.add(found);
				}
			}
		});
	}

	/** {@code p}'s relic. */
	public static Item relic(People p) {
		return RELICS.get(p);
	}

	/** Whether {@code stack} is one of the old age's relics (what a collector buys). */
	public static boolean relic(ItemStack stack) {
		return RELICS.containsValue(stack.getItem());
	}

	public static List<Item> relics() {
		return List.copyOf(RELICS.values());
	}

	/** A Pillared bronze round shield painted with one of their sigils ({@code pattern}: owl, horseman, legion_chevron). */
	public static ItemStack paintedBronzeShield(RegistryAccess access, String pattern, DyeColor base, DyeColor charge) {
		ItemStack shield = com.jaymoskingdoms.Spoils.powers("bronze_round_shield");
		if (shield.isEmpty()) {
			return shield;
		}
		shield.set(DataComponents.BASE_COLOR, base);
		ResourceKey<BannerPattern> key = ResourceKey.create(Registries.BANNER_PATTERN, JaymosKingdoms.id(pattern));
		access.lookup(Registries.BANNER_PATTERN).flatMap(r -> r.get(key)).ifPresent(holder ->
			shield.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers.Builder().add(holder, charge).build()));
		return shield;
	}

	/** A Pillared bronze round shield painted with a random Pillared sigil and livery. */
	static ItemStack randomPillaredShield(RegistryAccess access, RandomSource random) {
		return switch (random.nextInt(3)) {
			case 0 -> paintedBronzeShield(access, "owl", DyeColor.BLUE, DyeColor.WHITE);
			case 1 -> paintedBronzeShield(access, "horseman", DyeColor.CYAN, DyeColor.YELLOW);
			default -> paintedBronzeShield(access, "legion_chevron", DyeColor.RED, DyeColor.YELLOW);
		};
	}

	/** A Pillared chest's arms: their bronze spear, short sword, painted dished round shield, or the older iron arms. */
	private static ItemStack pillaredArms(RegistryAccess access, RandomSource random) {
		return switch (random.nextInt(5)) {
			case 0 -> com.jaymoskingdoms.Spoils.powers("bronze_legion_sword");
			case 1 -> com.jaymoskingdoms.Spoils.powers("bronze_leaf_spear");
			case 2 -> randomPillaredShield(access, random);
			case 3 -> com.jaymoskingdoms.Spoils.powers(People.PILLARED.weapon);
			default -> com.jaymoskingdoms.Spoils.powers(People.PILLARED.weapon2);
		};
	}

	private static void relic(People p, String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		Item item = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).rarity(Rarity.UNCOMMON).stacksTo(16)));
		RELICS.put(p, item);
	}

	/** A banner pattern item for the pattern {@code data/jaymoskingdoms/banner_pattern/<name>.json}. */
	private static Item bannerPattern(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name + "_banner_pattern"));
		TagKey<net.minecraft.world.level.block.entity.BannerPattern> tag = TagKey.create(Registries.BANNER_PATTERN, JaymosKingdoms.id("pattern_item/" + name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.UNCOMMON)
			.delayedComponent(DataComponents.PROVIDES_BANNER_PATTERNS, registries -> registries.lookupOrThrow(Registries.BANNER_PATTERN).getOrThrow(tag))));
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}
}
