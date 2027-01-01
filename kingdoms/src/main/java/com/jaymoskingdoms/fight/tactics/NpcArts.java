package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.WorldSounds;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.forms.GuardDrills;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Andy's pick m5 (2026-12-16): NPCs use the Combat Arts and the Strength tree's finishers now and then; you still learn
 * them from the tree ({@link CombatArts}), not by watching. Written for mobs, as {@code forms.SchooledGuards} writes the
 * forms for them, after the players' own:
 * <ul>
 * <li><b>War Cry</b>: once in a while in a fight ({@link #WAR_CRY_COOLDOWN}), with its foe near, it roars: its foes round it
 * are cowed (weak and slow), the fighters on its side emboldened (strong).</li>
 * <li><b>Charge</b>: its foe {@link #CHARGE_LEAST}-{@link #CHARGE_MOST} blocks off and in sight, a red glint and a wind-up
 * ({@link #CHARGE_WINDUP} ticks, the incoming cue with it), then it shoulders in; the first foe in its way takes the blow
 * and is thrown back and slowed.</li>
 * <li><b>Shield Throw</b>: a shield in its off hand and its foe {@link #THROW_LEAST}-{@link #THROW_MOST} blocks off, a
 * red glint, then the shield flies flat and spinning at its foe and back to its hand (a shield blocks it).</li>
 * <li><b>Finishers</b>: every {@link #FINISHER_LINK}th blow it lands within {@link #CHAIN_TICKS} of the last, Earthsplitter
 * with a heavy weapon (the ground cracks and throws the foes round its target into the air) or Rend with a blade (its
 * target bleeds); a master's every {@link #BLADESTORM_LINK}th, Bladestorm (it whirls and strikes every foe round it).</li>
 * </ul>
 * Only fighting people from veteran up ({@code FightSkill#VETERAN}: knights, veterans, leaders, masters), never in a
 * friendly spar. Area blows only touch its foes: its target, whatever is fighting it, and monsters, never another player
 * or a bystander. Nothing is saved.
 */
public final class NpcArts {
	/** How often (ticks) fighters near players are looked at, and how far from a player (blocks). */
	static final int CHECK_EVERY = 10;
	static final double SCAN = 24.0;
	/** The chance at each look that an art that's ready is used. */
	static final float CHANCE = 0.25F;
	/** War Cry: reach (blocks), how long foes are cowed and friends emboldened, the wait before the next (ticks). */
	static final double WAR_CRY_REACH = CombatArts.WAR_CRY_REACH;
	static final int WAR_CRY_COWED = CombatArts.WAR_CRY_COWED, WAR_CRY_BOLD = CombatArts.WAR_CRY_BOLD, WAR_CRY_COOLDOWN = 900;
	/** Charge: how far off its foe must be (blocks), its wind-up and dash (ticks), speed (blocks a tick), the wait before the next. */
	static final double CHARGE_LEAST = 4.0, CHARGE_MOST = 9.0, CHARGE_SPEED = 0.7;
	static final int CHARGE_WINDUP = 12, CHARGE_TICKS = 14, CHARGE_COOLDOWN = 300;
	static final float CHARGE_DAMAGE = CombatArts.CHARGE_DAMAGE;
	static final double CHARGE_SHOVE = CombatArts.CHARGE_SHOVE, CHARGE_SHOVE_UP = CombatArts.CHARGE_SHOVE_UP;
	static final int CHARGE_STUN_TICKS = CombatArts.CHARGE_STUN_TICKS;
	/** Shield Throw: how far off its foe must be (blocks), its wind-up, speed (blocks a tick), longest flight (ticks), the wait. */
	static final double THROW_LEAST = 4.0, THROW_MOST = 14.0, THROW_SPEED = 1.1, CATCH_REACH = 1.4;
	static final int THROW_WINDUP = 10, THROW_FLIGHT = 80, THROW_COOLDOWN = 240;
	static final float THROW_DAMAGE = 1.2F, THROW_LEAST_DAMAGE = 4.0F;
	/** A blow landing within this many ticks of the last keeps the chain going; finishers on every this-many-th link. */
	static final long CHAIN_TICKS = CombatArts.CHAIN_TICKS;
	static final int FINISHER_LINK = CombatArts.FINISHER_LINK, BLADESTORM_LINK = CombatArts.BLADESTORM_LINK;
	static final double EARTHSPLITTER_REACH = CombatArts.EARTHSPLITTER_REACH, EARTHSPLITTER_LIFT = CombatArts.EARTHSPLITTER_LIFT;
	static final float EARTHSPLITTER_SHARE = CombatArts.EARTHSPLITTER_SHARE, BLADESTORM_SHARE = CombatArts.BLADESTORM_SHARE;
	static final double BLADESTORM_REACH = CombatArts.BLADESTORM_REACH;
	/** Rend: damage a second and for how long (seconds). */
	static final float REND_DAMAGE = CombatArts.REND_DAMAGE;
	static final int REND_SECONDS = CombatArts.REND_SECONDS;

	/** A fighter's arts: when each is ready again (game time), its chain of landed blows, and a charge or throw winding up or under way. */
	private static final class Arts {
		long warCryAt, chargeAt, throwAt;
		int links;
		long lastLanded = -1000;
		/** A charge: when it goes (game time) and how many ticks of it are left (0 none). */
		long chargeGoes = -1;
		int charging;
		/** A shield throw: when it goes (game time; -1 none). */
		long throwGoes = -1;
	}

	/** A shield in flight. */
	private static final class Flight {
		final Mob owner;
		final ItemStack shield;
		final Display.ItemDisplay display;
		final UUID target;
		Vec3 pos;
		boolean home;
		int ticks;

		Flight(Mob owner, ItemStack shield, Display.ItemDisplay display, UUID target, Vec3 pos) {
			this.owner = owner;
			this.shield = shield;
			this.display = display;
			this.target = target;
			this.pos = pos;
		}
	}

	/** A bleed from Rend: whose, on whom, ticks left. */
	private record Bleed(Mob by, LivingEntity target, int[] left) {
	}

	private static final Map<Mob, Arts> ARTS = new WeakHashMap<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();
	private static final List<Bleed> BLEEDS = new ArrayList<>();
	/** True while an art's own blow is struck (it doesn't count as a link). */
	private static boolean striking;

	private NpcArts() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NpcArts::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(NpcArts::landed);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ARTS.clear();
			for (Flight flight : FLIGHTS) {
				flight.display.discard();
			}
			FLIGHTS.clear();
			BLEEDS.clear();
		});
	}

	/** Whether {@code mob} uses the arts: a fighting person from veteran up. */
	static boolean artful(Mob mob) {
		return FightStances.person(mob) && FightSkill.atLeast(mob, FightSkill.VETERAN);
	}

	// ---- the finishers ----------------------------------------------------------------------------------------------------

	private static void landed(LivingEntity target, DamageSource source, float baseDamage, float damageTaken, boolean blocked) {
		if (striking || blocked || damageTaken <= 0.0F || !(source.getEntity() instanceof Mob mob) || source.getDirectEntity() != mob
			|| !(mob.level() instanceof ServerLevel level) || !artful(mob) || GuardDrills.sparring(mob, target)) {
			return;
		}
		Arts arts = ARTS.computeIfAbsent(mob, m -> new Arts());
		long now = level.getGameTime();
		arts.links = now - arts.lastLanded <= CHAIN_TICKS ? arts.links + 1 : 1;
		arts.lastLanded = now;
		ItemStack weapon = mob.getMainHandItem();
		if (arts.links % BLADESTORM_LINK == 0 && FightSkill.atLeast(mob, FightSkill.MASTER)) {
			bladestorm(level, mob, target, damageTaken);
		} else if (arts.links % FINISHER_LINK == 0) {
			if (CombatArts.heavy(weapon)) {
				earthsplitter(level, mob, target, damageTaken);
			} else if (CombatArts.blade(weapon) && target.isAlive()) {
				rend(level, mob, target);
			}
		}
	}

	private static void earthsplitter(ServerLevel level, Mob mob, LivingEntity target, float dealt) {
		BlockState ground = level.getBlockState(target.blockPosition().below());
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), target.getX(), target.getY() + 0.1, target.getZ(), 60,
				EARTHSPLITTER_REACH / 2, 0.1, EARTHSPLITTER_REACH / 2, 0.15);
		}
		level.sendParticles(ParticleTypes.DUST_PLUME, target.getX(), target.getY() + 0.1, target.getZ(), 30, EARTHSPLITTER_REACH / 2, 0.1,
			EARTHSPLITTER_REACH / 2, 0.05);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 1.0F, 0.8F);
		for (LivingEntity foe : foes(level, mob, target, target.getBoundingBox().inflate(EARTHSPLITTER_REACH, 1.0, EARTHSPLITTER_REACH))) {
			if (foe != target) {
				strike(level, mob, foe, dealt * EARTHSPLITTER_SHARE);
			}
			Vec3 out = foe.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
			Vec3 push = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize().scale(0.3);
			foe.setDeltaMovement(foe.getDeltaMovement().add(push.x, EARTHSPLITTER_LIFT, push.z));
			foe.needsSync = true;
		}
	}

	private static void rend(ServerLevel level, Mob mob, LivingEntity target) {
		BLEEDS.removeIf(b -> b.target() == target);
		BLEEDS.add(new Bleed(mob, target, new int[] {REND_SECONDS * 20}));
		level.sendParticles(PowersCompat.blood(CombatArts.BLOOD, 1.2F), target.getX(), target.getY(0.6), target.getZ(), 16, 0.3, 0.3, 0.3, 0.0);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 0.8F, 0.6F);
	}

	private static void bladestorm(ServerLevel level, Mob mob, LivingEntity target, float dealt) {
		for (int i = 0; i < 8; i++) {
			double a = Math.PI * 2 * i / 8;
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, mob.getX() + Math.cos(a) * 1.8, mob.getY(0.6), mob.getZ() + Math.sin(a) * 1.8, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 0.7F);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.0F, 0.8F);
		for (LivingEntity foe : foes(level, mob, target, mob.getBoundingBox().inflate(BLADESTORM_REACH, 1.0, BLADESTORM_REACH))) {
			if (foe != target) {
				strike(level, mob, foe, dealt * BLADESTORM_SHARE);
			}
		}
	}

	// ---- the actives: looked at near players ------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!FLIGHTS.isEmpty()) {
			flights();
		}
		if (!BLEEDS.isEmpty()) {
			bleeds();
		}
		if (!ARTS.isEmpty()) {
			underWay();
		}
		if (server.getTickCount() % CHECK_EVERY != 0) {
			return;
		}
		Set<UUID> seen = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
				continue;
			}
			for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(SCAN),
				m -> m.isAlive() && m.getTarget() != null && artful(m))) {
				if (seen.add(mob.getUUID())) {
					consider(level, mob);
				}
			}
		}
	}

	/** Whether {@code mob} is winding up a charge or a throw, or in its charge. */
	static boolean busy(Mob mob) {
		Arts arts = ARTS.get(mob);
		return arts != null && (arts.chargeGoes >= 0 || arts.charging > 0 || arts.throwGoes >= 0);
	}

	private static void consider(ServerLevel level, PathfinderMob mob) {
		LivingEntity target = mob.getTarget();
		if (target == null || !target.isAlive() || target.level() != level || Downed.isDowned(mob) || Downed.isDowned(target)
			|| GuardDrills.sparring(mob, target) || MobCombat.swinging(mob) || ClosingLunge.busy(mob) || FightStances.breathing(mob)
			|| level.getRandom().nextFloat() >= CHANCE) {
			return;
		}
		Arts arts = ARTS.computeIfAbsent(mob, m -> new Arts());
		long now = level.getGameTime();
		if (arts.chargeGoes >= 0 || arts.charging > 0 || arts.throwGoes >= 0) {
			return;
		}
		double gap = mob.distanceTo(target);
		boolean sight = mob.getSensing().hasLineOfSight(target);
		if (now >= arts.warCryAt && gap <= WAR_CRY_REACH * 0.6) {
			warCry(level, mob, target);
			arts.warCryAt = now + WAR_CRY_COOLDOWN + level.getRandom().nextInt(WAR_CRY_COOLDOWN / 2);
			return;
		}
		ItemStack off = mob.getOffhandItem();
		if (now >= arts.throwAt && sight && gap >= THROW_LEAST && gap <= THROW_MOST && off.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)) {
			arts.throwGoes = now + THROW_WINDUP;
			arts.throwAt = now + THROW_COOLDOWN;
			windUp(level, mob, target, THROW_WINDUP);
			return;
		}
		if (now >= arts.chargeAt && sight && mob.onGround() && gap >= CHARGE_LEAST && gap <= CHARGE_MOST) {
			arts.chargeGoes = now + CHARGE_WINDUP;
			arts.chargeAt = now + CHARGE_COOLDOWN;
			windUp(level, mob, target, CHARGE_WINDUP);
		}
	}

	/** The red glint and the incoming cue as a charge or throw winds up; it stops and faces its foe. */
	private static void windUp(ServerLevel level, Mob mob, LivingEntity target, int ticks) {
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(target, 60.0F, 60.0F);
		MobCombat.tell(level, mob, true, ticks);
		PowersCompat.tellIncoming(mob, target, ticks, true);
	}

	private static void warCry(ServerLevel level, Mob mob, LivingEntity target) {
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.2F, 1.3F);
		level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY(0.5), mob.getZ(), 30, 1.5, 0.3, 1.5, 0.05);
		AABB box = mob.getBoundingBox().inflate(WAR_CRY_REACH, 3.0, WAR_CRY_REACH);
		for (LivingEntity foe : foes(level, mob, target, box)) {
			foe.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WAR_CRY_COWED, 0), mob);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WAR_CRY_COWED, 1), mob);
			level.sendParticles(ParticleTypes.ANGRY_VILLAGER, foe.getX(), foe.getY(1.0) + 0.3, foe.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
		}
		mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, WAR_CRY_BOLD, 0), mob);
		for (Mob friend : level.getEntitiesOfClass(Mob.class, box, m -> m != mob && m.isAlive() && m.getTarget() != null
			&& (m.getTarget() == target || m.isAlliedTo(mob)) && FightStances.person(m))) {
			friend.addEffect(new MobEffectInstance(MobEffects.STRENGTH, WAR_CRY_BOLD, 0), mob);
		}
	}

	/** Charges and throws winding up or under way. */
	private static void underWay() {
		for (Iterator<Map.Entry<Mob, Arts>> it = ARTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Arts> e = it.next();
			Mob mob = e.getKey();
			Arts arts = e.getValue();
			if (mob == null || mob.isRemoved()) {
				it.remove();
				continue;
			}
			if (!(mob.level() instanceof ServerLevel level) || arts.chargeGoes < 0 && arts.charging <= 0 && arts.throwGoes < 0) {
				continue;
			}
			long now = level.getGameTime();
			LivingEntity target = mob.getTarget();
			if (!mob.isAlive() || Downed.isDowned(mob) || target == null || !target.isAlive()) {
				arts.chargeGoes = arts.throwGoes = -1;
				arts.charging = 0;
				continue;
			}
			if (arts.throwGoes >= 0 && now >= arts.throwGoes) {
				arts.throwGoes = -1;
				throwShield(level, mob, target);
			}
			if (arts.chargeGoes >= 0 && now >= arts.chargeGoes) {
				arts.chargeGoes = -1;
				arts.charging = CHARGE_TICKS;
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.0F, 0.6F);
			}
			if (arts.charging > 0) {
				charge(level, mob, target, arts);
			}
		}
	}

	/** One tick of a charge: on at its foe, and the first foe in the way takes the blow. */
	private static void charge(ServerLevel level, Mob mob, LivingEntity target, Arts arts) {
		level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.1, mob.getZ(), 2, 0.2, 0.0, 0.2, 0.0);
		List<LivingEntity> hit = foes(level, mob, target, mob.getBoundingBox().inflate(0.8));
		Vec3 dir = target.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, mob.getYRot()) : dir.normalize();
		if (!hit.isEmpty()) {
			LivingEntity foe = hit.get(0);
			strike(level, mob, foe, damageOf(mob) * CHARGE_DAMAGE);
			Vec3 shove = dir.scale(CHARGE_SHOVE);
			foe.setDeltaMovement(foe.getDeltaMovement().add(shove.x, CHARGE_SHOVE_UP, shove.z));
			foe.needsSync = true;
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CHARGE_STUN_TICKS, 3), mob);
			mob.setDeltaMovement(mob.getDeltaMovement().multiply(0.2, 1.0, 0.2));
			mob.needsSync = true;
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.0F, 0.7F);
			level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY(0.5), foe.getZ(), 12, 0.3, 0.3, 0.3, 0.2);
			arts.charging = 0;
			return;
		}
		if (--arts.charging <= 0 || mob.horizontalCollision) {
			arts.charging = 0;
			return;
		}
		mob.getLookControl().setLookAt(target, 60.0F, 60.0F);
		mob.setDeltaMovement(dir.x * CHARGE_SPEED, mob.getDeltaMovement().y, dir.z * CHARGE_SPEED);
		mob.needsSync = true;
	}

	private static void throwShield(ServerLevel level, Mob mob, LivingEntity target) {
		ItemStack off = mob.getOffhandItem();
		if (!off.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)) {
			return;
		}
		ItemStack shield = off.copy();
		mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		Vec3 to = target.getEyePosition().subtract(mob.getEyePosition());
		Vec3 start = mob.getEyePosition().add(to.lengthSqr() > 1.0E-4 ? to.normalize().scale(0.6) : Vec3.ZERO).add(0.0, -0.2, 0.0);
		Display.ItemDisplay display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
		display.setItemStack(shield.copyWithCount(1));
		display.setItemTransform(ItemDisplayContext.NONE);
		display.setPos(start.x, start.y, start.z);
		display.setPosRotInterpolationDuration(1);
		display.setTransformationInterpolationDuration(1);
		spin(display, 0);
		level.addFreshEntity(display);
		FLIGHTS.add(new Flight(mob, shield, display, target.getUUID(), start));
		mob.swing(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	/** The shield lies flat and turns like a thrown disc. */
	private static void spin(Display.ItemDisplay display, int ticks) {
		Quaternionf turn = new Quaternionf().rotateY(ticks * 1.1F).rotateX((float) (Math.PI / 2));
		display.setTransformation(new Transformation(new Vector3f(), turn, new Vector3f(0.9F), null));
		display.setTransformationInterpolationDelay(0);
	}

	private static void flights() {
		for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext();) {
			Flight flight = it.next();
			Mob owner = flight.owner;
			if (!(flight.display.level() instanceof ServerLevel level) || flight.display.isRemoved()) {
				it.remove();
				continue;
			}
			if (!owner.isAlive() || owner.isRemoved() || owner.level() != level || ++flight.ticks > THROW_FLIGHT) {
				// (its thrower gone: the shield is lost with the throw, as a monster's drop would be)
				flight.display.discard();
				it.remove();
				continue;
			}
			Vec3 goal;
			if (flight.home) {
				goal = owner.position().add(0.0, owner.getBbHeight() * 0.6, 0.0);
			} else if (level.getEntity(flight.target) instanceof LivingEntity target && target.isAlive()) {
				goal = target.getBoundingBox().getCenter();
				if (target.getBoundingBox().inflate(0.4).contains(flight.pos)) {
					strikeWith(level, flight, target);
					flight.home = true;
				}
			} else {
				flight.home = true;
				goal = owner.position().add(0.0, owner.getBbHeight() * 0.6, 0.0);
			}
			Vec3 step = goal.subtract(flight.pos);
			if (flight.home && step.length() <= CATCH_REACH) {
				flight.display.discard();
				if (owner.getOffhandItem().isEmpty() && !flight.shield.isEmpty()) {
					owner.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, flight.shield);
				}
				it.remove();
				continue;
			}
			Vec3 to = flight.pos.add(step.length() <= THROW_SPEED ? step : step.normalize().scale(THROW_SPEED));
			flight.pos = to;
			flight.display.setPos(to.x, to.y, to.z);
			spin(flight.display, flight.ticks);
			if (flight.ticks % 2 == 0) {
				level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 1, 0.05, 0.05, 0.05, 0.0);
			}
			WorldSounds.whirl(level, System.identityHashCode(flight), to);
		}
	}

	private static void strikeWith(ServerLevel level, Flight flight, LivingEntity target) {
		Mob owner = flight.owner;
		strike(level, owner, target, Math.max(THROW_LEAST_DAMAGE, damageOf(owner) * THROW_DAMAGE));
		Vec3 push = target.position().subtract(owner.position()).multiply(1.0, 0.0, 1.0);
		if (push.lengthSqr() > 1.0E-4) {
			push = push.normalize().scale(0.6);
			target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.25, push.z));
			target.needsSync = true;
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 1.0F, 0.9F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 0.8F, 1.2F);
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
	}

	private static void bleeds() {
		for (Iterator<Bleed> it = BLEEDS.iterator(); it.hasNext();) {
			Bleed b = it.next();
			LivingEntity target = b.target();
			if (!target.isAlive() || target.isRemoved() || !b.by().isAlive() || !(target.level() instanceof ServerLevel level) || --b.left()[0] <= 0) {
				it.remove();
				continue;
			}
			if (b.left()[0] % 20 == 0) {
				strike(level, b.by(), target, REND_DAMAGE);
				level.sendParticles(PowersCompat.blood(CombatArts.BLOOD, 1.0F), target.getX(), target.getY(0.5), target.getZ(), 6, 0.25, 0.3, 0.25, 0.0);
			}
		}
	}

	// ---- bits -------------------------------------------------------------------------------------------------------------

	/**
	 * {@code mob}'s foes in {@code box}: its target, whatever is fighting it, and monsters not on its side. Never another
	 * player than its target, and never a bystander.
	 */
	private static List<LivingEntity> foes(ServerLevel level, Mob mob, LivingEntity target, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != mob && e.isAlive() && e.isAttackable() && !Downed.isDowned(e)
			&& (e == target || e instanceof Mob m && m.getTarget() == mob
				|| e instanceof Enemy && !(e instanceof net.minecraft.world.entity.player.Player) && !mob.isAlliedTo(e) && !FightStances.person(e)));
	}

	/** An art's own blow (not a link of the chain). */
	private static void strike(ServerLevel level, Mob mob, LivingEntity target, float amount) {
		striking = true;
		try {
			target.hurtServer(level, mob.damageSources().mobAttack(mob), amount);
		} finally {
			striking = false;
		}
	}

	private static float damageOf(Mob mob) {
		return mob.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 4.0F : (float) mob.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}
}
