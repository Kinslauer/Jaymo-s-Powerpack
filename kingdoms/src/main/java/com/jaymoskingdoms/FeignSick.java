package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Andy (captive escapes, 2026-12-03): faking sick. Down on one knee ({@link KneelFirst}) with nothing in either hand, a
 * captive looks straight down at their own feet and holds use: they curl up on their side ({@link #CURLING}), groan and cough. After {@link #CALL_AFTER}
 * ticks of it a captor who can see them ({@link CaptiveConduct#watcher}) comes over to look. Getting up before he's there
 * calls it off.
 * <ul>
 * <li><b>Seen through</b> ({@link #seenChance}: his temperament, and the captive's Stealth): a beating
 * ({@link CaptiveConduct#actUpTo} "faked"), and nobody comes to a groan of theirs for {@link #FOOLED_FOR}.</li>
 * <li><b>Believed by a kind one</b>: he takes them off the chain to sit by the camp's fire a while, under watch
 * ({@link CaptiveOutings#fire}).</li>
 * <li><b>Believed by any other</b>: he leans over them for {@link #LEAN_TICKS}, his belt knife in reach. The pickpocket hold
 * on him then takes it from any side ({@link Pickpocket}); felt ({@link #grabFeel}) and it's acting up. The knife cuts a
 * rope and saws a chain ({@link Shackles}). A captor has one knife to lose ({@link #KNIFE_GONE}).</li>
 * </ul>
 * Someone comes once a day at most ({@link #ONCE}).
 */
public final class FeignSick {
	/** How far down (degrees of pitch) the captive must look: straight at their own feet. */
	static final float LOOK_DOWN = 70.0F;
	/** Holding use repeats every 4 ticks: no repeat for this long and they've stopped. */
	static final int HOLD_GRACE = 10;
	/** Ticks curled up before a captor comes over, between groans, and how long he tries to reach them. */
	static final int CALL_AFTER = 100, GROAN_EVERY = 45, WALK = 300;
	/** How close the one checking comes (blocks). */
	static final double CHECK_REACH = 1.6;
	/** How long a believer leans over them (ticks), longer while a hand is in his belt. */
	static final int LEAN_TICKS = 160;
	/** The chance he sees through it, before his temperament; what each Stealth level takes off; its bounds. */
	static final float SEEN_BASE = 0.4F, SEEN_STEALTH = 0.04F, SEEN_LEAST = 0.05F, SEEN_MOST = 0.9F;
	/** The chance a hand at his knife is felt, before Stealth (which takes {@link Pickpocket#FEEL_STEALTH} a level off it). */
	static final float KNIFE_FEEL = 0.35F;
	/** Nobody comes again for a day after a look; for three after one seen through. */
	static final long ONCE = 24000L, FOOLED_FOR = 3L * 24000L;
	/** Lines for each kind of thing said. */
	static final int LINES = 3;
	/** How far a groan is heard. */
	static final double GROAN_HEARD = 12.0;

	/** On a captive player: the game time before which a groan of theirs brings nobody. Saved. */
	static final AttachmentType<Long> NOBODY_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("feign_nobody_until"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());
	/** On a captor: the knife on his belt was lifted by a captive. Saved. */
	static final AttachmentType<Boolean> KNIFE_GONE = AttachmentRegistry.create(JaymosKingdoms.id("feign_knife_gone"),
		builder -> builder.persistent(Codec.BOOL));

	/**
	 * On a captive curled up: the game time of their last cough, so everyone draws them lying curled on their side and the
	 * shoulders jerk with each cough ({@code FeignPose}). Synced to everyone, not saved.
	 */
	public static final AttachmentType<Long> CURLING = AttachmentRegistry.create(JaymosKingdoms.id("feign_curling"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));
	/** On a captor leaning over one sick: the captive's entity id ({@code FeignPose} bends him over them). Synced to everyone, not saved. */
	public static final AttachmentType<Integer> LEANING_OVER = AttachmentRegistry.create(JaymosKingdoms.id("feign_leaning_over"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));

	private static final Identifier COUGH = JaymosKingdoms.id("blight.cough");

	/** A captive curled up: since when, the last use held, the next groan, and the captor on his way (and since when). */
	private static final class Curl {
		final long since;
		long held, nextGroan;
		@Nullable Mob checker;
		long checkSince;

		Curl(long now) {
			this.since = now;
			this.held = now;
			this.nextGroan = now;
		}
	}

	/** A believer leaning over a captive: who, and till when. */
	private static final class Lean {
		final Mob captor;
		long until;

		Lean(Mob captor, long until) {
			this.captor = captor;
			this.until = until;
		}
	}

	/** Captive → their curl-up. */
	private static final Map<UUID, Curl> CURLED = new HashMap<>();
	/** Captive → the one leaning over them. */
	private static final Map<UUID, Lean> LEANING = new HashMap<>();

	private FeignSick() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FeignSick::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Lean l : LEANING.values()) {
				l.captor.removeAttached(LEANING_OVER);
			}
			CURLED.clear();
			LEANING.clear();
		});
	}

	/**
	 * (From {@link CaptiveHands}: kneeling, the main hand empty.) {@code player} uses the ground at {@code pos}: if their off
	 * hand is empty too and they look straight down at their own feet, they curl up (or keep at it). True if so.
	 */
	static boolean curl(ServerLevel level, ServerPlayer player, BlockPos pos) {
		if (player.getXRot() < LOOK_DOWN || !player.getOffhandItem().isEmpty() || pos.getY() >= player.getY()
			|| net.minecraft.world.phys.Vec3.atCenterOf(pos).subtract(player.position()).horizontalDistance() > 1.5 || !CaptiveConduct.behaving(player)
			|| !CaptiveConduct.settled(player) || CaptiveOutings.out(player)) {
			return false;
		}
		long now = level.getGameTime();
		Curl c = CURLED.get(player.getUUID());
		if (c == null) {
			CURLED.put(player.getUUID(), new Curl(now));
			player.setAttached(CURLING, now);
		} else {
			c.held = now;
		}
		return true;
	}

	/** {@code player} is curled up just now. */
	static boolean curled(ServerPlayer player) {
		return CURLED.containsKey(player.getUUID());
	}

	/** {@code m} is on his way to look at a captive curled up, or leaning over one. */
	public static boolean busy(Mob m) {
		for (Curl c : CURLED.values()) {
			if (c.checker == m) {
				return true;
			}
		}
		for (Lean l : LEANING.values()) {
			if (l.captor == m) {
				return true;
			}
		}
		return false;
	}

	/** {@code mark} leans over {@code player}, who's sick (they think): his belt is in reach from any side. */
	static boolean leaning(LivingEntity mark, ServerPlayer player) {
		Lean l = LEANING.get(player.getUUID());
		return l != null && l.captor == mark;
	}

	/** {@code e} leans over a captive with his knife still on him: worth a hand ({@link Pickpocket#markable}). */
	static boolean knifeOn(LivingEntity e) {
		if (e.hasAttached(KNIFE_GONE)) {
			return false;
		}
		for (Lean l : LEANING.values()) {
			if (l.captor == e) {
				return true;
			}
		}
		return false;
	}

	/** The knife off {@code mark}'s belt, if he's leaning over {@code player} and still has it; else nothing. */
	static ItemStack liftKnife(ServerPlayer player, LivingEntity mark) {
		if (!leaning(mark, player) || mark.hasAttached(KNIFE_GONE)) {
			return ItemStack.EMPTY;
		}
		mark.setAttached(KNIFE_GONE, true);
		return new ItemStack(knife());
	}

	/** The chance a hand at the knife of one leaning over {@code player} is felt: less the higher their Stealth. */
	static float grabFeel(ServerPlayer player) {
		return KNIFE_FEEL * Math.max(0.0F, 1.0F - Pickpocket.FEEL_STEALTH * stealth(player));
	}

	/** A captor's belt knife: Jaymo's Kitchen's iron knife, else Powers' primitive one, else a flint. */
	private static Item knife() {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskitchen", "iron_knife"))
			.or(() -> BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "primitive_knife")))
			.orElse(Items.FLINT);
	}

	private static int stealth(ServerPlayer player) {
		return Skills.level(Skills.of(player).xp(Skills.Pillar.STEALTH), Skills.MAX_LEVEL);
	}

	/** The chance {@code captor} sees through {@code player}'s act: his nature, and their Stealth. */
	static float seenChance(ServerPlayer player, Mob captor) {
		float c = SEEN_BASE - SEEN_STEALTH * stealth(player);
		Temperaments.Temperament t = Temperaments.of(captor);
		if (t != null) {
			c += switch (t) {
				case SUSPICIOUS -> 0.25F;
				case PROUD -> 0.1F;
				case KINDHEARTED -> -0.25F;
				case CHEERFUL, TIMID -> -0.1F;
				default -> 0.0F;
			};
		}
		return Mth.clamp(c, SEEN_LEAST, SEEN_MOST);
	}

	private static void tick(MinecraftServer server) {
		if (CURLED.isEmpty() && LEANING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Curl>> it = CURLED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Curl> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Curl c = e.getValue();
			if (player == null || !player.isAlive() || !CaptiveConduct.behaving(player) || Downed.isDowned(player)) {
				stop(c);
				it.remove();
				if (player != null) {
					player.removeAttached(CURLING);
				}
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			if (now - c.held > HOLD_GRACE || !KneelFirst.kneeling(player) || !CaptiveConduct.settled(player)) {
				// (up again before anyone came: called off)
				stop(c);
				it.remove();
				player.removeAttached(CURLING);
				continue;
			}
			if (now >= c.nextGroan) {
				groan(level, player);
				player.setAttached(CURLING, now);
				c.nextGroan = now + GROAN_EVERY + level.getRandom().nextInt(20);
			}
			if (c.checker == null) {
				if (now - c.since >= CALL_AFTER && player.getAttachedOrElse(NOBODY_UNTIL, Long.MIN_VALUE) <= now) {
					Mob m = CaptiveConduct.watcher(player);
					if (m != null && !CaptiveConduct.dealing(m) && !CaptiveOutings.busy(m) && !busy(m) && m.getTarget() == null && Temperaments.humanoid(m)) {
						c.checker = m;
						c.checkSince = now;
						say(level, m, "coming", Speech.WHITE);
					}
				}
				continue;
			}
			Mob m = c.checker;
			if (!m.isAlive() || m.isRemoved() || Downed.isDowned(m) || m.level() != level || m.getTarget() != null || now - c.checkSince > WALK) {
				stop(c);
				continue;
			}
			if (m.distanceTo(player) > CHECK_REACH) {
				if ((now - c.checkSince) % 10L == 0L) {
					m.getNavigation().moveTo(player, 0.9);
				}
				continue;
			}
			it.remove();
			player.removeAttached(CURLING);
			check(level, player, m, now);
		}
		for (Iterator<Map.Entry<UUID, Lean>> it = LEANING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Lean> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Lean l = e.getValue();
			Mob m = l.captor;
			if (player == null || !StoryHard.shackled(player) || !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || m.level() != player.level()
				|| m.getTarget() != null) {
				m.removeAttached(LEANING_OVER);
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			if (Pickpocket.handIn(player, m)) {
				// (he doesn't straighten up with a hand at his belt: he'd feel it go, or he wouldn't)
				l.until = Math.max(l.until, now + 10L);
			}
			if (now >= l.until) {
				m.removeAttached(LEANING_OVER);
				say(player.level(), m, "done", Speech.WHITE);
				it.remove();
				continue;
			}
			m.getNavigation().stop();
			m.getLookControl().setLookAt(player);
		}
	}

	/** The one coming to look turns back (or there was none). */
	private static void stop(Curl c) {
		if (c.checker != null) {
			c.checker.getNavigation().stop();
			c.checker = null;
		}
	}

	/** A groan, a cough: the sound, and now and then words for it. */
	private static void groan(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), Holder.direct(SoundEvent.createVariableRangeEvent(COUGH)), SoundSource.PLAYERS,
			0.8F, 0.85F + random.nextFloat() * 0.2F);
		if (random.nextFloat() < 0.6F) {
			String kind = Gags.gagged(player) ? "gagged" : "groan";
			Speech.say(level, player, Component.translatable("speech.jaymoskingdoms.feign." + kind + "." + random.nextInt(LINES)), Speech.WHITE, GROAN_HEARD);
		}
	}

	/** {@code captor} is at {@code player}'s side and looks them over. */
	private static void check(ServerLevel level, ServerPlayer player, Mob captor, long now) {
		captor.getNavigation().stop();
		captor.getLookControl().setLookAt(player);
		if (level.getRandom().nextFloat() < seenChance(player, captor)) {
			player.setAttached(NOBODY_UNTIL, now + FOOLED_FOR);
			say(level, captor, "seen", Speech.RED);
			CaptiveConduct.actUpTo(player, "faked", captor);
			return;
		}
		player.setAttached(NOBODY_UNTIL, now + ONCE);
		if (Temperaments.of(captor) == Temperaments.Temperament.KINDHEARTED && CaptiveOutings.fire(level, player, captor)) {
			say(level, captor, "kind", Speech.WHITE);
			return;
		}
		say(level, captor, "lean", Speech.WHITE);
		// (bent at the waist over them, a hand on his knee: FeignPose)
		captor.setAttached(LEANING_OVER, player.getId());
		LEANING.put(player.getUUID(), new Lean(captor, now + LEAN_TICKS));
	}

	private static void say(ServerLevel level, Mob captor, String kind, int color) {
		Speech.say(level, captor, Dialects.trShared(captor, "speech.jaymoskingdoms.feign." + kind + "." + level.getRandom().nextInt(LINES)), color, GROAN_HEARD);
	}
}
