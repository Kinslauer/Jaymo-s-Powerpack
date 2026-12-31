package com.jaymospowers.power.chrono.future;

import com.jaymospowers.compat.ButterfingersCompat;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.gravity.GravityWalk;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The future's androids as people (Andy, 2026-12-02: the androids "are still not MCA"; asked whether they should be, "yes"):
 * with MCA and Jaymo's Kingdoms each one is an MCA villager (mostly Earthling androids, some Bio-built), with a name and face of MCA's own
 * (Kingdoms' {@code ZFighterFolk.android}); without them, the old body ({@link FutureAndroid}). Either body:
 * <ul>
 * <li>wears the Mad Tinkerer's gunmetal Rig plate, bolted on (no helm), and most carry a modern gun ({@link FutureGuns});</li>
 * <li>is at war with everyone: the living, the dead, the Omens, the Frostborn troopers, the survivors and their
 * Butterfingers machines;</li>
 * <li>falls with scrap inside (nuggets, redstone, now and then a copper ingot) and sparks.</li>
 * </ul>
 * Kingdoms stops the villager's own brain and this drives it ({@link #step}), as {@link FutureTroopers} drives the troopers.
 * A right-click gets a flat machine bark, never MCA's menu.
 */
public final class FutureAndroids {
	/** On an MCA android (Kingdoms' {@code ZFighterFolk.ANDROID_TAG}). */
	public static final String TAG = "jaymospowers_future_android";

	/** How often one looks for a target and steps (ticks); its pace walking and fighting, as the old body's goals. */
	static final int STEP_EVERY = 5;
	static final double WANDER_SPEED = 0.8, FIGHT_SPEED = 1.2;
	/** Its reach and the wait between blows when it fights hand to hand (ticks). */
	static final double REACH = 2.6;
	static final int BLOW_GAP = 20;
	/** Without a target: one step in so many it wanders, this far. */
	static final int WANDER_CHANCE = 24;
	static final double WANDER_RANGE = 10.0;
	/** Whoever hurts one draws the androids this near (blocks across, and up and down). */
	static final double ALERT_RANGE = FutureAndroid.FOLLOW, ALERT_HEIGHT = 10.0;
	/** One with no player this near leaves the world (checked every {@link #SWEEP_EVERY} ticks), as the old body did. */
	static final double GONE_FAR = 128.0;
	static final int SWEEP_EVERY = 200;
	/** The xp a beaten one leaves for a player, as the old body's. */
	static final int XP = 10;
	/** Women among them. */
	static final float WOMEN = 0.5F;
	/** Barks a right-click gets (lang {@code talk.jaymospowers.android.bark.<n>}). */
	static final int BARKS = 5;

	private static @Nullable Method spawn;

	static {
		if (FabricLoader.getInstance().isModLoaded("mca") && FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				spawn = Class.forName("com.jaymoskingdoms.ZFighterFolk").getMethod("android", ServerLevel.class, Vec3.class, float.class, boolean.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				// an older Kingdoms that doesn't know them: the old body
				spawn = null;
			}
		}
	}

	/** The MCA androids in the world. */
	private static final Set<Mob> MEN = Collections.newSetFromMap(new WeakHashMap<>());
	/** When each may strike next (game time). */
	private static final Map<UUID, Long> NEXT_BLOW = new HashMap<>();

	private FutureAndroids() {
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
				NEXT_BLOW.remove(m.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FutureAndroids::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (victim.level() instanceof ServerLevel level && mca(victim) && source.getEntity() instanceof LivingEntity by) {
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
			// nothing to say to a machine on a patrol: a bark, and MCA's menu stays shut
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				Component bark = Component.translatable("talk.jaymospowers.android.bark." + (1 + server.getRandom().nextInt(BARKS)));
				// (a bubble over them with Kingdoms, never chat)
				com.jaymospowers.core.InWorld.say(entity, bark, 0xFFFFFF, 8.0, Component.translatable("talk.jaymospowers.zfighter.says", entity.getDisplayName(), bark));
			}
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEN.clear();
			NEXT_BLOW.clear();
		});
	}

	// ---------------------------------------------------------------- who

	/** {@code e} is one of the future's androids, of either body. */
	public static boolean is(@Nullable Entity e) {
		return e instanceof FutureAndroid || mca(e);
	}

	/** {@code e} is an android as an MCA villager. */
	static boolean mca(@Nullable Entity e) {
		return e instanceof Mob && !(e instanceof FutureAndroid) && e.entityTags().contains(TAG);
	}

	// ---------------------------------------------------------------- making one

	/**
	 * An android at {@code at} facing {@code yaw}, outfitted, in the world: one of MCA's people if there is MCA and Kingdoms,
	 * else the old body. Kept for good if {@code kept} (a guard or a strike team's). Null if neither could be made.
	 */
	public static @Nullable Mob make(ServerLevel level, Vec3 at, float yaw, boolean kept) {
		if (spawn != null) {
			try {
				if (spawn.invoke(null, level, at, yaw, level.getRandom().nextFloat() < WOMEN) instanceof Mob man) {
					outfit(man, man.getRandom());
					ready(man);
					if (kept) {
						man.setPersistenceRequired();
					}
					MEN.add(man);
					return man;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// fall through to the old body
			}
		}
		FutureAndroid android = FutureMachines.ANDROID.create(level, EntitySpawnReason.EVENT);
		if (android == null) {
			return null;
		}
		android.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		android.outfit(level);
		if (kept) {
			android.setPersistenceRequired();
		}
		return level.addFreshEntity(android) ? android : null;
	}

	/** The Mad Tinkerer's gunmetal Rig bolted onto {@code mob}, every piece (with the helm if {@code helm}); no gun. */
	public static void rigUp(Mob mob, boolean helm) {
		for (Rig.Piece piece : Rig.Piece.values()) {
			if (piece == Rig.Piece.HELM && !helm || piece.item() == null) {
				continue;
			}
			ItemStack worn = new ItemStack(piece.item());
			Rig.stamp(worn, RigFrame.TINKER);
			CustomData.update(DataComponents.CUSTOM_DATA, worn, tag -> tag.putBoolean(FutureTroopers.BOLTED, true));
			mob.setItemSlot(piece.slot, worn);
			mob.setDropChance(piece.slot, 0.0F);
		}
	}

	/**
	 * The Mad Tinkerer's gunmetal Rig plate (Andy: "the androids in the future and near the tinkerer use the gunmetal"), no
	 * helm so the face shows. Bolted on: it never drops on death, only with the limb under it ({@code Rig#boltedOn}). Most
	 * get a gun.
	 */
	static void outfit(Mob mob, RandomSource random) {
		rigUp(mob, false);
		if (random.nextFloat() < FutureAndroid.ARMED) {
			FutureGuns.arm(mob, random);
		}
	}

	/** The old body's toughness, reach and footing; kept as it was if already so. */
	private static void ready(Mob man) {
		AttributeInstance health = man.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && health.getBaseValue() != FutureAndroid.HEALTH) {
			health.setBaseValue(FutureAndroid.HEALTH);
			man.setHealth(man.getMaxHealth());
		}
		AttributeInstance follow = man.getAttribute(Attributes.FOLLOW_RANGE);
		if (follow != null) {
			follow.setBaseValue(FutureAndroid.FOLLOW);
		}
		AttributeInstance armor = man.getAttribute(Attributes.ARMOR);
		if (armor != null) {
			armor.setBaseValue(FutureAndroid.ARMOR);
		}
		AttributeInstance knock = man.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
		if (knock != null) {
			knock.setBaseValue(0.3);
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
			// no blood to turn: the bite of the dead never takes (MCA's infection would)
			FutureFolk.clean(man);
			if ((now + man.getId()) % 12 == 0 && man.getHealth() < man.getMaxHealth() * 0.4F) {
				// damaged: it sparks, as the old body does
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, man.getX(), man.getY() + 1.2, man.getZ(), 4, 0.25, 0.4, 0.25, 0.05);
			}
			// (a gunner's shots are fired with every other gunner near a player's, FutureFerals#shoot)
			if ((now + man.getId()) % STEP_EVERY == 0) {
				step(level, man);
			}
			if (man.horizontalCollision || man.hasAttached(GravityWalk.SURFACE)) {
				climb(level, man);
			}
			if ((now + man.getId()) % SWEEP_EVERY == 0 && FutureFolk.stray(level, man, GONE_FAR)) {
				NEXT_BLOW.remove(man.getUUID());
				MEN.remove(man);
				man.discard();
			}
		}
	}

	/** A blocked Dreadplate can pursue over a wall or along the underside of a roof. */
	private static void climb(ServerLevel level, Mob man) {
		Integer held = man.getAttached(GravityWalk.SURFACE);
		LivingEntity target = man.getTarget();
		if (target == null || !target.isAlive() || man.isNoAi() || man.isPassenger() || man.isInWater() || man.isInLava()
			|| !KingdomsCompat.dreadplate(man) || man.distanceToSqr(target) <= REACH * REACH) {
			if (held != null) {
				man.removeAttached(GravityWalk.SURFACE);
			}
			return;
		}
		Vec3 toward = target.position().subtract(man.position()).horizontal();
		Direction face;
		if (held == null) {
			if (Math.abs(toward.x) > Math.abs(toward.z)) {
				face = toward.x > 0 ? Direction.EAST : Direction.WEST;
			} else {
				face = toward.z > 0 ? Direction.SOUTH : Direction.NORTH;
			}
		} else {
			face = Direction.from3DDataValue(held);
		}
		if (!GravityWalk.surfaceAt(level, man, face, 0.15)) {
			if (held != null) {
				man.removeAttached(GravityWalk.SURFACE);
				if (face != Direction.UP) {
					man.setDeltaMovement(toward.normalize().scale(GravityWalk.MANTLE_IN).add(0, GravityWalk.MANTLE_UP, 0));
				}
			}
			return;
		}
		if (face != Direction.UP && GravityWalk.surfaceAt(level, man, Direction.UP, 0.12)) {
			face = Direction.UP;
		}
		if (face == Direction.UP && toward.lengthSqr() < 1.0) {
			man.removeAttached(GravityWalk.SURFACE);
			return;
		}
		if (held == null || held != face.get3DDataValue()) {
			man.setAttached(GravityWalk.SURFACE, face.get3DDataValue());
		}
		man.getNavigation().stop();
		man.resetFallDistance();
		if (face == Direction.UP) {
			man.setDeltaMovement(toward.normalize().scale(GravityWalk.SPEED).add(0, GravityWalk.STICK, 0));
		} else {
			man.setDeltaMovement(face.getStepX() * GravityWalk.STICK, GravityWalk.SPEED, face.getStepZ() * GravityWalk.STICK);
		}
	}

	/** A step: keep or find a target and go for it (a gunner keeps its distance itself), strike; with none, wander. */
	private static void step(ServerLevel level, Mob man) {
		if (man.isNoAi()) {
			// (asleep in one of the Tinkerer's tubes, TinkererLabs: nothing until it's let out)
			return;
		}
		LivingEntity target = man.getTarget();
		if (!fair(man, target)) {
			target = nearest(level, man);
			man.setTarget(target);
		}
		if (target == null) {
			FutureFolk.wander(level, man, WANDER_CHANCE, WANDER_RANGE, WANDER_SPEED);
			return;
		}
		if (FutureGuns.held(man) != null && !FutureGuns.dry(man)) {
			// FutureGuns keeps a gunner at its range and fires
			// (and turns it to its foe only once it has noticed them, FutureSenses)
			return;
		}
		man.getLookControl().setLookAt(target, 30.0F, 30.0F);
		man.getNavigation().moveTo(target, FIGHT_SPEED);
		long now = level.getGameTime();
		if (man.distanceTo(target) <= REACH && now >= NEXT_BLOW.getOrDefault(man.getUUID(), 0L)) {
			man.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			man.doHurtTarget(level, target);
			NEXT_BLOW.put(man.getUUID(), now + BLOW_GAP);
		}
	}

	/** {@code target} is still worth fighting: alive, here, near enough, not one of them, and not a player out of the fight. */
	private static boolean fair(Mob man, @Nullable LivingEntity target) {
		return FutureFolk.fair(man, target, FutureAndroid.FOLLOW, FutureAndroids::is);
	}

	/** Whom an android fights, of either body: the living and the dead, the Omens, troopers, survivors and their machines. */
	public static boolean hostileTo(LivingEntity e) {
		return e.isAlive() && !is(e) && (e instanceof Player || e instanceof Zombie || e instanceof FutureOmen || FutureTroopers.is(e)
			|| FutureSurvivors.tagged(e) || ButterfingersCompat.combatMachine(e) || e instanceof MawWalker);
	}

	/** The nearest it can see of what it fights. */
	private static @Nullable LivingEntity nearest(ServerLevel level, Mob man) {
		return FutureFolk.nearest(level, man, FutureAndroid.FOLLOW, FutureAndroids::hostileTo, FutureAndroids::is);
	}

	/** {@code hurt}, an android, was hurt by {@code by}: every android near turns on it (one's stray shot turns no one). */
	private static void alert(ServerLevel level, LivingEntity hurt, LivingEntity by) {
		FutureFolk.alert(level, hurt, by, ALERT_RANGE, ALERT_HEIGHT, FutureAndroids::is);
	}

	/** A beaten android: the scrap inside falls out, as the old body's (nuggets, redstone, now and then copper), sparks, xp. */
	private static void fallen(ServerLevel level, LivingEntity man, DamageSource source) {
		RandomSource random = man.getRandom();
		man.spawnAtLocation(level, new ItemStack(Items.IRON_NUGGET, 1 + random.nextInt(5)));
		if (random.nextFloat() < 0.5F) {
			man.spawnAtLocation(level, new ItemStack(Items.REDSTONE, 1 + random.nextInt(3)));
		}
		if (random.nextFloat() < 0.15F) {
			man.spawnAtLocation(level, new ItemStack(Items.COPPER_INGOT));
		}
		if (source.getEntity() instanceof Player) {
			ExperienceOrb.award(level, man.position(), XP);
		}
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, man.getX(), man.getY() + 1.0, man.getZ(), 20, 0.3, 0.6, 0.3, 0.2);
		level.playSound(null, man.getX(), man.getY(), man.getZ(), SoundEvents.IRON_GOLEM_DEATH, SoundSource.HOSTILE, 1.0F, 1.6F);
		NEXT_BLOW.remove(man.getUUID());
		if (man instanceof Mob m) {
			MEN.remove(m);
		}
	}
}
