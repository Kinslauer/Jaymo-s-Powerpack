package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol goes in threes (Andy's pick, 2026-12-29: Rookies and Officers "have no powers ... go in threes with a Sergeant who can fly and use ki").
 * <ul>
 * <li>A patrolman who comes down after a band, a tyrant or a crooked officer brings two without a gift ({@link #with}). They keep by him, lay into
 * whoever he's fighting with their batons ({@link PatrolBaton}), and leave when he does.</li>
 * <li>A player from Sergeant up can ask any patrolman for two of their own ({@link #give}): they come along wherever the player goes, through gates and
 * down onto other worlds and into past days, for {@link #STAYS} ticks or till they're sent home.</li>
 * </ul>
 */
public final class PatrolSquad {
	// ---- tuning ----
	/** How many come along, the rank from which one leads (Sergeant), and how long two of a player's own stay (ticks). */
	static final int MANY = 2, LEADS = 2;
	static final long STAYS = 2 * 24000L, LENT = 24000L;
	/** They close in past this, and are brought to their leader's side past this (blocks). */
	private static final double KEEPS = 5.0, FAR = 40.0;
	/** How hard a baton lands. */
	private static final float BLOW = 4.0F;
	private static final int EVERY = 40;

	/** One of a player's two: his name, his rank, the one walking about now, and which of their own recruits he is ({@link PatrolRecruits}), if he is. */
	record Mate(int name, int rank, UUID entity, Optional<UUID> recruit) {
		static final Codec<Mate> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("name").forGetter(Mate::name),
			Codec.INT.fieldOf("rank").forGetter(Mate::rank),
			UUIDUtil.CODEC.fieldOf("entity").forGetter(Mate::entity),
			UUIDUtil.CODEC.optionalFieldOf("recruit").forGetter(Mate::recruit)).apply(i, Mate::new));
	}

	/** A player's two, and till when (the Overworld's game time), or the one the watch has lent them, whatever their rank. */
	record Squad(List<Mate> mates, long until, boolean lent) {
		static final Codec<Squad> CODEC = RecordCodecBuilder.create(i -> i.group(
			Mate.CODEC.listOf().fieldOf("mates").forGetter(Squad::mates),
			Codec.LONG.fieldOf("until").forGetter(Squad::until),
			Codec.BOOL.optionalFieldOf("lent", false).forGetter(Squad::lent)).apply(i, Squad::new));
	}

	static final AttachmentType<Squad> SQUAD = AttachmentRegistry.create(JaymosPowers.id("patrol_squad"), b -> b.persistent(Squad.CODEC).copyOnDeath());

	private PatrolSquad() {
	}

	static void init() {
		// (so its attachment is known as the first player loads)
	}

	// ---------------------------------------------------------------- with a patrolman

	/** Two without a gift step out after {@code leader}, whose name is {@code name}, down on {@code pod} till {@code leave}. */
	static void with(ServerLevel level, LivingEntity leader, int name, BlockPos pod, long leave) {
		with(level, leader, name, pod, leave, MANY);
	}

	/** The same, but {@code many} of them. */
	static void with(ServerLevel level, LivingEntity leader, int name, BlockPos pod, long leave, int many) {
		double a = Math.toRadians(leader.getYRot());
		for (int i = 0; i < many; i++) {
			double side = i == 0 ? 1.6 : -1.6;
			Vec3 at = leader.position().add(Math.cos(a) * side, 0.0, Math.sin(a) * side);
			make(level, at, leader.getYRot(), (name + 1 + i * 3) % ZFighterPatrol.NAMES, level.getRandom().nextInt(LEADS),
				new ZFighterPatrol.Visit(pod, leave, ZFighterPatrol.Cause.SQUAD, Optional.of(leader.getUUID())));
		}
	}

	private static @Nullable LivingEntity make(ServerLevel level, Vec3 at, float yaw, int name, int rank, ZFighterPatrol.Visit visit) {
		Vec3 feet = level.noCollision(new AABB(at.x - 0.3, at.y + 0.05, at.z - 0.3, at.x + 0.3, at.y + 1.8, at.z + 0.3)) ? at
			: visit.target().map(level::getEntity).map(Entity::position).orElse(at);
		LivingEntity man = ZFighterNpcs.villager(level, feet, yaw, ZFighterPatrol.TAG, "entity.jaymospowers.patrolman_" + name, name % 4 == 1);
		if (man != null) {
			man.setAttached(ZFighterPatrol.VISIT, visit);
			ZFighterPatrol.enlist(man, name, rank);
		}
		return man;
	}

	/** {@code leader} is off home: whoever came with him goes too. */
	static void leaves(ServerLevel level, LivingEntity leader) {
		for (PathfinderMob man : level.getEntitiesOfClass(PathfinderMob.class, leader.getBoundingBox().inflate(ZFighterPatrol.PURSUIT_RANGE), ZFighterPatrol::patrolman)) {
			ZFighterPatrol.Visit visit = man.getAttached(ZFighterPatrol.VISIT);
			if (visit != null && visit.cause() == ZFighterPatrol.Cause.SQUAD && visit.target().filter(leader.getUUID()::equals).isPresent()) {
				man.discard();
			}
		}
	}

	/** {@code man}, one of a squad: at whoever his leader's fighting, or by his side. */
	static void step(ServerLevel level, PathfinderMob man, ZFighterPatrol.Visit visit, long now) {
		Entity leader = visit.target().map(level::getEntity).orElse(null);
		if (leader instanceof ServerPlayer player && !mine(player, man)) {
			// (there's another in his place, or they've been sent home)
			puff(level, man);
			man.discard();
			return;
		}
		if (!(leader instanceof LivingEntity led) || !led.isAlive()) {
			man.setTarget(null);
			man.getNavigation().stop();
			if (now > visit.leave() + ZFighterPatrol.PURSUIT_LINGER) {
				puff(level, man);
				man.discard();
			}
			return;
		}
		LivingEntity foe = led instanceof ServerPlayer player ? foe(level, man, player) : led instanceof Mob mob ? mob.getTarget() : null;
		if (foe != null && foe.isAlive() && foe.level() == level && man.distanceTo(foe) < ZFighterPatrol.PURSUIT_RANGE) {
			ZFighterPatrol.fight(level, man, foe, ZFighterPatrol.PUNCH);
			return;
		}
		man.setTarget(null);
		double far = man.distanceTo(led);
		if (far > FAR && led.onGround()) {
			man.teleportTo(led.getX(), led.getY(), led.getZ());
		} else if (far > KEEPS) {
			man.getNavigation().moveTo(led, 1.1);
		} else {
			man.getNavigation().stop();
		}
	}

	/** Whoever's after {@code player}, or whom they've gone for; or whoever's after him. */
	private static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob man, ServerPlayer player) {
		LivingEntity on = ZFighterPatrolBeats.valid(level, man, player, player.getLastHurtByMob());
		return on != null ? on : ZFighterPatrolBeats.valid(level, man, player, player.getLastHurtMob());
	}

	/** {@code man}, without a gift, goes for {@code foe} with his baton. */
	static void fight(ServerLevel level, PathfinderMob man, LivingEntity foe, float share) {
		PatrolBaton.fight(level, man, foe, BLOW * share);
	}

	// ---------------------------------------------------------------- with a player

	private static boolean mine(ServerPlayer player, Entity man) {
		Squad squad = player.getAttached(SQUAD);
		return squad != null && squad.mates().stream().anyMatch(mate -> mate.entity().equals(man.getUUID()));
	}

	/** Whether {@code man} is one of {@code player}'s two. */
	static boolean with(ServerPlayer player, LivingEntity man) {
		return mine(player, man);
	}

	/** Whether {@code player} may be given two: from Sergeant up, with none already, and no warrant on them. */
	static boolean may(ServerPlayer player) {
		return ZFighterPatrol.standing(player) >= LEADS && !player.hasAttached(SQUAD) && !ZFighterPatrol.wanted(player);
	}

	/** {@code player} is given two of their own. */
	static void give(ServerPlayer player) {
		int name = player.getRandom().nextInt(ZFighterPatrol.NAMES);
		List<Mate> mates = new ArrayList<>();
		// (their own recruits, all of them, and somebody else's to make it two)
		for (PatrolRecruits.Recruit one : PatrolRecruits.of(player)) {
			mates.add(new Mate(name, one.rank(), new UUID(0L, 0L), Optional.of(one.id())));
		}
		for (int i = mates.size(); i < MANY; i++) {
			mates.add(new Mate((name + i * 3) % ZFighterPatrol.NAMES, i % LEADS, new UUID(0L, 0L), Optional.empty()));
		}
		player.setAttached(SQUAD, new Squad(List.copyOf(mates), player.level().getServer().overworld().getGameTime() + STAYS, false));
		keeps(player);
	}

	/** Whether {@code player} has any of the Patrol with them. */
	public static boolean has(ServerPlayer player) {
		return player.hasAttached(SQUAD);
	}

	/** One of the Patrol, a Sergeant, goes along with {@code player} for {@link #LENT}, whoever they are (the watch's desk, {@code farwatch.hold.HoldDesks}). */
	public static boolean lend(ServerPlayer player) {
		if (has(player) || ZFighterPatrol.wanted(player)) {
			return false;
		}
		player.setAttached(SQUAD, new Squad(List.of(new Mate(player.getRandom().nextInt(ZFighterPatrol.NAMES), LEADS, new UUID(0L, 0L), Optional.empty())),
			player.level().getServer().overworld().getGameTime() + LENT, true));
		keeps(player);
		return true;
	}

	/** {@code player}'s two go home. */
	public static void home(ServerPlayer player) {
		player.removeAttached(SQUAD);
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long time = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Squad squad = player.getAttached(SQUAD);
			if (squad == null) {
				continue;
			}
			if (time > squad.until() || ZFighterPatrol.wanted(player) || !squad.lent() && ZFighterPatrol.standing(player) < LEADS) {
				home(player);
			} else {
				keeps(player);
			}
		}
	}

	/** {@code player}'s two are by them, whatever world they've gone to. */
	private static void keeps(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || player.isPassenger() || !player.onGround()) {
			return;
		}
		ServerLevel level = player.level();
		Squad squad = player.getAttached(SQUAD);
		List<Mate> mates = new ArrayList<>();
		boolean changed = false;
		for (int i = 0; i < squad.mates().size(); i++) {
			Mate mate = squad.mates().get(i);
			if (level.getEntity(mate.entity()) instanceof LivingEntity here && here.isAlive()) {
				mates.add(mate);
				continue;
			}
			for (ServerLevel other : level.getServer().getAllLevels()) {
				if (other != level && other.getEntity(mate.entity()) instanceof LivingEntity left) {
					left.discard();
				}
			}
			double a = Math.toRadians(player.getYRot() + 180.0F + (i == 0 ? 40.0F : i == 1 ? -40.0F : 0.0F));
			Vec3 at = player.position().add(-Math.sin(a) * 2.0, 0.0, Math.cos(a) * 2.0);
			LivingEntity man = make(level, at, player.getYRot(), mate.name(), mate.rank(),
				new ZFighterPatrol.Visit(player.blockPosition(), squad.until(), ZFighterPatrol.Cause.SQUAD, Optional.of(player.getUUID())));
			PatrolRecruits.Recruit own = man == null ? null : mate.recruit().map(id -> PatrolRecruits.byId(level.getServer(), id)).orElse(null);
			if (own != null) {
				PatrolRecruits.wear(man, own);
			}
			mates.add(man == null ? mate : new Mate(mate.name(), mate.rank(), man.getUUID(), mate.recruit()));
			changed |= man != null;
		}
		if (changed) {
			player.setAttached(SQUAD, new Squad(List.copyOf(mates), squad.until(), squad.lent()));
		}
	}

	private static void puff(ServerLevel level, Entity man) {
		level.sendParticles(ParticleTypes.CLOUD, man.getX(), man.getY() + 0.8, man.getZ(), 14, 0.3, 0.6, 0.3, 0.02);
	}

	/** What {@code player} hears of it from {@code man}. */
	static Component words(String what, LivingEntity man) {
		return Component.translatable("talk.jaymospowers.patrol.squad." + what + "." + man.getRandom().nextInt(2));
	}
}
