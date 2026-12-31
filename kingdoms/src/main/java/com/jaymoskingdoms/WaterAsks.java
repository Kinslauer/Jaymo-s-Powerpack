package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Water asked for, bought and given (Andy's water picks a10 and w8, 2026-12-04):
 * <ul>
 * <li><b>"Spare some water?"</b> ({@link Hails.Act#SPARE_WATER}) to any grown townsperson. One who likes you
 * ({@link #SPARE_HEARTS}) fills your bottle, bowl or waterskin with clean water from their own rain barrel (a level of it
 * goes) or the town's well, once a day each; with nothing to carry it in, you drink from theirs. One who can't stand you
 * won't; one with neither a full barrel nor a clean well has none to spare.</li>
 * <li><b>A drink at a stall</b> ({@link Hails.Act#BUY_WATER}): townsfolk keeping a stall or the market by day sell a
 * bottle of clean water for a coin (a bit, {@link Currency#BIT}), the town's take as for a meal.</li>
 * <li><b>Giving water</b>: clean water (a bottle of it, or a waterskin of clean water) used on someone downed, held captive
 * (in chains, a camp's shackle or a cell), or a player gone thirsty, and they drink. It's Light on your Karma
 * ({@link #GIVE_LIGHT}), once a day for each one you give to.</li>
 * </ul>
 * Kitchen's water is reached by reflection (as {@link KitchenCompat} does), so Kingdoms runs without it: a plain water bottle
 * then.
 */
public final class WaterAsks {
	/** MCA hearts at which a townsperson spares you water (the same as walking you somewhere, {@link Directions#GUIDE_HEARTS}). */
	public static final int SPARE_HEARTS = 10;
	/** Their rain barrel is looked for this near their bed (blocks); the town's well this near them. */
	static final int BARREL_REACH = 8;
	static final double WELL_REACH = 96.0;
	/** A stall's keeper stands this near its stall or market (blocks), between these times of day. */
	static final double STALL_REACH = 3.0;
	static final long STALL_FROM = 1000L, STALL_TO = 11000L;
	/** A bottle of clean water's price (bits). */
	static final int PRICE_BITS = 1;
	/** Water a player given a drink gets (of Kitchen's 20); a player at or under this is thirsty enough to count. */
	static final int GIVEN = 8, THIRSTY = 12;
	/** Light for water given to the thirsty, the downed or a captive. */
	static final float GIVE_LIGHT = 1.0F;
	/** Lines per answer. */
	static final int LINES = 3;

	private static final Identifier CLEAN_WATER = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "clean_water");
	private static final Identifier SKIN_WATER = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "waterskin_water");
	private static final Identifier RAIN_BARREL = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "rain_barrel");

	/** Villager and player → the day they last spared them water. Giver and taker → the day water given last counted as Light. */
	private static final Map<String, Long> SPARED = new HashMap<>(), GIVEN_ON = new HashMap<>();
	private static @Nullable Method takesWater, giveClean;
	private static boolean lookedForKitchen;

	private WaterAsks() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer giver) || !(entity instanceof LivingEntity taker) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			return give(giver, hand, taker) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SPARED.clear();
			GIVEN_ON.clear();
		});
	}

	// ---- "spare some water?" ------------------------------------------------------------------------------------------

	/** {@code player} can ask {@code mob} to spare some water: a grown townsperson. */
	static boolean spareOffered(ServerPlayer player, Mob mob) {
		return mob instanceof Villager v && v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && !Captives.bound(v);
	}

	/** {@code player} asked {@code mob} for some water. */
	static void spare(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return;
		}
		if (Recollections.rememberer(v) && Recollections.refuses(v, player)
			|| McaCompat.isMca(v) && McaCompat.heartsOf(v, player) < SPARE_HEARTS) {
			say(level, player, v, "spare.no");
			return;
		}
		String key = v.getUUID() + "/" + player.getUUID();
		long today = Deeds.today(level.getServer());
		Long last = SPARED.get(key);
		if (last != null && last == today) {
			say(level, player, v, "spare.again");
			return;
		}
		BlockPos barrel = barrel(level, v);
		boolean fromBarrel = barrel != null;
		if (!fromBarrel && !nearCleanWell(level, v)) {
			say(level, player, v, "spare.none");
			return;
		}
		if (!pour(player) && !(KitchenCompat.drink(player, GIVEN))) {
			say(level, player, v, "spare.none");
			return;
		}
		SPARED.put(key, today);
		if (fromBarrel) {
			lower(level, barrel);
		}
		v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6F, 1.0F);
		say(level, player, v, fromBarrel ? "spare.barrel" : "spare.well");
	}

	/** {@code v}'s own rain barrel by their bed, with water in it; null if they've none. */
	static @Nullable BlockPos barrel(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return null;
		}
		return barrelNear(level, home.pos(), BARREL_REACH);
	}

	/** A Kitchen rain barrel within {@code reach} of {@code at} with water in it, or null. */
	static @Nullable BlockPos barrelNear(ServerLevel level, BlockPos at, int reach) {
		if (!Loaded.made(level, at.offset(-reach, 0, -reach), at.offset(reach, 0, reach))) {
			return null;
		}
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			BlockState state = level.getBlockState(p);
			if (isBarrel(state) && fill(state) > 0) {
				return p.immutable();
			}
		}
		return null;
	}

	static boolean isBarrel(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(RAIN_BARREL);
	}

	/** How full a barrel is (its {@code level}), 0 if it has no such thing. */
	static int fill(BlockState state) {
		Property<?> p = state.getBlock().getStateDefinition().getProperty("level");
		return p instanceof IntegerProperty level ? state.getValue(level) : 0;
	}

	/** A level of water taken out of the barrel at {@code pos}. */
	static void lower(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock().getStateDefinition().getProperty("level") instanceof IntegerProperty p && state.getValue(p) > 0) {
			level.setBlockAndUpdate(pos, state.setValue(p, state.getValue(p) - 1));
		}
	}

	/** A clean well (not fouled, with water in it) in {@code v}'s town, near enough. */
	private static boolean nearCleanWell(ServerLevel level, Villager v) {
		Faction f = Factions.around(level.getServer(), level, v.blockPosition(), Wells.TOWN);
		if (f == null) {
			return false;
		}
		Works.Built b = Wells.nearest(level, f, v.blockPosition(), true);
		return b != null && Wells.middle(b).closerThan(v.blockPosition(), WELL_REACH);
	}

	// ---- a drink at a stall ---------------------------------------------------------------------------------------------

	/** {@code mob} keeps a stall or the market just now, so sells water. */
	static boolean sellOffered(ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || v.isBaby() || !v.isAlive() || !(v.level() instanceof ServerLevel level)) {
			return false;
		}
		long t = Royals.timeOfDay(Factions.level(level.getServer()));
		return t >= STALL_FROM && t < STALL_TO && stall(level, v) != null;
	}

	/** The town {@code v} keeps a stall in (standing by one, or by the market), or null. */
	private static @Nullable Faction stall(ServerLevel level, Villager v) {
		Faction f = Factions.around(level.getServer(), level, v.blockPosition(), Wells.TOWN);
		if (f == null) {
			return null;
		}
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0L && (b.entry().equals("stall") || b.entry().equals("market"))
				&& new AABB(b.min().getX(), b.min().getY(), b.min().getZ(), b.max().getX() + 1, b.max().getY() + 1, b.max().getZ() + 1)
					.inflate(STALL_REACH).contains(v.position())) {
				return f;
			}
		}
		return null;
	}

	/** {@code player} buys a bottle of clean water off {@code mob}'s stall. */
	static void buy(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return;
		}
		Faction f = stall(level, v);
		if (f == null) {
			return;
		}
		if (!Money.charge(player, f, (long)PRICE_BITS * Currency.BIT.base)) {
			say(level, player, v, "sell.poor");
			return;
		}
		Meals.pay(level.getServer(), f, PRICE_BITS);
		if (!pour(player)) {
			ItemStack bottle = cleanBottle();
			if (!player.getInventory().add(bottle)) {
				player.drop(bottle, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6F, 1.0F);
		say(level, player, v, "sell.done");
	}

	/** A bottle of clean water: Kitchen's, or a plain water bottle without it. */
	static ItemStack cleanBottle() {
		Item clean = BuiltInRegistries.ITEM.getOptional(CLEAN_WATER).orElse(null);
		return clean != null ? new ItemStack(clean) : PotionContents.createItemStack(Items.POTION, Potions.WATER);
	}

	// ---- filling what you carry -----------------------------------------------------------------------------------------

	/** Clean water into what {@code player} holds (main hand, then off hand) that takes it (Kitchen's). Whether any went in. */
	static boolean pour(ServerPlayer player) {
		kitchen();
		if (takesWater == null || giveClean == null) {
			return false;
		}
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			try {
				if (!held.isEmpty() && (boolean)takesWater.invoke(null, held) && (boolean)giveClean.invoke(null, player, hand, held)) {
					return true;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				return false;
			}
		}
		return false;
	}

	private static void kitchen() {
		if (lookedForKitchen) {
			return;
		}
		lookedForKitchen = true;
		if (!FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			return;
		}
		try {
			Class<?> sources = Class.forName("com.jaymoskitchen.climate.WaterSources");
			takesWater = sources.getMethod("takesWater", ItemStack.class);
			giveClean = sources.getMethod("giveClean", Player.class, InteractionHand.class, ItemStack.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for water to be spared: {}", e.toString());
		}
	}

	// ---- giving water ---------------------------------------------------------------------------------------------------

	/** {@code giver} uses what's in {@code hand} on {@code taker}: clean water, to one in need of it, is drunk. */
	private static boolean give(ServerPlayer giver, InteractionHand hand, LivingEntity taker) {
		ItemStack held = giver.getItemInHand(hand);
		if (held.isEmpty() || !needs(taker) || !(giver.level() instanceof ServerLevel level)) {
			return false;
		}
		boolean bottle = held.is(BuiltInRegistries.ITEM.getOptional(CLEAN_WATER).orElse(Items.AIR))
			|| !FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD) && held.is(Items.POTION)
				&& held.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER);
		if (!bottle && !sip(held)) {
			return false;
		}
		if (taker instanceof ServerPlayer drinker) {
			if (!KitchenCompat.drink(drinker, GIVEN)) {
				return false;
			}
		} else if (taker instanceof Villager v) {
			Needs.drank(v);
		}
		if (bottle && !giver.isCreative()) {
			held.shrink(1);
			ItemStack empty = new ItemStack(Items.GLASS_BOTTLE);
			if (held.isEmpty()) {
				giver.setItemInHand(hand, empty);
			} else if (!giver.getInventory().add(empty)) {
				giver.drop(empty, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		giver.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, taker.getX(), taker.getY(), taker.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.7F, 1.0F);
		level.sendParticles(ParticleTypes.SPLASH, taker.getX(), taker.getEyeY() - 0.2, taker.getZ(), 4, 0.1, 0.05, 0.1, 0.0);
		if (taker instanceof Villager v && !Downed.isDowned(v)) {
			Speech.sayTo(level, v, giver, Component.translatable("water.jaymoskingdoms.given." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
		String key = giver.getUUID() + "/" + taker.getUUID();
		long today = Deeds.today(level.getServer());
		Long last = GIVEN_ON.get(key);
		if (last == null || last != today) {
			GIVEN_ON.put(key, today);
			Karma.light(giver, GIVE_LIGHT, "gave_water");
		}
		return true;
	}

	/** {@code taker} is in need of a drink someone gives: downed, held captive, or (a player) gone thirsty. */
	static boolean needs(LivingEntity taker) {
		if (!taker.isAlive()) {
			return false;
		}
		if (Downed.isDowned(taker) || Captives.bound(taker)) {
			return true;
		}
		if (taker instanceof ServerPlayer p) {
			return StoryHard.shackled(p) || Busts.jailed(p) || KitchenCompat.water(p) <= THIRSTY;
		}
		return false;
	}

	/**
	 * A sip from a waterskin of clean water ({@code held}): one sip taken out of it. False if it isn't one, it's empty, or
	 * its water isn't clean.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static boolean sip(ItemStack held) {
		DataComponentType type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(SKIN_WATER);
		if (type == null) {
			return false;
		}
		Object water = held.get(type);
		if (water == null) {
			return false;
		}
		try {
			int sips = (int)water.getClass().getMethod("sips").invoke(water);
			boolean clean = (boolean)water.getClass().getMethod("clean").invoke(water);
			if (sips <= 0 || !clean) {
				return false;
			}
			held.set(type, water.getClass().getConstructor(int.class, boolean.class).newInstance(sips - 1, true));
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String answer) {
		Speech.sayTo(level, v, player, Component.translatable("water.jaymoskingdoms." + answer + "." + level.getRandom().nextInt(LINES)),
			answer.endsWith(".no") || answer.endsWith(".poor") ? Speech.YELLOW : Speech.WHITE);
	}
}
