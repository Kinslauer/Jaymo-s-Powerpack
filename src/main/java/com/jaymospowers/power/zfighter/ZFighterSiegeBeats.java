package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The invasions as scenes (Andy's Z Fighter beat sheet, row R; wave 5 answers q22 to q24).
 * <ul>
 * <li><b>R1, the warning:</b> a raid is decided a day ahead. At dusk the day before, a scout rides in to the kingdom's
 * ruler (or, if a Farwatch's Patrolman is near, a patrolman's pod comes down) and gives the word; the ruler asks each
 * fighter near, in a hail, to stay. One who says yes and holds the line is thanked with standing when it's won. At
 * dusk on the night a fighter feels the spike of the army's ki up in the sky, and the kingdom gets ready: the seat's
 * bell rings, children and elders go indoors and stay in, and guards and archers man the walls (Kingdoms'
 * {@code SiegeNight}).</li>
 * <li><b>R2, the bell:</b> the siege's bar is a short, plain one; the bell carries the rest, ringing faster the worse it
 * gets (the time running out, the people cut down, nobody left standing on the line). The first wave comes down as
 * lights in the sky (your view drawn up to them), then a shot from the wall as they land.</li>
 * <li><b>R4, the fall:</b> a fallen kingdom is held: the tyrant sits on its seat and a few of his soldiers take stock
 * round it for {@link #HOLD_TICKS}. Beat him on his seat in that time and the kingdom is retaken (the defenders who
 * hurt him get their lost standing back); otherwise they leave as before. Some of the people who fled walk the road
 * to the nearest town, and tell any defender who left the line that they saw him go.</li>
 * </ul>
 */
public final class ZFighterSiegeBeats {
	static final long DAY = 24000L;
	/** Dusk (day time): when the word comes, and when the night's spike is felt. */
	static final int DUSK_FROM = 11500, DUSK_TO = 13500;
	/** A planned raid that finds nobody near its kingdom this many nights running goes elsewhere. */
	static final int MISSED_NIGHTS = 3;
	/** The scout rides in from this far; fighters this near the one asking are asked; the spike is felt this far. */
	static final double SCOUT_FROM = 56.0, ASK_NEAR = 48.0, SPIKE_FELT = 256.0, SAY_RANGE = 24.0;
	/** The messenger's scene: at most this long; he waits this long after his word; the scout rides off this long. */
	static final int MESSENGER_MOST = 2400, ASK_AFTER = 50, LEAVE_AFTER = 160, RIDE_OFF = 300;
	/** The kingdom is kept ready this often, through the night. */
	static final int READY_EVERY = 100, READY_FOR = 13000;
	/** Standing for a fighter who promised to stay and held the line. */
	static final int STAY_STANDING = 20;
	/** The bell's gap (ticks): calm, and at its worst. */
	static final int BELL_SLOW = 120, BELL_FAST = 16;
	/** The first wave's lights: how long they fall, from how high; the shot from the wall. */
	static final int LIGHTS_TICKS = 60, LIGHTS_HIGH = 90, SHOT_TICKS = 70;
	static final double SHOT_BACK = 10.0, SHOT_UP = 4.0;
	static final int LIGHT_COLOR = 0xFFD08A;
	/** The hold: how long, how many soldiers stay, how near the seat the tyrant sits, how far they roam. */
	static final long HOLD_TICKS = 3 * DAY;
	static final int HOLD_SOLDIERS = 6, FALL_SHOT = 100;
	static final double ON_SEAT = 3.0, STOCK_ROAM = 14.0;
	/** Those who fled: how many walk, when they're there, how far ahead each step, how near a runner must come. */
	static final int FLED_MOST = 4;
	static final double FLED_THERE = 20.0, FLED_STEP = 24.0, RAN_HEARD = 6.0;
	static final String MESSENGER_TAG = "jaymospowers_siege_messenger", HOLD_TAG = "jaymospowers_siege_hold", FLED_TAG = "jaymospowers_fled",
		RAN_PREFIX = "jaymospowers_ran:", FLED_TO_PREFIX = "jaymospowers_fled_to:";
	static final int WORD_COLOR = 0xE8D9B0;

	/** The raid planned for tomorrow night (overworld): seat, name, at, night, asked, stay. */
	public static final AttachmentType<CompoundTag> PLAN = AttachmentRegistry.create(JaymosPowers.id("zfighter_siege_plan"),
		builder -> builder.persistent(CompoundTag.CODEC));
	/** A fallen kingdom held by its tyrant (overworld): seat, name, until, tyrant, soldiers, defenders. */
	public static final AttachmentType<CompoundTag> HOLD = AttachmentRegistry.create(JaymosPowers.id("zfighter_siege_hold"),
		builder -> builder.persistent(CompoundTag.CODEC));

	private enum Phase { COMING, WALKING, TOLD, LEAVING }

	/** The one bringing the word, on his way in, telling it, and going. */
	private static final class Messenger {
		final ServerLevel level;
		final BlockPos seat;
		final String kingdom;
		final long started;
		@Nullable LivingEntity man;
		@Nullable AbstractHorse horse;
		@Nullable PodEntity pod;
		final boolean patrol;
		Phase phase = Phase.COMING;
		long at;

		Messenger(ServerLevel level, BlockPos seat, String kingdom, boolean patrol, long now) {
			this.level = level;
			this.seat = seat;
			this.kingdom = kingdom;
			this.patrol = patrol;
			this.started = now;
			this.at = now;
		}
	}

	private record Light(ServerLevel level, List<Vec3> spots, long start) {
	}

	private static final List<Messenger> MESSENGERS = new ArrayList<>();
	private static final List<Light> LIGHTS = new ArrayList<>();
	/** The seat being kept ready tonight, and until when. */
	private static @Nullable BlockPos readySeat;
	private static @Nullable ServerLevel readyLevel;
	private static long readyUntil;
	/** Who promised to stay for the raid that's on. */
	private static final Set<UUID> PROMISED = new HashSet<>();
	private static long lastBell;
	/** Those who fled, walking the road (rebuilt as they load). */
	private static final Set<UUID> FLED = new HashSet<>();
	private static boolean spawning;

	private ZFighterSiegeBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterSiegeBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Messenger m : MESSENGERS) {
				gone(m);
			}
			MESSENGERS.clear();
			LIGHTS.clear();
			PROMISED.clear();
			FLED.clear();
			readySeat = null;
			readyLevel = null;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (spawning) {
				return;
			}
			if (entity.entityTags().contains(MESSENGER_TAG) && MESSENGERS.stream().noneMatch(m -> m.man == entity || m.horse == entity)) {
				// a messenger from before a restart: his word was given
				entity.discard();
				return;
			}
			if (entity.entityTags().contains(HOLD_TAG) && !held(level.getServer(), entity.getUUID())) {
				// a soldier of a hold that's over
				entity.discard();
				return;
			}
			if (entity.entityTags().contains(FLED_TAG)) {
				FLED.add(entity.getUUID());
			}
		});
	}

	// ---------------------------------------------------------------- R1: the warning

	static boolean dusk(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), DAY);
		return t >= DUSK_FROM && t < DUSK_TO;
	}

	/**
	 * The raid's clock (from {@link ZFighterRaids}, once {@code next} is a day off): the word at dusk the day before, the
	 * spike and the bell at dusk on the night, then the landing once it's dark with someone near. True when the raid has
	 * landed (or gone elsewhere): the caller sets the next.
	 */
	static boolean raidTick(ServerLevel level, long now) {
		CompoundTag plan = level.getAttached(PLAN);
		if (plan == null) {
			if (!dusk(level) || ZFighterInvasions.active()) {
				return false;
			}
			ZFighterKingdoms.Settlement s = ZFighterRaids.pick(level);
			if (s == null) {
				return false;
			}
			plan = new CompoundTag();
			plan.putLong("seat", s.seat().asLong());
			plan.putString("name", s.name());
			// (tomorrow, before its dusk)
			plan.putLong("at", now + DAY - (DUSK_TO - DUSK_FROM));
			level.setAttached(PLAN, plan);
			warn(level, s.seat(), s.name(), now);
			return false;
		}
		BlockPos seat = BlockPos.of(plan.getLongOr("seat", 0L));
		String name = plan.getStringOr("name", "");
		long at = plan.getLongOr("at", 0L);
		if (now < at) {
			return false;
		}
		if (now > at + MISSED_NIGHTS * DAY) {
			// (nobody was ever near on the night: the army went elsewhere)
			level.removeAttached(PLAN);
			return true;
		}
		boolean night = plan.getBooleanOr("night", false);
		if (!night) {
			if (!dusk(level)) {
				return false;
			}
			plan = plan.copy();
			plan.putBoolean("night", true);
			level.setAttached(PLAN, plan);
			nightFalls(level, seat, now);
			return false;
		}
		if (readySeat == null) {
			// (a restart in the night: still ready)
			keepReady(level, seat, now);
		}
		if (!level.isDarkOutside()) {
			if (!dusk(level)) {
				// (the night passed with nobody near: tomorrow's dusk again)
				plan = plan.copy();
				plan.putBoolean("night", false);
				level.setAttached(PLAN, plan);
			}
			return false;
		}
		if (level.getNearestPlayer(seat.getX(), seat.getY(), seat.getZ(), ZFighterRaids.NEAR, false) == null) {
			return false;
		}
		PROMISED.clear();
		for (net.minecraft.nbt.Tag t : plan.getListOrEmpty("stay")) {
			try {
				PROMISED.add(UUID.fromString(t.asString().orElse("")));
			} catch (IllegalArgumentException ignored) {
				// (a bad entry)
			}
		}
		if (ZFighterInvasions.begin(level, seat, name)) {
			level.removeAttached(PLAN);
			return true;
		}
		return false;
	}

	/** Word comes to the kingdom at {@code seat}: a scout rides in, or (a Patrolman near) a patrolman's pod comes down. */
	private static void warn(ServerLevel level, BlockPos seat, String kingdom, long now) {
		boolean patrol = false;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(Vec3.atCenterOf(seat)) <= ZFighterRaids.NEAR * ZFighterRaids.NEAR && ZFighterPatrol.member(p)) {
				patrol = true;
			}
		}
		if (!ZFighterNpcs.villagers()) {
			// (nobody to send without MCA: the ruler, if he's about, asks; else it's felt as dread)
			Messenger m = new Messenger(level, seat, kingdom, false, now);
			told(m, now);
			return;
		}
		Messenger m = new Messenger(level, seat, kingdom, patrol && ZFighterPatrol.writCanLand(), now);
		RandomSource random = level.getRandom();
		if (m.patrol) {
			BlockPos ground = ground(level, seat, 12.0 + random.nextDouble() * 6.0, random.nextDouble() * Math.PI * 2.0);
			MESSENGERS.add(m);
			ZFighterPatrol.writLand(level, ground, pod -> {
				m.pod = pod;
				spawning = true;
				try {
					m.man = ZFighterPatrol.writMan(level, new Vec3(ground.getX() + 2.5, ground.getY(), ground.getZ() + 0.5), MESSENGER_TAG,
						"entity.jaymospowers.siege.patrolman", false);
					if (m.man != null) {
						PatrolDress.issue(m.man, 1);
					}
				} finally {
					spawning = false;
				}
				m.phase = Phase.WALKING;
				m.at = level.getGameTime();
			});
			return;
		}
		double angle = random.nextDouble() * Math.PI * 2.0;
		BlockPos start = ground(level, seat, SCOUT_FROM, angle);
		LivingEntity man;
		spawning = true;
		try {
			man = ZFighterNpcs.villager(level, Vec3.atBottomCenterOf(start), (float)Math.toDegrees(angle) + 90.0F, MESSENGER_TAG,
				"entity.jaymospowers.siege.scout", false);
		} finally {
			spawning = false;
		}
		if (man == null) {
			told(m, now);
			return;
		}
		m.man = man;
		MESSENGERS.add(m);
		Entity made = EntityTypes.HORSE.create(level, EntitySpawnReason.EVENT);
		if (made instanceof AbstractHorse horse) {
			horse.snapTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, man.getYRot(), 0.0F);
			horse.setTamed(true);
			horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			horse.setPersistenceRequired();
			horse.addTag(MESSENGER_TAG);
			m.horse = horse;
			spawning = true;
			try {
				level.addFreshEntity(horse);
			} finally {
				spawning = false;
			}
			man.startRiding(horse);
		} else {
			m.phase = Phase.WALKING;
		}
	}

	/** Open ground {@code far} from {@code seat} at {@code angle}. */
	private static BlockPos ground(ServerLevel level, BlockPos seat, double far, double angle) {
		int x = Mth.floor(seat.getX() + Math.cos(angle) * far), z = Mth.floor(seat.getZ() + Math.sin(angle) * far);
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	private static @Nullable LivingEntity ruler(ServerLevel level, BlockPos seat) {
		return KingdomsCompat.call("SiegeNight", "ruler", new Class<?>[] {ServerLevel.class, BlockPos.class}, null, level, seat) instanceof LivingEntity l ? l : null;
	}

	/** The messengers on their way in, telling it, and going. */
	private static void messengers(long now) {
		for (Iterator<Messenger> it = MESSENGERS.iterator(); it.hasNext();) {
			Messenger m = it.next();
			if (now - m.started > MESSENGER_MOST || m.phase != Phase.COMING && (m.man == null || !m.man.isAlive())) {
				gone(m);
				it.remove();
				continue;
			}
			if (m.man == null) {
				// (the patrolman's pod still coming down)
				continue;
			}
			LivingEntity ruler = ruler(m.level, m.seat);
			Vec3 to = ruler != null ? ruler.position() : Vec3.atBottomCenterOf(m.seat);
			switch (m.phase) {
				case COMING -> {
					if (m.horse == null || !m.horse.isAlive() || m.man.getVehicle() != m.horse) {
						m.phase = Phase.WALKING;
						m.at = now;
					} else if (m.horse.position().distanceToSqr(to) > 36.0) {
						m.horse.getNavigation().moveTo(to.x, to.y, to.z, 1.4);
					} else {
						m.horse.getNavigation().stop();
						m.man.stopRiding();
						m.phase = Phase.WALKING;
						m.at = now;
					}
				}
				case WALKING -> {
					if (m.man.position().distanceToSqr(to) > 9.0 && now - m.at < 600) {
						if (m.man instanceof Mob mob) {
							mob.getNavigation().moveTo(to.x, to.y, to.z, 0.8);
						}
					} else {
						if (m.man instanceof Mob mob) {
							mob.getNavigation().stop();
							if (ruler != null) {
								mob.getLookControl().setLookAt(ruler);
							}
						}
						told(m, now);
						m.phase = Phase.TOLD;
						m.at = now;
					}
				}
				case TOLD -> {
					if (now - m.at >= LEAVE_AFTER) {
						m.phase = Phase.LEAVING;
						m.at = now;
						if (m.horse != null && m.horse.isAlive()) {
							m.man.startRiding(m.horse);
						}
					}
				}
				case LEAVING -> {
					if (m.pod != null) {
						if (m.man.distanceToSqr(m.pod) > 9.0 && now - m.at < 300) {
							if (m.man instanceof Mob mob) {
								mob.getNavigation().moveTo(m.pod.getX(), m.pod.getY(), m.pod.getZ(), 0.8);
							}
						} else {
							m.man.discard();
							ZFighterPatrol.writLeave(m.level, m.pod);
							m.pod = null;
							it.remove();
						}
					} else if (now - m.at >= RIDE_OFF) {
						gone(m);
						it.remove();
					} else {
						Vec3 away = m.man.position().subtract(Vec3.atCenterOf(m.seat)).multiply(1.0, 0.0, 1.0);
						Vec3 out = m.man.position().add(away.lengthSqr() < 1.0E-3 ? new Vec3(40.0, 0.0, 0.0) : away.normalize().scale(40.0));
						if (m.horse != null && m.horse.isAlive() && m.man.getVehicle() == m.horse) {
							m.horse.getNavigation().moveTo(out.x, out.y, out.z, 1.4);
						} else if (m.man instanceof Mob mob) {
							mob.getNavigation().moveTo(out.x, out.y, out.z, 0.8);
						}
					}
				}
			}
		}
	}

	/** The messenger and his horse go (poof, out of sight); a patrolman's pod lifts off. */
	private static void gone(Messenger m) {
		if (m.man != null && m.man.isAlive()) {
			m.man.stopRiding();
			m.man.discard();
		}
		if (m.horse != null && m.horse.isAlive()) {
			m.horse.discard();
		}
		if (m.pod != null && m.pod.isAlive()) {
			ZFighterPatrol.writLeave(m.level, m.pod);
		}
	}

	/** The word is given: the messenger says it, and the ruler (or the messenger, with no ruler about) asks the fighters near to stay. */
	private static void told(Messenger m, long now) {
		LivingEntity ruler = ruler(m.level, m.seat);
		if (m.man != null) {
			ZFighterKingdoms.say(m.man, Component.translatable(m.patrol ? "siege.jaymospowers.warn.patrolman" : "siege.jaymospowers.warn.scout", m.kingdom),
				WORD_COLOR, SAY_RANGE);
		}
		LivingEntity asker = ruler != null ? ruler : m.man;
		if (asker == null) {
			// (nobody to say it: those near feel something coming)
			for (ServerPlayer p : m.level.players()) {
				if (p.distanceToSqr(Vec3.atCenterOf(m.seat)) <= ASK_NEAR * ASK_NEAR) {
					ZFighterScenes.dread(p);
				}
			}
			return;
		}
		ZFighterSagaBeats.later(ASK_AFTER, () -> {
			if (asker.isAlive()) {
				if (ruler != null) {
					ZFighterKingdoms.say(ruler, Component.translatable("siege.jaymospowers.warn.ruler"), WORD_COLOR, SAY_RANGE);
				}
				askNear(m.level, asker);
			}
		});
	}

	/** Every fighter near {@code asker} not yet asked is asked to stay. */
	private static void askNear(ServerLevel level, LivingEntity asker) {
		CompoundTag plan = level.getAttached(PLAN);
		if (plan == null || plan.getBooleanOr("night", false)) {
			return;
		}
		Set<String> asked = new HashSet<>();
		for (net.minecraft.nbt.Tag t : plan.getListOrEmpty("asked")) {
			asked.add(t.asString().orElse(""));
		}
		String kingdom = plan.getStringOr("name", "");
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.distanceToSqr(asker) > ASK_NEAR * ASK_NEAR || asked.contains(player.getStringUUID())) {
				continue;
			}
			note(level, "asked", player);
			ZFighterNpcs.ask(player, asker, Component.translatable("siege.jaymospowers.warn.ask", kingdom), List.of(
				ZFighterNpcs.Option.of("siege.jaymospowers.warn.opt.stay", true, () -> {
					note(level, "stay", player);
					ZFighterTales.tell(player, asker, Component.translatable("siege.jaymospowers.warn.thanks"));
				}),
				ZFighterNpcs.Option.of("siege.jaymospowers.warn.opt.go", true,
					() -> ZFighterTales.tell(player, asker, Component.translatable("siege.jaymospowers.warn.go")))));
		}
	}

	/** {@code player} goes on the plan's {@code list}. */
	private static void note(ServerLevel level, String list, ServerPlayer player) {
		CompoundTag plan = level.getAttached(PLAN);
		if (plan == null) {
			return;
		}
		plan = plan.copy();
		ListTag l = plan.getListOrEmpty(list).copy();
		StringTag id = StringTag.valueOf(player.getStringUUID());
		if (!l.contains(id)) {
			l.add(id);
		}
		plan.put(list, l);
		level.setAttached(PLAN, plan);
	}

	/** Dusk on the night: a fighter near feels the army's ki up in the sky, and the kingdom readies (the bell, the walls, the children in). */
	private static void nightFalls(ServerLevel level, BlockPos seat, long now) {
		Vec3 sky = Vec3.atCenterOf(seat).add(0.0, 80.0, 0.0);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(seat)) <= SPIKE_FELT * SPIKE_FELT && Powers.has(player, ZFighterPower.INSTANCE)) {
				ZFighterScenes.sense(player, sky, 0.85F, false);
			}
		}
		keepReady(level, seat, now);
		toll(level, seat, true);
		ZFighterSagaBeats.later(30, () -> toll(level, seat, true));
		ZFighterSagaBeats.later(60, () -> toll(level, seat, true));
	}

	private static void keepReady(ServerLevel level, BlockPos seat, long now) {
		readyLevel = level;
		readySeat = seat;
		readyUntil = now + READY_FOR;
	}

	private static void toll(ServerLevel level, BlockPos seat, boolean swing) {
		if (KingdomsCompat.call("SiegeNight", "toll", new Class<?>[] {ServerLevel.class, BlockPos.class, boolean.class}, null, level, seat, swing) == null
			&& !ZFighterKingdoms.present()) {
			level.playSound(null, seat, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 1.0F);
		}
	}

	// ---------------------------------------------------------------- R2: the bell and the lights

	/** The siege is on: its bell rings every so often, faster as {@code danger} (0 calm to 1 lost) rises. */
	static void bell(ServerLevel level, BlockPos seat, float danger, long now) {
		int gap = Math.round(Mth.lerp(Mth.clamp(danger, 0.0F, 1.0F), BELL_SLOW, BELL_FAST));
		if (now - lastBell >= gap) {
			lastBell = now;
			toll(level, seat, danger >= 0.5F);
		}
	}

	/** The first wave's lights fall from the sky to {@code spots}; those on the line have their view drawn up to them. */
	static void lights(ServerLevel level, BlockPos seat, List<Vec3> spots, double line) {
		if (spots.isEmpty()) {
			return;
		}
		LIGHTS.add(new Light(level, List.copyOf(spots), level.getGameTime()));
		Vec3 mid = Vec3.ZERO;
		for (Vec3 s : spots) {
			mid = mid.add(s);
		}
		mid = mid.scale(1.0 / spots.size()).add(0.0, LIGHTS_HIGH * 0.6, 0.0);
		level.playSound(null, BlockPos.containing(mid), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 6.0F, 0.5F);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(seat)) <= line * line) {
				ZFighterScenes.look(player, mid, LIGHTS_TICKS);
			}
		}
	}

	private static void lights(long now) {
		for (Iterator<Light> it = LIGHTS.iterator(); it.hasNext();) {
			Light l = it.next();
			long t = now - l.start();
			if (t >= LIGHTS_TICKS) {
				for (Vec3 s : l.spots()) {
					l.level().sendParticles(ParticleTypes.CLOUD, true, true, s.x, s.y + 0.5, s.z, 12, 0.8, 0.2, 0.8, 0.05);
				}
				it.remove();
				continue;
			}
			double share = 1.0 - t / (double)LIGHTS_TICKS;
			ParticleOptions glow = MagicFx.wisp(LIGHT_COLOR, 3.0F);
			for (Vec3 s : l.spots()) {
				double y = s.y + LIGHTS_HIGH * share;
				l.level().sendParticles(glow, true, true, s.x, y, s.z, 2, 0.15, 0.3, 0.15, 0.0);
				l.level().sendParticles(ParticleTypes.FLAME, true, true, s.x, y + 1.0, s.z, 2, 0.1, 0.4, 0.1, 0.01);
			}
		}
	}

	/** The first of them is down: a shot from the wall (behind him, toward the seat, up a little) at him landing. */
	static void landingShot(ServerLevel level, BlockPos seat, Entity first, double line) {
		Vec3 in = Vec3.atCenterOf(seat).subtract(first.position()).multiply(1.0, 0.0, 1.0);
		Vec3 camera = first.position().add(in.lengthSqr() < 1.0E-3 ? Vec3.ZERO : in.normalize().scale(SHOT_BACK)).add(0.0, SHOT_UP, 0.0);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(seat)) <= line * line) {
				ZFighterScenes.low(player, camera, first, SHOT_TICKS);
			}
		}
	}

	// ---------------------------------------------------------------- the end of a siege

	/** The army is beaten: a fighter who promised to stay and held the line is thanked with standing. */
	static void won(ServerLevel level, ZFighterKingdoms.@Nullable Settlement town, BlockPos seat, Set<UUID> stood) {
		readyUntil = 0L;
		LivingEntity ruler = ruler(level, seat);
		for (UUID id : PROMISED) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
			if (player == null || !stood.contains(id)) {
				continue;
			}
			if (town != null) {
				ZFighterKingdoms.changeReputation(player, town, STAY_STANDING);
			}
			if (ruler != null) {
				ZFighterTales.tell(player, ruler, Component.translatable("siege.jaymospowers.kept_word"));
			}
		}
		PROMISED.clear();
	}

	/**
	 * The kingdom has fallen: the tyrant ({@code boss}, or one sent now) takes its seat, and up to {@link #HOLD_SOLDIERS}
	 * of {@code invaders} stay with him (taken out of the set, so they aren't sent home). Some who fled take the road to
	 * the nearest town, remembering who left the line ({@code ran}).
	 */
	static void fallen(ServerLevel level, BlockPos seat, String kingdom, ZFighterKingdoms.@Nullable Settlement town, @Nullable UUID boss,
		Set<UUID> invaders, Set<UUID> ran, Set<UUID> defenders, double line) {
		readyUntil = 0L;
		PROMISED.clear();
		if (level != level.getServer().overworld()) {
			return;
		}
		ZFighterRogue tyrant = boss != null && level.getEntity(boss) instanceof ZFighterRogue r && r.isAlive() ? r : null;
		if (tyrant == null) {
			tyrant = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
			if (tyrant == null) {
				return;
			}
			BlockPos at = ground(level, seat, 4.0, level.getRandom().nextDouble() * Math.PI * 2.0);
			tyrant.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			tyrant.become(ZFighterRogue.TYRANT, Component.translatable("entity.jaymospowers.rogue_fighter.tyrant."
				+ ZFighterRaids.TYRANTS[level.getRandom().nextInt(ZFighterRaids.TYRANTS.length)]));
			tyrant.kingdom = kingdom;
			tyrant.addTag(HOLD_TAG);
			tyrant.setPersistenceRequired();
			CompoundTag hold = new CompoundTag();
			hold.putString("tyrant", tyrant.getUUID().toString());
			level.setAttached(HOLD, hold);
			level.addFreshEntity(tyrant);
			ZFighterRaids.wreathed(tyrant);
		} else {
			invaders.remove(tyrant.getUUID());
			tyrant.removeTag(ZFighterInvasions.TAG);
			tyrant.addTag(HOLD_TAG);
			tyrant.setPersistenceRequired();
		}
		ListTag soldiers = new ListTag();
		for (UUID id : new ArrayList<>(invaders)) {
			if (soldiers.size() >= HOLD_SOLDIERS) {
				break;
			}
			if (id.equals(boss) || !(level.getEntity(id) instanceof Mob mob) || !mob.isAlive()) {
				continue;
			}
			invaders.remove(id);
			mob.removeTag(ZFighterInvasions.TAG);
			mob.addTag(HOLD_TAG);
			mob.setTarget(null);
			soldiers.add(StringTag.valueOf(id.toString()));
		}
		CompoundTag hold = new CompoundTag();
		hold.putLong("seat", seat.asLong());
		hold.putString("name", kingdom);
		hold.putLong("until", level.getGameTime() + HOLD_TICKS);
		hold.putString("tyrant", tyrant.getUUID().toString());
		hold.put("soldiers", soldiers);
		ListTag stood = new ListTag();
		for (UUID id : defenders) {
			stood.add(StringTag.valueOf(id.toString()));
		}
		hold.put("defenders", stood);
		level.setAttached(HOLD, hold);
		// (the fall, seen: the tyrant on the seat)
		Vec3 camera = Vec3.atBottomCenterOf(seat).add(5.0, 1.2, 5.0);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(seat)) <= (line + 96.0) * (line + 96.0)) {
				ZFighterScenes.low(player, camera, tyrant, FALL_SHOT);
			}
		}
		if (town != null) {
			flee(level, town, ran);
		}
	}

	/** Some of the town's grown folk take the road to the nearest other town, remembering who ran. */
	private static void flee(ServerLevel level, ZFighterKingdoms.Settlement town, Set<UUID> ran) {
		ZFighterKingdoms.Settlement to = null;
		double best = Double.MAX_VALUE;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(level.getServer())) {
			if (s.seat().equals(town.seat()) || "BARBARIAN".equals(s.type())) {
				continue;
			}
			double d = s.seat().distSqr(town.seat());
			if (d < best) {
				best = d;
				to = s;
			}
		}
		if (to == null) {
			return;
		}
		int n = 0;
		for (Villager v : ZFighterKingdoms.people(level, town)) {
			if (n >= FLED_MOST) {
				break;
			}
			if (!v.isAlive() || v.isBaby()) {
				continue;
			}
			v.addTag(FLED_TAG);
			v.addTag(FLED_TO_PREFIX + to.seat().asLong());
			v.addTag(ZFighterPotentialRite.LED_TAG);
			for (UUID id : ran) {
				v.addTag(RAN_PREFIX + id);
			}
			FLED.add(v.getUUID());
			n++;
		}
	}

	/** Whether a tyrant holds the kingdom at {@code seat}, or means to come for it. */
	public static boolean heldAt(ServerLevel level, BlockPos seat) {
		for (CompoundTag tag : new CompoundTag[] {level.getServer().overworld().getAttached(HOLD), level.getServer().overworld().getAttached(PLAN)}) {
			if (tag != null && tag.getLongOr("seat", 0L) == seat.asLong()) {
				return true;
			}
		}
		return false;
	}

	private static boolean held(MinecraftServer server, UUID id) {
		CompoundTag hold = server.overworld().getAttached(HOLD);
		if (hold == null) {
			return false;
		}
		if (id.toString().equals(hold.getStringOr("tyrant", ""))) {
			return true;
		}
		return hold.getListOrEmpty("soldiers").contains(StringTag.valueOf(id.toString()));
	}

	/**
	 * The tyrant of a held kingdom fell (from {@link ZFighterRaids#defeated}): the kingdom is retaken, his soldiers flee, and
	 * the defenders who hurt him get back the standing the fall cost them.
	 */
	static void retaken(ServerLevel level, ZFighterRogue tyrant) {
		CompoundTag hold = level.getServer().overworld().getAttached(HOLD);
		if (hold == null || !tyrant.getUUID().toString().equals(hold.getStringOr("tyrant", ""))) {
			return;
		}
		ServerLevel overworld = level.getServer().overworld();
		BlockPos seat = BlockPos.of(hold.getLongOr("seat", 0L));
		String name = hold.getStringOr("name", "");
		leave(overworld, hold);
		ZFighterKingdoms.Settlement town = null;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(level.getServer())) {
			if (s.seat().equals(seat)) {
				town = s;
			}
		}
		for (net.minecraft.nbt.Tag t : hold.getListOrEmpty("defenders")) {
			ServerPlayer player;
			try {
				player = level.getServer().getPlayerList().getPlayer(UUID.fromString(t.asString().orElse("")));
			} catch (IllegalArgumentException e) {
				continue;
			}
			if (player == null || !tyrant.hurtBy.containsKey(player.getUUID())) {
				continue;
			}
			if (town != null) {
				ZFighterKingdoms.changeReputation(player, town, ZFighterInvasions.STANDING_LOSS);
			}
			player.sendSystemMessage(Component.translatable("siege.jaymospowers.retaken", name).withStyle(ChatFormatting.GOLD));
		}
		toll(overworld, seat, true);
		ZFighterSagaBeats.later(30, () -> toll(overworld, seat, true));
	}

	/** The hold is over: its soldiers go (smoke), and the seat is free. */
	private static void leave(ServerLevel level, CompoundTag hold) {
		level.removeAttached(HOLD);
		List<String> ids = new ArrayList<>();
		ids.add(hold.getStringOr("tyrant", ""));
		for (net.minecraft.nbt.Tag t : hold.getListOrEmpty("soldiers")) {
			ids.add(t.asString().orElse(""));
		}
		for (String s : ids) {
			try {
				Entity e = level.getEntity(UUID.fromString(s));
				if (e != null && e.isAlive()) {
					level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 1.0, e.getZ(), 8, 0.3, 0.5, 0.3, 0.05);
					e.discard();
				}
			} catch (IllegalArgumentException ignored) {
				// (a bad entry)
			}
		}
	}

	/** The held seat: the tyrant sits on it and stays near it; his soldiers take stock round it; three days and they go. */
	private static void hold(ServerLevel level, long now) {
		CompoundTag hold = level.getAttached(HOLD);
		if (hold == null) {
			return;
		}
		if (now >= hold.getLongOr("until", 0L)) {
			leave(level, hold);
			return;
		}
		BlockPos seat = BlockPos.of(hold.getLongOr("seat", 0L));
		Vec3 c = Vec3.atBottomCenterOf(seat);
		try {
			if (level.getEntity(UUID.fromString(hold.getStringOr("tyrant", ""))) instanceof ZFighterRogue tyrant && tyrant.isAlive()) {
				if (tyrant.getTarget() != null) {
					if (tyrant.isPassenger()) {
						KingdomsCompat.call("GroundSeats", "standUp", new Class<?>[] {Mob.class}, null, tyrant);
					}
				} else if (!tyrant.isPassenger()) {
					if (tyrant.position().distanceToSqr(c) > ON_SEAT * ON_SEAT) {
						tyrant.getNavigation().moveTo(c.x, c.y, c.z, 0.8);
					} else {
						tyrant.getNavigation().stop();
						KingdomsCompat.call("GroundSeats", "sitDown", new Class<?>[] {Mob.class, Vec3.class}, false, tyrant, c.add(4.0, 0.0, 0.0));
					}
				}
			}
		} catch (IllegalArgumentException ignored) {
			// (a bad entry)
		}
		if (now % 100 != 0) {
			return;
		}
		RandomSource random = level.getRandom();
		for (net.minecraft.nbt.Tag t : hold.getListOrEmpty("soldiers")) {
			try {
				if (level.getEntity(UUID.fromString(t.asString().orElse(""))) instanceof Mob mob && mob.isAlive() && mob.getTarget() == null) {
					double a = random.nextDouble() * Math.PI * 2.0, r = 3.0 + random.nextDouble() * STOCK_ROAM;
					BlockPos to = ground(level, seat, r, a);
					mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.7);
				}
			} catch (IllegalArgumentException ignored) {
				// (a bad entry)
			}
		}
	}

	// ---------------------------------------------------------------- those who fled

	private static void fled(MinecraftServer server) {
		ServerLevel level = server.overworld();
		for (Iterator<UUID> it = FLED.iterator(); it.hasNext();) {
			Entity e = level.getEntity(it.next());
			if (e == null) {
				continue;
			}
			if (!e.isAlive() || !(e instanceof Mob mob)) {
				it.remove();
				continue;
			}
			BlockPos to = null;
			boolean ran = false;
			for (String tag : List.copyOf(e.entityTags())) {
				if (tag.startsWith(FLED_TO_PREFIX)) {
					try {
						to = BlockPos.of(Long.parseLong(tag.substring(FLED_TO_PREFIX.length())));
					} catch (NumberFormatException ignored) {
						e.removeTag(tag);
					}
				} else if (tag.startsWith(RAN_PREFIX)) {
					ran = true;
				}
			}
			if (to != null) {
				Vec3 there = Vec3.atBottomCenterOf(to);
				Vec3 way = there.subtract(e.position()).multiply(1.0, 0.0, 1.0);
				if (way.lengthSqr() <= FLED_THERE * FLED_THERE) {
					// (there: they settle in)
					e.removeTag(FLED_TO_PREFIX + to.asLong());
					e.removeTag(ZFighterPotentialRite.LED_TAG);
					mob.getNavigation().stop();
				} else if (mob.getNavigation().isDone() || e.tickCount % 200 == 0) {
					Vec3 step = e.position().add(way.normalize().scale(Math.min(FLED_STEP, way.length())));
					int x = Mth.floor(step.x), z = Mth.floor(step.z);
					mob.getNavigation().moveTo(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0.6);
				}
			}
			if (ran) {
				for (ServerPlayer player : level.players()) {
					if (player.distanceToSqr(e) <= RAN_HEARD * RAN_HEARD && e.entityTags().contains(RAN_PREFIX + player.getUUID())) {
						e.removeTag(RAN_PREFIX + player.getUUID());
						mob.getLookControl().setLookAt(player);
						ZFighterTales.tell(player, e, Component.translatable("siege.jaymospowers.fled.ran." + level.getRandom().nextInt(3)));
					}
				}
			}
			if (to == null && !ran) {
				e.removeTag(FLED_TAG);
				it.remove();
			}
		}
	}

	// ---------------------------------------------------------------- the tick

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!LIGHTS.isEmpty() && now % 2 == 0) {
			lights(now);
		}
		if (now % 10 == 0 && !MESSENGERS.isEmpty()) {
			messengers(now);
		}
		if (now % 20 == 0) {
			hold(server.overworld(), now);
		}
		if (now % 40 == 0) {
			if (!FLED.isEmpty()) {
				fled(server);
			}
			// (a fighter who comes near the ruler before the night is asked too)
			CompoundTag plan = server.overworld().getAttached(PLAN);
			if (plan != null && !plan.getBooleanOr("night", false)) {
				ServerLevel level = server.overworld();
				LivingEntity ruler = ruler(level, BlockPos.of(plan.getLongOr("seat", 0L)));
				if (ruler != null && MESSENGERS.isEmpty()) {
					askNear(level, ruler);
				}
			}
		}
		if (readySeat != null && readyLevel != null && now % READY_EVERY == 0) {
			if (now >= readyUntil) {
				readySeat = null;
				readyLevel = null;
			} else {
				KingdomsCompat.call("SiegeNight", "ready", new Class<?>[] {ServerLevel.class, BlockPos.class, long.class}, false, readyLevel, readySeat,
					readyLevel.getGameTime() + READY_EVERY + 40L);
			}
		}
	}
}
