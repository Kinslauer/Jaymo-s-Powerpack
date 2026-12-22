package com.jaymospowers.power.nanite.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.core.LedgePull;
import com.jaymospowers.power.chrono.mixin.ChronoAttackStrengthAccessor;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.PunchRules;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The world's side of the nanite long punch and the nanite barrage ({@link PunchRules}): for players (their game asks, see
 * {@code NanoPayloads.Action.PUNCH}) and for the nanite folk who fight ({@link NanoNpcs}, Andy's pick u4).
 */
public final class NanoPunch {
	private NanoPunch() {
	}

	/** Slows a barraging body (pick b6: you turn and walk slowly while it runs). */
	static final Identifier SLOWED = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "barrage_slow");
	/** Power on the long punch, only while the blow lands. */
	static final Identifier POWERED = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "long_punch_power");

	/** Everyone barraging now. */
	private static final List<LivingEntity> RUSHING = new ArrayList<>();
	/** Each foe holding up a guard against the blows now (entity id): since when, and the last blow it took on it. */
	private static final Map<Integer, Guard> GUARDED = new HashMap<>();
	/** When each barrager may start the next (entity id, game time). */
	private static final Map<Integer, Long> RESTED = new HashMap<>();
	/** How often the guards and rests of bodies that are gone, or no longer guarding or resting, are swept out (ticks). */
	static final int SWEEP_EVERY = 100;

	/** A guard under the blows (game time): when it went up against them, and when the last blow met it. */
	private record Guard(long since, long seen) {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NanoPunch::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUSHING.clear();
			GUARDED.clear();
			RESTED.clear();
		});
	}

	// ------------------------------------------------------------------ the long punch

	/** A player's long punch: their game says left mouse has been held long enough, bare-handed or with a weapon, not at a block. */
	public static void punch(final ServerPlayer player) {
		if (!PunchRules.canPunch(player) || PunchRules.barraging(player) || LedgePull.pulling(player)) {
			return;
		}
		final long now = player.level().getGameTime();
		final PunchRules.Punch last = player.getAttached(PunchRules.PUNCH);
		final int wait = NanoOpening.mastered(player) ? PunchRules.WAIT_MASTERED : PunchRules.WAIT;
		if (last != null && now >= last.start() && now - last.start() < wait) {
			return;
		}
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getViewVector(1.0F);
		final ServerLevel level = player.level();
		double reach = wallAt(level, player, eye, look, PunchRules.RANGE);
		final Vec3 end = eye.add(look.scale(reach));
		final EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
			e -> e != player && !e.isSpectator() && (e instanceof LivingEntity living && living.isAlive() && e.isPickable() || e instanceof ItemEntity),
			reach * reach);
		final Entity target = hit == null ? null : hit.getEntity();
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), NanoSounds.GRAPPLE_SHOOT, SoundSource.PLAYERS, 0.7F,
			1.3F + player.getRandom().nextFloat() * 0.2F);
		if (target instanceof ItemEntity item) {
			// snatched back into the hand's reach: picked up at once (as a Verdant's arm does)
			reach = hit.getLocation().distanceTo(eye);
			player.setAttached(PunchRules.PUNCH, new PunchRules.Punch(now, (float) reach, hit.getLocation(), -1));
			item.setPos(player.getX(), player.getY() + 0.5, player.getZ());
			item.setDeltaMovement(Vec3.ZERO);
			item.setNoPickUpDelay();
			item.playerTouch(player);
			return;
		}
		if (target instanceof LivingEntity living) {
			reach = hit.getLocation().distanceTo(eye);
			player.setAttached(PunchRules.PUNCH, new PunchRules.Punch(now, (float) reach, hit.getLocation(), living.getId()));
			// your own blow, with whatever is in your hand (the arm stretches with the weapon, pick p3)
			final ShotEnchants shot = ShotEnchants.of(player);
			final int wound = ((ChronoAttackStrengthAccessor) player).jaymospowers$getAttackStrengthTicker();
			strike(player, living, look, shot);
			strikeFx(level, hit.getLocation());
			if (shot.piercing() > 0) {
				through(player, living, eye, look, end, hit.getLocation(), shot, wound);
			}
			return;
		}
		// nothing living along the line: a ledge it reached takes hold and pulls you up (pick p5)
		final LedgePull.Pull ledge = LedgePull.find(player, eye, look, PunchRules.RANGE);
		if (ledge != null) {
			player.setAttached(PunchRules.PUNCH, new PunchRules.Punch(now, (float) ledge.hand().distanceTo(eye), ledge.hand(), -2));
			LedgePull.start(player, ledge);
			level.playSound(null, ledge.hand().x, ledge.hand().y, ledge.hand().z, NanoSounds.GRAPPLE_LATCH, SoundSource.PLAYERS, 0.8F, 1.1F);
			return;
		}
		player.setAttached(PunchRules.PUNCH, new PunchRules.Punch(now, (float) reach, end, -1));
	}

	/** A long punch lands on {@code target}: your own blow, harder with Power, and a push; with Flame it burns. */
	private static void strike(final ServerPlayer player, final LivingEntity target, final Vec3 look, final ShotEnchants shot) {
		final AttributeInstance damage = shot.power() > 0 ? player.getAttribute(Attributes.ATTACK_DAMAGE) : null;
		if (damage != null) {
			damage.addOrUpdateTransientModifier(new AttributeModifier(POWERED, shot.punchPower(), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		shot.pierce(player.level(), target);
		try {
			player.attack(target);
		} finally {
			if (damage != null) {
				damage.removeModifier(POWERED);
			}
		}
		player.resetAttackStrengthTicker();
		push(target, look, PunchRules.PUSH + shot.punchPush());
		shot.burn(target);
	}

	/**
	 * Piercing: the arm goes on through the first one it struck, to the next along the same line, as many more as its level.
	 * What everyone sees reaches as far as the last. {@code wound}: how wound up the first blow was; it's the same one going on.
	 */
	private static void through(final ServerPlayer player, final LivingEntity first, final Vec3 eye, final Vec3 look, final Vec3 end,
		final Vec3 firstAt, final ShotEnchants shot, final int wound) {
		final ServerLevel level = player.level();
		final double from = firstAt.distanceToSqr(eye);
		final List<LivingEntity> behind = new java.util.ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(firstAt, end).inflate(1.0),
			e -> e != player && e != first && e.isAlive() && !e.isSpectator() && e.isPickable()));
		final java.util.Map<LivingEntity, Vec3> at = new HashMap<>();
		behind.removeIf(e -> {
			final Vec3 meets = e.getBoundingBox().inflate(0.3).clip(eye, end).orElse(null);
			if (meets == null || meets.distanceToSqr(eye) < from) {
				return true;
			}
			at.put(e, meets);
			return false;
		});
		behind.sort(java.util.Comparator.comparingDouble(e -> at.get(e).distanceToSqr(eye)));
		Vec3 last = null;
		for (LivingEntity next : behind.subList(0, Math.min(behind.size(), shot.piercing()))) {
			((ChronoAttackStrengthAccessor) player).jaymospowers$setAttackStrengthTicker(wound);
			strike(player, next, look, shot);
			last = at.get(next);
			strikeFx(level, last);
		}
		if (last != null) {
			player.setAttached(PunchRules.PUNCH, new PunchRules.Punch(level.getGameTime(), (float) last.distanceTo(eye), last, first.getId()));
		}
	}

	/**
	 * A nanite body that isn't a player throwing the long punch at {@code target} (pick u4): its own blow, a little push. True
	 * when it struck.
	 */
	public static boolean punch(final Mob mob, final LivingEntity target) {
		if (!(mob.level() instanceof ServerLevel level) || PunchRules.barraging(mob)) {
			return false;
		}
		final long now = level.getGameTime();
		final PunchRules.Punch last = mob.getAttached(PunchRules.PUNCH);
		if (last != null && now >= last.start() && now - last.start() < PunchRules.WAIT * 3 / 2) {
			return false;
		}
		final Vec3 eye = mob.getEyePosition();
		final Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
		final double distance = to.length();
		if (distance > PunchRules.RANGE || distance < 1.0E-3 || !mob.hasLineOfSight(target)) {
			return false;
		}
		final Vec3 look = to.scale(1.0 / distance);
		mob.getLookControl().setLookAt(target, 60.0F, 60.0F);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		final Vec3 at = target.getBoundingBox().clip(eye, eye.add(look.scale(distance + 1.0))).orElse(target.getBoundingBox().getCenter());
		mob.setAttached(PunchRules.PUNCH, new PunchRules.Punch(now, (float) at.distanceTo(eye), at, target.getId()));
		level.playSound(null, mob.getX(), mob.getEyeY(), mob.getZ(), NanoSounds.GRAPPLE_SHOOT, SoundSource.HOSTILE, 0.7F, 1.3F);
		final boolean struck = mob.doHurtTarget(level, target);
		if (struck) {
			push(target, look, PunchRules.PUSH);
			strikeFx(level, at);
		}
		return struck;
	}

	/** How far along the line the first solid block is (blocks), or {@code range}. */
	private static double wallAt(final ServerLevel level, final Entity from, final Vec3 eye, final Vec3 look, final double range) {
		final HitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
		return wall.getType() == HitResult.Type.MISS ? range : wall.getLocation().distanceTo(eye);
	}

	private static void push(final LivingEntity target, final Vec3 look, final double strength) {
		target.push(look.x * strength, 0.08, look.z * strength);
		target.syncVelocity = true;
	}

	private static void strikeFx(final ServerLevel level, final Vec3 at) {
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.25);
		level.playSound(null, at.x, at.y, at.z, NanoSounds.HIT, SoundSource.PLAYERS, 0.8F, 1.0F);
	}

	// ------------------------------------------------------------------ the barrage

	/** A player still holding after their long punch landed: the barrage (pick b1), if it's open, rested and paid for (b5). */
	public static void startBarrage(final ServerPlayer player) {
		if (!PunchRules.canBarrage(player) || PunchRules.barraging(player)) {
			return;
		}
		final long now = player.level().getGameTime();
		final PunchRules.Punch last = player.getAttached(PunchRules.PUNCH);
		if (last == null || !last.landed() || now - last.start() > PunchRules.FOLLOW_UP || now < RESTED.getOrDefault(player.getId(), Long.MIN_VALUE)) {
			return;
		}
		if (!NanoServer.spend(player, PunchRules.COST)) {
			return;
		}
		begin(player, now);
	}

	/** A nanite body that isn't a player following its landed long punch with a barrage (pick u4). */
	public static boolean startBarrage(final Mob mob) {
		final long now = mob.level().getGameTime();
		if (PunchRules.barraging(mob) || now < RESTED.getOrDefault(mob.getId(), Long.MIN_VALUE)) {
			return false;
		}
		begin(mob, now);
		return true;
	}

	private static void begin(final LivingEntity body, final long now) {
		body.setAttached(PunchRules.RUSH, new PunchRules.Rush(now, now + PunchRules.BARRAGE_TICKS, Vec3.ZERO, -1L));
		RUSHING.remove(body);
		RUSHING.add(body);
		final AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOWED, -PunchRules.SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		// (b7) a hum of nanites as both arms pour into fists
		body.level().playSound(null, body.getX(), body.getEyeY(), body.getZ(), NanoSounds.SWARM, SoundSource.PLAYERS, 0.8F, 1.4F);
	}

	/** The player let go: the barrage stops with its last blow, the one that throws. */
	public static void stopBarrage(final ServerPlayer player) {
		if (PunchRules.barraging(player)) {
			blow(player, player.level().getGameTime(), true);
			end(player);
		}
	}

	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % SWEEP_EVERY == 0) {
			sweep(server);
		}
		if (RUSHING.isEmpty()) {
			return;
		}
		for (LivingEntity body : List.copyOf(RUSHING)) {
			final PunchRules.Rush rush = body.getAttached(PunchRules.RUSH);
			final long now = body.level().getGameTime();
			if (rush == null || body.isRemoved() || !body.isAlive() || body instanceof Player player && !PunchRules.canBarrage(player)) {
				end(body);
				continue;
			}
			if (now >= rush.end()) {
				blow(body, now, true);
				end(body);
			} else if ((now - rush.start()) % PunchRules.EVERY == 0) {
				blow(body, now, false);
			}
		}
	}

	/**
	 * Drops the guards and rests that no longer count: of bodies that are gone or dead, guards no blow has met for longer than
	 * a blow's gap, rests that are over. So the maps hold only those under a barrage or resting from one.
	 */
	private static void sweep(final MinecraftServer server) {
		GUARDED.entrySet().removeIf(e -> {
			final LivingEntity body = find(server, e.getKey());
			return body == null || !body.isAlive() || body.level().getGameTime() - e.getValue().seen() > PunchRules.EVERY;
		});
		RESTED.entrySet().removeIf(e -> {
			final LivingEntity body = find(server, e.getKey());
			return body == null || !body.isAlive() || body.level().getGameTime() >= e.getValue();
		});
	}

	/** The living body with this entity id in any of the server's worlds, or null. */
	private static @Nullable LivingEntity find(final MinecraftServer server, final int id) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof LivingEntity body) {
				return body;
			}
		}
		return null;
	}

	/** The barrage is over (or broken off): its rest starts, the slowing comes off. */
	private static void end(final LivingEntity body) {
		RUSHING.remove(body);
		final long now = body.level().getGameTime();
		final PunchRules.Rush rush = body.getAttached(PunchRules.RUSH);
		if (rush != null && now < rush.end()) {
			// cut short: it ends now (the ring of a last blow, if any, still shows)
			body.setAttached(PunchRules.RUSH, new PunchRules.Rush(rush.start(), now, rush.ring(), rush.ringAt()));
		}
		RESTED.put(body.getId(), now + PunchRules.REST);
		final AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SLOWED);
		}
	}

	/** One blow of the flurry on everything in the cone ahead (pick b3); the last one throws and rings (b2, b7). */
	private static void blow(final LivingEntity body, final long now, final boolean last) {
		if (!(body.level() instanceof ServerLevel level)) {
			return;
		}
		final Vec3 eye = body.getEyePosition();
		final Vec3 look = body instanceof Mob mob && mob.getTarget() != null
			? mob.getTarget().getBoundingBox().getCenter().subtract(eye).normalize() : body.getViewVector(1.0F);
		final double reach = wallAt(level, body, eye, look, PunchRules.BARRAGE_REACH);
		final AABB around = new AABB(eye, eye.add(look.scale(reach))).inflate(1.5);
		final List<LivingEntity> struck = level.getEntitiesOfClass(LivingEntity.class, around, e -> e != body && e.isAlive() && !e.isSpectator()
			&& !friendly(body, e) && PunchRules.inCone(body, eye, look, e) && body.hasLineOfSight(e));
		final float damage = (float) body.getAttributeValue(Attributes.ATTACK_DAMAGE) + PunchRules.PLUS;
		final DamageSource source = body instanceof Player player ? level.damageSources().playerAttack(player)
			: level.damageSources().mobAttack(body);
		Vec3 ring = null;
		for (LivingEntity target : struck) {
			if (clash(level, body, target)) {
				return;
			}
			final Vec3 at = target.getBoundingBox().getCenter();
			if (guarding(level, target, now)) {
				// the guard takes it, for now
				level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.5F, 1.3F + level.getRandom().nextFloat() * 0.3F);
				continue;
			}
			target.setInvulnerableTime(0);
			target.hurtServer(level, source, damage);
			if (body instanceof Player) {
				NanitePairing.golem(target); // (pick c3) a golem the nanite fists touch shuts down
			}
			if (last) {
				// thrown: away along the punches and up
				target.push(look.x * PunchRules.THROW, PunchRules.THROW_UP, look.z * PunchRules.THROW);
				target.syncVelocity = true;
				ring = at;
			} else {
				// rooted where it stands (b4)
				final Vec3 v = target.getDeltaMovement();
				target.setDeltaMovement(v.x * 0.2, Math.min(v.y, 0.0), v.z * 0.2);
				target.syncVelocity = true;
				if (target instanceof Mob mob) {
					mob.getNavigation().stop();
				}
			}
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 3, 0.25, 0.25, 0.25, 0.3);
			// (b7) a rapid thud of hits
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.55F, 1.1F + level.getRandom().nextFloat() * 0.4F);
		}
		if (!last) {
			// the fists' whoosh, hit or miss
			level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.25F, 1.8F + level.getRandom().nextFloat() * 0.2F);
			return;
		}
		final Vec3 at = ring != null ? ring : eye.add(look.scale(Math.min(reach, 2.5)));
		final PunchRules.Rush rush = body.getAttached(PunchRules.RUSH);
		if (rush != null) {
			body.setAttached(PunchRules.RUSH, new PunchRules.Rush(rush.start(), rush.end(), at, now));
		}
		level.playSound(null, at.x, at.y, at.z, NanoSounds.KINETIC_BLAST, SoundSource.PLAYERS, ring != null ? 1.0F : 0.5F, 1.2F);
	}

	/** Not someone it should pound: its own pets, what it rides or carries, and (for nanite folk) other nanite folk. */
	private static boolean friendly(final LivingEntity body, final LivingEntity other) {
		return other instanceof OwnableEntity owned && owned.getOwner() == body || other.isPassengerOfSameVehicle(body) || body.hasPassenger(other)
			|| other.hasPassenger(body) || !(body instanceof Player) && NanoNpcs.nanite(other);
	}

	/**
	 * A raised shield or guard takes the blows for {@link PunchRules#GUARD_BREAK} ticks and then breaks (pick b4): true while it
	 * holds. Only a guard held under blow after blow counts toward the break: one that no blow met for longer than a blow's gap
	 * (the barrage ended, or the foe left its cone) starts over.
	 */
	private static boolean guarding(final ServerLevel level, final LivingEntity target, final long now) {
		if (!target.isBlocking()) {
			GUARDED.remove(target.getId());
			return false;
		}
		final Guard last = GUARDED.get(target.getId());
		final long since = last == null || now - last.seen() > PunchRules.EVERY || now < last.seen() ? now : last.since();
		GUARDED.put(target.getId(), new Guard(since, now));
		if (now - since < PunchRules.GUARD_BREAK) {
			return true;
		}
		final ItemStack guard = target.getItemBlockingWith();
		final BlocksAttacks blocks = guard == null ? null : guard.get(DataComponents.BLOCKS_ATTACKS);
		if (blocks != null) {
			blocks.disable(level, target, PunchRules.GUARD_DOWN, guard);
		}
		target.stopUsingItem();
		GUARDED.remove(target.getId());
		final Vec3 at = target.getEyePosition();
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y - 0.3, at.z, 10, 0.3, 0.2, 0.3, 0.3);
		return false;
	}

	/**
	 * Another barrage meeting this one (pick b4): a nanite barrage aimed back, or (with Jaymo's Kingdoms) a spirit's rush. With
	 * Kingdoms it becomes a barrage clash (its drum, its beat); without, the two flurries cancel and throw both back. True when
	 * they met (this blow lands nothing).
	 */
	private static boolean clash(final ServerLevel level, final LivingEntity body, final LivingEntity target) {
		final boolean naniteBack = PunchRules.barraging(target) && target.getViewVector(1.0F).dot(body.getEyePosition().subtract(target.getEyePosition()).normalize()) > 0.5;
		final boolean met = com.jaymospowers.compat.KingdomsCompat.call("spirits.SpiritBarrage", "meetNanite",
			new Class<?>[] {LivingEntity.class, LivingEntity.class, boolean.class}, false, body, target, naniteBack) instanceof Boolean b && b;
		if (!met && !naniteBack) {
			return false;
		}
		end(body);
		if (PunchRules.barraging(target)) {
			end(target);
		}
		if (!met) {
			// no clash to have: the fists meet in the middle and both are thrown back
			final Vec3 mid = body.getEyePosition().add(target.getEyePosition()).scale(0.5);
			for (LivingEntity side : new LivingEntity[] {body, target}) {
				final Vec3 away = side.position().subtract(mid).multiply(1.0, 0.0, 1.0).normalize();
				side.push(away.x * 1.2, 0.3, away.z * 1.2);
				side.syncVelocity = true;
			}
			level.sendParticles(ParticleTypes.EXPLOSION, mid.x, mid.y, mid.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.playSound(null, mid.x, mid.y, mid.z, NanoSounds.KINETIC_BLAST, SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		return true;
	}

	/** Whether {@code entity} is barraging now (for Kingdoms' barrage clash, looked up by name). */
	public static boolean rushing(final @Nullable Entity entity) {
		return entity != null && PunchRules.barraging(entity);
	}
}
