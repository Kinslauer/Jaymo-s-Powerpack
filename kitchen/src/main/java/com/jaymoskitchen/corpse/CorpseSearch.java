package com.jaymoskitchen.corpse;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Andy (2026-12-09): "search should take some time, and make noise while you ruffle through their inventory like tarkov or
 * arc raiders" (his picks on the questions page, db picks/andy). Searching a body that isn't a player's:
 * <ul>
 * <li><b>The bar</b> ({@link #begin}): a short bar ({@link #OPEN_TICKS}) fills before its loot screen opens, rummaging all the
 * while. Stepping out of reach, being hurt, or taking hold of it stops it.</li>
 * <li><b>The search</b> ({@link CorpseLootMenu}): what it wears and holds shows at once; its pockets, its harness and what's
 * fitted to it turn up one slot at a time, top to bottom, each taking {@link #ticks} by how rare it is ({@link #EMPTY_TICKS}
 * to find a slot empty). What's turned up can be taken while the rest is still searched; Take all takes only that. Each
 * player searches it for themselves, and closing the screen keeps how far they got ({@code CorpseEntity#searchedBy}).</li>
 * <li><b>The noise</b>: a rummaging that sounds like what it wore ({@link #rummage}: cloth and leather, chain, plate, a
 * pack's buckles), and a pick-up sound as each thing turns up, louder for a rare one, heard {@link #REACH} blocks round
 * by players, and through {@link #setOnRummage} by Jaymo's Kingdoms' monsters, guards and the dead's own people, who come
 * to look. Started sneaking (held through the bar) it's half as loud and takes {@link #SNEAK_SLOW} as long.</li>
 * <li><b>Who's faster</b> ({@link #setPace}): Jaymo's Kingdoms says how much Stealth and a Thief's hands take off the time
 * and the noise.</li>
 * <li>Getting hurt closes the screen ({@link #register}).</li>
 * </ul>
 */
public final class CorpseSearch {
	// ===== the knobs ================================================================================================
	/** The bar before the screen opens (ticks, before pace and sneaking). */
	static final int OPEN_TICKS = 12;
	/** Ticks to turn up an empty slot, and a common, uncommon, rare and epic thing. */
	static final int EMPTY_TICKS = 6, COMMON_TICKS = 10, UNCOMMON_TICKS = 16, RARE_TICKS = 24, EPIC_TICKS = 32;
	/** How far (blocks) the rummaging carries; started sneaking, this share of it, and this many times as long. */
	static final double REACH = 16.0, SNEAK_QUIET = 0.5, SNEAK_SLOW = 1.5;
	/** A rummaging sound every this many ticks; a noise for the Kingdoms' ears every this many. */
	static final int RUMMAGE_EVERY = 8, NOISE_EVERY = 20;
	// ================================================================================================================

	/** Jaymo's Kingdoms: the share of the time and the noise {@code player}'s skill leaves (1 = none taken off). */
	private static ToDoubleFunction<Player> pace = player -> 1.0;
	/** Jaymo's Kingdoms: told of each rummage, {player, body, reach in blocks}. */
	private static Consumer<Object[]> onRummage = o -> {
	};

	/** A bar under way: whose, on which body, from when (game time), how long it takes. */
	private record Opening(int body, long start, int ticks) {
	}

	private static final Map<UUID, Opening> OPENING = new HashMap<>();

	private CorpseSearch() {
	}

	/** (Jaymo's Kingdoms, by reflection) the share of the time and the noise a player's skill leaves. */
	public static void setPace(ToDoubleFunction<Player> hook) {
		pace = hook;
	}

	/** (Jaymo's Kingdoms, by reflection) told of each rummage: {player, body, reach in blocks}. */
	public static void setOnRummage(Consumer<Object[]> hook) {
		onRummage = hook;
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CorpseSearch::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
			if (entity instanceof ServerPlayer player && !blocked && damage > 0.0F) {
				// (Andy's pick: getting hurt closes the screen, as a pickpocket's lift is cut short)
				OPENING.remove(player.getUUID());
				if (player.containerMenu instanceof CorpseLootMenu menu && menu.searches()) {
					player.closeContainer();
				}
			}
		});
	}

	/** {@code player}'s skill share, 1 if the hook fails. */
	static double paceOf(Player player) {
		try {
			return Math.max(0.2, Math.min(1.0, pace.applyAsDouble(player)));
		} catch (RuntimeException e) {
			return 1.0;
		}
	}

	/** Server: the bar before {@code body}'s loot screen opens for {@code player}. */
	static void begin(ServerPlayer player, CorpseEntity body) {
		int ticks = (int) Math.ceil(OPEN_TICKS * paceOf(player));
		OPENING.put(player.getUUID(), new Opening(body.getId(), player.level().getGameTime(), Math.max(4, ticks)));
	}

	/** Whether {@code player} is filling the bar to search {@code body}. */
	static boolean opening(Player player, Entity body) {
		Opening o = OPENING.get(player.getUUID());
		return o != null && o.body() == body.getId();
	}

	private static void tick(MinecraftServer server) {
		if (OPENING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Opening>> it = OPENING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Opening> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Opening o = e.getValue();
			if (player == null || !(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()
				|| !(level.getEntity(o.body()) instanceof CorpseEntity body) || !body.lootable() || !player.isWithinEntityInteractionRange(body, 1.0)
				|| player.containerMenu != player.inventoryMenu || CorpseEntity.carriedBy(player) != null || CorpseEntity.draggedBy(player) != null) {
				it.remove();
				continue;
			}
			long held = level.getGameTime() - o.start();
			// (sneaking held through the bar: a quiet search, and a slow one)
			boolean sneaking = player.isShiftKeyDown();
			int ticks = sneaking ? (int) Math.ceil(o.ticks() * SNEAK_SLOW) : o.ticks();
			if (held % RUMMAGE_EVERY == 0) {
				rummage(level, player, body, sneaking);
			}
			com.jaymoskitchen.HudBars.hold(player, "corpse_search", Math.min(1.0F, held / (float) ticks), com.jaymoskitchen.HudBars.GREY,
				Component.translatable("bar.jaymoskitchen.searching", body.getDisplayName()), true);
			if (held >= ticks) {
				it.remove();
				body.openSearch(player, sneaking);
				com.jaymoskitchen.LessonSteps.did(player, "body.search");
			}
		}
	}

	/** How long (ticks) turning up {@code stack} takes, before pace and sneaking: by how rare it is; an empty slot is quick. */
	static int ticks(ItemStack stack) {
		if (stack.isEmpty()) {
			return EMPTY_TICKS;
		}
		return switch (stack.getRarity()) {
			case UNCOMMON -> UNCOMMON_TICKS;
			case RARE -> RARE_TICKS;
			case EPIC -> EPIC_TICKS;
			default -> COMMON_TICKS;
		};
	}

	/** How far (blocks) {@code player}'s rummaging carries now. */
	static double reach(Player player, boolean sneaking) {
		return REACH * (sneaking ? SNEAK_QUIET : 1.0) * paceOf(player);
	}

	/** One rummage on {@code body} by {@code player}: its sound to everyone near, and every so often a noise for Kingdoms' ears. */
	static void rummage(ServerLevel level, Player player, CorpseEntity body, boolean sneaking) {
		double reach = reach(player, sneaking);
		Holder<SoundEvent> sound = rummageSound(body, level.getRandom().nextInt(3));
		sound(level, body, sound, 0.55F, 0.85F + level.getRandom().nextFloat() * 0.3F, reach);
		if (level.getGameTime() % NOISE_EVERY < RUMMAGE_EVERY) {
			try {
				onRummage.accept(new Object[] {player, body, reach});
			} catch (RuntimeException e) {
				com.jaymoskitchen.JaymosKitchen.LOGGER.debug("A body-search hook failed: {}", e.toString());
			}
		}
	}

	/** A thing turned up: a pick-up sound, louder and lower for a rarer one. */
	static void found(ServerLevel level, Player player, CorpseEntity body, ItemStack stack, boolean sneaking) {
		if (stack.isEmpty()) {
			return;
		}
		float volume = switch (stack.getRarity()) {
			case UNCOMMON -> 0.5F;
			case RARE -> 0.75F;
			case EPIC -> 1.0F;
			default -> 0.3F;
		};
		float pitch = switch (stack.getRarity()) {
			case RARE -> 1.0F;
			case EPIC -> 0.85F;
			default -> 1.3F + level.getRandom().nextFloat() * 0.2F;
		};
		sound(level, body, SoundEvents.ITEM_PICKUP, volume, pitch, reach(player, sneaking));
	}

	/**
	 * What going through {@code body} sounds like, by what it wore: chain clinks, plate rings, leather and cloth rustle, and
	 * a pack's buckles where it wore harness ({@code roll} 0-2 picks among them).
	 */
	static Holder<SoundEvent> rummageSound(CorpseEntity body, int roll) {
		String worn = wornIds(body);
		if (roll == 2 && body.harnessPlaces() > 0) {
			return SoundEvents.ARMOR_EQUIP_GENERIC;
		}
		if (worn.contains("chain")) {
			return roll == 0 ? SoundEvents.ARMOR_EQUIP_CHAIN : SoundEvents.ARMOR_EQUIP_LEATHER;
		}
		if (worn.contains("iron") || worn.contains("netherite") || worn.contains("diamond") || worn.contains("gold") || worn.contains("plate")
			|| worn.contains("steel")) {
			return roll == 0 ? SoundEvents.ARMOR_EQUIP_IRON : SoundEvents.ARMOR_EQUIP_LEATHER;
		}
		return roll == 1 ? BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.BUNDLE_INSERT) : SoundEvents.ARMOR_EQUIP_LEATHER;
	}

	/** The ids of what {@code body} wears on its chest and legs, run together. */
	private static String wornIds(CorpseEntity body) {
		ItemStack[] gear = body.wornGear();
		StringBuilder out = new StringBuilder();
		for (int i = 1; i <= 2 && i < gear.length; i++) {
			if (!gear[i].isEmpty()) {
				out.append(BuiltInRegistries.ITEM.getKey(gear[i].getItem()).getPath()).append(' ');
			}
		}
		return out.toString();
	}

	/** {@code sound} at {@code body}, to the players within {@code reach} blocks only (fainter the farther). */
	static void sound(ServerLevel level, Entity body, Holder<SoundEvent> sound, float volume, float pitch, double reach) {
		double r2 = reach * reach;
		long seed = level.getRandom().nextLong();
		for (ServerPlayer near : level.players()) {
			double d2 = near.distanceToSqr(body);
			if (d2 > r2) {
				continue;
			}
			// (the game's own falloff is a fixed 16 blocks: this keeps it to the reach given)
			float share = (float) (1.0 - Math.sqrt(d2) / Math.max(1.0, reach));
			near.connection.send(new ClientboundSoundPacket(sound, SoundSource.PLAYERS, near.getX() + (body.getX() - near.getX()) * 0.25,
				near.getY() + (body.getY() - near.getY()) * 0.25, near.getZ() + (body.getZ() - near.getZ()) * 0.25, volume * Math.max(0.15F, share),
				pitch, seed));
		}
	}

	/** {@link #sound} for a plain sound event. */
	static void sound(ServerLevel level, Entity body, SoundEvent sound, float volume, float pitch, double reach) {
		sound(level, body, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), volume, pitch, reach);
	}
}
