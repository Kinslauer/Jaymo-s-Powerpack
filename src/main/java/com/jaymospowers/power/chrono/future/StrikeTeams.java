package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.world.SkySpringFeature;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The drop-pod strike teams (Black Panther track r7, after the Black Panther Mod's pod strike; our own future's people).
 * From the Dread world tier on ({@link SkySpringFeature#dread}), now and then at night, a single pod comes down near a
 * player on the Overworld (the Patrol's landing, {@link ZFighterPatrol#dropPod}) and a strike team out of the ruined
 * future steps out: {@link #MEN} Frostborn troopers in their Rigs ({@link FutureTroopers#make}) or the Tinkerer's
 * androids ({@link FutureAndroid}), and {@link #DRONES} sentry drones ({@link SentryDrone}) whose shots are charged, never
 * free. Each of the men carries {@link #GRENADES} shock grenades and lobs one at its foe now and then; it bursts after a
 * short fuse or where it lands, in a ring of cold light that shocks whoever stands in it (hurt, stunned and slowed).
 * They fight whatever they find, as in the ruins. The empty pod lifts away after {@link #LIFT_TICKS}; a team still
 * standing after {@link #TEAM_TICKS} is gone. Test: {@code /powerdebug future strike}.
 */
public final class StrikeTeams {
	// ---- tuning ----
	/** How often players are looked over (ticks), the chance each time, and the least wait between two teams (ticks: three days). */
	static final int LOOK_TICKS = 1200;
	static final float CHANCE = 0.05F;
	static final long GAP_TICKS = 72000L;
	/** Only from this time of night to this. */
	static final long DUSK = 13000L, LATE = 21000L;
	/** How far from the player the pod comes down. */
	static final int LAND_MIN = 24, LAND_MAX = 40;
	/** A team: its men, its drones, and how high over the pod the drones start. */
	static final int MEN = 3, DRONES = 2;
	static final double DRONE_START = 3.0;
	/** The share of teams that are troopers (the rest androids). */
	static final float TROOPER_SHARE = 0.6F;
	/** The pod lifts off this long after it lands; the team is gone this long after (ticks). */
	static final int LIFT_TICKS = 60, TEAM_TICKS = 6000;
	/** Grenades: each man's, and a throw at most this often (ticks), at a foe this near and no nearer. */
	static final int GRENADES = 2, GRENADE_GAP = 160;
	static final double GRENADE_MIN = 5.0, GRENADE_MAX = 16.0;
	/** A grenade's fuse (ticks), its throw speed, the shock's reach, harm, stun and slowness (ticks). */
	static final int FUSE = 50;
	static final float THROW_SPEED = 0.9F;
	static final double SHOCK_RADIUS = 3.0;
	static final float SHOCK_DAMAGE = 4.0F;
	static final int STUN_TICKS = 30, SLOW_TICKS = 60;
	/** The shock's cold light. */
	static final int SHOCK = 0x9FE8FF;

	/** On a strike team's men, drones and pod (left over after a restart, they go). */
	static final String TAG = "jaymospowers.strike_team";
	/** When the last team came (overworld game time). Saved. */
	static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosPowers.id("strike_team_last"), b -> b.persistent(Codec.LONG));
	/** What a grenade looks like in flight. */
	static final Identifier LOOK = JaymosPowers.id("ki_cell");

	/** A team on the ground. */
	private static final class Team {
		final ServerLevel level;
		final List<UUID> members = new ArrayList<>();
		final Map<UUID, Integer> grenades = new HashMap<>();
		final Map<UUID, Long> nextThrow = new HashMap<>();
		@Nullable PodEntity pod;
		long liftAt = Long.MAX_VALUE, until = Long.MAX_VALUE;
		boolean landed;

		Team(ServerLevel level) {
			this.level = level;
		}
	}

	/** A grenade in the air. */
	private static final class Grenade {
		final Snowball ball;
		final @Nullable LivingEntity thrower;
		Vec3 last;
		int age;

		Grenade(Snowball ball, @Nullable LivingEntity thrower) {
			this.ball = ball;
			this.thrower = thrower;
			this.last = ball.position();
		}
	}

	private static final List<Team> TEAMS = new ArrayList<>();
	private static final List<Grenade> GRENADES_OUT = new ArrayList<>();

	private StrikeTeams() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(StrikeTeams::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TEAMS.clear();
			GRENADES_OUT.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !tracked(entity)) {
				entity.discard();
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("powerdebug")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("future").then(Commands.literal("strike").executes(c -> {
				// a pod comes down near you now, whatever the tier or the hour (for testing)
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!land(player.level(), player)) {
					c.getSource().sendFailure(Component.literal("No ground for a pod near you."));
					return 0;
				}
				c.getSource().sendSuccess(() -> Component.literal("A pod is coming down."), false);
				return 1;
			})))));
	}

	/** {@code e} is one of a strike team (a man, a drone, the pod). */
	public static boolean member(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	private static boolean tracked(Entity e) {
		for (Team team : TEAMS) {
			if (team.pod == e || team.members.contains(e.getUUID())) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % LOOK_TICKS == 0) {
			look(server.overworld());
		}
		if (!GRENADES_OUT.isEmpty()) {
			grenades();
		}
		if (!TEAMS.isEmpty() && t % 10 == 0) {
			teams();
		}
	}

	// ---- coming down ---------------------------------------------------------------------------------------------------

	/** Now and then at night after Dread, a pod comes down near someone. */
	private static void look(ServerLevel level) {
		if (!SkySpringFeature.dread() || !TEAMS.isEmpty()) {
			return;
		}
		long time = level.getDefaultClockTime() % 24000L;
		long now = level.getGameTime();
		if (time < DUSK || time > LATE || now - level.getAttachedOrElse(LAST, Long.MIN_VALUE / 2) < GAP_TICKS) {
			return;
		}
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && random.nextFloat() < CHANCE && land(level, player)) {
				level.setAttached(LAST, now);
				return;
			}
		}
	}

	/** A pod starts down a little way off {@code player}. True if there was ground for it. */
	static boolean land(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 12; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = LAND_MIN + random.nextDouble() * (LAND_MAX - LAND_MIN);
			int x = (int)Math.floor(player.getX() + Math.cos(angle) * distance), z = (int)Math.floor(player.getZ() + Math.sin(angle) * distance);
			BlockPos ground = ZFighterSpace.surface(level, x, z);
			if (ground == null) {
				continue;
			}
			Team team = new Team(level);
			TEAMS.add(team);
			team.pod = ZFighterPatrol.dropPod(level, ground, pod -> stepOut(team, pod));
			team.pod.addTag(TAG);
			level.playSound(null, ground.getX(), ground.getY() + 30, ground.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 3.0F, 0.5F);
			return true;
		}
		return false;
	}

	/** The pod is down: the team steps out. */
	private static void stepOut(Team team, PodEntity pod) {
		ServerLevel level = team.level;
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		team.landed = true;
		team.liftAt = now + LIFT_TICKS;
		team.until = now + TEAM_TICKS;
		boolean troopers = random.nextFloat() < TROOPER_SHARE;
		Vec3 at = pod.position();
		for (int i = 0; i < MEN; i++) {
			double angle = Math.PI * 2.0 * i / MEN;
			Vec3 spot = at.add(Math.cos(angle) * 2.0, 0.0, Math.sin(angle) * 2.0);
			Mob man = troopers ? FutureTroopers.make(level, spot, (float)Math.toDegrees(angle)) : android(level, spot);
			if (man != null) {
				man.addTag(TAG);
				team.members.add(man.getUUID());
				team.grenades.put(man.getUUID(), GRENADES);
			}
		}
		for (int i = 0; i < DRONES; i++) {
			SentryDrone drone = FutureMachines.SENTRY_DRONE.create(level, EntitySpawnReason.EVENT);
			if (drone == null) {
				continue;
			}
			drone.snapTo(at.x + (i == 0 ? -1.0 : 1.0), at.y + DRONE_START, at.z, random.nextFloat() * 360.0F, 0.0F);
			drone.addTag(TAG);
			team.members.add(drone.getUUID());
			level.addFreshEntity(drone);
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, 30, 1.0, 0.6, 1.0, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 1.2F, 0.6F);
	}

	private static @Nullable Mob android(ServerLevel level, Vec3 at) {
		FutureAndroid android = FutureMachines.ANDROID.create(level, EntitySpawnReason.EVENT);
		if (android == null) {
			return null;
		}
		android.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		android.outfit(level);
		android.setPersistenceRequired();
		return level.addFreshEntity(android) ? android : null;
	}

	// ---- on the ground --------------------------------------------------------------------------------------------------

	/** Every half second: the pod lifts off when it's time, the men throw grenades, and a spent or out-of-time team is gone. */
	private static void teams() {
		for (Iterator<Team> it = TEAMS.iterator(); it.hasNext();) {
			Team team = it.next();
			ServerLevel level = team.level;
			long now = level.getGameTime();
			if (!team.landed) {
				if (team.pod == null || team.pod.isRemoved()) {
					it.remove();
				}
				continue;
			}
			if (team.pod != null && now >= team.liftAt) {
				if (!team.pod.isRemoved()) {
					team.pod.removeTag(TAG);
					ZFighterPatrol.liftOff(level, team.pod);
				}
				team.pod = null;
			}
			List<Entity> alive = new ArrayList<>();
			for (UUID id : team.members) {
				Entity e = level.getEntity(id);
				if (e != null && e.isAlive()) {
					alive.add(e);
				}
			}
			if (alive.isEmpty() && team.pod == null) {
				it.remove();
				continue;
			}
			if (now >= team.until) {
				for (Entity e : alive) {
					level.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY() + 1.0, e.getZ(), 12, 0.3, 0.6, 0.3, 0.05);
					e.discard();
				}
				it.remove();
				continue;
			}
			for (Entity e : alive) {
				if (e instanceof Mob man && !(e instanceof SentryDrone)) {
					throwAt(level, team, man, now);
				}
			}
		}
	}

	/** {@code man} lobs a shock grenade at its foe, if it has one left and the foe is in reach and in sight. */
	private static void throwAt(ServerLevel level, Team team, Mob man, long now) {
		LivingEntity foe = man.getTarget();
		int left = team.grenades.getOrDefault(man.getUUID(), 0);
		if (foe == null || !foe.isAlive() || left <= 0 || now < team.nextThrow.getOrDefault(man.getUUID(), 0L)) {
			return;
		}
		double d = man.distanceTo(foe);
		if (d < GRENADE_MIN || d > GRENADE_MAX || !man.hasLineOfSight(foe)) {
			return;
		}
		ItemStack look = BuiltInRegistries.ITEM.getOptional(LOOK).map(ItemStack::new).orElseGet(() -> new ItemStack(Items.SNOWBALL));
		Snowball ball = new Snowball(level, man, look);
		Vec3 eye = man.getEyePosition();
		ball.setPos(eye.x, eye.y - 0.2, eye.z);
		Vec3 to = foe.position().subtract(eye);
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		ball.shoot(to.x, to.y + flat * 0.35, to.z, THROW_SPEED, 2.0F);
		level.addFreshEntity(ball);
		man.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, man.getX(), man.getEyeY(), man.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.HOSTILE, 0.7F, 0.6F);
		GRENADES_OUT.add(new Grenade(ball, man));
		team.grenades.put(man.getUUID(), left - 1);
		team.nextThrow.put(man.getUUID(), now + GRENADE_GAP);
	}

	// ---- shock grenades ----------------------------------------------------------------------------------------------------

	/** Grenades burst where they land, or in the air once their fuse is out. */
	private static void grenades() {
		List<Grenade> bursting = new ArrayList<>();
		GRENADES_OUT.removeIf(g -> {
			if (g.ball.isRemoved() || ++g.age >= FUSE) {
				if (!g.ball.isRemoved()) {
					g.last = g.ball.position();
					g.ball.discard();
				}
				bursting.add(g);
				return true;
			}
			g.last = g.ball.position();
			if (g.age % 4 == 0 && g.ball.level() instanceof ServerLevel level) {
				level.sendParticles(MagicFx.spark(SHOCK, 0.4F), g.last.x, g.last.y, g.last.z, 1, 0.02, 0.02, 0.02, 0.0);
			}
			return false;
		});
		for (Grenade g : bursting) {
			if (g.ball.level() instanceof ServerLevel level) {
				shock(level, g.last, g.thrower);
			}
		}
	}

	/** A shock: a ring of cold light, arcs out from it, and whoever stands in it is hurt, stunned and slowed. */
	static void shock(ServerLevel level, Vec3 at, @Nullable LivingEntity thrower) {
		MagicFx.ring(level, at, (float)SHOCK_RADIUS, SHOCK);
		MagicFx.blast(level, at, 1.0F, SHOCK);
		RandomSource random = level.getRandom();
		for (int i = 0; i < 5; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			Vec3 end = at.add(Math.cos(angle) * SHOCK_RADIUS, random.nextDouble() * 1.2, Math.sin(angle) * SHOCK_RADIUS);
			MagicFx.bolt(level, at, end, 0.05F, SHOCK, 4);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 0.8F, 1.8F);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SHOCK_RADIUS),
			e -> e.isAlive() && !e.isSpectator() && !member(e) && e.position().distanceTo(at) <= SHOCK_RADIUS + 0.5)) {
			victim.hurtServer(level, thrower != null ? level.damageSources().mobAttack(thrower) : level.damageSources().magic(), SHOCK_DAMAGE);
			DarktideStatus.stun(victim, STUN_TICKS);
			victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 1), thrower);
		}
	}
}
