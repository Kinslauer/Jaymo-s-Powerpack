package com.jaymospowers.power.nanite.mob;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.ChillRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.gadget.NaniteGoo;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import com.jaymospowers.power.nanite.unbound.Unbound;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What nanite mobs do that their plain kind doesn't (see NaniteMobs). Animals run faster (NaniteMobs.set); skeletons
 * shoot Nanite Arrows, about every other arrow (mixin.NaniteSkeletonMixin); and here:
 * - a nanite zombie that's badly hurt (or that the sun has set on fire) sinks into the ground over three seconds,
 *   heals down there, and climbs back out near whoever it was after, somewhere it could have walked to (or, hiding
 *   from the sun, at nightfall); you can hit it while it sinks and while it climbs out;
 * - a nanite creeper's blast throws up a shower of nanite goo that drifts down and eats what it lands on;
 * - a nanite spider shoots a strand of cubes at whoever it's after and reels them in (hit the spider, or hold a
 *   shield up to it, and the strand breaks);
 * - a nanite slime swallows things lying on the ground, and you can see them in it (it gives them back when it dies);
 * - a nanite drowned's trident leaves nanites in what it hits (mixin.NaniteTridentMixin), and it swims faster;
 * - nanite villagers and wandering traders sell nanite things (mixin.NaniteTradesMixin).
 * And any nanite mob with hands (zombies, skeletons, illagers, piglins) throws snowballs at a nanite body, to chill it.
 */
public final class NaniteMobTricks {
	private NaniteMobTricks() {
	}

	// ---------------------------------------------------------------- zombies: into the ground and back out

	/** How long a zombie takes to sink out of sight, the least it stays down, and how long it takes to climb out (ticks). */
	public static final int SINK_TICKS = 60;
	public static final int BURIED_TICKS = 100;
	public static final int RISE_TICKS = 50;
	/** It digs in when it's down to this much of its health (and not again for this long after it's out: ticks). */
	public static final float SINK_HEALTH = 0.4F;
	public static final int COOLDOWN = 600;
	/** It heals this much this often while it's down (half a heart a second... and a bit). */
	public static final float HEAL = 1.0F;
	public static final int HEAL_EVERY = 8;
	/** How far from whoever it was after it comes back up (blocks). */
	public static final double RISE_NEAR = 2.5;
	public static final double RISE_FAR = 4.5;
	/** While it's down, its nanites stir the ground there this often (ticks), so you can tell it's still about. */
	public static final int DOWN_HINT_EVERY = 20;

	/** A zombie that's down (or on its way down or up) when the world is saved: it comes back up when it's loaded. */
	public static final AttachmentType<Boolean> BURIED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "buried"),
		builder -> builder.persistent(com.mojang.serialization.Codec.BOOL)
	);

	private static final int SINKING = 0;
	private static final int DOWN = 1;
	private static final int RISING = 2;

	/** A zombie digging in or out: which step, how far into it, the top of the ground where it is, and who it's after. */
	private static final class Dig {
		int phase = SINKING;
		int ticks;
		double ground;
		float yaw;
		boolean hiding;
		@Nullable UUID target;
		BlockState block;

		Dig(final double ground, final float yaw, final BlockState block) {
			this.ground = ground;
			this.yaw = yaw;
			this.block = block;
		}
	}

	private static final Map<Zombie, Dig> DIGS = new HashMap<>();
	/** When each zombie may dig in again (game time), by its id. */
	private static final Map<UUID, Long> RESTED = new HashMap<>();

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Zombie zombie : DIGS.keySet()) {
				comeUp(zombie);
			}
			DIGS.clear();
			RESTED.clear();
			STRANDS.clear();
			GIVE_BACK.clear();
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			// (a spider that's hit lets go of its strand)
			if (entity instanceof net.minecraft.world.entity.Mob mob) {
				final Strand strand = STRANDS.get(mob);
				if (strand != null) {
					strand.hit = true;
				}
			}
			// (a zombie stuck in the ground doesn't choke on it while it digs)
			return !(entity instanceof Zombie zombie && DIGS.containsKey(zombie) && source.is(DamageTypes.IN_WALL));
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> slimeDied(entity));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Zombie zombie && Boolean.TRUE.equals(zombie.getAttached(BURIED)) && !DIGS.containsKey(zombie)) {
				comeUp(zombie);
			}
		});
		// a nanite slime that leaves the world without dying (Peaceful sweeps monsters away, say) still gives back what it swallowed
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.DISCARDED && entity instanceof LivingEntity living) {
				giveBackLater(level, living);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!GIVE_BACK.isEmpty()) {
				final java.util.List<Runnable> now = new java.util.ArrayList<>(GIVE_BACK);
				GIVE_BACK.clear();
				now.forEach(Runnable::run);
			}
		});
	}

	/** Every tick, for every zombie (a nanite one may dig). */
	public static void zombieTick(final ServerLevel level, final Zombie zombie) {
		final Dig dig = DIGS.get(zombie);
		if (dig == null) {
			if (NaniteMobs.is(zombie) && wantsDown(level, zombie)) {
				startSinking(level, zombie);
			}
			return;
		}
		if (zombie.isRemoved() || !zombie.isAlive()) {
			DIGS.remove(zombie);
			return;
		}
		dig.ticks++;
		final double height = zombie.getBbHeight() + 0.3;
		switch (dig.phase) {
			case SINKING -> {
				// down it goes, twitching, arms up, the ground churning round it
				final double k = Math.min(1.0, dig.ticks / (double) SINK_TICKS);
				final double y = dig.ground - height * (k * k * (3.0 - 2.0 * k));
				zombie.setPos(zombie.getX(), y, zombie.getZ());
				twitch(zombie, dig);
				churn(level, zombie, dig, 1.0);
				if (dig.ticks >= SINK_TICKS) {
					dig.phase = DOWN;
					dig.ticks = 0;
					zombie.setInvisible(true);
					zombie.setPermanentlyInvulnerable(true);
					zombie.setSilent(true);
				}
			}
			case DOWN -> {
				// healing, out of sight; then up again near whoever it was after (or, hiding from the sun, once it's dark)
				if (dig.ticks % HEAL_EVERY == 0 && zombie.getHealth() < zombie.getMaxHealth()) {
					zombie.heal(HEAL);
				}
				if (dig.ticks % DOWN_HINT_EVERY == 0) {
					// (its nanites stirring where it went down: it's still there, healing)
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, dig.block), zombie.getX(), dig.ground + 0.05, zombie.getZ(), 3, 0.3, 0.02, 0.3, 0.02);
					SeedServer.effect(level, BlockPos.containing(zombie.getX(), dig.ground, zombie.getZ()), SeedPayloads.Effect.NANITE_DIG, zombie.getId());
				}
				final boolean healed = zombie.getHealth() >= zombie.getMaxHealth();
				if (dig.ticks >= BURIED_TICKS && healed && !(dig.hiding && level.isBrightOutside()) && !startRising(level, zombie, dig)) {
					dig.ticks = BURIED_TICKS - 20; // (no room to come up anywhere yet: it tries again in a second)
				}
			}
			default -> {
				// clawing back out: in jerks, arms first, the ground breaking up round it
				final double k = Math.min(1.0, dig.ticks / (double) RISE_TICKS);
				final double jerky = k + 0.04 * Math.sin(dig.ticks * 1.3);
				final double y = dig.ground - height * (1.0 - Math.min(1.0, Math.max(0.0, jerky)));
				zombie.setPos(zombie.getX(), y, zombie.getZ());
				twitch(zombie, dig);
				churn(level, zombie, dig, 1.3);
				if (dig.ticks >= RISE_TICKS) {
					zombie.setPos(zombie.getX(), dig.ground, zombie.getZ());
					DIGS.remove(zombie);
					RESTED.put(zombie.getUUID(), level.getGameTime() + COOLDOWN);
					comeUp(zombie);
				}
			}
		}
	}

	/** Does this (nanite) zombie dig in now: badly hurt and after someone, or set on fire by the sun? On ground it can dig. */
	private static boolean wantsDown(final ServerLevel level, final Zombie zombie) {
		if (!zombie.onGround() || zombie.isInWater() || zombie.isInLava() || zombie.isPassenger() || zombie.isVehicle() || zombie.isNoAi()) {
			return false;
		}
		final Long rested = RESTED.get(zombie.getUUID());
		if (rested != null && level.getGameTime() < rested) {
			return false;
		}
		final boolean hurt = zombie.getHealth() <= zombie.getMaxHealth() * SINK_HEALTH && zombie.getTarget() != null;
		final boolean sunburnt = zombie.isOnFire() && level.isBrightOutside() && level.canSeeSky(zombie.blockPosition().above());
		if (!hurt && !sunburnt) {
			return false;
		}
		// solid ground for its whole height below it
		final BlockPos under = zombie.blockPosition().below();
		for (int i = 0; i < 3; i++) {
			final BlockState state = level.getBlockState(under.below(i));
			if (!state.isCollisionShapeFullBlock(level, under.below(i)) || state.getDestroySpeed(level, under.below(i)) < 0.0F) {
				return false;
			}
		}
		return true;
	}

	private static void startSinking(final ServerLevel level, final Zombie zombie) {
		final BlockPos under = zombie.blockPosition().below();
		final Dig dig = new Dig(zombie.getY(), zombie.getYRot(), level.getBlockState(under));
		dig.hiding = zombie.isOnFire() && level.isBrightOutside();
		final LivingEntity target = zombie.getTarget();
		dig.target = target instanceof Player ? target.getUUID() : null;
		DIGS.put(zombie, dig);
		zombie.setAttached(BURIED, true);
		zombie.setNoAi(true);
		zombie.noPhysics = true;
		zombie.setNoGravity(true);
		zombie.setDeltaMovement(Vec3.ZERO);
		zombie.setAggressive(true);
		zombie.clearFire();
		level.playSound(null, zombie.getX(), zombie.getY(), zombie.getZ(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.0F, 0.7F);
	}

	/**
	 * Up it comes: near whoever it was after, but only somewhere it could have walked to from where it went down (never
	 * inside a closed room, or past a wall it couldn't get round); otherwise where it went down. False if there's no room
	 * to come up anywhere yet (someone covered the spot).
	 */
	private static boolean startRising(final ServerLevel level, final Zombie zombie, final Dig dig) {
		final BlockPos down = roomNear(level, BlockPos.containing(zombie.getX(), dig.ground, zombie.getZ()));
		if (down == null) {
			return false;
		}
		final Player target = dig.target != null && level.getEntity(dig.target) instanceof Player player && player.isAlive() && !player.isSpectator()
			&& player.distanceTo(zombie) < 32.0 ? player : null;
		BlockPos up = down;
		if (target != null) {
			// somewhere near them with ground to climb out of, that it could have walked to
			for (int attempt = 0; attempt < 12; attempt++) {
				final double angle = zombie.getRandom().nextDouble() * Math.PI * 2.0;
				final double far = RISE_NEAR + zombie.getRandom().nextDouble() * (RISE_FAR - RISE_NEAR);
				final BlockPos spot = BlockPos.containing(target.getX() + Math.cos(angle) * far, target.getY(), target.getZ() + Math.sin(angle) * far);
				final BlockPos top = surface(level, spot);
				if (top != null && walkable(zombie, down, top)) {
					up = top;
					break;
				}
			}
		}
		dig.ground = up.getY();
		dig.block = level.getBlockState(up.below());
		zombie.setPos(up.getX() + 0.5, dig.ground - zombie.getBbHeight() - 0.3, up.getZ() + 0.5);
		if (target != null) {
			zombie.setYRot((float) Math.toDegrees(Math.atan2(target.getX() - zombie.getX(), zombie.getZ() - target.getZ())) + 180.0F);
			zombie.setYHeadRot(zombie.getYRot());
		}
		dig.yaw = zombie.getYRot();
		dig.phase = RISING;
		dig.ticks = 0;
		zombie.setInvisible(false);
		zombie.setPermanentlyInvulnerable(false);
		zombie.setSilent(false);
		level.playSound(null, zombie.getX(), dig.ground, zombie.getZ(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1.0F, 0.6F);
		return true;
	}

	/**
	 * Where it went down, if there's still room to come up there; or else the nearest ground with room at the same
	 * height, a few blocks round (then a block up or down); or else up on whatever was put over it; or null.
	 */
	private static @Nullable BlockPos roomNear(final ServerLevel level, final BlockPos down) {
		for (int dy : new int[] {0, 1, -1}) {
			for (int ring = 0; ring <= 3; ring++) {
				for (int dx = -ring; dx <= ring; dx++) {
					for (int dz = -ring; dz <= ring; dz++) {
						final BlockPos at = down.offset(dx, dy, dz);
						if (Math.max(Math.abs(dx), Math.abs(dz)) == ring && standable(level, at)) {
							return at;
						}
					}
				}
			}
		}
		return surface(level, down);
	}

	/** Room for a zombie to stand here: two blocks of air on solid ground (that isn't bedrock or the like). */
	private static boolean standable(final ServerLevel level, final BlockPos at) {
		return level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
			&& level.getBlockState(at.below()).isCollisionShapeFullBlock(level, at.below()) && level.getBlockState(at.below()).getDestroySpeed(level, at.below()) >= 0.0F
			&& level.getBlockState(at.below(2)).isCollisionShapeFullBlock(level, at.below(2));
	}

	/** Could this zombie walk from one spot to the other (its own way of finding a path, from where it went down)? */
	private static boolean walkable(final Zombie zombie, final BlockPos from, final BlockPos to) {
		final double x = zombie.getX();
		final double y = zombie.getY();
		final double z = zombie.getZ();
		final boolean grounded = zombie.onGround();
		final net.minecraft.world.entity.ai.navigation.PathNavigation navigation = zombie.getNavigation();
		navigation.stop();
		zombie.setPos(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
		zombie.setOnGround(true); // (a zombie only finds its way from the ground)
		try {
			final net.minecraft.world.level.pathfinder.Path path = navigation.createPath(to, 1);
			return path != null && path.canReach();
		} finally {
			zombie.setPos(x, y, z);
			zombie.setOnGround(grounded);
			navigation.stop();
		}
	}

	/** (Tests: could a zombie that went down here come up there?) */
	public static boolean couldComeUp(final Zombie zombie, final BlockPos from, final BlockPos to) {
		return walkable(zombie, from, to);
	}

	/** The top of solid ground with room for a zombie on it, near this spot (a few blocks up or down), or null. */
	private static @Nullable BlockPos surface(final ServerLevel level, final BlockPos near) {
		for (int dy = 3; dy >= -4; dy--) {
			final BlockPos at = near.above(dy);
			if (standable(level, at)) {
				return at;
			}
		}
		return null;
	}

	/** Out of the ground: everything back as it was. */
	private static void comeUp(final Zombie zombie) {
		if (zombie.level() instanceof ServerLevel level && Boolean.TRUE.equals(zombie.getAttached(BURIED)) && !DIGS.containsKey(zombie)) {
			// (loaded while it was down: straight up onto the ground above it)
			final BlockPos top = surface(level, zombie.blockPosition().above(2));
			if (top != null && zombie.getY() < top.getY()) {
				zombie.setPos(zombie.getX(), top.getY(), zombie.getZ());
			}
		}
		zombie.removeAttached(BURIED);
		zombie.setNoAi(false);
		zombie.noPhysics = false;
		zombie.setNoGravity(false);
		zombie.setInvisible(false);
		zombie.setPermanentlyInvulnerable(false);
		zombie.setSilent(false);
	}

	/** A zombie digging shakes and twists as it goes. */
	private static void twitch(final Zombie zombie, final Dig dig) {
		final float shake = (float) (Math.sin(dig.ticks * 0.9) * 9.0 + Math.sin(dig.ticks * 2.3) * 4.0);
		zombie.setYRot(dig.yaw + shake);
		zombie.setYBodyRot(dig.yaw + shake * 0.6F);
		zombie.setYHeadRot(dig.yaw - shake * 0.8F);
		zombie.setXRot(Math.clamp(-20.0F + shake, -45.0F, 20.0F));
	}

	/** The ground breaking up round a digging zombie: bits of it, a grind now and then, and its nanites swarming there. */
	private static void churn(final ServerLevel level, final Zombie zombie, final Dig dig, final double strength) {
		if (dig.ticks % 2 == 0) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, dig.block), zombie.getX(), dig.ground + 0.05, zombie.getZ(),
				(int) Math.round(5 * strength), 0.35, 0.05, 0.35, 0.08);
		}
		final net.minecraft.sounds.SoundEvent grind = dig.ticks % 7 == 0 ? com.jaymospowers.power.nanite.Versions.hitSound(level, dig.block) : null;
		if (grind != null) {
			level.playSound(null, zombie.getX(), dig.ground, zombie.getZ(), grind, SoundSource.HOSTILE, 0.9F, 0.8F);
		}
		if (dig.ticks % 5 == 0) {
			SeedServer.effect(level, BlockPos.containing(zombie.getX(), dig.ground, zombie.getZ()), SeedPayloads.Effect.NANITE_DIG, zombie.getId());
		}
	}

	/** Is this zombie digging in or out right now (tests)? 0: no, 1: sinking, 2: down, 3: climbing out. */
	public static int digging(final Zombie zombie) {
		final Dig dig = DIGS.get(zombie);
		return dig == null ? 0 : dig.phase + 1;
	}

	// ---------------------------------------------------------------- every tick, for every mob

	/** Every tick, for every mob in the world (a nanite spider or slime may do its trick). */
	public static void mobTick(final ServerLevel level, final net.minecraft.world.entity.Mob mob) {
		if (com.jaymospowers.power.nanite.wild.NaniteCold.tick(level, mob)) {
			return; // (nanites frozen stiff do nothing)
		}
		if (NaniteMobs.is(mob)) {
			NaniteAbilities.tick(level, mob);
			com.jaymospowers.power.nanite.wild.WildNanites.mobTick(level, mob);
		}
		final net.minecraft.world.entity.EntityType<?> type = mob.getType();
		if (type == net.minecraft.world.entity.EntityTypes.SPIDER || type == net.minecraft.world.entity.EntityTypes.CAVE_SPIDER) {
			spiderTick(level, mob);
		} else if (type == net.minecraft.world.entity.EntityTypes.SLIME && NaniteMobs.is(mob)) {
			slimeTick(level, mob);
		} else if (mob.getTarget() instanceof ServerPlayer player && (mob.tickCount + mob.getId()) % SNOW_LOOKS == 0 && hands(mob) && NaniteMobs.is(mob)) {
			throwSnow(level, mob, player);
		}
	}

	// ---------------------------------------------------------------- snowballs at nanite bodies

	/** How near and far a mob throws a snowball from (blocks), and how long before it can again (ticks, and up to this much more). */
	public static final double SNOW_NEAR = 2.0;
	public static final double SNOW_FAR = 14.0;
	public static final int SNOW_COOLDOWN = 160;
	public static final int SNOW_COOLDOWN_MORE = 120;
	/** How often it looks for the chance (ticks). Someone not reshaped gets one now and then: this one chance in, each look. */
	public static final int SNOW_LOOKS = 10;
	public static final int SNOW_IDLE_CHANCE = 5;
	/** How fast a thrown snowball goes (blocks a tick), and how fast it drops (blocks a tick, each tick). */
	private static final float SNOW_SPEED = 1.6F;
	private static final double SNOW_DROP = 0.03;
	/** When a nanite mob can throw its next snowball (game time): not worth saving. */
	private static final AttachmentType<Long> SNOW_READY = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "snow_ready"));

	/** The mobs with hands to throw with: zombies, skeletons, illagers and piglins (and the kinds of each). */
	private static boolean hands(final Mob mob) {
		return mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof AbstractIllager || mob instanceof AbstractPiglin;
	}

	/**
	 * Nanite mobs know the cold stops a nanite body (Andy's pick s3; see form.ChillRules): one after a nanite body throws a
	 * snowball at it, as soon as it can when they're reshaped (a swarm, a block, a disguise...), now and then otherwise.
	 */
	private static void throwSnow(final ServerLevel level, final Mob mob, final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || state.chilled() || player.isCreative() || player.isSpectator() || Unbound.on(player)) {
			return;
		}
		final long now = level.getGameTime();
		if (now < mob.getAttachedOrElse(SNOW_READY, Long.MIN_VALUE) || !ChillRules.reshaped(player) && mob.getRandom().nextInt(SNOW_IDLE_CHANCE) != 0) {
			return;
		}
		final double distance = mob.distanceTo(player);
		if (distance < SNOW_NEAR || distance > SNOW_FAR || !mob.hasLineOfSight(player)) {
			return;
		}
		final Snowball ball = new Snowball(level, mob, new ItemStack(Items.SNOWBALL));
		// at the middle of them, a little high for the way it drops on the way there
		final double dx = player.getX() - mob.getX();
		final double dz = player.getZ() - mob.getZ();
		final double flight = Math.sqrt(dx * dx + dz * dz) / SNOW_SPEED;
		final double dy = player.getY() + player.getBbHeight() * 0.5 - ball.getY() + 0.5 * SNOW_DROP * flight * flight;
		ball.shoot(dx, dy, dz, SNOW_SPEED, 3.0F);
		level.addFreshEntity(ball);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.HOSTILE, 0.6F,
			0.4F / (mob.getRandom().nextFloat() * 0.4F + 0.8F));
		mob.setAttached(SNOW_READY, now + SNOW_COOLDOWN + mob.getRandom().nextInt(SNOW_COOLDOWN_MORE));
	}

	// ---------------------------------------------------------------- spiders: a strand that reels you in

	/** How near and far a nanite spider shoots its strand from (blocks), and how long before it can again (ticks). */
	public static final double STRAND_NEAR = 4.0;
	public static final double STRAND_FAR = 14.0;
	public static final int STRAND_COOLDOWN = 140;
	/** The strand takes this long to reach you, then pulls for up to this long (ticks), this hard (blocks per tick). */
	public static final int STRAND_SHOOT = 6;
	public static final int STRAND_PULL = 22;
	public static final double STRAND_SPEED = 0.42;

	/** A strand out: at whom, how long it's been, and whether the spider's been hit since (then it lets go). */
	private static final class Strand {
		final Player target;
		int ticks;
		boolean hit;

		Strand(final Player target) {
			this.target = target;
		}
	}

	private static final Map<net.minecraft.world.entity.Mob, Strand> STRANDS = new HashMap<>();

	private static void spiderTick(final ServerLevel level, final net.minecraft.world.entity.Mob spider) {
		final Strand strand = STRANDS.get(spider);
		if (strand == null) {
			if (!NaniteMobs.is(spider) || !(spider.getTarget() instanceof Player player) || player.isCreative() || player.isSpectator()) {
				return;
			}
			final Long rested = RESTED.get(spider.getUUID());
			final boolean eager = EAGER.remove(spider.getUUID());
			if (!eager && (rested != null && level.getGameTime() < rested || spider.getRandom().nextInt(15) != 0)) {
				return;
			}
			final double distance = spider.distanceTo(player);
			if (distance < STRAND_NEAR || distance > STRAND_FAR || !spider.hasLineOfSight(player)) {
				return;
			}
			STRANDS.put(spider, new Strand(player));
			strand(level, spider, player, STRAND_SHOOT + STRAND_PULL);
			level.playSound(null, spider.getX(), spider.getY(), spider.getZ(), com.jaymospowers.power.nanite.NanoSounds.GRAPPLE_SHOOT, SoundSource.HOSTILE, 0.8F, 1.3F);
			return;
		}
		strand.ticks++;
		final Player player = strand.target;
		// (a raised shield breaks the strand when it gets to you, and any time while it pulls)
		final boolean shielded = player.isAlive() && strand.ticks >= STRAND_SHOOT && shields(player, spider);
		if (!spider.isAlive() || spider.isRemoved() || !player.isAlive() || player.isRemoved() || player.isSpectator() || player.isCreative()
			|| strand.hit || shielded
			|| strand.ticks > STRAND_SHOOT + STRAND_PULL || strand.ticks > STRAND_SHOOT && (spider.distanceTo(player) < 1.8 || !spider.hasLineOfSight(player))) {
			// let go (hit, or the strand broke on a shield: you're free)
			if (shielded) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.9F, 1.2F);
			}
			STRANDS.remove(spider);
			RESTED.put(spider.getUUID(), level.getGameTime() + STRAND_COOLDOWN);
			strand(level, spider, player, 0);
			if (strand.hit || shielded) {
				strandsBroken++;
			}
			return;
		}
		if (strand.ticks == STRAND_SHOOT) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), com.jaymospowers.power.nanite.NanoSounds.GRAPPLE_LATCH, SoundSource.HOSTILE, 0.8F, 1.2F);
		}
		if (strand.ticks > STRAND_SHOOT) {
			// reeling you in: toward the spider, a little up off the ground
			final Vec3 to = spider.position().add(0.0, 0.3, 0.0).subtract(player.position());
			final Vec3 pull = to.normalize().scale(STRAND_SPEED).add(0.0, 0.06, 0.0);
			player.setDeltaMovement(player.getDeltaMovement().scale(0.4).add(pull.scale(0.6)));
			player.syncVelocity = true; // (a player moves themselves: the game has to tell them)
			player.resetFallDistance();
		}
	}

	/** (Tests: how many strands broke early, the spider hit or a shield raised.) */
	public static int strandsBroken;

	/** Is this player holding a shield up toward the spider (the strand breaks on it)? */
	private static boolean shields(final Player player, final net.minecraft.world.entity.Mob spider) {
		if (!player.isBlocking()) {
			return false;
		}
		final Vec3 look = player.getViewVector(1.0F);
		final Vec3 to = spider.position().subtract(player.position());
		return look.x * to.x + look.z * to.z > 0.0;
	}

	/** Tells everyone near what the strand is doing (total 0: it's let go). */
	private static void strand(final ServerLevel level, final net.minecraft.world.entity.Mob spider, final Player player, final int total) {
		final com.jaymospowers.power.nanite.net.NanoPayloads.Strand message = new com.jaymospowers.power.nanite.net.NanoPayloads.Strand(spider.getId(), player.getId(), STRAND_SHOOT, total);
		for (net.minecraft.server.level.ServerPlayer watcher : net.fabricmc.fabric.api.networking.v1.PlayerLookup.around(level, spider.position(), 64.0)) {
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(watcher, com.jaymospowers.power.nanite.net.NanoPayloads.Strand.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(watcher, message);
			}
		}
	}

	/** Spiders to shoot their strand the first moment they can (filming). */
	private static final java.util.Set<java.util.UUID> EAGER = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** This spider shoots its strand as soon as it can (filming: no waiting on its chance or its rest). */
	public static void strandSoon(final net.minecraft.world.entity.Mob spider) {
		RESTED.remove(spider.getUUID());
		EAGER.add(spider.getUUID());
	}

	/** Is this spider's strand out (tests)? */
	public static boolean stranding(final net.minecraft.world.entity.Mob spider) {
		return STRANDS.containsKey(spider);
	}

	// ---------------------------------------------------------------- slimes: they swallow what's lying about

	/** Marks what a nanite slime gave back when it died: no nanite slime swallows it again. */
	private static final String SPAT_OUT = "com.jaymospowers.power.nanite.spat_out";
	/** The most a nanite slime holds (stacks). */
	public static final int SWALLOW_MOST = 12;
	/**
	 * What a nanite slime has swallowed: saved with it, given back when it dies (or leaves the world any other way but
	 * being put away with its chunk). Everyone's game knows, to draw the things inside it.
	 */
	public static final AttachmentType<java.util.List<net.minecraft.world.item.ItemStack>> SWALLOWED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "swallowed"),
		builder -> builder
			.persistent(net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.listOf())
			.syncWith(net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list(SWALLOW_MOST)),
				net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all())
	);
	/** Things to give back at the end of this tick (a slime that left the world, see init). */
	private static final java.util.List<Runnable> GIVE_BACK = new java.util.ArrayList<>();

	private static void slimeTick(final ServerLevel level, final net.minecraft.world.entity.Mob slime) {
		if ((slime.tickCount & 3) != 0) {
			return;
		}
		final java.util.List<net.minecraft.world.item.ItemStack> held = slime.getAttached(SWALLOWED);
		final int count = held != null ? held.size() : 0;
		if (count >= SWALLOW_MOST) {
			return;
		}
		for (net.minecraft.world.entity.item.ItemEntity item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
			slime.getBoundingBox().inflate(0.1), e -> e.isAlive() && !e.getItem().isEmpty() && !e.hasPickUpDelay() && !e.entityTags().contains(SPAT_OUT))) {
			final java.util.List<net.minecraft.world.item.ItemStack> now = new java.util.ArrayList<>(held != null ? held : java.util.List.of());
			now.add(item.getItem().copy());
			slime.setAttached(SWALLOWED, now);
			slime.setPersistenceRequired(); // (it won't wander off the world with your things in it)
			item.discard();
			level.playSound(null, slime.getX(), slime.getY(), slime.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 0.8F, 0.6F);
			return; // (one a go)
		}
	}

	/** A nanite slime died: out comes everything it swallowed. */
	private static void slimeDied(final LivingEntity entity) {
		final java.util.List<net.minecraft.world.item.ItemStack> held = entity.getAttached(SWALLOWED);
		if (held == null || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		for (net.minecraft.world.item.ItemStack stack : held) {
			if (!stack.isEmpty()) {
				final net.minecraft.world.entity.item.ItemEntity item = entity.spawnAtLocation(level, stack.copy());
				if (item != null) {
					item.addTag(SPAT_OUT); // (its little ones, splitting off a moment later, leave it lying)
				}
			}
		}
		entity.removeAttached(SWALLOWED);
	}

	/** A slime with things in it left the world without dying: they're dropped where it was, at the end of the tick. */
	private static void giveBackLater(final ServerLevel level, final LivingEntity entity) {
		final java.util.List<net.minecraft.world.item.ItemStack> held = entity.getAttached(SWALLOWED);
		if (held == null || held.isEmpty()) {
			return;
		}
		final java.util.List<net.minecraft.world.item.ItemStack> copies = new java.util.ArrayList<>();
		for (net.minecraft.world.item.ItemStack stack : held) {
			if (!stack.isEmpty()) {
				copies.add(stack.copy());
			}
		}
		entity.removeAttached(SWALLOWED);
		final Vec3 at = entity.position().add(0.0, entity.getBbHeight() * 0.5, 0.0);
		GIVE_BACK.add(() -> {
			for (net.minecraft.world.item.ItemStack stack : copies) {
				final net.minecraft.world.entity.item.ItemEntity item = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y, at.z, stack);
				item.setDefaultPickUpDelay();
				item.addTag(SPAT_OUT);
				level.addFreshEntity(item);
			}
		});
	}

	// ---------------------------------------------------------------- skeletons: Nanite Arrows

	/** How many of a nanite skeleton's arrows are Nanite Arrows (the rest are plain: it doesn't hit twice as hard). */
	public static final float NANITE_ARROW_CHANCE = 0.5F;

	// ---------------------------------------------------------------- drowned: a trident that leaves nanites

	/** A trident hit something: thrown by a nanite drowned, it leaves its nanites in it, like a Naniteball. */
	public static void tridentHit(final ServerLevel level, final net.minecraft.world.entity.projectile.arrow.ThrownTrident trident,
		final net.minecraft.world.entity.Entity hit) {
		if (NaniteMobs.is(trident.getOwner())) {
			com.jaymospowers.power.nanite.gadget.NaniteEating.coatFrom(level, hit, trident.getOwner(), trident.position(), trident.isInWater() || hit.isInWater());
		}
	}

	// ---------------------------------------------------------------- villagers: nanite things for sale

	/**
	 * A nanite villager has a nanite thing among its trades at each level (Seed Nanites, Naniteballs, Nanite Arrows,
	 * Tracker Darts, and at the top, Nanites); a nanite wandering trader has two of them.
	 */
	public static void naniteTrades(final net.minecraft.world.entity.npc.villager.AbstractVillager trader) {
		if (!NaniteMobs.is(trader)) {
			return;
		}
		final net.minecraft.world.item.trading.MerchantOffers offers = trader.getOffers();
		if (trader instanceof net.minecraft.world.entity.npc.villager.Villager villager) {
			final int level = villager.getVillagerData().level();
			offers.add(offer(Math.max(0, Math.min(4, level - 1))));
		} else {
			final int first = trader.getRandom().nextInt(4);
			offers.add(offer(first));
			offers.add(offer((first + 1 + trader.getRandom().nextInt(3)) % 4));
		}
	}

	/** The nanite trades, from the cheapest to the dearest. */
	private static net.minecraft.world.item.trading.MerchantOffer offer(final int which) {
		final net.minecraft.world.item.Item emerald = net.minecraft.world.item.Items.EMERALD;
		return switch (which) {
			case 0 -> new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(emerald, 2),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES, 4), 12, 2, 0.05F);
			case 1 -> new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(emerald, 3),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.gadget.Gadgets.NANITEBALL, 8), 12, 5, 0.05F);
			case 2 -> new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(emerald, 4),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.gadget.Gadgets.NANITE_ARROW, 8), 12, 10, 0.05F);
			case 3 -> new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(emerald, 6),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.gadget.Gadgets.TRACKER_DART, 4), 8, 15, 0.05F);
			default -> new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(emerald, 24),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES, 1), 3, 30, 0.05F);
		};
	}

	// ---------------------------------------------------------------- creepers: a shower of goo

	/** How many blobs of goo a nanite creeper's blast throws up. */
	public static final int GOO = 14;

	/** A nanite creeper going off: goo up and out all round, to drift down over a couple of seconds. */
	public static void creeperGoo(final ServerLevel level, final Creeper creeper) {
		final Vec3 at = creeper.position().add(0.0, creeper.getBbHeight() * 0.6, 0.0);
		for (int i = 0; i < GOO; i++) {
			final double angle = Math.PI * 2.0 * i / GOO + creeper.getRandom().nextDouble() * 0.4;
			final double out = 0.08 + creeper.getRandom().nextDouble() * 0.16;
			final NaniteGoo goo = new NaniteGoo(level, at.x, at.y, at.z);
			goo.setOwner(creeper);
			goo.setDeltaMovement(Math.cos(angle) * out, 0.28 + creeper.getRandom().nextDouble() * 0.2, Math.sin(angle) * out);
			level.addFreshEntity(goo);
		}
	}

}
