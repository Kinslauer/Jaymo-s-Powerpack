package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.stamina.Feathers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Arsenal's Guard stance (stylish combat; Andy, 2026-12-02: "Guard should give you an impenetrable portal coating for
 * your arms, that warps any attack and can change the course of a fight all it's own. Redirecting damage with well timed
 * executions, and parries with a new percise timing (a smaller red sliver within the parry window, hitting it will have
 * great effect on the opponent, closing the portal on their arm so it detaches or absorbing an enemy whole into the void.
 * They obviously do not come back."):
 * <ul>
 * <li><b>Rift arms</b>: in Guard, the guard key (F, {@link Hold}) raises arms coated in rift, whatever is in hand ({@link #GUARD},
 * everyone sees the rift on them). Any blow from anywhere, melee, shot or blast, is warped away whole; each costs
 * feathers ({@link #COST_PER_DAMAGE}) and with none left the coating breaks for {@link #BREAK_TICKS}.</li>
 * <li><b>Stored and sent back</b> (Andy: "The stored damage from guard should release upon a sneak or sprint F input, timed
 * with impact of an enemy attack"): what the arms warp is kept ({@link #STORED_MOST} at most). F pressed with Sneak or
 * Sprint held opens the release for {@link #RELEASE_TICKS}: a blow landing inside it is met by everything kept, and
 * the blow itself, out of a rift into the one who threw it. Pressed too early or too late, what was kept is spent for
 * nothing.</li>
 * <li><b>The windows</b> (on the timing bar): the first {@link #SLIVER_TICKS} of a raise are the red sliver, then up to
 * {@link #PERFECT_TICKS} the perfect parry, to {@link #PARRY_TICKS} the parry; after that the arms only warp. One
 * parry, then {@link #PARRY_COOLDOWN} before the next.</li>
 * <li><b>The red sliver</b>: the portal closes on the attacker. One with arms ({@link Dismember#canLoseParts}) loses the
 * one it struck with; anything else, and one with no arm left, is swallowed whole into the void and gone (where to,
 * nobody knows). A player is never swallowed (the arm only), nor a boss (it reels hard instead). A shot caught in
 * the sliver vanishes into the rift.</li>
 * </ul>
 */
public final class ArsenalGuard {
	// ===== the knobs ================================================================================================
	public static final int SLIVER_TICKS = 2, PERFECT_TICKS = 5, PARRY_TICKS = 10;
	static final int PARRY_COOLDOWN = 20;
	/** Feathers (halves) a warped blow costs per point of damage, at least one. */
	static final float COST_PER_DAMAGE = 0.5F;
	static final int BREAK_TICKS = 50;
	static final float STORED_MOST = 40.0F;
	static final int RELEASE_TICKS = 4;
	static final int RIPOSTE_TICKS = 40;
	static final double SHOVE = 0.9;
	// ================================================================================================================

	/** The rift arms are up, for everyone's client. Not saved. */
	public static final AttachmentType<Boolean> GUARD = AttachmentRegistry.create(JaymosPowers.id("arsenal_rift_guard"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Dreadnaught rift plates active (full store held): 75% damage reduction, zero knockback. */
	public static final AttachmentType<Boolean> DREADNAUGHT = AttachmentRegistry.create(JaymosPowers.id("arsenal_dreadnaught"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private static final class State {
		boolean up;
		long start;
		long readyAt;
		long brokenUntil;
		float stored;
		/** The release is open till then (game time); -1 when it isn't. */
		long releaseUntil = -1L;
		/** Royal Revenge auto-counter window (game time); -1 when inactive. */
		long revengeUntil = -1L;
		/** Stored damage committed to Royal Revenge. */
		float revengeStored;
		/** Dreadnaught rift plates active. */
		boolean dreadnaught;
		/** Air guard suspension count since last touching ground (max 3). */
		int airGuards;
	}

	/** The client's guard key, held or let go, while an Arsenal stance owns it ({@link ArsenalLeaning#ownsGuardKey}, {@code ArsenalStanceKeys}). */
	public record Hold(boolean down) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosPowers.id("arsenal_rift_guard"));
		public static final StreamCodec<ByteBuf, Hold> CODEC = ByteBufCodecs.BOOL.map(Hold::new, Hold::down);

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final java.util.Set<UUID> HELD = new java.util.HashSet<>();

	private ArsenalGuard() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, ctx) -> {
			if (payload.down()) {
				if (HELD.add(ctx.player().getUUID())) {
					// the one stance button: Close's relic art, Far's Attendant Blades, Footwork's rift step
					ArsenalLeaning.guardPressed(ctx.player());
				}
			} else if (HELD.remove(ctx.player().getUUID())) {
				ArsenalLeaning.guardReleased(ctx.player());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(ArsenalGuard::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player) || !warp(player, source, amount));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			STATES.remove(handler.player.getUUID());
			HELD.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STATES.clear();
			HELD.clear();
		});
	}

	/** Whether {@code player}'s rift arms are up (both sides). */
	public static boolean guarding(Player player) {
		return Boolean.TRUE.equals(player.getAttached(GUARD));
	}

	/** Whether {@code player}'s Dreadnaught rift plates are up (both sides). */
	public static boolean dreadnaught(Player player) {
		return Boolean.TRUE.equals(player.getAttached(DREADNAUGHT));
	}

	/** Modifies incoming damage while Dreadnaught rift plates are active (75% reduction). */
	public static float modifyDamage(ServerPlayer player, float amount) {
		State state = STATES.get(player.getUUID());
		if (state != null && state.dreadnaught && state.stored > 0.0F) {
			state.stored = Math.max(0.0F, state.stored - 3.0F);
			player.setDeltaMovement(Vec3.ZERO);
			player.syncVelocity = true;
			return amount * 0.25F;
		}
		return amount;
	}

	/** Whether the guard key raises the rift arms for {@code player} (both sides): an Arsenal in the Guard stance. */
	public static boolean owns(Player player) {
		return ArsenalLeaning.in(player, ArsenalLeaning.GUARD) && player.isAlive() && !player.isSpectator();
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			State state = STATES.get(player.getUUID());
			long now = player.level().getGameTime();
			boolean want = owns(player) && HELD.contains(player.getUUID()) && (state == null || now >= state.brokenUntil);
			if (want && (state == null || !state.up)) {
				raise(player, now);
			} else if (!want && state != null && state.up) {
				lower(player, state);
			}
			state = STATES.get(player.getUUID());
			if (state != null && (player.onGround() || player.isInWater())) {
				state.airGuards = 0;
			}
			if (state != null && state.up && now % 3 == 0) {
				coat(player);
			}
			if (state != null && state.revengeUntil >= 0L && now > state.revengeUntil) {
				state.revengeUntil = -1L;
				state.revengeStored = 0.0F;
			}
			if (state != null && state.dreadnaught) {
				if (!player.isAlive() || !owns(player) || state.stored <= 0.0F) {
					state.dreadnaught = false;
					player.removeAttached(DREADNAUGHT);
				} else {
					state.stored = Math.max(0.0F, state.stored - 0.2F); // drains 4/sec
					if (now % 4 == 0) {
						Vec3 c = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
						player.level().sendParticles(MagicFx.mote(ArsenalLeaning.VOID_COLOR, 0.85F), c.x, c.y, c.z, 3, 0.4, 0.6, 0.4, 0.01);
					}
				}
			}
			if (state != null && state.releaseUntil >= 0L && now > state.releaseUntil) {
				state.releaseUntil = -1L;
				// Dreadnaught: with a full store and Sneak + F still held, wrap in rift plates instead of wasting it
				if (state.stored >= STORED_MOST && player.isShiftKeyDown() && HELD.contains(player.getUUID())) {
					state.dreadnaught = true;
					player.setAttached(DREADNAUGHT, true);
					MagicFx.ring(player.level(), player.position().add(0.0, 0.8, 0.0), null, 1.8F, ArsenalLeaning.VOID_COLOR, 12);
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.dreadnaught").withStyle(ChatFormatting.DARK_PURPLE));
				} else {
					// the release met nothing: what was kept is spent
					state.stored = 0.0F;
					Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.7));
					player.level().sendParticles(MagicFx.VOID, at.x, at.y - 0.3, at.z, 8, 0.3, 0.3, 0.3, 0.02);
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4F, 1.6F);
				}
			}
		}
	}

	private static void raise(ServerPlayer player, long now) {
		State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		state.up = true;
		state.start = now;
		var input = player.getLastClientInput();
		// Royal Revenge: Back (S) + F spends stored damage to stand ready for 2s auto-counter
		if (input.backward() && !input.forward() && state.stored > 0.0F) {
			state.revengeStored = state.stored;
			state.stored = 0.0F;
			state.revengeUntil = now + 40;
			state.releaseUntil = -1L;
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.revenge_ready").withStyle(ChatFormatting.LIGHT_PURPLE));
		} else {
			// F with Sneak or Sprint held, with something kept: the release opens
			state.releaseUntil = (player.isShiftKeyDown() || player.isSprinting()) && state.stored > 0.0F ? now + RELEASE_TICKS : -1L;
		}
		player.setAttached(GUARD, true);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.15F, 1.9F);
	}

	private static void lower(ServerPlayer player, State state) {
		state.up = false;
		player.removeAttached(GUARD);
	}

	/** The rift on the forearms: void motes where the hands are. */
	private static void coat(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 side = new Vec3(-look.z, 0.0, look.x);
		Vec3 chest = player.position().add(look.scale(0.4)).add(0.0, player.getBbHeight() * 0.62, 0.0);
		for (int s = -1; s <= 1; s += 2) {
			Vec3 hand = chest.add(side.scale(0.3 * s));
			level.sendParticles(MagicFx.VOID, hand.x, hand.y, hand.z, 2, 0.08, 0.12, 0.08, 0.0);
		}
	}

	/** A blow on {@code player}: true when the rift arms took it (nothing gets through). */
	private static boolean warp(ServerPlayer player, DamageSource source, float amount) {
		State state = STATES.get(player.getUUID());
		if (state == null || !state.up || amount <= 0.0F || !warpable(source)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		long held = now - state.start;
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
		Entity direct = source.getDirectEntity();
		boolean shot = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		// Air Guard: blocking or parrying in mid-air holds you suspended (up to 3 times per jump)
		if (!player.onGround() && !player.isInWater() && state.airGuards < 3) {
			state.airGuards++;
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x * 0.6, Math.max(0.18, v.y), v.z * 0.6);
			player.resetFallDistance();
			player.syncVelocity = true;
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
		}
		// Royal Revenge auto-counter
		if (state.revengeUntil >= now && attacker != null) {
			float dmg = state.revengeStored * 0.65F + amount * 0.5F;
			state.revengeUntil = -1L;
			state.revengeStored = 0.0F;
			Vec3 at = attacker.position().add(0.0, attacker.getBbHeight() * 0.55, 0.0);
			MagicFx.stroke(level, player.getEyePosition(), at, 0.22F, MagicFx.VOID_COLOR);
			MagicFx.ring(level, at, null, 1.4F, MagicFx.VOID_COLOR, 8);
			attacker.hurtServer(level, level.damageSources().playerAttack(player), dmg);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.8F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 0.7F);
			com.jaymospowers.combat.Flourish.note(player, "arsenal:royal_revenge", 12);
			return true;
		}
		if (state.releaseUntil >= now && attacker != null) {
			release(level, player, state, attacker, shot, amount);
			return true;
		}
		boolean ready = now >= state.readyAt;
		if (state.releaseUntil < 0L && ready && held <= PARRY_TICKS && (attacker != null || shot)) {
			state.readyAt = now + PARRY_COOLDOWN;
			if (held < SLIVER_TICKS) {
				sliver(level, player, attacker, direct, shot);
			} else {
				parry(level, player, attacker, shot, held <= PERFECT_TICKS);
			}
			return true;
		}
		// the plain warp: whole, for feathers, and kept to send back
		if (!Feathers.spend(player, Math.max(1, Math.round(amount * COST_PER_DAMAGE)))) {
			state.brokenUntil = now + BREAK_TICKS;
			lower(player, state);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.rift_guard_broken").withStyle(ChatFormatting.DARK_PURPLE));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 0.8F, 0.6F);
			return false;
		}
		store(player, state, amount);
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6));
		level.sendParticles(MagicFx.VOID, at.x, at.y - 0.3, at.z, 10, 0.2, 0.2, 0.2, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 1.7F);
		if (direct instanceof Projectile projectile) {
			projectile.discard();
		}
		return true;
	}

	/** What the arms warp: anything thrown, swung or blown at you; never a fall, fire, drowning, hunger or the void. */
	private static boolean warpable(DamageSource source) {
		return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(DamageTypeTags.IS_FALL) && !source.is(DamageTypeTags.IS_FIRE)
			&& !source.is(DamageTypeTags.IS_DROWNING) && !source.is(DamageTypeTags.IS_FREEZING) && !source.is(DamageTypes.STARVE)
			&& !source.is(DamageTypes.IN_WALL) && !source.is(DamageTypes.WITHER) && !source.is(DamageTypes.MAGIC)
			&& (source.getEntity() != null || source.getDirectEntity() != null || source.is(DamageTypeTags.IS_EXPLOSION));
	}

	private static void store(ServerPlayer player, State state, float amount) {
		state.stored = Math.min(STORED_MOST, state.stored + amount);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.rift_kept", Math.round(state.stored), Math.round(STORED_MOST))
			.withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** The release met {@code attacker}'s blow: everything kept, and the blow too, goes back into it out of a rift. */
	private static void release(ServerLevel level, ServerPlayer player, State state, LivingEntity attacker, boolean shot, float blow) {
		float damage = state.stored + blow;
		state.stored = 0.0F;
		state.releaseUntil = -1L;
		Vec3 at = attacker.position().add(0.0, attacker.getBbHeight() * 0.55, 0.0);
		ArsenalBlinks.rifts(level, attacker, player.getEyePosition(), attacker.position(), ArsenalVoid.isVoid(player));
		attacker.hurtServer(level, level.damageSources().playerAttack(player), damage);
		Vec3 away = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle() : away.normalize();
		attacker.push(away.x * 1.4, 0.35, away.z * 1.4);
		attacker.needsSync = true;
		com.jaymospowers.fight.Guard.cue(player, shot ? null : attacker, true);
		MagicFx.blast(level, at, 1.0F + damage * 0.05F, MagicFx.VOID_COLOR);
		level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 16 + (int)damage, 0.3, 0.3, 0.3, 0.1);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	/** A parry ({@code perfect} or not): the attacker thrown back reeling, the riposte ready, feathers back on a perfect one. */
	private static void parry(ServerLevel level, ServerPlayer player, @Nullable LivingEntity attacker, boolean shot, boolean perfect) {
		if (attacker != null) {
			Vec3 away = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle() : away.normalize();
			double shove = perfect ? SHOVE : SHOVE * 0.5;
			attacker.push(away.x * shove, 0.2, away.z * shove);
			attacker.needsSync = true;
		}
		if (perfect) {
			Feathers.refund(player, 4);
		}
		com.jaymospowers.fight.Guard.cue(player, shot ? null : attacker, perfect);
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.7));
		MagicFx.ring(level, at, perfect ? 1.2F : 0.8F, MagicFx.VOID_COLOR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.5F, perfect ? 1.8F : 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	/** The red sliver: the portal closes on the attacker (its arm off, or the whole of it gone into the void). */
	private static void sliver(ServerLevel level, ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Entity direct, boolean shot) {
		com.jaymospowers.fight.Guard.cue(player, shot ? null : attacker, true);
		Feathers.refund(player, 6);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.35F, 1.9F);
		if (shot || attacker == null) {
			// the shot goes into the rift and is gone
			if (direct != null && !(direct instanceof Player)) {
				Vec3 at = direct.position();
				level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 14, 0.15, 0.15, 0.15, 0.05);
				direct.discard();
			}
			return;
		}
		Vec3 at = attacker.position().add(0.0, attacker.getBbHeight() * 0.5, 0.0);
		if (Mortality.boss(attacker)) {
			// too much of it for the rift: it only reels
			MagicFx.ring(level, at, attacker.getBbWidth() + 1.0F, MagicFx.VOID_COLOR);
			return;
		}
		if (Dismember.canLoseParts(attacker)) {
			int missing = Dismember.missing(attacker);
			int arm = (missing & Dismember.RIGHT_ARM) == 0 ? Dismember.RIGHT_ARM : (missing & Dismember.LEFT_ARM) == 0 ? Dismember.LEFT_ARM : 0;
			if (arm != 0 && Dismember.sever(attacker, arm, player)) {
				MagicFx.ring(level, at.add(0.0, attacker.getBbHeight() * 0.15, 0.0), 0.6F, MagicFx.VOID_COLOR);
				level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 16, 0.2, 0.2, 0.2, 0.05);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.6F);
				return;
			}
		}
		if (attacker instanceof Player || !(attacker instanceof Mob)) {
			// a player is never swallowed: it reels instead
			return;
		}
		swallow(level, player, attacker);
	}

	/** {@code foe} goes into the void whole, and does not come back. */
	private static void swallow(ServerLevel level, ServerPlayer player, LivingEntity foe) {
		Vec3 from = foe.position();
		ArsenalBlinks.rifts(level, foe, from, from, true);
		MagicFx.blast(level, from.add(0.0, foe.getBbHeight() * 0.5, 0.0), foe.getBbWidth() + 1.0F, MagicFx.VOID_COLOR);
		level.sendParticles(MagicFx.VOID, from.x, from.y + foe.getBbHeight() * 0.5, from.z, 40, foe.getBbWidth() * 0.4, foe.getBbHeight() * 0.4,
			foe.getBbWidth() * 0.4, 0.1);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 0.6F, 0.5F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.25F, 1.6F);
		foe.discard();
	}
}
