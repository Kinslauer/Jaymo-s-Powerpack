package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Scout;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.ZFighterFolk;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

/**
 * Maps to the Elemental Titans' shrines (structure tags {@code titan_shrine/<element>}), made like vanilla's explorer maps:
 * a map round the shrine with its land drawn in and a red cross on the altar.
 * <ul>
 * <li><b>Smiths</b> (armorers, weaponsmiths and toolsmiths) put them among their trades as they grow in skill, once each, for
 * emeralds and a compass, priced in the local coin when the trades open ({@code money.Currencies}): the storm's and the
 * frost's from journeyman up ({@link #SMITH_NEAR}), the tide's and the magma's from expert ({@link #SMITH_FAR}). Smiths know
 * where the old forges of the gods are.</li>
 * <li>The <b>Keeper</b> sells any of the four in talk, in coin ({@link #keeperTalk}).</li>
 * </ul>
 * The magma shrine's map shows the ashlands' shrine in the Overworld when there is one near, otherwise the Nether's (a
 * Nether map). The search is the {@link Scout}'s, which makes no chunk; what it finds (or doesn't) is kept for each part of
 * the world, so a village's smiths don't search again.
 */
public final class ShrineMaps {
	/** The smith's level for the storm and frost maps, and for the tide and magma maps. */
	static final int SMITH_NEAR = 3, SMITH_FAR = 4;
	/** A smith's price in emeralds (with a compass) for the near and the far maps. */
	static final int PRICE_NEAR = 14, PRICE_FAR = 18;
	/** The Keeper's price, in milli-emeralds of coin. */
	static final long KEEPER_PRICE = 20L * Money.UNIT;
	/** How far round the asker to look, in rings of each shrine's spacing ({@link Scout}). */
	static final int SEARCH_RINGS = 10;
	/** The size of the world's parts whose search results are kept (blocks). */
	static final int CACHE_CELL = 512;

	/** What was found by dimension, element and part of the world (absent: not searched; empty: none near). */
	private static final Map<String, Optional<BlockPos>> FOUND = new HashMap<>();

	private ShrineMaps() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer && world instanceof ServerLevel level
				&& entity instanceof Villager v && v.isAlive() && !v.isBaby() && v.getTradingPlayer() == null && smith(v)) {
				offer(level, v);
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FOUND.clear());
	}

	private static boolean smith(Villager v) {
		var p = v.getVillagerData().profession();
		return p.is(VillagerProfession.ARMORER) || p.is(VillagerProfession.WEAPONSMITH) || p.is(VillagerProfession.TOOLSMITH);
	}

	private static TagKey<Structure> tag(Element element) {
		return TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("titan_shrine/" + element.key));
	}

	/** Whether {@code stack} is a map to {@code element}'s shrine. */
	private static boolean isMap(ItemStack stack, Element element) {
		Component name = stack.get(DataComponents.CUSTOM_NAME);
		return stack.is(Items.FILLED_MAP) && name != null && name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
			&& t.getKey().equals(nameKey(element));
	}

	private static String nameKey(Element element) {
		return "item.jaymoskingdoms.shrine_map." + element.key;
	}

	/** Adds the maps {@code v} is skilled enough to sell and doesn't sell yet. */
	private static void offer(ServerLevel level, Villager v) {
		int skill = v.getVillagerData().level();
		for (Element element : Element.values()) {
			boolean far = element == Element.TIDE || element == Element.MAGMA;
			if (skill < (far ? SMITH_FAR : SMITH_NEAR)) {
				continue;
			}
			boolean has = false;
			for (MerchantOffer offer : v.getOffers()) {
				if (isMap(offer.getResult(), element)) {
					has = true;
					break;
				}
			}
			if (has) {
				continue;
			}
			ItemStack map = map(level, v.blockPosition(), element);
			if (map != null) {
				v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, far ? PRICE_FAR : PRICE_NEAR), Optional.of(new ItemCost(Items.COMPASS)),
					map, 1, far ? 15 : 10, 0.05F));
			}
		}
	}

	/** Where the nearest shrine of {@code element} is from {@code from} in {@code level}, kept per part of the world. */
	private static @Nullable BlockPos find(ServerLevel level, Element element, BlockPos from) {
		String key = level.dimension().identifier() + "/" + element.key + "/" + Math.floorDiv(from.getX(), CACHE_CELL) + "/"
			+ Math.floorDiv(from.getZ(), CACHE_CELL);
		Optional<BlockPos> known = FOUND.get(key);
		if (known == null) {
			known = Optional.ofNullable(Scout.nearest(level, tag(element), from, SEARCH_RINGS));
			FOUND.put(key, known);
		}
		return known.orElse(null);
	}

	/**
	 * A map from {@code from} in {@code level} to the nearest shrine of {@code element}, or null if there is none near. The
	 * magma shrine's falls back from the Overworld to the Nether (and the other way round).
	 */
	static @Nullable ItemStack map(ServerLevel level, BlockPos from, Element element) {
		ServerLevel in = level;
		BlockPos at = find(level, element, from);
		if (at == null && element == Element.MAGMA) {
			boolean nether = level.dimension() == Level.NETHER;
			ServerLevel other = level.getServer().getLevel(nether ? Level.OVERWORLD : Level.NETHER);
			if (other != null) {
				BlockPos there = nether ? new BlockPos(from.getX() * 8, from.getY(), from.getZ() * 8)
					: new BlockPos(from.getX() / 8, from.getY(), from.getZ() / 8);
				at = find(other, element, there);
				in = other;
			}
		}
		if (at == null) {
			return null;
		}
		ItemStack map = MapItem.create(in, at.getX(), at.getZ(), (byte) 2, true, true);
		MapItem.renderBiomePreviewMap(in, map);
		MapItemSavedData.addTargetDecoration(map, at, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.CUSTOM_NAME, Component.translatable(nameKey(element)));
		map.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymoskingdoms.shrine_map.lore"))));
		return map;
	}

	/**
	 * The Keeper's talk about the titans: any of the four shrine maps, for {@link #KEEPER_PRICE} in coin each. Called from
	 * {@link ZFighterFolk}'s talk with the Keeper.
	 */
	public static void keeperTalk(ServerPlayer player, LivingEntity keeper) {
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		boolean afford = Money.canPay(player, KEEPER_PRICE);
		for (Element element : Element.values()) {
			options.add(Component.translatable("talk.jaymoskingdoms.keeper.shrine_map", Component.translatable(nameKey(element)),
				Money.text(player, KEEPER_PRICE)));
			enabled.add(afford);
		}
		ZFighterFolk.ask(player, keeper, Component.translatable("talk.jaymoskingdoms.keeper.titans"), options, enabled, pick -> {
			if (pick < 0 || pick >= Element.values().length || !(player.level() instanceof ServerLevel level)) {
				return;
			}
			ItemStack map = map(level, player.blockPosition(), Element.values()[pick]);
			if (map == null) {
				Speech.tell(level, keeper, player, Component.translatable("talk.jaymoskingdoms.keeper.shrine_map.none"), Speech.WHITE);
				return;
			}
			if (!Money.charge(player, KEEPER_PRICE)) {
				return;
			}
			if (!player.getInventory().add(map)) {
				player.spawnAtLocation(level, map);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS,
				1.0F, 1.0F);
		});
	}
}
