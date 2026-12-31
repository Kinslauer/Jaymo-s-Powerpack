package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hunters who took the craft further than most and came back changed, met on the road between towns (MCA travellers, by day,
 * one at a time near anyone, gone again after {@link #LIFE}). Each is one of:
 * <ul>
 * <li>a <b>trader</b>: sells silver a little under the guild's price;</li>
 * <li>a <b>teacher</b>: tells what a monster you have met fears ({@link Bestiary#toldOfAny}) and, for a fee, teaches a lean
 * ({@link HunterLink#LEANS}) or a formula ({@link HunterLink#DRAUGHTS}) you lack;</li>
 * <li>a <b>hireling</b>: follows you for a day for a fee ({@link McaCompat#follow}), then goes their own way.</li>
 * </ul>
 * Those who went too far are not met walking: they are the contract itself, a camp ({@link HunterDesigns#camp}) with a cursed
 * person in it ({@link Contracts}, the {@code camp} lair).
 * <p>Hook: the mutations and marks of a later patch join a changed hunter by {@link #addMark} (called with the traveller and its kind
 * when one turns up); nothing is added here.
 */
public final class ChangedHunters {
	// ===== the knobs ================================================================================================
	/** How often one may turn up (ticks between tries), the chance each try for each player, and how long one stays. */
	static final int EVERY = 1200;
	static final float CHANCE = 0.04F;
	static final long LIFE = 24000L;
	/** The least time between travellers for one player (ticks). */
	static final long COOLDOWN = 24000L * 2;
	/** How far from a player one turns up (blocks); the player is on the road: at least this far from a town and no further than this. */
	static final int SPAWN_NEAR = 22, SPAWN_FAR = 38;
	static final double TOWN_NEAR = 64.0, TOWN_FAR = 220.0;
	/** Prices (milli): an ingot and a lump of ore (under the guild's), a lean, a formula, a day's hire. */
	static final long INGOT_PRICE = 6_000L, RAW_PRICE = 3_000L, LEAN_PRICE = 30_000L, FORMULA_PRICE = 20_000L, HIRE_PRICE = 40_000L;
	/** How long a hire lasts (ticks), and how long the hired one's contract with you is checked (ticks). */
	static final long HIRE_TICKS = 24000L;
	static final int CHECK_TICKS = 100;
	static final String[] NAMES = {"Corvin", "Isaut", "Brennick", "Hale", "Maud", "Orrin", "Sable", "Tamsin"};
	// ================================================================================================================

	static final String TAG = "jaymoskingdoms.changed_hunter";
	enum Kind { TRADER, TEACHER, HIRELING }

	/** The travellers about (uuid to when they came), when each player last met one, and the hired (uuid to when the hire ends). */
	private static final Map<UUID, Long> ABOUT = new HashMap<>(), HIRED = new HashMap<>();
	private static final Map<UUID, Long> MET = new HashMap<>();
	/** What a later patch adds to a changed hunter when one turns up: its mutations and marks. */
	private static final List<BiConsumer<Villager, Kind>> MARK_FILLERS = new ArrayList<>();

	private ChangedHunters() {
	}

	/** A hook: a later patch's mutations and marks, put on a changed hunter as one turns up. */
	static void addMark(BiConsumer<Villager, Kind> filler) {
		MARK_FILLERS.add(filler);
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			int tick = server.getTickCount();
			if (tick % CHECK_TICKS == 0) {
				hires(server);
			}
			if (tick % EVERY == 0) {
				ServerLevel level = Factions.level(server);
				gone(level);
				come(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			HIRED.clear();
			MET.clear();
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (is(entity) && !ABOUT.containsKey(entity.getUUID())) {
				ABOUT.put(entity.getUUID(), -LIFE);
			}
		});
	}

	static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	private static @Nullable Kind kindOf(Entity e) {
		for (Kind k : Kind.values()) {
			if (e.entityTags().contains(TAG + "." + k.name().toLowerCase(java.util.Locale.ROOT))) {
				return k;
			}
		}
		return null;
	}

	/** Travellers whose day is over walk out of the world (when no one is near), unless hired. */
	private static void gone(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Map.Entry<UUID, Long>> it = ABOUT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			Entity who = level.getEntity(e.getKey());
			if (who == null) {
				continue;
			}
			if (!who.isAlive()) {
				it.remove();
			} else if (now - e.getValue() > LIFE && !HIRED.containsKey(e.getKey()) && level.getNearestPlayer(who, SPAWN_NEAR) == null) {
				McaCompat.vanish(who);
				it.remove();
			}
		}
	}

	/** By day, now and then, a changed hunter near a player out on the road. */
	private static void come(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		if (!level.isBrightOutside() || !ABOUT.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			BlockPos at = player.blockPosition();
			if (player.isCreative() || player.isSpectator() || !player.isAlive() || now - MET.getOrDefault(player.getUUID(), -COOLDOWN) < COOLDOWN
				|| random.nextFloat() >= CHANCE || Factions.around(server, level, at, TOWN_NEAR) != null || Factions.around(server, level, at, TOWN_FAR) == null) {
				continue;
			}
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = SPAWN_NEAR + random.nextInt(SPAWN_FAR - SPAWN_NEAR);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * r, player.getY(), player.getZ() + Math.sin(angle) * r);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(ground.below()).isEmpty()) {
				continue;
			}
			Villager hunter = McaCompat.visitor(level, Vec3.atBottomCenterOf(ground), null, false);
			if (hunter == null) {
				continue;
			}
			Kind kind = Kind.values()[random.nextInt(Kind.values().length)];
			hunter.addTag(TAG);
			hunter.addTag(TAG + "." + kind.name().toLowerCase(java.util.Locale.ROOT));
			McaCompat.rename(hunter, NAMES[random.nextInt(NAMES.length)] + " the Hunter");
			MARK_FILLERS.forEach(f -> f.accept(hunter, kind));
			ABOUT.put(hunter.getUUID(), now);
			MET.put(player.getUUID(), now);
			JaymosKingdoms.LOGGER.info("A changed hunter ({}) turns up on the road near {}: a hunter of the old craft, passing between towns", kind, player.getName().getString());
			return;
		}
	}

	/** A hire that has run its day ends: they stop following and go their own way. */
	private static void hires(MinecraftServer server) {
		if (HIRED.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Map.Entry<UUID, Long>> it = HIRED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			Entity who = level.getEntity(e.getKey());
			if (who == null) {
				continue;
			}
			if (!who.isAlive()) {
				it.remove();
			} else if (now >= e.getValue()) {
				if (who instanceof Villager v) {
					McaCompat.stopFollowing(v);
				}
				ABOUT.put(e.getKey(), -LIFE);
				it.remove();
			}
		}
	}

	/** The traveller {@code who} speaks with {@code player}. */
	static void talk(ServerLevel level, ServerPlayer player, LivingEntity who) {
		Kind kind = kindOf(who);
		if (kind == null) {
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		switch (kind) {
			case TRADER -> {
				choices.add(Menus.Choice.of(Component.translatable("changed.jaymoskingdoms.ingot", Money.text(INGOT_PRICE)), Money.canPay(player, INGOT_PRICE),
					p -> sell(level, p, who, HunterLink.silver("silver_ingot", 1), INGOT_PRICE)));
				choices.add(Menus.Choice.of(Component.translatable("changed.jaymoskingdoms.raw", Money.text(RAW_PRICE)), Money.canPay(player, RAW_PRICE),
					p -> sell(level, p, who, HunterLink.silver("raw_silver", 1), RAW_PRICE)));
			}
			case TEACHER -> {
				choices.add(Menus.Choice.of(Component.translatable("changed.jaymoskingdoms.fears"), p -> fears(level, p, who)));
				String lean = nextLean(player);
				if (lean != null) {
					choices.add(Menus.Choice.of(Component.translatable("changed.jaymoskingdoms.lean", Component.translatable("changed.jaymoskingdoms.lean." + lean), Money.text(LEAN_PRICE)),
						Money.canPay(player, LEAN_PRICE), p -> teachLean(level, p, who, lean)));
				}
				String formula = nextFormula(player);
				if (formula != null) {
					choices.add(Menus.Choice.of(Component.translatable("changed.jaymoskingdoms.formula", Component.translatable("guild.jaymoskingdoms.draught." + formula),
						Money.text(FORMULA_PRICE)), Money.canPay(player, FORMULA_PRICE), p -> teachFormula(level, p, who, formula)));
				}
			}
			default -> choices.add(Menus.Choice.of(Component.translatable("changed.jaymoskingdoms.hire", Money.text(HIRE_PRICE)),
				Money.canPay(player, HIRE_PRICE) && !HIRED.containsKey(who.getUUID()), p -> hire(level, p, who)));
		}
		Menus.ask(player, who, Component.translatable("changed.jaymoskingdoms.hello." + kind.name().toLowerCase(java.util.Locale.ROOT) + "." + level.getRandom().nextInt(3)), choices);
	}

	private static void sell(ServerLevel level, ServerPlayer player, LivingEntity who, ItemStack stack, long price) {
		if (stack.isEmpty() || !Money.charge(player, price)) {
			return;
		}
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		Speech.tell(level, who, player, Component.translatable("changed.jaymoskingdoms.sold"), Speech.WHITE);
	}

	private static void fears(ServerLevel level, ServerPlayer player, LivingEntity who) {
		boolean told = Bestiary.toldOfAny(player);
		Speech.tell(level, who, player, Component.translatable("changed.jaymoskingdoms.fears." + (told ? "told" : "none")), told ? Speech.GOLD : Speech.WHITE);
	}

	private static @Nullable String nextLean(ServerPlayer player) {
		for (String lean : HunterLink.LEANS) {
			if (!HunterLink.knowsLean(player, lean)) {
				return lean;
			}
		}
		return null;
	}

	private static @Nullable String nextFormula(ServerPlayer player) {
		for (String d : HunterLink.DRAUGHTS) {
			if (!HunterLink.knows(player, HunterLink.formulaId(d))) {
				return d;
			}
		}
		return null;
	}

	private static void teachLean(ServerLevel level, ServerPlayer player, LivingEntity who, String lean) {
		if (!HunterLink.knowsLean(player, lean) && Money.charge(player, LEAN_PRICE) && HunterLink.learnLean(player, lean)) {
			Speech.tell(level, who, player, Component.translatable("changed.jaymoskingdoms.taught"), Speech.GOLD);
		}
	}

	private static void teachFormula(ServerLevel level, ServerPlayer player, LivingEntity who, String draught) {
		if (!HunterLink.knows(player, HunterLink.formulaId(draught)) && Money.charge(player, FORMULA_PRICE) && HunterLink.learnFormula(player, draught)) {
			Speech.tell(level, who, player, Component.translatable("changed.jaymoskingdoms.taught"), Speech.GOLD);
		}
	}

	private static void hire(ServerLevel level, ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || HIRED.containsKey(who.getUUID()) || !Money.canPay(player, HIRE_PRICE)) {
			return;
		}
		if (McaCompat.follow(v, player) && Money.charge(player, HIRE_PRICE)) {
			HIRED.put(who.getUUID(), level.getGameTime() + HIRE_TICKS);
			Speech.tell(level, who, player, Component.translatable("changed.jaymoskingdoms.hired"), Speech.WHITE);
		}
	}
}
