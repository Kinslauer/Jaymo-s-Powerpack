package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * Sprint stamina, after Walk Jog Run's (LGPL; its idea only, our own code). Sprinting spends your wind ({@link #MAX})
 * instead of food, and how much wind you can hold is how full you are: a full hunger bar holds all of it, half a bar half
 * of it. Run it out and you're winded: slowed for {@link #WINDED_TICKS}, no sprinting until it's back to
 * {@link #RECOVER_SHARE}. It comes back once you've stopped sprinting for {@link #REFILL_DELAY}.
 * <p>
 * With Jaymo's Powers there is one bar for everything (Andy, 2026-11-30: "having two stamina systems doesnt make sense"):
 * its stamina ({@code stamina.Feathers}) is spent and drawn, and this only says who is sprinting and whose adrenaline burns
 * ({@link #MERGED}). On its own, Kitchen keeps the wind below. Powers' overclocked speedsters run on their power
 * ({@link #addTireless}).
 * <p>Andy (2026-11-23): adrenaline "should fill the new stamina 'wind' meter, when it depletes you lose the adrenaline".
 * Jaymo's Powers fills the wind as adrenaline kicks in ({@link #fill}) and, while it lasts, the wind burns
 * ({@link #addBurning}): it doesn't come back, and it runs down by {@link #BURN} a tick on top of what sprinting spends.
 * Run dry, you're winded as from a sprint, and Powers ends the adrenaline.
 */
public final class Stamina {
	/** Jaymo's Powers' stamina keeps the breath instead of this wind. */
	public static final boolean MERGED;
	private static final java.lang.invoke.MethodHandle BREATHE, OUT_OF_BREATH, VIEW_SPENT, FILL;
	/** Jaymo's Powers' {@code Feathers.spend}, if it has one: a heave's wind comes out of its stamina then. */
	private static final java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle SPEND;

	static {
		java.lang.invoke.MethodHandle breathe = null, out = null, spent = null, fill = null, spend = null;
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
				Class<?> c = Class.forName("com.jaymospowers.stamina.Feathers");
				breathe = lookup.findStatic(c, "breathe", java.lang.invoke.MethodType.methodType(void.class, ServerPlayer.class, boolean.class, boolean.class));
				out = lookup.findStatic(c, "outOfBreath", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				spent = lookup.findStatic(c, "exhausted", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				fill = lookup.findStatic(c, "fill", java.lang.invoke.MethodType.methodType(void.class, ServerPlayer.class));
				try {
					spend = lookup.findStatic(c, "spend", java.lang.invoke.MethodType.methodType(boolean.class, ServerPlayer.class, int.class));
				} catch (ReflectiveOperationException e) {
					spend = null;
				}
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKitchen.LOGGER.warn("Jaymo's Powers has no breath to share (an older Powers?); sprinting keeps its own wind", e);
				breathe = null;
			}
		}
		BREATHE = breathe;
		OUT_OF_BREATH = out;
		VIEW_SPENT = spent;
		FILL = fill;
		SPEND = breathe != null ? spend : null;
		MERGED = breathe != null;
	}

	/** A full bar. */
	public static final float MAX = 20.0F;
	/** Spent a tick sprinting (a full bar lasts twenty seconds), and refilled a tick at rest. */
	static final float SPRINT_COST = 0.05F, REFILL = 0.1F;
	/** Ticks after a sprint before it refills; ticks you're slowed when it runs out. */
	static final int REFILL_DELAY = 20, WINDED_TICKS = 60;
	/** Winded until it's refilled to this share of what you can hold. */
	static final float RECOVER_SHARE = 0.25F;
	/** Burning (adrenaline): spent a tick even at rest (a full bar lasts about 30 seconds standing, 12 sprinting). */
	static final float BURN = MAX / 600.0F;

	/** What you have, what you can hold now, and whether you're winded. */
	public record Wind(float left, float cap, boolean winded) {
		static final StreamCodec<ByteBuf, Wind> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Wind::left,
			ByteBufCodecs.FLOAT, Wind::cap,
			ByteBufCodecs.BOOL, Wind::winded,
			Wind::new);
		public static final Wind FULL = new Wind(MAX, MAX, false);
	}

	/** Synced to you for the HUD and your own client's sprint (absent = full). Not saved: you log in rested. */
	public static final AttachmentType<Wind> WIND = AttachmentRegistry.create(JaymosKitchen.id("wind"),
		builder -> builder.syncWith(Wind.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	private static final class State {
		float left = MAX;
		int rested, windedFor;
		boolean winded;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	/** Who sprints without spending wind (Jaymo's Powers' overclocked speedsters); other mods add by reflection. */
	private static final List<Predicate<Player>> TIRELESS = new CopyOnWriteArrayList<>();
	/** Whose wind burns and doesn't come back (Jaymo's Powers' adrenaline); other mods add by reflection. */
	private static final List<Predicate<Player>> BURNING = new CopyOnWriteArrayList<>();

	private Stamina() {
	}

	/** For other mods (by reflection): who runs without tiring. */
	public static void addTireless(Predicate<Player> tireless) {
		TIRELESS.add(tireless);
	}

	/** For other mods (by reflection): whose wind burns ({@link #BURN} a tick) and doesn't come back. */
	public static void addBurning(Predicate<Player> burning) {
		BURNING.add(burning);
	}

	/**
	 * For other mods (by reflection): the wind filled to all {@code player} can hold now, and no longer winded. False (and
	 * nothing done) while the stamina rule is off, when no wind is kept.
	 */
	public static boolean fill(ServerPlayer player) {
		if (!player.level().getGameRules().get(Climate.STAMINA)) {
			return false;
		}
		if (MERGED) {
			try {
				FILL.invoke(player);
				return true;
			} catch (Throwable e) {
				return false;
			}
		}
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		state.left = MAX * player.getFoodData().getFoodLevel() / 20.0F;
		state.winded = false;
		state.windedFor = 0;
		state.rested = 0;
		// (synced now, so whoever reads it this tick sees it full)
		if (state.left >= MAX) {
			player.removeAttached(WIND);
		} else {
			player.setAttached(WIND, new Wind(state.left, state.left, false));
		}
		return true;
	}

	/**
	 * For a heave of a body from a drag (Andy, 2026-12-04): {@code cost} of wind spent at once (a sprint spends
	 * {@link #SPRINT_COST} a tick, so 1 is a second's sprint). False, and nothing spent, if there isn't that much left or
	 * you're winded; true without the stamina rule, when no wind is kept. With Jaymo's Powers it comes out of its stamina
	 * (half-feathers, rounded up).
	 */
	public static boolean spend(ServerPlayer player, float cost) {
		if (cost <= 0.0F || player.isCreative() || player.isSpectator() || !player.level().getGameRules().get(Climate.STAMINA)) {
			return true;
		}
		if (MERGED) {
			if (SPEND == null) {
				return true;
			}
			try {
				return (boolean) SPEND.invoke(player, (int) Math.ceil(cost));
			} catch (Throwable e) {
				return true;
			}
		}
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		if (state.winded || state.left < cost) {
			return false;
		}
		state.left -= cost;
		state.rested = 0;
		player.setAttached(WIND, new Wind(state.left, MAX * player.getFoodData().getFoodLevel() / 20.0F, false));
		return true;
	}

	/**
	 * A blow stopped on a raised guard (Andy, Vanilla+ 2026-12-12: "middle block should defend against everything only
	 * taking from your stamina (wind) and dropping your guard till it restores when empty"): {@code cost} of wind spent.
	 * Short of that, what's left goes, you're winded ({@link #windOut}) and false comes back: the guard drops and stays
	 * down while you're winded ({@code pw.combat.Guard#windLocked}). True without the stamina rule, in creative or
	 * spectator. With Jaymo's Powers it's {@link #spend} (its stamina decides).
	 */
	public static boolean guard(ServerPlayer player, float cost) {
		if (spend(player, cost)) {
			return true;
		}
		if (MERGED) {
			return false;
		}
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		if (!state.winded) {
			windOut(player, state);
		}
		state.rested = 0;
		// (synced now, so the guard comes down on both sides at once)
		player.setAttached(WIND, new Wind(0.0F, MAX * player.getFoodData().getFoodLevel() / 20.0F, true));
		return false;
	}

	/** The rule switched off: no wind kept, nothing winded. */
	static void clear(ServerPlayer player) {
		STATES.remove(player.getUUID());
		player.removeAttached(WIND);
	}

	public static Wind wind(Player player) {
		if (MERGED) {
			// (adrenaline asks only whether it has run dry)
			try {
				return (boolean) VIEW_SPENT.invoke(player) ? new Wind(0.0F, MAX, true) : Wind.FULL;
			} catch (Throwable e) {
				return Wind.FULL;
			}
		}
		return player.getAttachedOrElse(WIND, Wind.FULL);
	}

	/** Out of wind: no sprinting. Both sides. */
	public static boolean winded(Player player) {
		if (MERGED) {
			try {
				return (boolean) OUT_OF_BREATH.invoke(player);
			} catch (Throwable e) {
				return false;
			}
		}
		return wind(player).winded();
	}

	static void forget(UUID id) {
		STATES.remove(id);
	}

	private static boolean tireless(Player player) {
		return any(TIRELESS, player);
	}

	private static boolean any(List<Predicate<Player>> list, Player player) {
		for (Predicate<Player> t : list) {
			if (t.test(player)) {
				return true;
			}
		}
		return false;
	}

	/** Run dry: winded, slowed, the sprint stopped, a gasp. */
	private static void windOut(ServerPlayer player, State state) {
		state.left = 0.0F;
		state.winded = true;
		state.windedFor = WINDED_TICKS;
		player.setSprinting(false);
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WINDED_TICKS, 0, false, false, true));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.8F, 0.9F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.stamina.winded").withStyle(ChatFormatting.GRAY));
	}

	/** Every tick, survival and adventure. */
	static void tick(ServerPlayer player) {
		if (MERGED) {
			boolean running = player.isSprinting() && !player.getAbilities().mayfly && !player.isPassenger() && !tireless(player);
			try {
				BREATHE.invoke(player, running, any(BURNING, player));
			} catch (Throwable e) {
				JaymosKitchen.LOGGER.debug("Couldn't hand the breath to Jaymo's Powers", e);
			}
			return;
		}
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		float cap = MAX * player.getFoodData().getFoodLevel() / 20.0F;
		boolean sprinting = player.isSprinting() && !player.getAbilities().mayfly && !player.isPassenger() && !tireless(player);
		// (adrenaline: it burns even at rest, and nothing comes back while it lasts)
		boolean burning = !state.winded && any(BURNING, player);
		if (sprinting || burning) {
			state.rested = 0;
			state.left -= (sprinting ? SPRINT_COST : 0.0F) + (burning ? BURN : 0.0F);
			if (state.left <= 0.0F) {
				windOut(player, state);
			}
		} else if (state.windedFor > 0) {
			state.windedFor--;
		} else if (++state.rested >= REFILL_DELAY) {
			state.left += REFILL;
		}
		state.left = Math.min(state.left, cap);
		if (state.winded && state.windedFor <= 0 && state.left >= cap * RECOVER_SHARE && cap > 0.0F) {
			state.winded = false;
		}
		Wind now = new Wind(state.left, cap, state.winded);
		Wind was = wind(player);
		if (state.left >= MAX && !state.winded) {
			player.removeAttached(WIND);
		} else if (Math.abs(was.left() - now.left()) >= 0.25F || was.cap() != now.cap() || was.winded() != now.winded()
			|| now.left() >= cap != was.left() >= was.cap()) {
			player.setAttached(WIND, now);
		}
	}
}
