package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Soundscape;
import com.jaymospowers.core.brawl.Brawl;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/**
 * Sword Technique: a blade flurry ending in a ki burst, for fighter weapons.
 * Quick technique on G ({@link ZFighterTraining#SWORD_TECHNIQUE}).
 * Requires a sword or spear in hand. Performs a rapid series of strikes ending in a ki explosion.
 */
public final class ZFighterSwordTechnique {
	/** Ki cost. */
	static final float KI_COST = 20.0F;
	/** Cooldown (ticks). */
	static final int COOLDOWN = 160;
	/** Number of strikes in the flurry. */
	static final int STRIKES = 5;
	/** Time between strikes (ticks). */
	static final int STRIKE_GAP = 4;
	/** Damage per strike (share of fist damage). */
	static final float STRIKE_SHARE = 0.6F;
	/** Final burst damage (share of fist damage). */
	static final float BURST_SHARE = 2.0F;
	/** Burst radius (blocks). */
	static final double BURST_RADIUS = 3.5;
	/** Total duration (ticks). */
	static final int DURATION = STRIKES * STRIKE_GAP + 10;

	private static final class Flurry {
		final ServerLevel level;
		final ServerPlayer player;
		final Vec3 look;
		final float damage;
		final int color;
		int strike;
		long start;

		Flurry(ServerPlayer player, Vec3 look, float damage, int color) {
			this.level = player.level();
			this.player = player;
			this.look = look;
			this.damage = damage;
			this.color = color;
			this.strike = 0;
			this.start = level.getGameTime();
		}
	}

	private static final java.util.Map<UUID, Flurry> FLURRIES = new java.util.HashMap<>();

	private ZFighterSwordTechnique() {
	}

	static void init() {
	}

	static void clear() {
		FLURRIES.clear();
		CLASH_BURST.clear();
		CLASH_KI.clear();
	}

	/** Whether Sword Technique throws {@code player}'s string just now (its own {@code CLASH_SET}'s test). */
	public static boolean clashes(ServerPlayer player) {
		return com.jaymospowers.core.Powers.has(player, ZFighterPower.INSTANCE) && !com.jaymospowers.core.Powers.silenced(player)
			&& hasBlade(player) && ZFighterTraining.owns(player, ZFighterTraining.SWORD_TECHNIQUE);
	}

	/** Whether the player is holding a blade (sword or spear). */
	static boolean hasBlade(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		return !main.isEmpty() && (main.is(net.minecraft.tags.ItemTags.SWORDS) || main.is(net.minecraft.tags.ItemTags.SPEARS));
	}

	/** G: start the sword flurry. Returns cooldown, or 0 if it couldn't start. */
	static int start(ServerPlayer player, ZFighterPower.Live live) {
		if (!hasBlade(player)) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.zfighter_sword.no_blade").withStyle(net.minecraft.ChatFormatting.GRAY));
			return 0;
		}
		if (!ZFighterPower.spend(player, live, KI_COST)) {
			return 0;
		}
		ServerLevel level = player.level();
		Vec3 look = LockOn.aim(player);
		float kiPower = ZFighterPower.kiPower(player, live);
		float damage = (float)(ZFighterPower.fistBonus(player) * STRIKE_SHARE * kiPower);
		int color = ZFighterArts.color(live);
		FLURRIES.put(player.getUUID(), new Flurry(player, look, damage, color));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.6F, 1.8F);
		return COOLDOWN;
	}

	/** Called every server tick to advance flurries. */
	static void tick(MinecraftServer server) {
		if (FLURRIES.isEmpty()) {
			return;
		}
		for (java.util.Iterator<java.util.Map.Entry<java.util.UUID, Flurry>> it = FLURRIES.entrySet().iterator(); it.hasNext(); ) {
			java.util.Map.Entry<java.util.UUID, Flurry> entry = it.next();
			Flurry f = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || player.level() != f.level || !hasBlade(player)) {
				it.remove();
				continue;
			}
			long elapsed = f.level.getGameTime() - f.start;
			if (elapsed >= DURATION) {
				it.remove();
				continue;
			}
			// Do a strike every STRIKE_GAP ticks
			if (elapsed % STRIKE_GAP == 0 && f.strike < STRIKES) {
				strike(f, player);
				f.strike++;
			}
			// Final burst on the last tick
			if (elapsed == DURATION - 1) {
				burst(f, player);
			}
		}
	}

	private static void strike(Flurry f, ServerPlayer player) {
		ServerLevel level = f.level;
		Vec3 pos = player.position().add(f.look.scale(1.5 + f.strike * 0.3));
		// Slash particles
		level.sendParticles(MagicFx.wisp(f.color, 1.2F), true, false, pos.x, pos.y + player.getBbHeight() * 0.5, pos.z,
				8, 0.4, 0.4, 0.4, 0.05);
		level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F + f.strike * 0.1F);
		// Hit entities in a cone ahead
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
				new AABB(pos, pos).inflate(2.0), e -> ZFighterArts.valid(player, e) && e != player)) {
			Vec3 toTarget = target.position().subtract(player.position());
			if (toTarget.normalize().dot(f.look) > 0.5) {
				target.setInvulnerableTime(0);
				target.hurtServer(level, ZFighterKi.source(player), f.damage);
				ZFighterKi.push(target, f.look, 0.4, 0.1);
			}
		}
		// Animate the arm
		ZFighterHands.thrust(player, ZFighterHands.hand(player, true), ZFighterHands.JAB);
	}

	// ---- in Combo Clash's string ----

	/**
	 * Andy (2026-11-29): Sword Technique goes into Combo Clash's 4-hit string. A Z Fighter who has learned it, with a sword
	 * or spear in hand, throws each blow of the string as one of its cuts: a ki-lit slash and a thrust of the blade arm,
	 * the fourth ending in the technique's ki burst round the foe ({@link #STRING_BURST_KI} ki; with too little, a plain
	 * cut). A held blow (red) has ki behind it, as his fists' do ({@code ZFighterCombo#HELD_KI}). Combo Clash keeps the
	 * timing, reach and damage, and its soft finisher throw; the burst's damage and push are the technique's own, a share
	 * of its full burst ({@link #STRING_BURST_SHARE}). The G technique itself is unchanged.
	 */
	public static final com.jaymospowers.compat.ClashMoveSet CLASH_SET = new com.jaymospowers.compat.ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!clashes(player)) {
				return com.jaymospowers.compat.ComboClashCompat.NOT_OURS;
			}
			UUID id = player.getUUID();
			CLASH_KI.remove(id);
			if (blow.fourth()) {
				CLASH_BURST.add(id);
			} else {
				CLASH_BURST.remove(id);
			}
			com.jaymospowers.combat.moves.MoveData.thrown(player, "power_strings", blow.fourth() ? 16 : 15);
			ServerLevel level = player.level();
			ZFighterPower.Live live = ZFighterPower.live(player);
			Vec3 look = LockOn.aim(player);
			Vec3 at = player.getEyePosition().add(look.scale(1.4)).add(0.0, -0.3, 0.0);
			level.sendParticles(MagicFx.wisp(ZFighterArts.color(live), 1.0F), true, false, at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.04);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F,
				blow.fourth() ? 1.2F : 1.6F);
			ZFighterHands.thrust(player, ZFighterHands.hand(player, true), ZFighterHands.JAB);
			return blow.outOfDash() && player.onGround() ? com.jaymospowers.compat.ComboClashCompat.LUNGE : com.jaymospowers.compat.ComboClashCompat.THROWN;
		}

		@Override
		public void held(ServerPlayer player, int left) {
			ZFighterPower.Live live = ZFighterPower.live(player);
			if (ZFighterPower.spend(player, live, ZFighterCombo.HELD_KI)) {
				CLASH_KI.add(player.getUUID());
				Vec3 at = player.getBoundingBox().getCenter();
				player.level().sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 14, 0.4, 0.6, 0.4, 0.05);
			}
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			return held && CLASH_KI.contains(player.getUUID()) ? damage * (1.0F + ZFighterCombo.HELD_KI_DAMAGE) : damage;
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			// the burst goes off once, round the first foe the fourth blow lands on
			if (!CLASH_BURST.remove(player.getUUID())) {
				return;
			}
			ZFighterPower.Live live = ZFighterPower.live(player);
			if (!ZFighterPower.spend(player, live, STRING_BURST_KI)) {
				return;
			}
			ServerLevel level = player.level();
			Vec3 at = target.getBoundingBox().getCenter();
			float burst = (float)(ZFighterPower.fistBonus(player) * STRIKE_SHARE * ZFighterPower.kiPower(player, live)) * BURST_SHARE * STRING_BURST_SHARE;
			int color = ZFighterArts.color(live);
			MagicFx.burst(level, at.x, at.y, at.z, color, 1.4F, 20, (float)STRING_BURST_RADIUS, 0.5F, (float)STRING_BURST_RADIUS);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 1.3F);
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(STRING_BURST_RADIUS),
					e -> ZFighterArts.valid(player, e) && e != player && e != target)) {
				Vec3 away = near.position().subtract(at);
				double dist = away.length();
				if (dist > STRING_BURST_RADIUS) {
					continue;
				}
				float scale = (float)(1.0 - dist / (STRING_BURST_RADIUS * 1.5));
				near.setInvulnerableTime(0);
				near.hurtServer(level, ZFighterKi.source(player), burst * scale);
				ZFighterKi.push(near, away.lengthSqr() < 1.0E-6 ? LockOn.aim(player) : away.normalize(), 0.6 * scale, 0.2);
			}
			// the foe the blow struck takes the burst too, Combo Clash's throw carrying it
			target.setInvulnerableTime(0);
			target.hurtServer(level, ZFighterKi.source(player), burst);
			com.jaymospowers.core.Shakes.send(player, 0.4F, at);
		}
	};

	/** The string's burst: its ki, its share of the technique's full burst damage, and how far round the foe it reaches (blocks). */
	static final float STRING_BURST_KI = 6.0F, STRING_BURST_SHARE = 0.5F;
	static final double STRING_BURST_RADIUS = 2.5;
	/** Players whose blow under way is the fourth (the burst to come), and whose held blow has ki behind it. */
	private static final java.util.Set<UUID> CLASH_BURST = new java.util.HashSet<>(), CLASH_KI = new java.util.HashSet<>();

	private static void burst(Flurry f, ServerPlayer player) {
		ServerLevel level = f.level;
		Vec3 at = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0).add(f.look.scale(2.0));
		MagicFx.burst(level, at.x, at.y, at.z, f.color, 2.0F, 30, (float)BURST_RADIUS, 0.5F, (float)BURST_RADIUS);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 1.2F);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
				new AABB(at, at).inflate(BURST_RADIUS), e -> ZFighterArts.valid(player, e) && e != player)) {
			Vec3 away = target.position().subtract(at);
			double dist = away.length();
			if (dist > BURST_RADIUS) continue;
			float scale = (float)(1.0 - dist / (BURST_RADIUS * 1.5));
			target.setInvulnerableTime(0);
			target.hurtServer(level, ZFighterKi.source(player), f.damage * BURST_SHARE * scale);
			ZFighterKi.push(target, away.normalize(), 1.0 * scale, 0.3);
		}
		com.jaymospowers.core.Shakes.send(player, 0.6F, at);
		if (!player.isCreative()) {
			player.causeFoodExhaustion(0.3F);
		}
	}
}