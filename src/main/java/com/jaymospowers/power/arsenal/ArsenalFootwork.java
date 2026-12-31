package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Flourish;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Wrestle;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.fight.AirFight;
import com.jaymospowers.fight.Dodge;
import com.jaymospowers.fight.Swing;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Arsenal's Footwork stance (stylish combat; Andy, 2026-12-02: "Footwork gives you enhanced dodges, you have no
 * cooldown or recovery frames on dashes, so you can do 3 in any direction in quick succession, you also unlock a teleport
 * in that form only, that resets after you touch the ground, (or an enemy head)"):
 * <ul>
 * <li>Quick feet: three dodges back to back on Alt, each for a quarter of its
 * feathers ({@link com.jaymospowers.fight.Dodge#quickFeet}).</li>
 * <li>The rift step, the guard key (F, the one stance button, {@link ArsenalLeaning#ownsGuardKey}): through a rift to just over the head of the foe you're locked onto (or the one under the
 * crosshair, within {@link #FOE_RANGE}), or else {@link #RANGE} blocks the way you look. Once, till you touch the ground
 * or step off a foe's head ({@link AirCombo#onStep}); {@link #COOLDOWN} ticks apart even on the ground.</li>
 * <li>The back step, back (S) held with the guard key (Andy, 2026-12-12: "holding back (S+F) should give you a backward
 * teleport in footwork"): through a rift {@link #RANGE} blocks straight back from where you face, level with the
 * ground and short of any wall, still facing the same way. It is the same step, so it spends the same charge and
 * cooldown.</li>
 * <li>Over a locked foe (Andy, 2026-12-12: "you should get the air combo linger in midair after rift stepping over a
 * locked foe's head, it should also confuse them, giving a stun effect where they can't move, but animate looking
 * around. it only works once per enemy, and not at all on anyone who knows the trick"): a step that lands over the
 * head of the foe you're locked onto leaves you hanging there {@link #LINGER} ticks, as an air combo holds you up
 * (Sneak drops you; the ground, water or a step off its head ends it). The foe has lost you: it stands stunned
 * {@link #CONFUSED} ticks, its head turning this way and that (never up), forgets who it was fighting, and is marked
 * {@link #FOOLED} for good. Once per foe; players, bosses, endermen and shulkers ({@link #knowsTheTrick}) are never
 * fooled.</li>
 * </ul>
 */
public final class ArsenalFootwork {
	// ===== the knobs ================================================================================================
	static final double FOE_RANGE = 20.0, RANGE = 8.0;
	static final int COOLDOWN = 10;
	/** How long you hang over a locked foe's head, and how long it stands lost (ticks). */
	static final int LINGER = 30, CONFUSED = 60;
	/** Ticks after the step before the ground ends the hang (the server still has you where you stepped from). */
	static final int GROUND_GRACE = 3;
	/** The lost foe's head: how far it turns either way (degrees) and how long one look left and right takes (ticks). */
	static final float LOOK_SWING = 70.0F;
	static final int LOOK_PERIOD = 30;
	// ================================================================================================================

	/** Who has spent their step since last touching ground or a foe's head. */
	private static final Set<UUID> SPENT = new HashSet<>();
	/** Who has spent their extra Swords-Formation step in Footwork. */
	private static final Set<UUID> EXTRA_STEP_SPENT = new HashSet<>();
	/** Who has spent their Wall Hike since last touching ground or enemy stepping. */
	private static final Set<UUID> WALL_HIKE_SPENT = new HashSet<>();
	/** Previous tick's jump input state for Wall Hike edge detection. */
	private static final Set<UUID> WAS_JUMPING = new HashSet<>();
	/** Untouchable ticks during Sky Star's rift air dash. */
	private static final Map<UUID, Long> SKY_STAR_IFRAMES = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** Who hangs over a locked foe's head just now, until when. */
	private static final Map<UUID, Long> LINGERING = new HashMap<>();
	/** The foes standing lost just now: since when, until when, and the way their head faced. */
	private static final Map<Mob, Lost> LOST = new HashMap<>();

	/** On a foe fooled once by the step over its head: it won't be again. Saved, server only. */
	public static final AttachmentType<Boolean> FOOLED = AttachmentRegistry.create(JaymosPowers.id("arsenal_footwork_fooled"),
		builder -> builder.persistent(Codec.BOOL));

	private record Lost(long since, long until, float yaw) {
	}

	private ArsenalFootwork() {
	}

	static void init() {
		com.jaymospowers.fight.DashBlow.register(ArsenalFootwork::riftLunge);
		com.jaymospowers.fight.Dodge.quickFeet = player -> ArsenalLeaning.in(player, ArsenalLeaning.FOOTWORK);
		// Enemy step resets rift step, linger, and Wall Hike
		AirFight.ENEMY_STEPPED.add(player -> {
			SPENT.remove(player.getUUID());
			EXTRA_STEP_SPENT.remove(player.getUUID());
			WALL_HIKE_SPENT.remove(player.getUUID());
			LINGERING.remove(player.getUUID());
		});
		// Mustang Vault: ground forward dash into a normal-sized foe vaults over their shoulders
		Dodge.onDodge((player, dir) -> {
			if (!ArsenalLeaning.in(player, ArsenalLeaning.FOOTWORK)) {
				return;
			}
			if (!player.onGround()) {
				// Sky Star: brief untouchable rift slip during air dash
				SKY_STAR_IFRAMES.put(player.getUUID(), player.level().getGameTime() + 4);
				Vec3 at = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
				int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
				MagicFx.ring(player.level(), at, dir, 1.0F, color, 6);
				player.level().playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.45F, 1.8F);
				return;
			}
			Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
			if (dir.dot(look) < 0.5) {
				return;
			}
			LivingEntity foe = player.level().getEntitiesOfClass(LivingEntity.class,
				player.getBoundingBox().expandTowards(dir.scale(2.4)).inflate(0.6),
				e -> e != player && e.isAlive() && !e.isSpectator() && !player.isAlliedTo(e)
					&& e.getBbHeight() <= 2.3 && !Mortality.boss(e)).stream().findFirst().orElse(null);
			if (foe != null) {
				Vec3 behind = foe.position().add(dir.scale(foe.getBbWidth() + 1.1));
				Vec3 hop = behind.subtract(player.position()).multiply(0.55, 0.0, 0.55);
				player.setDeltaMovement(hop.x, 0.44, hop.z);
				player.resetFallDistance();
				player.syncVelocity = true;
				player.connection.send(new ClientboundSetEntityMotionPacket(player));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.5F);
				Flourish.note(player, "arsenal:mustang_vault", 8);
			}
		});
		// Sky Star invulnerability ticks inside the rift
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) {
				Long until = SKY_STAR_IFRAMES.get(p.getUUID());
				if (until != null && p.level().getGameTime() <= until) {
					return false;
				}
			}
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				UUID id = player.getUUID();
				if (player.onGround() || player.isInWater()) {
					SPENT.remove(id);
					EXTRA_STEP_SPENT.remove(id);
					WALL_HIKE_SPENT.remove(id);
				}
				tickWallHike(player);
			}
			if (!LINGERING.isEmpty()) {
				LINGERING.entrySet().removeIf(e -> !linger(server.getPlayerList().getPlayer(e.getKey()), e.getValue()));
			}
			if (!LOST.isEmpty()) {
				for (Iterator<Map.Entry<Mob, Lost>> it = LOST.entrySet().iterator(); it.hasNext(); ) {
					Map.Entry<Mob, Lost> e = it.next();
					if (!lookAround(e.getKey(), e.getValue())) {
						it.remove();
					}
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			SPENT.remove(id);
			EXTRA_STEP_SPENT.remove(id);
			WALL_HIKE_SPENT.remove(id);
			WAS_JUMPING.remove(id);
			SKY_STAR_IFRAMES.remove(id);
			LAST.remove(id);
			LINGERING.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SPENT.clear();
			EXTRA_STEP_SPENT.clear();
			WALL_HIKE_SPENT.clear();
			WAS_JUMPING.clear();
			SKY_STAR_IFRAMES.clear();
			LAST.clear();
			LINGERING.clear();
			LOST.clear();
		});
	}

	/** Wall Hike: airborne in Footwork next to a solid wall, pressing Jump kicks straight up once per air time. */
	private static void tickWallHike(ServerPlayer player) {
		UUID id = player.getUUID();
		boolean jumping = player.getLastClientInput().jump();
		boolean freshPress = jumping && !WAS_JUMPING.contains(id);
		if (jumping) {
			WAS_JUMPING.add(id);
		} else {
			WAS_JUMPING.remove(id);
		}
		if (!freshPress || player.onGround() || player.isInWater() || player.isPassenger()
			|| !ArsenalLeaning.in(player, ArsenalLeaning.FOOTWORK) || WALL_HIKE_SPENT.contains(id)) {
			return;
		}
		// Check solid wall within 0.6 blocks horizontally in front
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		BlockPos ahead = BlockPos.containing(player.getX() + look.x * 0.65, player.getY() + 0.5, player.getZ() + look.z * 0.65);
		ServerLevel level = player.level();
		if (level.getBlockState(ahead).isSolid()) {
			WALL_HIKE_SPENT.add(id);
			player.setDeltaMovement(player.getDeltaMovement().x * 0.3, 0.78, player.getDeltaMovement().z * 0.3);
			player.resetFallDistance();
			player.syncVelocity = true;
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
			int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
			MagicFx.ring(level, player.position().add(look.scale(0.3)).add(0.0, 0.5, 0.0), look.scale(-1.0), 0.9F, color, 6);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 1.7F);
			Flourish.note(player, "arsenal:wall_hike", 6);
		}
	}

	/** The guard key went down in the Footwork stance ({@link ArsenalLeaning#guardPressed}): the rift step. */
	static void step(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		boolean extraAllowed = Riftstrider.active(player) && player.getAttached(ArsenalWing.WING) != null && !EXTRA_STEP_SPENT.contains(player.getUUID());
		boolean spent = SPENT.contains(player.getUUID());
		if ((spent && !extraAllowed) || last != null && now - last < COOLDOWN) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.step_spent").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		// Air Trick cancel: cuts any stroke's recovery short (never skips a live blade)
		Swing.cancelAnyRecovery(player);
		ArsenalCloseMoves.cancelFlurry(player);
		Vec3 from = player.position();
		var input = player.getLastClientInput();
		boolean backward = input.backward() && !input.forward();
		LivingEntity foe = backward ? null : foe(player);
		Vec3 to = backward ? back(level, player) : foe != null ? over(level, player, foe) : null;
		if (to == null) {
			foe = null;
			to = backward ? null : ahead(level, player);
		}
		if (to == null) {
			return;
		}
		player.teleportTo(to.x, to.y, to.z);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
		ArsenalBlinks.rifts(level, player, from, to, ArsenalVoid.isVoid(player));
		level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7F, 1.5F);
		LAST.put(player.getUUID(), now);
		if (spent) {
			EXTRA_STEP_SPENT.add(player.getUUID());
		} else {
			SPENT.add(player.getUUID());
		}
		if (foe != null && foe == LockOn.target(player)) {
			LINGERING.put(player.getUUID(), now + LINGER);
			if (foe instanceof Mob mob && !knowsTheTrick(mob)) {
				fool(level, mob, now);
			}
		}
	}

	/** Where the step lands over {@code foe}'s head, wherever the body fits. */
	private static @Nullable Vec3 over(ServerLevel level, ServerPlayer player, LivingEntity foe) {
		return ArsenalBlinks.fit(level, player, new Vec3(foe.getX(), foe.getBoundingBox().maxY + 0.1, foe.getZ()));
	}

	/** Where the step lands with no foe to land on: ahead along the look, wherever the body fits. */
	private static @Nullable Vec3 ahead(ServerLevel level, ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 reach = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation().subtract(player.getLookAngle().scale(0.6));
		return ArsenalBlinks.fit(level, player, reach.subtract(0.0, player.getEyeHeight(), 0.0));
	}

	/** Where the back step lands: straight back from the way you face, level, short of any wall, wherever the body fits. */
	private static @Nullable Vec3 back(ServerLevel level, ServerPlayer player) {
		Vec3 away = Vec3.directionFromRotation(0.0F, player.getYRot()).scale(-1.0);
		Vec3 waist = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		HitResult wall = level.clip(new ClipContext(waist, waist.add(away.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double reach = wall.getType() == HitResult.Type.MISS ? RANGE : Math.max(0.0, wall.getLocation().distanceTo(waist) - 0.6);
		for (double d = reach; d >= 1.0; d -= 0.5) {
			Vec3 spot = ArsenalBlinks.fit(level, player, player.position().add(away.scale(d)));
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

	/** One tick hanging over the foe's head; false once it's over. */
	private static boolean linger(@Nullable ServerPlayer player, long until) {
		if (player == null || !player.isAlive() || player.isInWater() || player.isShiftKeyDown()
			|| player.level().getGameTime() >= until || !ArsenalLeaning.in(player, ArsenalLeaning.FOOTWORK)
			|| player.onGround() && player.level().getGameTime() > until - LINGER + GROUND_GRACE) {
			return false;
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
		return true;
	}

	/** Whether {@code mob} can't be fooled by the step over its head: fooled once already, a boss, or a teleporter itself. */
	static boolean knowsTheTrick(Mob mob) {
		return Boolean.TRUE.equals(mob.getAttached(FOOLED)) || Mortality.boss(mob)
			|| mob.getType() == EntityTypes.ENDERMAN || mob.getType() == EntityTypes.SHULKER;
	}

	/** {@code mob} has lost the one who stepped over its head: it stands stunned, looking round for them. */
	private static void fool(ServerLevel level, Mob mob, long now) {
		mob.setAttached(FOOLED, true);
		Wrestle.stun(mob, CONFUSED);
		LOST.put(mob, new Lost(now, now + CONFUSED, mob.getYHeadRot()));
		level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), mob.getBoundingBox().maxY + 0.3, mob.getZ(), 12, 0.3, 0.1, 0.3, 0.2);
	}

	/** One tick of a lost foe looking round, left and right and back, its eyes level; false once it's over. */
	private static boolean lookAround(Mob mob, Lost lost) {
		long now = mob.level().getGameTime();
		if (!mob.isAlive() || mob.isRemoved() || now >= lost.until()) {
			return false;
		}
		float t = (float)(now - lost.since()) / LOOK_PERIOD;
		float yaw = lost.yaw() + LOOK_SWING * Mth.sin(t * Mth.TWO_PI);
		mob.setYHeadRot(yaw);
		mob.setXRot(0.0F);
		return true;
	}

	private static @Nullable LivingEntity foe(ServerPlayer player) {
		LivingEntity locked = LockOn.target(player);
		if (locked != null && locked.isAlive() && locked.distanceToSqr(player) <= FOE_RANGE * FOE_RANGE) {
			return locked;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(FOE_RANGE));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator(), FOE_RANGE * FOE_RANGE);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	/** Rift lunge (Andy's pick {@code ar-lunge}): how far the rift takes you on before the carry (blocks). */
	static final double RIFT_STEP = 2.0;

	/** A stroke out of a forward dash, in any stance: a step through a small rift if there's room, and carried on into the foe from there. */
	private static boolean riftLunge(ServerPlayer player, Vec3 way, boolean dashed) {
		if (!dashed || !com.jaymospowers.core.Powers.has(player, ArsenalPower.INSTANCE) || com.jaymospowers.core.Powers.silenced(player)) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 from = player.position(), to = from.add(way.scale(RIFT_STEP));
		net.minecraft.world.entity.LivingEntity foe = com.jaymospowers.fight.DashBlow.foe(player, way, RIFT_STEP + 1.0, java.util.Set.of());
		if (foe == null && level.noCollision(player, player.getBoundingBox().move(to.subtract(from)))) {
			player.teleportTo(to.x, to.y, to.z);
			ArsenalBlinks.rifts(level, player, from, to, ArsenalVoid.isVoid(player));
			level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.8F);
		}
		com.jaymospowers.fight.DashBlow.carry(player, way, com.jaymospowers.fight.DashBlow.reach(player), 0.0, java.util.Set.of());
		ArsenalCloseMoves.noteLunge(player);
		return true;
	}
}
