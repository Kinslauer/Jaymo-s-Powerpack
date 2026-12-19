package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The hive's red one risen (Black Panther port, rows B3 and B5; the fight's shape is ported in idea from the Black
 * Panther Mod's symbiote boss, Riley, CC0 1.0, {@code licenses/black-panther-mod/}; its numbers are ours). Every
 * {@link WebHive} carries the red strain asleep in its heart. It rises once the hive holds {@link #WAKE_MASS} blocks, or
 * the moment a host of the black symbiote comes within {@link #WAKE_BLACK} blocks of the heart: a raider's body raised
 * in the red one's own slender shape ({@link WebInhabit}, the red strain), {@link #HEALTH} health, under a boss bar.
 * <ul>
 * <li><b>Its hunt:</b> whoever carries the black symbiote, first, from as far as {@link #HUNT_BLACK} blocks off its heart;
 * otherwise anyone within {@link #GUARD}. It never wanders past {@link #LEASH} from the heart but to chase the black.</li>
 * <li><b>Readable:</b> every move is drawn back for {@link #WINDUP} ticks (0.8 s) first, marked on the ground where it
 * will land, with a rising snarl: the <b>slam</b> (everyone within {@link #SLAM_RADIUS} of where it lands), the
 * <b>lunge</b> (a straight run {@link #LUNGE_REACH} blocks through whatever is in the way) and the <b>lash</b> (its
 * tendrils round it, {@link #LASH_RADIUS}).</li>
 * <li><b>Punishable:</b> a slam or lunge that catches nobody, a heavy blow ({@link #HEAVY_BLOW}) while it draws back, or
 * the anti's pale wash leaves it reeling for {@link #STAGGER_TICKS}: still, and taking {@link #STAGGERED_TAKEN} as much.</li>
 * <li><b>Frenzy</b> (below {@link #FRENZY_AT} health): faster, its moves come {@link #FRENZY_COOLDOWN} as often and often
 * run on one into the next; the wind-up stays as long, so it can still be read.</li>
 * </ul>
 * It goes down, not dies (a raider's body: {@link Downed}). Downed, the red one falls out of it and pools as red goo at
 * its feet (a web slinger can take the red strain up from it), and that hive never raises another.
 */
public final class WebHiveBoss {
	// ---- tuning ----
	/** It wakes once its hive holds this many blocks, or a host of the black comes this near the heart (blocks). */
	static final int WAKE_MASS = 60;
	static final double WAKE_BLACK = 32.0;
	/** Its body: health, damage, size (scale added) and speed. */
	static final double HEALTH = 380.0, DAMAGE = 10.0, SCALE = 0.5, SPEED = 0.32;
	/** It hunts the black from this far off its heart, anyone else within this; it keeps within this of its heart otherwise (blocks). */
	static final double HUNT_BLACK = 96.0, GUARD = 24.0, LEASH = 32.0;
	/** The boss bar shows this far (blocks). */
	static final double SEEN = 64.0;
	/** Every move's wind-up (ticks: 0.8 s), and the time between moves. */
	static final int WINDUP = 16, COOLDOWN = 50;
	/** The slam: how far ahead it lands, its reach and its blow. */
	static final double SLAM_AHEAD = 2.0, SLAM_RADIUS = 3.5;
	static final float SLAM_DAMAGE = 14.0F;
	/** The lunge: how far it runs, how wide, its blow, and its speed (blocks a tick). */
	static final double LUNGE_REACH = 10.0, LUNGE_WIDTH = 1.2, LUNGE_SPEED = 1.4;
	static final float LUNGE_DAMAGE = 11.0F;
	/** The lash: its reach, its blow, and how hard it throws. */
	static final double LASH_RADIUS = 5.0, LASH_THROW = 1.1;
	static final float LASH_DAMAGE = 8.0F;
	/** A blow this heavy while it draws back staggers it; staggered this long, it takes this much more. */
	static final float HEAVY_BLOW = 8.0F, STAGGERED_TAKEN = 1.5F;
	static final int STAGGER_TICKS = 50;
	/** Frenzy below this share of its health: this much faster, its moves this much sooner, this chance a move runs on. */
	static final float FRENZY_AT = 0.5F, FRENZY_COOLDOWN = 0.5F, CHAIN_CHANCE = 0.6F;
	static final double FRENZY_SPEED = 0.35;
	/** Its colour, and the colour it marks the ground with. */
	static final int RED = 0xC0182A, MARK = 0xFF3040;

	static final int READY = 0, SLAM = 1, LUNGE = 2, LASH = 3, STAGGER = 4;

	/** On the risen body: the heart it rose from. */
	public static final AttachmentType<Long> BOSS = AttachmentRegistry.create(JaymosPowers.id("web_hive_boss"),
		b -> b.persistent(Codec.LONG));

	/** A risen red one's fight, kept while it is loaded. */
	private static final class Fight {
		int state = READY, stateTicks, nextMove = COOLDOWN;
		boolean frenzy;
		@Nullable Vec3 aim;
		@Nullable ServerBossEvent bar;
		final Set<Integer> struck = new java.util.HashSet<>();
	}

	private static final Map<Mob, Fight> FIGHTS = new WeakHashMap<>();
	private static final Set<Mob> BOSSES = Collections.newSetFromMap(new WeakHashMap<>());

	private WebHiveBoss() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(BOSS)) {
				BOSSES.add(mob);
				// (no plain swings: every blow it throws is one of its own, drawn back first)
				((com.jaymospowers.mixin.MobGoalsAccessor)mob).jaymospowers$goals().removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				BOSSES.remove(mob);
				Fight fight = FIGHTS.remove(mob);
				if (fight != null && fight.bar != null) {
					fight.bar.removeAllPlayers();
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Mob boss : new ArrayList<>(BOSSES)) {
				if (boss.isRemoved() || !(boss.level() instanceof ServerLevel level)) {
					BOSSES.remove(boss);
				} else {
					tick(level, boss);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BOSSES.clear();
			FIGHTS.clear();
		});
		// a heavy blow while it draws back staggers it; staggered, it takes more
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!(entity instanceof Mob boss) || !is(boss) || !(boss.level() instanceof ServerLevel level) || Downed.isDowned(boss)) {
				return;
			}
			Fight fight = FIGHTS.get(boss);
			if (fight == null) {
				return;
			}
			if (fight.state == STAGGER && taken > 0.0F && boss.isAlive()) {
				boss.setHealth(Math.max(1.0F, boss.getHealth() - taken * (STAGGERED_TAKEN - 1.0F)));
			} else if (fight.state != READY && fight.stateTicks < WINDUP && taken >= HEAVY_BLOW) {
				stagger(level, boss, fight);
			}
		});
	}

	/** A risen red one. */
	public static boolean is(LivingEntity entity) {
		return entity.hasAttached(BOSS);
	}

	/** Whoever carries the black symbiote: a player bonded to it, or anything the black one rides. */
	static boolean carriesBlack(LivingEntity entity) {
		if (entity instanceof Player player) {
			return !player.isCreative() && !player.isSpectator() && WebSymbiote.isBonded(player) && WebSymbiote.state(player).kind() == WebSymbioteStrain.BLACK;
		}
		return WebInhabit.isHost(entity) && WebSymbioteStrains.of(entity) == WebSymbioteStrain.BLACK;
	}

	/** Whether the red one in {@code hive}'s heart wakes now. */
	static boolean wakes(ServerLevel level, WebHive.Hive hive) {
		if (hive.mass() >= WAKE_MASS) {
			return true;
		}
		BlockPos heart = hive.heart();
		for (Player player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(heart)) <= WAKE_BLACK * WAKE_BLACK && carriesBlack(player)) {
				return true;
			}
		}
		return false;
	}

	/** It rises out of {@code heart}. False if it couldn't (no room). */
	static boolean rise(ServerLevel level, BlockPos heart) {
		Mob body = net.minecraft.world.entity.EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
		if (body == null) {
			return false;
		}
		BlockPos at = heart.above();
		for (int dx = -2; dx <= 2; dx++) {
			BlockPos p = heart.offset(dx, 1, 2);
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) {
				at = p;
				break;
			}
		}
		body.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		body.setAttached(BOSS, heart.asLong());
		body.setPersistenceRequired();
		if (!level.addFreshEntity(body)) {
			return false;
		}
		WebInhabit.inhabit(level, body, WebSymbioteStrain.RED);
		AttributeInstance health = body.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH - WebInhabit.HEALTH_BONUS);
		}
		set(body, Attributes.ATTACK_DAMAGE, DAMAGE);
		set(body, Attributes.MOVEMENT_SPEED, SPEED);
		modify(body, Attributes.SCALE, "hive_boss_scale", SCALE, AttributeModifier.Operation.ADD_VALUE);
		set(body, Attributes.KNOCKBACK_RESISTANCE, 0.8);
		body.setHealth(body.getMaxHealth());
		Vec3 c = body.position();
		MagicFx.blast(level, c.add(0.0, 1.0, 0.0), 5.0F, RED);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 3.0F, 0.8F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 1.2F);
		com.jaymospowers.core.Shakes.around(level, c, 48.0, 1.2F);
		return true;
	}

	private static void set(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	private static void modify(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, String id, double amount,
		AttributeModifier.Operation operation) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null && !instance.hasModifier(JaymosPowers.id(id))) {
			instance.addPermanentModifier(new AttributeModifier(JaymosPowers.id(id), amount, operation));
		}
	}

	// ---- the fight ---------------------------------------------------------------------------------------------------

	private static void tick(ServerLevel level, Mob boss) {
		Fight fight = FIGHTS.computeIfAbsent(boss, b -> new Fight());
		if (Downed.isDowned(boss) || !boss.isAlive()) {
			beaten(level, boss, fight);
			return;
		}
		bar(level, boss, fight);
		Vec3 heart = Vec3.atCenterOf(BlockPos.of(boss.getAttachedOrElse(BOSS, 0L)));
		if (!fight.frenzy && boss.getHealth() <= boss.getMaxHealth() * FRENZY_AT) {
			fight.frenzy = true;
			modify(boss, Attributes.MOVEMENT_SPEED, "hive_boss_frenzy", FRENZY_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			MagicFx.blast(level, boss.position().add(0.0, 1.5, 0.0), 6.0F, RED);
			level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.7F);
			com.jaymospowers.core.Shakes.around(level, boss.position(), 32.0, 0.8F);
		}
		if (fight.frenzy && boss.tickCount % 4 == 0) {
			level.sendParticles(MagicFx.wisp(RED, 1.0F), boss.getX(), boss.getY() + boss.getBbHeight() * 0.6, boss.getZ(), 2,
				boss.getBbWidth() * 0.5, boss.getBbHeight() * 0.3, boss.getBbWidth() * 0.5, 0.02);
		}
		LivingEntity target = pick(level, boss, heart);
		boss.setTarget(target);
		if (target == null && boss.position().distanceToSqr(heart) > LEASH * LEASH && boss.tickCount % 20 == 0) {
			boss.getNavigation().moveTo(heart.x, heart.y, heart.z, 1.0);
		}
		fight.stateTicks++;
		switch (fight.state) {
			case READY -> {
				if (target != null && boss.tickCount % 10 == 0 && boss.distanceTo(target) > SLAM_AHEAD + 1.0) {
					boss.getNavigation().moveTo(target, 1.2);
				}
				if (target != null && --fight.nextMove <= 0 && boss.distanceTo(target) <= LUNGE_REACH) {
					begin(level, boss, fight, target);
				}
			}
			case STAGGER -> {
				boss.getNavigation().stop();
				boss.setDeltaMovement(0.0, boss.getDeltaMovement().y, 0.0);
				if (boss.tickCount % 5 == 0) {
					level.sendParticles(MagicFx.wisp(0xFFE070, 0.8F), boss.getX(), boss.getEyeY() + 0.3, boss.getZ(), 3, 0.3, 0.1, 0.3, 0.02);
				}
				if (fight.stateTicks >= STAGGER_TICKS) {
					boss.setNoAi(false);
					ready(boss, fight);
				}
			}
			default -> move(level, boss, fight, target);
		}
	}

	/** Whom it goes for: a carrier of the black (from far), else the nearest player near its heart. */
	private static @Nullable LivingEntity pick(ServerLevel level, Mob boss, Vec3 heart) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(heart)).inflate(HUNT_BLACK),
			e -> e != boss && e.isAlive() && !Downed.isDowned(e) && carriesBlack(e))) {
			double d = e.distanceToSqr(boss);
			if (d < bestD) {
				best = e;
				bestD = d;
			}
		}
		if (best != null) {
			return best;
		}
		for (Player p : level.players()) {
			if (p.isAlive() && !p.isCreative() && !p.isSpectator() && !Downed.isDowned(p) && p.position().distanceToSqr(heart) <= (LEASH + GUARD) * (LEASH + GUARD)
				&& p.distanceToSqr(boss) <= GUARD * GUARD * 4) {
				double d = p.distanceToSqr(boss);
				if (d < bestD) {
					best = p;
					bestD = d;
				}
			}
		}
		return best;
	}

	/** A move drawn back: which one, and where it will land, marked on the ground. */
	private static void begin(ServerLevel level, Mob boss, Fight fight, LivingEntity target) {
		double d = boss.distanceTo(target);
		int move = d > SLAM_RADIUS + SLAM_AHEAD ? LUNGE : level.getRandom().nextInt(3) == 0 ? LASH : SLAM;
		fight.state = move;
		fight.stateTicks = 0;
		fight.struck.clear();
		boss.getNavigation().stop();
		boss.getLookControl().setLookAt(target);
		Vec3 flat = new Vec3(target.getX() - boss.getX(), 0.0, target.getZ() - boss.getZ());
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, boss.getYRot()) : flat.normalize();
		switch (move) {
			case SLAM -> {
				fight.aim = boss.position().add(flat.scale(SLAM_AHEAD));
				MagicFx.sigil(level, fight.aim.add(0.0, 0.05, 0.0), (float)SLAM_RADIUS, MARK, WINDUP);
			}
			case LUNGE -> {
				fight.aim = flat;
				MagicFx.stroke(level, boss.position().add(0.0, 0.1, 0.0), boss.position().add(flat.scale(LUNGE_REACH)).add(0.0, 0.1, 0.0), (float)LUNGE_WIDTH, MARK);
			}
			default -> {
				fight.aim = boss.position();
				MagicFx.ring(level, boss.position().add(0.0, 0.05, 0.0), (float)LASH_RADIUS, MARK);
			}
		}
		level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.5F, 1.4F);
	}

	/** A move drawn back, then let go. */
	private static void move(ServerLevel level, Mob boss, Fight fight, @Nullable LivingEntity target) {
		Vec3 aim = fight.aim;
		if (aim == null) {
			ready(boss, fight);
			return;
		}
		if (fight.stateTicks < WINDUP) {
			// drawn back: still, rearing, the snarl rising
			boss.getNavigation().stop();
			boss.setDeltaMovement(0.0, boss.getDeltaMovement().y, 0.0);
			if (fight.stateTicks % 4 == 0) {
				level.sendParticles(MagicFx.wisp(RED, 1.2F), boss.getX(), boss.getY() + boss.getBbHeight(), boss.getZ(), 4, 0.4, 0.3, 0.4, 0.04);
			}
			return;
		}
		boolean hit;
		switch (fight.state) {
			case SLAM -> {
				hit = strike(level, boss, fight, aim, SLAM_RADIUS, SLAM_DAMAGE, 0.4);
				MagicFx.blast(level, aim.add(0.0, 0.3, 0.0), (float)SLAM_RADIUS, RED);
				level.playSound(null, aim.x, aim.y, aim.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.0F, 0.6F);
				com.jaymospowers.core.Shakes.around(level, aim, 16.0, 0.9F);
				finish(level, boss, fight, hit);
			}
			case LUNGE -> {
				int run = fight.stateTicks - WINDUP;
				if (run == 0) {
					boss.setDeltaMovement(aim.scale(LUNGE_SPEED).add(0.0, 0.15, 0.0));
					boss.needsSync = true;
					level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 1.4F, 1.3F);
				}
				strike(level, boss, fight, boss.position(), LUNGE_WIDTH + boss.getBbWidth() * 0.5, LUNGE_DAMAGE, 0.6);
				if (run >= (int)Math.ceil(LUNGE_REACH / LUNGE_SPEED) || boss.horizontalCollision) {
					finish(level, boss, fight, !fight.struck.isEmpty());
				}
			}
			default -> {
				hit = strike(level, boss, fight, boss.position(), LASH_RADIUS, LASH_DAMAGE, LASH_THROW);
				MagicFx.ring(level, boss.position().add(0.0, 0.8, 0.0), (float)LASH_RADIUS, RED);
				level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.SLIME_ATTACK, SoundSource.HOSTILE, 2.0F, 0.5F);
				// (a lash that misses leaves no opening: it is the one move it can throw safely)
				finish(level, boss, fight, true);
			}
		}
	}

	/** Everyone within {@code radius} of {@code at} not struck yet this move takes the blow; whether anyone did. */
	private static boolean strike(ServerLevel level, Mob boss, Fight fight, Vec3 at, double radius, float damage, double throwOut) {
		boolean any = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(at)).inflate(radius + 1.0),
			e -> e != boss && e.isAlive() && !fight.struck.contains(e.getId()) && !is(e) && e.position().distanceToSqr(at) <= radius * radius)) {
			if (e instanceof Player p && (p.isCreative() || p.isSpectator())) {
				continue;
			}
			fight.struck.add(e.getId());
			e.hurtServer(level, level.damageSources().mobAttack(boss), damage);
			Vec3 away = e.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(throwOut);
			e.push(away.x, 0.3, away.z);
			e.needsSync = true;
			any = true;
		}
		return any;
	}

	/** A move done: a slam or lunge that caught nobody leaves it reeling; else the next (sooner in a frenzy, and maybe at once). */
	private static void finish(ServerLevel level, Mob boss, Fight fight, boolean hit) {
		if (!hit) {
			stagger(level, boss, fight);
			return;
		}
		ready(boss, fight);
		if (fight.frenzy && level.getRandom().nextFloat() < CHAIN_CHANCE) {
			fight.nextMove = 1;
		}
	}

	private static void ready(Mob boss, Fight fight) {
		fight.state = READY;
		fight.stateTicks = 0;
		fight.aim = null;
		fight.nextMove = Math.round(COOLDOWN * (fight.frenzy ? FRENZY_COOLDOWN : 1.0F));
	}

	/** Reeling: still and open for {@link #STAGGER_TICKS}. */
	static void stagger(ServerLevel level, Mob boss, @Nullable Fight fight) {
		if (fight == null) {
			fight = FIGHTS.get(boss);
			if (fight == null) {
				return;
			}
		}
		fight.state = STAGGER;
		fight.stateTicks = 0;
		fight.aim = null;
		boss.getNavigation().stop();
		boss.setNoAi(true);
		level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 2.0F, 0.6F);
		level.sendParticles(MagicFx.wisp(0xFFE070, 1.0F), boss.getX(), boss.getEyeY() + 0.3, boss.getZ(), 10, 0.4, 0.2, 0.4, 0.05);
	}

	/** The anti's pale wash reached it: it reels (it can't be torn out of the body it raised). */
	static void washed(ServerLevel level, Mob boss) {
		stagger(level, boss, null);
	}

	/** Downed: the red one falls out of the body and pools at its feet; its hive never raises another. */
	private static void beaten(ServerLevel level, Mob boss, Fight fight) {
		BOSSES.remove(boss);
		FIGHTS.remove(boss);
		if (fight.bar != null) {
			fight.bar.removeAllPlayers();
		}
		long heart = boss.getAttachedOrElse(BOSS, 0L);
		boss.removeAttached(BOSS);
		boss.setNoAi(false);
		if (WebInhabit.isHost(boss)) {
			WebInhabit.loosen(level, boss);
		}
		WebHive.bossBeaten(level, heart);
		// (Black Panther port, row B7) the beaten heart remembers the way home: the Black Reef goes on near players' star maps
		ReefWorld.chartAround(level, boss.position());
		BlockPos feet = boss.blockPosition();
		for (BlockPos p : new BlockPos[] {feet, feet.north(), feet.south(), feet.east(), feet.west(), feet.above()}) {
			if (WebPower.RED_GOO != null && level.getBlockState(p).isAir() && level.getBlockState(p.below()).isSolid()) {
				level.setBlock(p, WebPower.RED_GOO.defaultBlockState(), Block.UPDATE_ALL);
				break;
			}
		}
		level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(WebSymbioteStrains.color(WebSymbioteStrain.RED), 1.6F), boss.getX(), boss.getY() + 0.5, boss.getZ(), 40, 0.6, 0.4, 0.6, 0.0);
		MagicFx.blast(level, boss.position().add(0.0, 0.5, 0.0), 3.0F, RED);
		level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 2.0F, 1.2F);
	}

	private static void bar(ServerLevel level, Mob boss, Fight fight) {
		if (fight.bar == null) {
			fight.bar = new ServerBossEvent(boss.getUUID(), Component.translatable("boss.jaymospowers.hive_red"), BossEvent.BossBarColor.RED,
				BossEvent.BossBarOverlay.NOTCHED_10);
		}
		fight.bar.setProgress(Math.max(0.0F, boss.getHealth() / boss.getMaxHealth()));
		if (boss.tickCount % 10 != 0) {
			return;
		}
		com.jaymospowers.core.BossBars.prune(fight.bar, level);
		for (ServerPlayer player : level.players()) {
			boolean near = player.distanceToSqr(boss) <= SEEN * SEEN;
			if (near && !fight.bar.getPlayers().contains(player)) {
				fight.bar.addPlayer(player);
			} else if (!near && fight.bar.getPlayers().contains(player)) {
				fight.bar.removePlayer(player);
			}
		}
	}
}
