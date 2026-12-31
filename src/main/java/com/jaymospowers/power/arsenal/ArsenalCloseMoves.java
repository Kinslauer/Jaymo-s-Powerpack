package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Flourish;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.Dodge;
import com.jaymospowers.fight.Hold;
import com.jaymospowers.fight.Swing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Arsenal Close stance blade & gauntlet moves:
 * <ul>
 * <li><b>Round Trip</b>: F + left click throws any blade spinning out to hang and grind foes, then return via rift
 * (press again to recall early; never lost on death/logout).</li>
 * <li><b>Drive & Over Drive</b>: full charged swing in Close sends a ground-running rift wave (plus 2 follow-up waves).</li>
 * <li><b>Million Stab</b>: rapid multi-stab flurry after a Rift Lunge with a heavy finisher thrust.</li>
 * <li><b>Dance Macabre</b>: at high Flourish, continuing past the 4th combo hit unleashes an 8-cut dance ending in a launch.</li>
 * <li><b>Helm Breaker</b>: air plunge in Close tears open a rift shockwave that pops nearby foes upward.</li>
 * <li><b>Real Impact</b>: full charged bare-hand or Glass Gauntlet blow in Close delivers a multi-hit rising void uppercut.</li>
 * </ul>
 */
public final class ArsenalCloseMoves {
	public static final int POSE_NONE = 0, POSE_SPIN = 1, POSE_STAB = 2, POSE_DANCE = 3, POSE_UPPERCUT = 4;

	/** Synced pose state for Close stance moves (both 1st and 3rd person). */
	public static final AttachmentType<Integer> POSE = AttachmentRegistry.create(JaymosPowers.id("arsenal_close_pose"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	// ---- Round Trip ----
	private static final class RoundTrip {
		final ServerLevel level;
		final ItemStack blade;
		Vec3 pos;
		int targetId;
		int ticksLeft;

		RoundTrip(ServerLevel level, ItemStack blade, Vec3 pos, int targetId, int ticksLeft) {
			this.level = level;
			this.blade = blade;
			this.pos = pos;
			this.targetId = targetId;
			this.ticksLeft = ticksLeft;
		}
	}

	// ---- Drive wave ----
	private static final class Wave {
		final ServerLevel level;
		final UUID owner;
		Vec3 pos;
		final Vec3 dir;
		final float damage;
		final float width;
		int stepsLeft;

		Wave(ServerLevel level, UUID owner, Vec3 pos, Vec3 dir, float damage, float width, int stepsLeft) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.dir = dir;
			this.damage = damage;
			this.width = width;
			this.stepsLeft = stepsLeft;
		}
	}

	// ---- Million Stab / Dance Macabre / Real Impact runs ----
	private static final class Flurry {
		final ServerLevel level;
		final int targetId;
		final float damage;
		int left;
		long next;
		final boolean uppercut;
		final boolean dance;

		Flurry(ServerLevel level, int targetId, float damage, int left, long next, boolean uppercut, boolean dance) {
			this.level = level;
			this.targetId = targetId;
			this.damage = damage;
			this.left = left;
			this.next = next;
			this.uppercut = uppercut;
			this.dance = dance;
		}
	}

	private static final Map<UUID, RoundTrip> THROWN = new HashMap<>();
	private static final List<Wave> WAVES = new ArrayList<>();
	/** A wave is striking right now: its blows aren't swings of the player's, so they send no Over Drive wave of their own. */
	private static boolean waveStrikes;
	private static final Map<UUID, int[]> OVERDRIVE = new HashMap<>(); // [left, expireTick]
	private static final Map<UUID, Flurry> FLURRIES = new HashMap<>();
	private static final Map<UUID, Long> LUNGE_READY = new HashMap<>();

	private ArsenalCloseMoves() {
	}

	static void init() {
		// Drive & Real Impact on full charged swing release in Close
		Hold.FULLY.add(ArsenalCloseMoves::onFullCharge);
		// Helm Breaker on plunge landing in Close
		AirFight.PLUNGE_LANDED.add(ArsenalCloseMoves::onPlungeLand);
		// Dance Macabre & Over Drive follow-up on attacks
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player
				|| !source.is(DamageTypes.PLAYER_ATTACK) || entity == player || !ArsenalLeaning.close(player)) {
				return;
			}
			// Over Drive follow-ups
			int[] od = OVERDRIVE.get(player.getUUID());
			if (!waveStrikes && od != null && od[0] > 0 && player.level().getGameTime() <= od[1]) {
				od[0]--;
				spawnWave(player, 0.65F, 1.0F);
				if (od[0] <= 0) {
					OVERDRIVE.remove(player.getUUID());
				}
			}
			// Million Stab trigger right after Rift Lunge
			Long lunge = LUNGE_READY.remove(player.getUUID());
			if (lunge != null && player.level().getGameTime() <= lunge && !FLURRIES.containsKey(player.getUUID())) {
				startMillionStab(player, entity);
				return;
			}
			// Dance Macabre at beat 4+ with high Flourish and a blade
			if (Swing.beat(player) >= 4 && Flourish.tier(player) >= 3 && Dismember.blade(player.getMainHandItem())
				&& !FLURRIES.containsKey(player.getUUID())) {
				startDanceMacabre(player, entity);
			}
		});
		// Dodge cancels Dance Macabre / Million Stab
		Dodge.onDodge((player, dir) -> cancelFlurry(player));
		// Return Round Trip blades safely on death, logout, or server stop
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, damage) -> {
			if (entity instanceof ServerPlayer player) {
				recallRoundTrip(player, true);
			}
			return true;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			recallRoundTrip(handler.player, true);
			forget(handler.player);
		});
		ServerTickEvents.END_SERVER_TICK.register(ArsenalCloseMoves::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			for (UUID id : new ArrayList<>(THROWN.keySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p != null) {
					recallRoundTrip(p, true);
				}
			}
			THROWN.clear();
			WAVES.clear();
			OVERDRIVE.clear();
			FLURRIES.clear();
			LUNGE_READY.clear();
		});
	}

	public static int pose(Player player) {
		Integer p = player.getAttached(POSE);
		return p == null ? POSE_NONE : p;
	}

	static void noteLunge(ServerPlayer player) {
		if (ArsenalLeaning.close(player)) {
			LUNGE_READY.put(player.getUUID(), player.level().getGameTime() + 18);
		}
	}

	static void cancelFlurry(ServerPlayer player) {
		if (FLURRIES.remove(player.getUUID()) != null) {
			player.removeAttached(POSE);
		}
	}

	static void forget(ServerPlayer player) {
		UUID id = player.getUUID();
		OVERDRIVE.remove(id);
		FLURRIES.remove(id);
		LUNGE_READY.remove(id);
		player.removeAttached(POSE);
	}

	/** Whether {@code player} has a Round Trip blade currently out. */
	public static boolean hasRoundTrip(Player player) {
		return THROWN.containsKey(player.getUUID());
	}

	/** F + left click in Close: recall active Round Trip blade, or throw the held blade spinning. */
	public static boolean tryRoundTrip(ServerPlayer player) {
		if (THROWN.containsKey(player.getUUID())) {
			recallRoundTrip(player, false);
			return true;
		}
		ItemStack main = player.getMainHandItem();
		if (main.isEmpty() || !Dismember.blade(main)) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 end = eye.add(look.scale(10.0));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 landPos = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation().subtract(look.scale(0.5));
		LivingEntity target = null;
		double bestDist = landPos.distanceToSqr(eye);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(look.scale(10.0)).inflate(1.2),
			ent -> validTarget(player, ent))) {
			double d = e.distanceToSqr(eye);
			if (d < bestDist) {
				bestDist = d;
				target = e;
				landPos = e.getBoundingBox().getCenter();
			}
		}
		ItemStack copy = main.copy();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		THROWN.put(player.getUUID(), new RoundTrip(level, copy, landPos, target != null ? target.getId() : -1, 44));
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		MagicFx.stroke(level, eye, landPos, 0.16F, color);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.9F, 1.3F);
		Flourish.note(player, "arsenal:round_trip", 8);
		return true;
	}

	private static void recallRoundTrip(ServerPlayer player, boolean silent) {
		RoundTrip rt = THROWN.remove(player.getUUID());
		if (rt == null) {
			return;
		}
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, rt.blade);
		} else if (!player.getInventory().add(rt.blade)) {
			player.drop(rt.blade, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		if (!silent) {
			ServerLevel level = player.level();
			int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
			MagicFx.stroke(level, rt.pos, player.getEyePosition(), 0.12F, color);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.5F);
		}
	}

	private static void onFullCharge(ServerPlayer player) {
		if (!ArsenalLeaning.close(player) || !player.isAlive()) {
			return;
		}
		ItemStack main = player.getMainHandItem();
		if (main.isEmpty() || GlassGauntlet.is(main)) {
			// Real Impact: rising multi-hit void uppercut
			startRealImpact(player);
			return;
		}
		if (Dismember.blade(main)) {
			// Drive: ground-running rift shockwave + 2 Over Drive follow-ups
			spawnWave(player, 1.0F, 1.6F);
			OVERDRIVE.put(player.getUUID(), new int[] {2, (int) (player.level().getGameTime() + 28)});
			Flourish.note(player, "arsenal:drive", 12);
		}
	}

	private static void spawnWave(ServerPlayer player, float scale, float width) {
		ServerLevel level = player.level();
		Vec3 dir = Vec3.directionFromRotation(0.0F, player.getYRot()).normalize();
		Vec3 start = player.position().add(dir.scale(1.2)).add(0.0, 0.4, 0.0);
		float dmg = (float) Math.max(4.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 1.15F * scale;
		WAVES.add(new Wave(level, player.getUUID(), start, dir, dmg, width, 16));
		level.playSound(null, start.x, start.y, start.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.2F);
	}

	private static void startMillionStab(ServerPlayer player, LivingEntity target) {
		float dmg = (float) Math.max(2.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 0.35F;
		FLURRIES.put(player.getUUID(), new Flurry(player.level(), target.getId(), dmg, 7, player.level().getGameTime() + 1, false, false));
		player.setAttached(POSE, POSE_STAB);
		Flourish.note(player, "arsenal:million_stab", 12);
	}

	private static void startDanceMacabre(ServerPlayer player, LivingEntity target) {
		float dmg = (float) Math.max(3.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 0.45F;
		FLURRIES.put(player.getUUID(), new Flurry(player.level(), target.getId(), dmg, 8, player.level().getGameTime() + 2, false, true));
		player.setAttached(POSE, POSE_DANCE);
		Flourish.note(player, "arsenal:dance_macabre", 16);
	}

	private static void startRealImpact(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		LivingEntity target = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(look.scale(3.2)).inflate(1.0),
			e -> validTarget(player, e)).stream().findFirst().orElse(null);
		if (target == null) {
			return;
		}
		float dmg = (float) Math.max(4.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 0.55F;
		FLURRIES.put(player.getUUID(), new Flurry(level, target.getId(), dmg, 4, level.getGameTime(), true, false));
		player.setAttached(POSE, POSE_UPPERCUT);
		Flourish.note(player, "arsenal:real_impact", 16);
	}

	private static void onPlungeLand(ServerPlayer player) {
		if (!ArsenalLeaning.close(player) || !player.isAlive()) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 at = player.position();
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		MagicFx.ring(level, at.add(0.0, 0.15, 0.0), null, 4.2F, color, 12);
		MagicFx.blast(level, at.add(0.0, 0.4, 0.0), 3.0F, color);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9F, 0.6F);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(4.5, 2.0, 4.5), e -> validTarget(player, e))) {
			if (foe.getBbHeight() <= 2.6 && !Mortality.boss(foe)) {
				Vec3 v = foe.getDeltaMovement();
				foe.setDeltaMovement(v.x * 0.4, 0.68, v.z * 0.4);
				foe.needsSync = true;
				foe.syncVelocity = true;
			}
		}
		Flourish.note(player, "arsenal:helm_breaker", 10);
	}

	private static void tick(MinecraftServer server) {
		// 1. Round Trip spinning blades
		for (UUID id : new ArrayList<>(THROWN.keySet())) {
			RoundTrip rt = THROWN.get(id);
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !player.isAlive() || player.level() != rt.level) {
				if (player != null) {
					recallRoundTrip(player, true);
				} else {
					THROWN.remove(id);
				}
				continue;
			}
			if (rt.targetId >= 0 && rt.level.getEntity(rt.targetId) instanceof LivingEntity target && target.isAlive()) {
				rt.pos = target.getBoundingBox().getCenter();
			}
			if (rt.ticksLeft % 4 == 0) {
				float dmg = (float) Math.max(2.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 0.35F;
				for (LivingEntity foe : rt.level.getEntitiesOfClass(LivingEntity.class, new AABB(rt.pos, rt.pos).inflate(1.8), e -> validTarget(player, e))) {
					foe.damageCooldownTime = 0;
					foe.hurtServer(rt.level, player.damageSources().playerAttack(player), dmg);
					foe.setDeltaMovement(foe.getDeltaMovement().scale(0.3));
					foe.needsSync = true;
				}
				int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
				rt.level.sendParticles(ParticleTypes.SWEEP_ATTACK, rt.pos.x, rt.pos.y, rt.pos.z, 1, 0.0, 0.0, 0.0, 0.0);
				rt.level.sendParticles(MagicFx.mote(color, 0.7F), rt.pos.x, rt.pos.y, rt.pos.z, 4, 0.4, 0.2, 0.4, 0.05);
				rt.level.playSound(null, rt.pos.x, rt.pos.y, rt.pos.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.55F, 1.5F);
			}
			if (--rt.ticksLeft <= 0) {
				recallRoundTrip(player, false);
			}
		}

		// 2. Drive ground waves
		for (Wave w : List.copyOf(WAVES)) { // (a copy: what a blow sets off may send another wave meanwhile)
			ServerPlayer owner = server.getPlayerList().getPlayer(w.owner);
			if (owner == null || owner.level() != w.level || --w.stepsLeft < 0) {
				WAVES.remove(w);
				continue;
			}
			Vec3 next = w.pos.add(w.dir.scale(1.1));
			HitResult wall = w.level.clip(new ClipContext(w.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
			if (wall.getType() != HitResult.Type.MISS) {
				WAVES.remove(w);
				continue;
			}
			int color = ArsenalVoid.isVoid(owner) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
			MagicFx.stroke(w.level, w.pos, next.add(0.0, 0.8, 0.0), 0.22F, color);
			w.level.sendParticles(MagicFx.mote(color, 0.9F), next.x, next.y, next.z, 3, 0.25, 0.2, 0.25, 0.03);
			for (LivingEntity foe : w.level.getEntitiesOfClass(LivingEntity.class, new AABB(next, next).inflate(w.width, 1.4, w.width),
				e -> validTarget(owner, e))) {
				waveStrikes = true;
				try {
					foe.hurtServer(w.level, owner.damageSources().playerAttack(owner), w.damage);
				} finally {
					waveStrikes = false;
				}
				foe.push(w.dir.x * 0.5, 0.25, w.dir.z * 0.5);
				foe.needsSync = true;
			}
			w.pos = next;
		}

		// 3. Flurries (Million Stab, Dance Macabre, Real Impact)
		for (Iterator<Map.Entry<UUID, Flurry>> it = FLURRIES.entrySet().iterator(); it.hasNext(); ) {
			var entry = it.next();
			Flurry f = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || player.level() != f.level
				|| !(f.level.getEntity(f.targetId) instanceof LivingEntity foe) || !foe.isAlive() || !ArsenalLeaning.close(player)) {
				if (player != null) {
					player.removeAttached(POSE);
				}
				it.remove();
				continue;
			}
			long now = f.level.getGameTime();
			if (now < f.next) {
				continue;
			}
			boolean last = f.left <= 1;
			f.next = now + (f.dance ? 3 : 2);
			int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
			Vec3 at = foe.getBoundingBox().getCenter();
			foe.damageCooldownTime = 0;
			float hitDmg = last ? f.damage * 2.1F : f.damage;
			foe.hurtServer(f.level, player.damageSources().playerAttack(player), hitDmg);
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);

			if (f.uppercut) {
				// Real Impact: carry both up on non-boss normal-sized foes
				boolean lift = !Mortality.boss(foe) && foe.getBbHeight() <= 2.6;
				if (lift) {
					foe.setDeltaMovement(0.0, last ? 0.85 : 0.42, 0.0);
					foe.needsSync = true;
					foe.syncVelocity = true;
				}
				player.setDeltaMovement(0.0, last ? 0.82 : 0.38, 0.0);
				player.resetFallDistance();
				player.syncVelocity = true;
				player.connection.send(new ClientboundSetEntityMotionPacket(player));
				MagicFx.blast(f.level, at, last ? 2.4F : 1.1F, color);
				f.level.playSound(null, at.x, at.y, at.z, last ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.PLAYER_ATTACK_CRIT,
					SoundSource.PLAYERS, 0.9F, last ? 0.8F : 1.4F);
				if (last) {
					Shakes.send(player, 1.3F, at);
				}
			} else if (f.dance) {
				// Dance Macabre: step with target, launch on final cut
				Vec3 step = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				if (step.lengthSqr() > 2.25) {
					Vec3 move = step.normalize().scale(0.45);
					player.setDeltaMovement(move.x, player.getDeltaMovement().y, move.z);
					player.syncVelocity = true;
					player.connection.send(new ClientboundSetEntityMotionPacket(player));
				}
				MagicFx.stroke(f.level, player.getEyePosition(), at, 0.14F, color);
				f.level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
				f.level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.1F + (8 - f.left) * 0.08F);
				if (last) {
					AirFight.launchFromHit(player, foe);
					MagicFx.ring(f.level, at, null, 2.0F, color, 8);
				}
			} else {
				// Million Stab: rapid thrusts + heavy knockback finish
				Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
				MagicFx.stroke(f.level, player.getEyePosition(), at, last ? 0.2F : 0.1F, color);
				f.level.playSound(null, at.x, at.y, at.z, last ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_SWEEP,
					SoundSource.PLAYERS, 0.8F, last ? 0.75F : 1.6F);
				if (last) {
					foe.push(look.x * 1.35, 0.35, look.z * 1.35);
					foe.needsSync = true;
					MagicFx.blast(f.level, at, 1.5F, color);
					Shakes.send(player, 0.9F, at);
				}
			}

			if (--f.left <= 0) {
				player.removeAttached(POSE);
				it.remove();
			}
		}
	}

	private static boolean validTarget(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && !e.isSpectator() && !player.isAlliedTo(e)
			&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player));
	}
}
