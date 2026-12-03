package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * A fighting style, the master's way (Z Fighter beat sheet M5). He doesn't hand you a list: he spars you once
 * ({@link #SPAR_TICKS}), watching how you fight, calls out what he sees as it shows (each style's idea), and picks for
 * you; then asks if you'd rather another. The style is pending until you've practised its form with him three times
 * ({@link #SESSIONS}), one a day: he moves through it ({@link #BEATS} beats) and you follow, striking when he strikes and
 * dropping low when he does. Follow enough of it ({@link #FOLLOWED}) and the session counts; after the third the style
 * takes.
 */
final class ZFighterStyleSpar {
	static final int SPAR_TICKS = 20 * 40, EXCHANGE = 18, SESSIONS = 3;
	static final double REACH = 2.6, RING = 10.0;
	static final float HIS_GUARD = 0.45F, YIELD = 6.0F;
	/** The form: beats, ticks apart, how near his move you must follow it (ticks), how many to follow. */
	static final int BEATS = 8, BEAT_EVERY = 30, FOLLOW_WITHIN = 10, FOLLOWED = 5;
	static final double FORM_NEAR = 8.0;
	/** What a style's idea takes to show in the spar (its score), and the most callouts. */
	static final int SHOWS = 6, CALL_EVERY = 20 * 5;
	static final int FORM_COLOR = 0xBFE9FF;

	private static final Identifier FIRST = com.jaymospowers.JaymosPowers.id("zfighter_style_spar");

	private static final class Spar {
		final UUID player, master;
		final long start;
		final int[] score = new int[ZFighterStyles.KEYS.length];
		final boolean[] called = new boolean[ZFighterStyles.KEYS.length];
		long lastCall = -1000L, lastPunch = -1000L;
		int chain;
		float lastKi = -1.0F;
		Vec3 lastPos;

		Spar(UUID player, UUID master, long start, Vec3 at) {
			this.player = player;
			this.master = master;
			this.start = start;
			this.lastPos = at;
		}
	}

	private static final class Practice {
		final UUID player, master;
		long start;
		int beat = -1, followed;
		long beatAt = -1000L;
		boolean low, matched;

		Practice(UUID player, UUID master, long start) {
			this.player = player;
			this.master = master;
			this.start = start;
		}
	}

	private static final Map<UUID, Spar> SPARS = new HashMap<>();
	private static final Map<UUID, Practice> PRACTICE = new HashMap<>();

	private ZFighterStyleSpar() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterStyleSpar::tick);
		AttackEntityCallback.EVENT.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		AttackEntityCallback.EVENT.register(FIRST, (player, world, hand, entity, hit) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			Spar s = SPARS.get(sp.getUUID());
			if (s == null || !entity.getUUID().equals(s.master)) {
				return InteractionResult.PASS;
			}
			punch(sp, s, (LivingEntity)entity, sp.getAttackStrengthScale(0.5F));
			sp.resetAttackStrengthTicker();
			return InteractionResult.FAIL;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			for (Spar s : SPARS.values()) {
				if (entity.getUUID().equals(s.master)) {
					if (source.getEntity() instanceof ServerPlayer sp && sp.getUUID().equals(s.player) && source.getDirectEntity() != sp) {
						// a ki technique on him: the idea of the ki styles
						s.score[ZFighterStyles.FLOW] += 2;
						s.score[ZFighterStyles.KI_FIST] += 1;
					}
					return false;
				}
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SPARS.clear();
			PRACTICE.clear();
		});
	}

	static boolean busy(ServerPlayer player) {
		return SPARS.containsKey(player.getUUID()) || PRACTICE.containsKey(player.getUUID());
	}

	/** The style {@code player} is practising (and with whom), or -1. */
	static int pending(ServerPlayer player) {
		CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
		return tag == null || !tag.contains("style") ? -1 : tag.getIntOr("style", -1);
	}

	/** Whether {@code player} can practise their pending style today. */
	static boolean canPractise(ServerPlayer player) {
		CompoundTag tag = player.getAttached(ZFighterMasterWays.WAYS);
		return pending(player) >= 0 && tag != null && tag.getLongOr("styleDay", -1L) < ZFighterMasterWays.day(player);
	}

	// ---------------------------------------------------------------- the spar

	/** He spars {@code player} once, to see what style is in them. */
	static void spar(ServerPlayer player, LivingEntity master) {
		if (busy(player) || ZFighterLessons.busy(player)) {
			return;
		}
		if (player.getHealth() <= YIELD + 4.0F) {
			ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.hurt"));
			return;
		}
		SPARS.put(player.getUUID(), new Spar(player.getUUID(), master.getUUID(), player.level().getGameTime(), player.position()));
		ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.begin"));
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Spar> it = SPARS.values().iterator(); it.hasNext(); ) {
			Spar s = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(s.player);
			LivingEntity master = player != null && player.level().getEntity(s.master) instanceof LivingEntity m && m.isAlive() ? m : null;
			if (player == null || master == null || !player.isAlive() || player.distanceTo(master) > RING * 2) {
				it.remove();
				continue;
			}
			if (sparStep(player.level(), player, master, s)) {
				it.remove();
				pick(player, master, s);
			}
		}
		for (Iterator<Practice> it = PRACTICE.values().iterator(); it.hasNext(); ) {
			Practice p = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(p.player);
			LivingEntity master = player != null && player.level().getEntity(p.master) instanceof LivingEntity m && m.isAlive() ? m : null;
			if (player == null || master == null || !player.isAlive() || player.distanceTo(master) > FORM_NEAR * 2) {
				it.remove();
				continue;
			}
			if (formStep(player.level(), player, master, p)) {
				it.remove();
			}
		}
	}

	/** One tick of the spar; true when it's over. */
	private static boolean sparStep(ServerLevel level, ServerPlayer player, LivingEntity master, Spar s) {
		long now = level.getGameTime();
		long t = now - s.start;
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (mob.distanceTo(player) > REACH * 0.8) {
				Vec3 to = player.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.12);
				mob.setDeltaMovement(to.x, mob.getDeltaMovement().y, to.z);
			}
		}
		if (t % 10 == 0) {
			watch(player, s);
		}
		if (t % EXCHANGE == 0 && t > 20 && master.distanceTo(player) <= REACH) {
			// his blow: light, never taking you past where a spar stops
			master.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			boolean turned = player.isShiftKeyDown() && level.getRandom().nextBoolean();
			if (turned) {
				s.score[ZFighterStyles.BULWARK] += 1;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.7F, 1.2F);
			} else {
				float hurt = Math.min(1.0F + level.getRandom().nextInt(2), player.getHealth() - YIELD);
				if (hurt > 0.0F) {
					player.hurtServer(level, level.damageSources().mobAttack(master), hurt);
				}
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.8F, 1.0F);
			}
		}
		call(player, master, s, now);
		return t >= SPAR_TICKS || player.getHealth() <= YIELD;
	}

	/** What the spar shows of you, every half second: low and still swinging, standing your ground, friends near, ki spent. */
	private static void watch(ServerPlayer player, Spar s) {
		if (player.getHealth() < player.getMaxHealth() * ZFighterStyles.LAST_STAND_HEALTH * 1.5F && player.level().getGameTime() - s.lastPunch < 20) {
			s.score[ZFighterStyles.LAST_STAND] += 1;
		}
		Vec3 at = player.position();
		if (at.distanceTo(s.lastPos) < 0.3 && player.getLastHurtByMobTimestamp() > player.tickCount - 20) {
			// hit and not giving ground
			s.score[ZFighterStyles.BULWARK] += 1;
		}
		s.lastPos = at;
		for (ServerPlayer other : player.level().players()) {
			if (other != player && other.distanceTo(player) <= 8.0) {
				s.score[ZFighterStyles.GUARDIAN] += 1;
				if (other.getHealth() < other.getMaxHealth()) {
					s.score[ZFighterStyles.MENDER] += 1;
				}
			}
		}
		float ki = ZFighterPower.live(player).ki;
		if (s.lastKi >= 0.0F && s.lastKi - ki >= 5.0F) {
			s.score[ZFighterStyles.FLOW] += 1;
			s.score[ZFighterStyles.KI_FIST] += 1;
		}
		s.lastKi = ki;
	}

	/** Your punch: he turns some; the rest show how you fight (unbroken, finishing, ki then fist). */
	private static void punch(ServerPlayer player, Spar s, LivingEntity master, float charge) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now - s.lastPunch < 6 || charge < 0.3F || player.distanceTo(master) > REACH + 1.2) {
			return;
		}
		s.chain = now - s.lastPunch <= ZFighterStyles.FURY_GAP ? s.chain + 1 : 1;
		s.lastPunch = now;
		if (s.chain >= 3) {
			s.score[ZFighterStyles.FURY] += 1;
		}
		if (s.lastKi >= 0.0F && ZFighterPower.live(player).ki < s.lastKi) {
			s.score[ZFighterStyles.KI_FIST] += 1;
		}
		if (level.getRandom().nextFloat() < HIS_GUARD) {
			master.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.7F, 1.2F);
			return;
		}
		// in: and a fighter who presses once he's rocked is a predator
		if (now - s.start > SPAR_TICKS / 2 && charge >= 0.9F) {
			s.score[ZFighterStyles.PREDATOR] += 1;
		}
		Vec3 shove = master.position().subtract(player.position()).normalize().scale(0.3);
		master.push(shove.x, 0.08, shove.z);
		master.needsSync = true;
		level.playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	/** He names an idea as it shows in you (once each, not too often). */
	private static void call(ServerPlayer player, LivingEntity master, Spar s, long now) {
		if (now - s.lastCall < CALL_EVERY) {
			return;
		}
		for (int i = 0; i < s.score.length; i++) {
			if (!s.called[i] && s.score[i] >= SHOWS) {
				s.called[i] = true;
				s.lastCall = now;
				ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.saw." + ZFighterStyles.KEYS[i]));
				return;
			}
		}
	}

	/** The spar's over: he picks your style, and asks if you'd rather another. */
	private static void pick(ServerPlayer player, LivingEntity master, Spar s) {
		int best = ZFighterStyles.FURY;
		for (int i = 0; i < s.score.length; i++) {
			if (s.score[i] > s.score[best]) {
				best = i;
			}
		}
		int style = best;
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of("spar.jaymospowers.take", true, () -> choose(player, master, style)));
		options.add(ZFighterNpcs.Option.of("spar.jaymospowers.other", true, () -> {
			List<ZFighterNpcs.Option> others = new ArrayList<>();
			for (int i = 0; i < ZFighterStyles.KEYS.length; i++) {
				int other = i;
				others.add(ZFighterNpcs.Option.of("talk.jaymospowers.master.style." + ZFighterStyles.KEYS[i], true, () -> choose(player, master, other)));
			}
			ZFighterNpcs.ask(player, master, Component.translatable("spar.jaymospowers.which"), others);
		}));
		ZFighterNpcs.ask(player, master, Component.translatable("spar.jaymospowers.pick." + ZFighterStyles.KEYS[style]), options);
	}

	private static void choose(ServerPlayer player, LivingEntity master, int style) {
		CompoundTag tag = ZFighterMasterWays.ways(player);
		tag.putInt("style", style);
		tag.putInt("styleSessions", 0);
		tag.putLong("styleDay", -1L);
		tag.putString("styleMaster", master.getStringUUID());
		ZFighterMasterWays.keep(player, tag);
		ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.chosen", Component.translatable("style.jaymospowers.zfighter."
			+ ZFighterStyles.KEYS[style])));
	}

	// ---------------------------------------------------------------- practice

	/** A session of the form with {@code master}: he moves through it, you follow. */
	static void practise(ServerPlayer player, LivingEntity master) {
		if (busy(player) || !canPractise(player)) {
			return;
		}
		PRACTICE.put(player.getUUID(), new Practice(player.getUUID(), master.getUUID(), player.level().getGameTime()));
		ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.form.begin"));
	}

	/** (From the swing hook) {@code player} struck: following a strike beat of the form. */
	static void swung(ServerPlayer player) {
		Practice p = PRACTICE.get(player.getUUID());
		if (p != null && p.beat >= 0 && !p.low && !p.matched && player.level().getGameTime() - p.beatAt <= FOLLOW_WITHIN) {
			p.matched = true;
			p.followed++;
		}
	}

	private static boolean formStep(ServerLevel level, ServerPlayer player, LivingEntity master, Practice p) {
		long now = level.getGameTime();
		long t = now - p.start;
		if (master instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		// a low beat is followed by dropping low with him
		if (p.beat >= 0 && p.low && !p.matched && now - p.beatAt <= FOLLOW_WITHIN && player.isShiftKeyDown()) {
			p.matched = true;
			p.followed++;
		}
		if (t < 40 || (t - 40) % BEAT_EVERY != 0) {
			return false;
		}
		if (p.beat + 1 >= BEATS) {
			master.setShiftKeyDown(false);
			return end(player, master, p, now);
		}
		p.beat++;
		p.beatAt = now;
		p.matched = false;
		p.low = level.getRandom().nextInt(3) == 0;
		master.setShiftKeyDown(p.low);
		if (!p.low) {
			master.swing(p.beat % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		}
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), 0.8F, FORM_COLOR, 8);
		level.playSound(null, master.getX(), master.getY(), master.getZ(), p.low ? SoundEvents.WOOL_STEP : SoundEvents.PLAYER_ATTACK_SWEEP,
			SoundSource.NEUTRAL, 0.6F, 1.2F);
		return false;
	}

	/** The form's last beat: true if the session's over (counted), false if he takes you through it again. */
	private static boolean end(ServerPlayer player, LivingEntity master, Practice p, long now) {
		if (p.followed < FOLLOWED) {
			// not enough of it: again, now (it costs nothing)
			ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.form.again"));
			p.start = now;
			p.beat = -1;
			p.followed = 0;
			p.beatAt = -1000L;
			return false;
		}
		CompoundTag tag = ZFighterMasterWays.ways(player);
		int sessions = tag.getIntOr("styleSessions", 0) + 1;
		int style = tag.getIntOr("style", -1);
		if (sessions >= SESSIONS && style >= 0) {
			tag.remove("style");
			tag.remove("styleSessions");
			tag.remove("styleDay");
			tag.remove("styleMaster");
			ZFighterMasterWays.keep(player, tag);
			ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.form.took"));
			ZFighterStyles.teach(player, style);
			return true;
		}
		tag.putInt("styleSessions", sessions);
		tag.putLong("styleDay", ZFighterMasterWays.day(player));
		ZFighterMasterWays.keep(player, tag);
		ZFighterTales.tell(player, master, Component.translatable("spar.jaymospowers.form.done." + sessions));
		return true;
	}
}
