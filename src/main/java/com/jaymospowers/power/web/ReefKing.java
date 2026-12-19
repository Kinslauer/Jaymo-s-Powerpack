package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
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
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Reef King (Black Panther port, row B7; the god-king of the Black Panther Mod's Klyntar, CC0 1.0, in idea only: its fight
 * and numbers are ours and its look is the black symbiote's own big suit): the oldest of the black, risen on its throne on the
 * {@link ReefWorld Black Reef} in a raider's body grown to {@link #SCALE} more than its size ({@link WebInhabit}, the black strain),
 * {@link #HEALTH} health, under a boss bar. It fights as the hive's red one does ({@link WebHiveBoss}), readable and punishable,
 * with its own three moves, every one drawn back for {@link #WINDUP} ticks and marked in white on the black ground:
 * <ul>
 * <li>the <b>slam</b>: both fists down {@link #SLAM_AHEAD} ahead, everyone within {@link #SLAM_RADIUS};</li>
 * <li>the <b>spears</b>: {@link #SPEARS} lines of black spikes torn up out of the ground towards its foe, {@link #SPEAR_REACH} long,
 * fanned {@link #SPEAR_FAN} degrees apart;</li>
 * <li>the <b>draw</b>: tendrils pull everyone within {@link #DRAW_REACH} in, then everyone within {@link #DRAW_RADIUS} is crushed.</li>
 * </ul>
 * A slam or spears that catch nobody, a heavy blow ({@link #HEAVY_BLOW}) while it draws back, or the anti's pale wash leave it
 * reeling for {@link #STAGGER_TICKS}, taking {@link #STAGGERED_TAKEN} as much. Below {@link #FRENZY_AT} it is faster and its moves
 * run on. It goes down, not dies (a raider's body: {@link Downed}); downed, the black leaves the body and its living blade
 * ({@link LivingBlade}) falls at its feet. It rises again after {@link ReefWorld#KING_REST}.
 */
public final class ReefKing {
	// ---- tuning ----
	/** Its body: health, damage, size (scale added) and speed. */
	static final double HEALTH = 620.0, DAMAGE = 12.0, SCALE = 1.2, SPEED = 0.3;
	/** It goes for anyone within this of it, and keeps within this of its throne (blocks); the boss bar shows this far. */
	static final double GUARD = 32.0, LEASH = 28.0, SEEN = 64.0;
	/** Every move's wind-up (ticks: 0.9 s), and the time between moves. */
	static final int WINDUP = 18, COOLDOWN = 45;
	/** The slam: how far ahead it lands, its reach and its blow. */
	static final double SLAM_AHEAD = 2.5, SLAM_RADIUS = 4.5;
	static final float SLAM_DAMAGE = 16.0F;
	/** The spears: how many lines, how far apart (degrees), how long and how wide; their blow and how high they throw. */
	static final int SPEARS = 3;
	static final double SPEAR_FAN = 22.0, SPEAR_REACH = 14.0, SPEAR_WIDTH = 1.1, SPEAR_THROW = 0.7;
	static final float SPEAR_DAMAGE = 12.0F;
	/** The draw: how far its tendrils reach, how hard they pull, and the crush's reach and blow. */
	static final double DRAW_REACH = 8.0, DRAW_PULL = 0.9, DRAW_RADIUS = 3.5;
	static final float DRAW_DAMAGE = 10.0F;
	/** A foe this near is drawn in rather than speared. */
	static final double CLOSE = 4.0;
	/** A blow this heavy while it draws back staggers it; staggered this long, it takes this much more. */
	static final float HEAVY_BLOW = 9.0F, STAGGERED_TAKEN = 1.5F;
	static final int STAGGER_TICKS = 50;
	/** Frenzy below this share of its health: this much faster, its moves this much sooner, this chance a move runs on. */
	static final float FRENZY_AT = 0.4F, FRENZY_COOLDOWN = 0.5F, CHAIN_CHANCE = 0.5F;
	static final double FRENZY_SPEED = 0.3;
	/** Its colour, and the white it marks the black ground with. */
	static final int BLACK = 0x16121C;
	public static final int BONE_WHITE = 0xE8E0D0;

	static final int READY = 0, SLAM = 1, SPEAR = 2, DRAW = 3, STAGGER = 4;

	/** On the risen body: the throne it rose on. */
	public static final AttachmentType<Long> KING = AttachmentRegistry.create(JaymosPowers.id("reef_king"),
		b -> b.persistent(Codec.LONG));

	private static final class Fight {
		int state = READY, stateTicks, nextMove = COOLDOWN;
		boolean frenzy;
		@Nullable Vec3 aim;
		@Nullable ServerBossEvent bar;
		final Set<Integer> struck = new HashSet<>();
	}

	private static final Map<Mob, Fight> FIGHTS = new WeakHashMap<>();
	private static final Set<Mob> KINGS = Collections.newSetFromMap(new WeakHashMap<>());

	private ReefKing() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(KING)) {
				KINGS.add(mob);
				((com.jaymospowers.mixin.MobGoalsAccessor)mob).jaymospowers$goals().removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				KINGS.remove(mob);
				Fight fight = FIGHTS.remove(mob);
				if (fight != null && fight.bar != null) {
					fight.bar.removeAllPlayers();
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Mob king : new ArrayList<>(KINGS)) {
				if (king.isRemoved() || !(king.level() instanceof ServerLevel level)) {
					KINGS.remove(king);
				} else {
					tick(level, king);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KINGS.clear();
			FIGHTS.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!(entity instanceof Mob king) || !is(king) || !(king.level() instanceof ServerLevel level) || Downed.isDowned(king)) {
				return;
			}
			Fight fight = FIGHTS.get(king);
			if (fight == null) {
				return;
			}
			if (fight.state == STAGGER && taken > 0.0F && king.isAlive()) {
				king.setHealth(Math.max(1.0F, king.getHealth() - taken * (STAGGERED_TAKEN - 1.0F)));
			} else if (fight.state != READY && fight.stateTicks < WINDUP && taken >= HEAVY_BLOW) {
				stagger(level, king, fight);
			}
		});
	}

	public static boolean is(LivingEntity entity) {
		return entity.hasAttached(KING);
	}

	/** Whether a King is up (and loaded) on {@code level}. */
	static boolean up(ServerLevel level) {
		for (Mob king : KINGS) {
			if (king.level() == level && king.isAlive() && !king.isRemoved() && !Downed.isDowned(king)) {
				return true;
			}
		}
		return false;
	}

	/** It rises on {@code throne}. */
	public static boolean rise(ServerLevel level, BlockPos throne) {
		Mob body = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
		if (body == null) {
			return false;
		}
		body.snapTo(throne.getX() + 0.5, throne.getY(), throne.getZ() + 0.5, 180.0F, 0.0F);
		body.setAttached(KING, throne.asLong());
		body.setPersistenceRequired();
		if (!level.addFreshEntity(body)) {
			return false;
		}
		WebInhabit.inhabit(level, body, WebSymbioteStrain.BLACK);
		AttributeInstance health = body.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH - WebInhabit.HEALTH_BONUS);
		}
		set(body, Attributes.ATTACK_DAMAGE, DAMAGE);
		set(body, Attributes.MOVEMENT_SPEED, SPEED);
		modify(body, Attributes.SCALE, "reef_king_scale", SCALE, AttributeModifier.Operation.ADD_VALUE);
		set(body, Attributes.KNOCKBACK_RESISTANCE, 0.9);
		body.setHealth(body.getMaxHealth());
		Vec3 c = body.position();
		MagicFx.blast(level, c.add(0.0, 1.5, 0.0), 6.0F, BLACK);
		MagicFx.ring(level, c.add(0.0, 0.1, 0.0), 8.0F, BONE_WHITE);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 3.0F, 0.6F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.7F);
		com.jaymospowers.core.Shakes.around(level, c, 64.0, 1.4F);
		return true;
	}

	private static void set(Mob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	private static void modify(Mob mob, Holder<Attribute> attribute, String id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null && !instance.hasModifier(JaymosPowers.id(id))) {
			instance.addPermanentModifier(new AttributeModifier(JaymosPowers.id(id), amount, operation));
		}
	}

	// ---- the fight ---------------------------------------------------------------------------------------------------

	private static void tick(ServerLevel level, Mob king) {
		Fight fight = FIGHTS.computeIfAbsent(king, k -> new Fight());
		if (Downed.isDowned(king) || !king.isAlive()) {
			beaten(level, king, fight);
			return;
		}
		bar(level, king, fight);
		Vec3 throne = Vec3.atBottomCenterOf(BlockPos.of(king.getAttachedOrElse(KING, 0L)));
		if (!fight.frenzy && king.getHealth() <= king.getMaxHealth() * FRENZY_AT) {
			fight.frenzy = true;
			modify(king, Attributes.MOVEMENT_SPEED, "reef_king_frenzy", FRENZY_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			MagicFx.blast(level, king.position().add(0.0, 2.0, 0.0), 7.0F, BLACK);
			level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.5F);
			com.jaymospowers.core.Shakes.around(level, king.position(), 40.0, 1.0F);
		}
		LivingEntity target = pick(level, king, throne);
		king.setTarget(target);
		if (target == null && king.position().distanceToSqr(throne) > 4.0 && king.tickCount % 20 == 0) {
			king.getNavigation().moveTo(throne.x, throne.y, throne.z, 1.0);
		}
		fight.stateTicks++;
		switch (fight.state) {
			case READY -> {
				if (target != null && king.tickCount % 10 == 0 && king.distanceTo(target) > SLAM_AHEAD + 1.5) {
					king.getNavigation().moveTo(target, 1.2);
				}
				if (target != null && --fight.nextMove <= 0 && king.distanceTo(target) <= SPEAR_REACH) {
					begin(level, king, fight, target);
				}
			}
			case STAGGER -> {
				king.getNavigation().stop();
				king.setDeltaMovement(0.0, king.getDeltaMovement().y, 0.0);
				if (king.tickCount % 5 == 0) {
					level.sendParticles(MagicFx.wisp(0xFFE070, 0.8F), king.getX(), king.getEyeY() + 0.5, king.getZ(), 3, 0.4, 0.1, 0.4, 0.02);
				}
				if (fight.stateTicks >= STAGGER_TICKS) {
					king.setNoAi(false);
					ready(king, fight);
				}
			}
			default -> move(level, king, fight);
		}
	}

	/** The nearest player near it, never one past its leash from the throne. */
	private static @Nullable LivingEntity pick(ServerLevel level, Mob king, Vec3 throne) {
		LivingEntity best = null;
		double bestD = GUARD * GUARD;
		for (Player p : level.players()) {
			if (!p.isAlive() || p.isCreative() || p.isSpectator() || Downed.isDowned(p) || p.position().distanceToSqr(throne) > (LEASH + GUARD) * (LEASH + GUARD)) {
				continue;
			}
			double d = p.distanceToSqr(king);
			if (d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** A move drawn back: which one, and where it will land, marked in white. */
	private static void begin(ServerLevel level, Mob king, Fight fight, LivingEntity target) {
		double d = king.distanceTo(target);
		int move = d <= CLOSE ? (level.getRandom().nextBoolean() ? DRAW : SLAM) : d <= SLAM_RADIUS + SLAM_AHEAD ? SLAM : SPEAR;
		fight.state = move;
		fight.stateTicks = 0;
		fight.struck.clear();
		king.getNavigation().stop();
		king.getLookControl().setLookAt(target);
		Vec3 flat = new Vec3(target.getX() - king.getX(), 0.0, target.getZ() - king.getZ());
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, king.getYRot()) : flat.normalize();
		Vec3 feet = king.position().add(0.0, 0.1, 0.0);
		switch (move) {
			case SLAM -> {
				fight.aim = king.position().add(flat.scale(SLAM_AHEAD));
				MagicFx.sigil(level, fight.aim.add(0.0, 0.05, 0.0), (float)SLAM_RADIUS, BONE_WHITE, WINDUP);
			}
			case SPEAR -> {
				fight.aim = flat;
				for (int i = 0; i < SPEARS; i++) {
					Vec3 line = spear(flat, i);
					MagicFx.stroke(level, feet, feet.add(line.scale(SPEAR_REACH)), (float)SPEAR_WIDTH, BONE_WHITE);
				}
			}
			default -> {
				fight.aim = king.position();
				MagicFx.ring(level, feet, (float)DRAW_REACH, BONE_WHITE);
				MagicFx.ring(level, feet, (float)DRAW_RADIUS, BONE_WHITE);
			}
		}
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.8F, 0.9F);
	}

	/** Spear line {@code i} of the fan round {@code ahead}. */
	private static Vec3 spear(Vec3 ahead, int i) {
		double turn = Math.toRadians((i - (SPEARS - 1) / 2.0) * SPEAR_FAN);
		double c = Math.cos(turn), s = Math.sin(turn);
		return new Vec3(ahead.x * c - ahead.z * s, 0.0, ahead.x * s + ahead.z * c);
	}

	private static void move(ServerLevel level, Mob king, Fight fight) {
		Vec3 aim = fight.aim;
		if (aim == null) {
			ready(king, fight);
			return;
		}
		if (fight.stateTicks < WINDUP) {
			// drawn back: still, rearing, black welling off it
			king.getNavigation().stop();
			king.setDeltaMovement(0.0, king.getDeltaMovement().y, 0.0);
			if (fight.stateTicks % 4 == 0) {
				level.sendParticles(MagicFx.wisp(BLACK, 1.4F), king.getX(), king.getY() + king.getBbHeight(), king.getZ(), 5, 0.5, 0.3, 0.5, 0.04);
			}
			if (fight.state == DRAW && fight.stateTicks >= WINDUP / 2) {
				// the tendrils already have hold: everyone in reach is hauled in
				pull(level, king);
			}
			return;
		}
		switch (fight.state) {
			case SLAM -> {
				boolean hit = strike(level, king, fight, aim, SLAM_RADIUS, SLAM_DAMAGE, 0.5, 0.35);
				MagicFx.blast(level, aim.add(0.0, 0.3, 0.0), (float)SLAM_RADIUS, BLACK);
				level.playSound(null, aim.x, aim.y, aim.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.5F, 0.5F);
				com.jaymospowers.core.Shakes.around(level, aim, 20.0, 1.0F);
				finish(level, king, fight, hit);
			}
			case SPEAR -> {
				Vec3 feet = king.position();
				boolean hit = false;
				for (int i = 0; i < SPEARS; i++) {
					Vec3 line = spear(aim, i);
					for (double t = 1.0; t <= SPEAR_REACH; t += 1.0) {
						Vec3 at = feet.add(line.scale(t));
						hit |= strike(level, king, fight, at, SPEAR_WIDTH, SPEAR_DAMAGE, 0.1, SPEAR_THROW);
						if ((int)t % 2 == 0) {
							level.sendParticles(MagicFx.spark(BONE_WHITE, 1.2F), at.x, at.y + 0.6, at.z, 3, 0.2, 0.4, 0.2, 0.02);
						}
					}
					MagicFx.stroke(level, feet.add(0.0, 0.4, 0.0), feet.add(line.scale(SPEAR_REACH)).add(0.0, 0.4, 0.0), (float)SPEAR_WIDTH, BLACK);
				}
				level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 2.0F, 0.6F);
				finish(level, king, fight, hit);
			}
			default -> {
				strike(level, king, fight, king.position(), DRAW_RADIUS, DRAW_DAMAGE, 0.6, 0.3);
				MagicFx.ring(level, king.position().add(0.0, 0.8, 0.0), (float)DRAW_RADIUS, BLACK);
				level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.SLIME_ATTACK, SoundSource.HOSTILE, 2.0F, 0.4F);
				// (the draw that catches nobody leaves no opening: it is the one move it can throw safely)
				finish(level, king, fight, true);
			}
		}
	}

	/** Everyone within the draw's reach is hauled towards it. */
	private static void pull(ServerLevel level, Mob king) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, king.getBoundingBox().inflate(DRAW_REACH),
			e -> e != king && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
			Vec3 in = king.position().subtract(e.position()).multiply(1.0, 0.0, 1.0);
			if (in.lengthSqr() > DRAW_RADIUS * DRAW_RADIUS * 0.25 && in.lengthSqr() <= DRAW_REACH * DRAW_REACH) {
				Vec3 pull = in.normalize().scale(DRAW_PULL * 0.25);
				e.push(pull.x, 0.02, pull.z);
				e.needsSync = true;
			}
		}
	}

	/** Everyone within {@code radius} of {@code at} not struck yet this move takes the blow; whether anyone did. */
	private static boolean strike(ServerLevel level, Mob king, Fight fight, Vec3 at, double radius, float damage, double throwOut, double throwUp) {
		boolean any = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(at)).inflate(radius + 1.0),
			e -> e != king && e.isAlive() && !fight.struck.contains(e.getId()) && e.position().distanceToSqr(at) <= radius * radius)) {
			if (e instanceof Player p && (p.isCreative() || p.isSpectator())) {
				continue;
			}
			fight.struck.add(e.getId());
			e.hurtServer(level, level.damageSources().mobAttack(king), damage);
			Vec3 away = e.position().subtract(king.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(throwOut);
			e.push(away.x, throwUp, away.z);
			e.needsSync = true;
			any = true;
		}
		return any;
	}

	private static void finish(ServerLevel level, Mob king, Fight fight, boolean hit) {
		if (!hit) {
			stagger(level, king, fight);
			return;
		}
		ready(king, fight);
		if (fight.frenzy && level.getRandom().nextFloat() < CHAIN_CHANCE) {
			fight.nextMove = 1;
		}
	}

	private static void ready(Mob king, Fight fight) {
		fight.state = READY;
		fight.stateTicks = 0;
		fight.aim = null;
		fight.nextMove = Math.round(COOLDOWN * (fight.frenzy ? FRENZY_COOLDOWN : 1.0F));
	}

	static void stagger(ServerLevel level, Mob king, @Nullable Fight fight) {
		if (fight == null) {
			fight = FIGHTS.get(king);
			if (fight == null) {
				return;
			}
		}
		fight.state = STAGGER;
		fight.stateTicks = 0;
		fight.aim = null;
		king.getNavigation().stop();
		king.setNoAi(true);
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 2.5F, 0.5F);
		level.sendParticles(MagicFx.wisp(0xFFE070, 1.0F), king.getX(), king.getEyeY() + 0.5, king.getZ(), 12, 0.5, 0.2, 0.5, 0.05);
	}

	/** The anti's pale wash reached it: it reels (it can't be torn out of a body it has worn this long). */
	static void washed(ServerLevel level, Mob king) {
		stagger(level, king, null);
	}

	/** Downed: the black leaves the body, its blade falls at its feet, and it rests before it rises again. */
	private static void beaten(ServerLevel level, Mob king, Fight fight) {
		KINGS.remove(king);
		FIGHTS.remove(king);
		if (fight.bar != null) {
			fight.bar.removeAllPlayers();
		}
		king.removeAttached(KING);
		king.setNoAi(false);
		if (WebInhabit.isHost(king)) {
			WebInhabit.loosen(level, king);
		}
		ReefWorld.kingBeaten(level);
		ItemEntity blade = new ItemEntity(level, king.getX(), king.getY() + 0.5, king.getZ(), new ItemStack(ReefWorld.LIVING_BLADE));
		blade.setDefaultPickUpDelay();
		level.addFreshEntity(blade);
		MagicFx.blast(level, king.position().add(0.0, 1.0, 0.0), 4.0F, BLACK);
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 2.5F, 0.8F);
	}

	private static void bar(ServerLevel level, Mob king, Fight fight) {
		if (fight.bar == null) {
			fight.bar = new ServerBossEvent(king.getUUID(), Component.translatable("boss.jaymospowers.reef_king"), BossEvent.BossBarColor.WHITE,
				BossEvent.BossBarOverlay.NOTCHED_10);
		}
		fight.bar.setProgress(Math.max(0.0F, king.getHealth() / king.getMaxHealth()));
		if (king.tickCount % 10 != 0) {
			return;
		}
		com.jaymospowers.core.BossBars.prune(fight.bar, level);
		for (ServerPlayer player : level.players()) {
			boolean near = player.distanceToSqr(king) <= SEEN * SEEN;
			if (near && !fight.bar.getPlayers().contains(player)) {
				fight.bar.addPlayer(player);
			} else if (!near && fight.bar.getPlayers().contains(player)) {
				fight.bar.removePlayer(player);
			}
		}
	}
}
