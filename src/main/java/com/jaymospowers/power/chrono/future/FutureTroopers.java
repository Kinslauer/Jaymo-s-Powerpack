package com.jaymospowers.power.chrono.future;

import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigFrame;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The future's Frostborn troopers as people (Andy, 2026-11-28: "this frostborn is a zombie instead of being an actual MCA
 * frostborn from the future"). With MCA and Jaymo's Kingdoms, every trooper made (a squad, {@link FutureMachines#check}; a
 * pilot climbing out of a beaten Frostborn Rig, {@link FutureRig}) is an MCA villager of the Frostborn blood, with a name and
 * face of its own ({@link #make}, Kingdoms' {@code ZFighterFolk.trooper}). Without them it is the old body,
 * {@link FutureTrooper}, which does all this with its own goals.
 * <p>
 * Kingdoms stops the villager's own brain (it's one of Powers' characters) and this drives it ({@link #step}), the way
 * {@link FutureTrooper} fights:
 * <ul>
 * <li>it wears the whole Rig, bolted on ({@link #outfit}): mostly Hail plate, never dropped;</li>
 * <li>it goes for players on sight and for the androids, their mechs, the Omens and the dead ({@link FutureTrooper#hostileTo}),
 * keeping its distance and firing the Rig's palm blast ({@link #blast}); the androids, mechs, Omens and dead go for it back
 * ({@link #is});</li>
 * <li>its thrusters catch its falls ({@link FutureTrooper#FALL_CAP});</li>
 * <li>whoever hurts one draws every trooper near ({@link #alert});</li>
 * <li>a beaten one leaves some Rig Salvage ({@link #fallen}), and one with no player near leaves the world;</li>
 * <li>its Rig is sealed: the dead's bites don't infect it and a kill by the dead doesn't turn it (MCA's infection, kept at
 * nothing; {@code TrooperNoTurnMixin}).</li>
 * </ul>
 * Right-clicking one gets a soldier's bark, not MCA's talk menu: they are at war with everyone.
 */
public final class FutureTroopers {
	/** On an MCA trooper (Kingdoms' {@code ZFighterFolk.TROOPER_TAG}). */
	public static final String TAG = "jaymospowers_frostborn_trooper";
	/** In a trooper's Rig piece's custom data: bolted onto its body (Kitchen keeps it on the corpse; see {@link Rig#boltedOn}). */
	public static final String BOLTED = "jaymospowers_bolted";

	/** How often an MCA trooper looks for a target and steps (ticks); its pace walking and fighting. */
	static final int STEP_EVERY = 5;
	static final double WANDER_SPEED = 0.7, FIGHT_SPEED = 1.0;
	/** It stands and fires once its target is this close and in sight, and backs off closer than this (blocks). */
	static final double STAND_RANGE = FutureTrooper.BLAST_RANGE * 0.8, TOO_CLOSE = 5.0;
	/** Without a target: how often (one step in so many) it wanders, and how far. */
	static final int WANDER_CHANCE = 24;
	static final double WANDER_RANGE = 10.0;
	/** Whoever hurts one draws the troopers this near (blocks across, and up and down). */
	static final double ALERT_RANGE = FutureTrooper.FOLLOW, ALERT_HEIGHT = 10.0;
	/** One with no player this near leaves the world (checked every {@link #SWEEP_EVERY} ticks). */
	static final double GONE_FAR = 128.0;
	static final int SWEEP_EVERY = 200;
	/** The xp a beaten one leaves for a player, as the old body did. */
	static final int XP = 12;
	/** Women among them (Frostborn soldiers are both). */
	static final float WOMEN = 0.4F;
	/** The barks a right-click gets (lang {@code talk.jaymospowers.trooper.bark.<n>}). */
	static final int BARKS = 5;

	private static @Nullable Method spawn;

	static {
		if (FabricLoader.getInstance().isModLoaded("mca") && FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				spawn = Class.forName("com.jaymoskingdoms.ZFighterFolk").getMethod("trooper", ServerLevel.class, Vec3.class, float.class, boolean.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				// an older Kingdoms that doesn't know the troopers: the old body
				spawn = null;
			}
		}
	}

	/** The MCA troopers in the world. */
	private static final Set<Mob> MEN = Collections.newSetFromMap(new WeakHashMap<>());
	/** When each may fire next (game time). */
	private static final Map<UUID, Long> NEXT_BLAST = new HashMap<>();

	private FutureTroopers() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m && mca(m)) {
				MEN.add(m);
				ready(m);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob m && MEN.remove(m)) {
				NEXT_BLAST.remove(m.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FutureTroopers::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (victim.level() instanceof ServerLevel level && is(victim) && source.getEntity() instanceof LivingEntity by) {
				alert(level, victim, by);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && mca(entity)) {
				fallen(level, entity, source);
			}
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!mca(entity) || !entity.isAlive()) {
				return InteractionResult.PASS;
			}
			// no talk with a soldier at war with everyone: a bark, and the click goes no further (MCA's menu stays shut)
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				sp.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", entity.getDisplayName(),
					Component.translatable("talk.jaymospowers.trooper.bark." + (1 + server.getRandom().nextInt(BARKS)))));
			}
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEN.clear();
			NEXT_BLAST.clear();
		});
	}

	// ---------------------------------------------------------------- who

	/** {@code e} is a Frostborn trooper, of either body: who the androids, mechs, Omens and the dead go for. */
	public static boolean is(@Nullable Entity e) {
		return e instanceof FutureTrooper || mca(e);
	}

	/** {@code e} is a trooper as an MCA villager. */
	static boolean mca(@Nullable Entity e) {
		return e instanceof Mob && !(e instanceof FutureTrooper) && e.entityTags().contains(TAG);
	}

	/** Whether troopers come as MCA villagers here (MCA and a Kingdoms that knows them). */
	public static boolean people() {
		return spawn != null;
	}

	// ---------------------------------------------------------------- making one

	/**
	 * A trooper standing at {@code at} facing {@code yaw}, in its Rig, in the world: an MCA villager of the Frostborn blood
	 * if there is MCA and Kingdoms, else the old body. Null if neither could be made.
	 */
	static @Nullable Mob make(ServerLevel level, Vec3 at, float yaw) {
		if (spawn != null) {
			try {
				if (spawn.invoke(null, level, at, yaw, level.getRandom().nextFloat() < WOMEN) instanceof Mob man) {
					outfit(man, man.getRandom());
					ready(man);
					MEN.add(man);
					return man;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// fall through to the old body
			}
		}
		FutureTrooper trooper = FutureMachines.TROOPER.create(level, EntitySpawnReason.EVENT);
		if (trooper == null) {
			return null;
		}
		trooper.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		trooper.outfit();
		return level.addFreshEntity(trooper) ? trooper : null;
	}

	/**
	 * The whole Rig, worn and kept, bolted on. Most wear the Frostborn's own white Hail plate (Andy: "the future frostborn
	 * should primarily use Hail Rigs"); the rest the standard suit.
	 */
	static void outfit(Mob mob, RandomSource random) {
		RigFrame frame = random.nextFloat() < FutureTrooper.HAIL_SHARE ? RigFrame.HAIL : RigFrame.STANDARD;
		for (Rig.Piece piece : Rig.Piece.values()) {
			ItemStack worn = new ItemStack(piece.item());
			Rig.stamp(worn, frame);
			CustomData.update(DataComponents.CUSTOM_DATA, worn, tag -> tag.putBoolean(BOLTED, true));
			mob.setItemSlot(piece.slot, worn);
			mob.setDropChance(piece.slot, 0.0F);
		}
	}

	/** A trooper's piece of Rig is bolted onto it (see {@link Rig#boltedOn}). */
	public static boolean bolted(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(BOLTED, false);
	}

	/** A soldier's toughness and reach, as the old body's ({@link FutureTrooper#createAttributes}); kept as it was if already so. */
	private static void ready(Mob man) {
		AttributeInstance health = man.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && health.getBaseValue() != FutureTrooper.HEALTH) {
			health.setBaseValue(FutureTrooper.HEALTH);
			man.setHealth(man.getMaxHealth());
		}
		AttributeInstance follow = man.getAttribute(Attributes.FOLLOW_RANGE);
		if (follow != null) {
			follow.setBaseValue(FutureTrooper.FOLLOW);
		}
		AttributeInstance knock = man.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
		if (knock != null) {
			knock.setBaseValue(0.2);
		}
	}

	// ---------------------------------------------------------------- driving them

	private static void tick(MinecraftServer server) {
		if (MEN.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		for (Mob man : new ArrayList<>(MEN)) {
			if (!man.isAlive() || man.isRemoved() || !(man.level() instanceof ServerLevel level)) {
				continue;
			}
			thrusters(level, man);
			// the Rig is sealed: no bite of the dead takes (MCA's infection would turn it)
			Mca.clean(man);
			// spread over the ticks by id
			if ((now + man.getId()) % STEP_EVERY == 0) {
				step(level, man);
			}
			if ((now + man.getId()) % SWEEP_EVERY == 0 && level.getNearestPlayer(man, GONE_FAR) == null) {
				// the future keeps no strays (the old body's despawn)
				NEXT_BLAST.remove(man.getUUID());
				MEN.remove(man);
				man.discard();
			}
		}
	}

	/** MCA's side; only touched while MCA is here (troopers are MCA's people only then). */
	private static final class Mca {
		static void clean(Mob man) {
			if (man instanceof net.conczin.mca.entity.VillagerEntityMCA v && v.getInfectionProgress() > 0.0F) {
				v.setInfectionProgress(0.0F);
			}
		}
	}

	/** The thrusters catch a fall: a flame under each boot (every tick). */
	private static void thrusters(ServerLevel level, Mob man) {
		Vec3 motion = man.getDeltaMovement();
		if (!man.onGround() && !man.isInWater() && motion.y < FutureTrooper.FALL_CAP) {
			man.setDeltaMovement(motion.x, FutureTrooper.FALL_CAP, motion.z);
			man.resetFallDistance();
			if (man.tickCount % 2 == 0) {
				level.sendParticles(ParticleTypes.FLAME, man.getX(), man.getY() - 0.1, man.getZ(), 2, 0.15, 0.0, 0.15, 0.01);
			}
		}
	}

	/** A step of its fight: keep or find a target, close in or hold at range, fire; with none, wander now and then. */
	private static void step(ServerLevel level, Mob man) {
		LivingEntity target = man.getTarget();
		if (!fair(man, target)) {
			target = nearest(level, man);
			man.setTarget(target);
		}
		if (target == null) {
			if (man.getNavigation().isDone() && man.getRandom().nextInt(WANDER_CHANCE) == 0) {
				double x = man.getX() + (man.getRandom().nextDouble() * 2.0 - 1.0) * WANDER_RANGE;
				double z = man.getZ() + (man.getRandom().nextDouble() * 2.0 - 1.0) * WANDER_RANGE;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
				man.getNavigation().moveTo(x, y, z, WANDER_SPEED);
			}
			return;
		}
		man.getLookControl().setLookAt(target, 30.0F, 30.0F);
		double distance = man.distanceTo(target);
		boolean seen = man.hasLineOfSight(target);
		if (!seen || distance > STAND_RANGE) {
			man.getNavigation().moveTo(target, FIGHT_SPEED);
		} else if (distance < TOO_CLOSE) {
			// keep its distance: a step back from the target
			Vec3 away = man.position().subtract(target.position()).normalize().scale(4.0).add(man.position());
			man.getNavigation().moveTo(away.x, man.getY(), away.z, FIGHT_SPEED);
		} else {
			man.getNavigation().stop();
		}
		long now = level.getGameTime();
		if (seen && distance <= FutureTrooper.BLAST_RANGE && now >= NEXT_BLAST.getOrDefault(man.getUUID(), 0L)) {
			blast(level, man, target);
			// as the old body's ranged goal: slower the farther off
			float far = (float)Mth.clamp(distance / FutureTrooper.BLAST_RANGE, 0.1, 1.0);
			NEXT_BLAST.put(man.getUUID(), now + Mth.floor(Mth.lerp(far, FutureTrooper.BLAST_MIN, FutureTrooper.BLAST_MAX)));
		}
	}

	/** {@code target} is still worth fighting: alive, here, near enough, and not a player out of the fight. */
	private static boolean fair(Mob man, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive() || target.level() != man.level() || man.distanceTo(target) > FutureTrooper.FOLLOW || is(target)) {
			return false;
		}
		return !(target instanceof Player p) || !p.isCreative() && !p.isSpectator();
	}

	/** The nearest it can see of what it fights: players, and the androids, mechs, Omens and dead ({@link FutureTrooper#hostileTo}). */
	private static @Nullable LivingEntity nearest(ServerLevel level, Mob man) {
		LivingEntity best = null;
		double bestD = FutureTrooper.FOLLOW * FutureTrooper.FOLLOW;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, man.getBoundingBox().inflate(FutureTrooper.FOLLOW),
			e -> e != man && (e instanceof Player || FutureTrooper.hostileTo(e)) && fair(man, e))) {
			double d = man.distanceToSqr(e);
			if (d < bestD && man.hasLineOfSight(e)) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** The palm blast, the Rig's own: an instant beam from the right palm (both bodies). */
	static void blast(ServerLevel level, Mob shooter, LivingEntity target) {
		Vec3 from = shooter.getEyePosition().add(shooter.getLookAngle().scale(0.6)).add(0.0, -0.35, 0.0);
		Vec3 end = target.getBoundingBox().getCenter();
		double length = from.distanceTo(end);
		Vec3 dir = end.subtract(from).normalize();
		for (double d = 0.0; d < length; d += 0.5) {
			Vec3 p = from.add(dir.scale(d));
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
		level.sendParticles(ParticleTypes.END_ROD, end.x, end.y, end.z, 8, 0.15, 0.15, 0.15, 0.08);
		level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 0.8F, 1.9F);
		shooter.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		DamageSource source = level.damageSources().mobAttack(shooter);
		if (target.hurtServer(level, source, FutureTrooper.BLAST_DAMAGE)) {
			target.knockback(FutureTrooper.BLAST_KNOCKBACK, -dir.x, -dir.z, source, FutureTrooper.BLAST_DAMAGE);
			target.syncVelocity = true;
		}
	}

	/** {@code hurt}, a trooper, was hurt by {@code by}: every trooper near turns on it (a trooper's stray blast turns no one). */
	private static void alert(ServerLevel level, LivingEntity hurt, LivingEntity by) {
		if (is(by) || !by.isAlive() || by instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, hurt.getBoundingBox().inflate(ALERT_RANGE, ALERT_HEIGHT, ALERT_RANGE),
			m -> m.isAlive() && is(m))) {
			m.setTarget(by);
		}
	}

	/** A beaten trooper: some Rig Salvage, its xp for a player, sparks. */
	private static void fallen(ServerLevel level, LivingEntity man, DamageSource source) {
		RandomSource random = man.getRandom();
		if (random.nextFloat() < FutureTrooper.SALVAGE_CHANCE) {
			man.spawnAtLocation(level, new ItemStack(Rig.SALVAGE, 1 + random.nextInt(FutureTrooper.SALVAGE_MAX)));
		}
		if (source.getEntity() instanceof Player) {
			ExperienceOrb.award(level, man.position(), XP);
		}
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, man.getX(), man.getY() + 1.0, man.getZ(), 16, 0.3, 0.6, 0.3, 0.2);
		NEXT_BLAST.remove(man.getUUID());
		if (man instanceof Mob m) {
			MEN.remove(m);
		}
	}
}
