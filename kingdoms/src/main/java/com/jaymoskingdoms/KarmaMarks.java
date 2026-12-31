package com.jaymoskingdoms;

import com.jaymoskingdoms.world.animals.Crow;
import com.jaymoskingdoms.world.animals.FieldCrows;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Your deeds show on you (Andy's picks A1 and A2, 2026-12-03, after Fable III's morphing hero). {@link Karma} stays hidden:
 * no bar, no number. What shows is its stage: each of its three weights, and {@link Purity}'s coarseness, in three stages
 * ({@link #stage}: a quarter, a half and three quarters of the way), each fading back as the dark ebbs. A mixed life shows
 * each weight's marks at once.
 * <ul>
 * <li><b>On the face</b> (and the hands, which is all you see of it in first person): light warms the skin and clears the
 * eyes; blood greys it and rings the eyes dark; malice turns it sallow, the brow low and the eyes narrow; an impure life
 * coarsens it, a flush and broken veins ({@code client.KarmaLook}). A full mask hides all of it ({@link Identities#masked}).</li>
 * <li><b>Around you</b> (Andy: "only crows for blood and calm animals for light", nothing for malice): by day under the
 * open sky a crow for each stage of blood wheels high over you ({@link Crow#shadow}); light calms beasts and birds, so
 * herd animals don't bolt at your step or your scent from the first stage ({@link #calms}), the carrion birds don't
 * scatter from the second, and even the shy deer let you near at the third ({@link ShyDeer}).</li>
 * <li><b>Folk read it</b> (A2), before a word is said: each dark stage that shows starts their tension on the hail wheel
 * a step higher ({@link #lean}, {@link Hails}), and the second stage of light and up a step lower. Under a full mask they
 * read the mask (a masked stranger: one step), though the crows still give the blood away. Children hide behind a grown
 * villager from the second stage of blood (or from anyone they find frightening, {@link Opinions}); shopkeepers keep their
 * eyes on you and their counter from the second stage of malice; dogs growl at you from the third stage of blood. Folk who
 * find you frightening step out of your way; children who find you funny trail after you.</li>
 * </ul>
 * The stages are synced to every client ({@link #MARKS}), which is what draws them; the Karma under them never is.
 */
public final class KarmaMarks {
	// ---- tuning ----------------------------------------------------------------------------------------------------
	/** The three stages, as shares of {@link Karma#MOST}. */
	static final float[] AT = {0.25F, 0.5F, 0.75F};
	/** How often (ticks) each player's marks are read and the world answers them. */
	static final int EVERY = 20;
	/** Tension: the most the dark puts on before a word is said (under squaring up), and what a full mask puts on. */
	static final float LEAN_MOST = 3.0F, MASKED = 1.0F;
	/** Crows: how high and wide they wheel (and how far ahead of themselves they're sent round), how far off they come in, and how far a shadowed player may get before they give up. */
	public static final double CROW_HIGH = 14.0, CROW_RADIUS = 7.0, CROW_LEAD = 1.2;
	static final double CROW_COME = 28.0, CROW_COME_SPREAD = 16.0, CROW_REACH = 64.0;
	/** Children: how near a marked player must be to be hidden from (or trailed), how near a grown villager must be to hide behind. */
	static final double CHILD_RANGE = 12.0, BEHIND_RANGE = 16.0;
	/** A trailing child keeps this near, and trails for at most this long (ticks) before it loses interest for {@link #TRAIL_REST}. */
	static final double TRAIL_NEAR = 3.0;
	static final long TRAIL_TICKS = 20L * 30L, TRAIL_REST = 20L * 120L;
	/** Grown folk this near ahead of a walking player who frightens them step this far aside; a walk is this far in a second. */
	static final double WAY_NEAR = 3.0, WAY_ASIDE = 2.5, WALKING = 1.5;
	/** Shopkeepers: how near they keep their eyes on you, and how long (ticks) after you're gone. */
	static final double WATCH_RANGE = 8.0;
	static final long WATCH_TICKS = 60L;
	/** Dogs: how near they growl, and how often each. */
	static final double GROWL_RANGE = 12.0;
	static final long GROWL_EVERY = 100L;
	/** Lines for a shopkeeper who has their eye on you. */
	static final int WATCH_LINES = 4;

	/** Each weight's stage in two bits: light, blood, malice, coarse. Synced to every client, not saved (read from Karma). */
	public static final AttachmentType<Integer> MARKS = AttachmentRegistry.create(JaymosKingdoms.id("karma_marks"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int LIGHT = 0, BLOOD = 2, MALICE = 4, COARSE = 6;

	/** Shopkeeper → who they watch, till when. Not kept. */
	private record Watch(UUID player, long until) {
	}

	private static final Map<Villager, Watch> WATCHING = new HashMap<>();
	/** Shopkeeper + player → the day they last said so. Dog → the next time it may growl. Child → till when it trails, and when it may again. Player → where they were. */
	private static final Map<String, Long> SAID = new HashMap<>();
	private static final Map<UUID, Long> GROWLED = new HashMap<>();
	private static final Map<UUID, long[]> TRAILING = new HashMap<>();
	private static final Map<UUID, Vec3> WAS = new HashMap<>();

	private KarmaMarks() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("karma marks attachment: {}", MARKS);
		ServerTickEvents.END_SERVER_TICK.register(KarmaMarks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WAS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WATCHING.clear();
			SAID.clear();
			GROWLED.clear();
			TRAILING.clear();
			WAS.clear();
		});
	}

	// ---- reading (either side) ---------------------------------------------------------------------------------------

	/** The stage (0 to 3) {@code value} of a meter that tops out at {@link Karma#MOST} shows. */
	public static int stage(float value) {
		int s = 0;
		for (float at : AT) {
			if (value >= at * Karma.MOST) {
				s++;
			}
		}
		return s;
	}

	/** {@code e}'s stage of {@code which} ({@link #LIGHT}, {@link #BLOOD}, {@link #MALICE}, {@link #COARSE}), as last synced. */
	public static int stage(Entity e, int which) {
		Integer marks = e.getAttached(MARKS);
		return marks == null ? 0 : marks >> which & 3;
	}

	/** {@code player}'s marks, worked out now (server). */
	static int marks(ServerPlayer player) {
		Karma.State k = Karma.state(player);
		return stage(k.light()) << LIGHT | stage(k.blood()) << BLOOD | stage(k.malice()) << MALICE | stage(Purity.MOST - Purity.purity(player)) << COARSE;
	}

	/** Blood that shows to folk: a mask hides the face, but not the crows. */
	public static int seenBlood(ServerPlayer p) {
		return stage(p, BLOOD);
	}

	/** Malice that shows to folk (none under a full mask). */
	public static int seenMalice(ServerPlayer p) {
		return Identities.masked(p) ? 0 : stage(p, MALICE);
	}

	/** Light that shows to folk (none under a full mask). */
	public static int seenLight(ServerPlayer p) {
		return Identities.masked(p) ? 0 : stage(p, LIGHT);
	}

	/** A coarse face that shows to folk (none under a full mask). */
	public static int seenCoarse(ServerPlayer p) {
		return Identities.masked(p) ? 0 : stage(p, COARSE);
	}

	/** Light calms the beasts: {@code player}'s light is at least {@code stage} (beasts don't care about masks). */
	public static boolean calms(@Nullable Entity player, int stage) {
		return player instanceof Player && stage(player, LIGHT) >= stage;
	}

	/**
	 * (Hails) How much tension {@code who} starts at with {@code p} before a word is said: a step for each dark stage that
	 * shows (at most {@link #LEAN_MOST}), a step less from the second stage of light; under a full mask, the mask's step
	 * and the crows'. A guard who finds them frightening is a step warier ({@link Opinions#wary}).
	 */
	static float lean(ServerPlayer p, LivingEntity who) {
		float lean;
		if (Identities.masked(p)) {
			lean = Math.min(LEAN_MOST, Math.max(MASKED, seenBlood(p)));
		} else {
			lean = Math.min(LEAN_MOST, stage(p, BLOOD) + stage(p, MALICE)) - (stage(p, LIGHT) >= 2 ? 1.0F : 0.0F);
		}
		// (never past where they'd square up: that takes words)
		return Math.min(LEAN_MOST, lean + Opinions.wary(who, p));
	}

	// ---- every so often -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		watch();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((tick + player.getId()) % EVERY != 0L) {
				continue;
			}
			int marks = player.isSpectator() ? 0 : marks(player);
			Integer was = player.getAttached(MARKS);
			if (marks == 0 && was != null) {
				player.removeAttached(MARKS);
			} else if (marks != 0 && (was == null || was != marks)) {
				player.setAttached(MARKS, marks);
			}
			if (!player.isAlive() || player.isSpectator() || player.isCreative()) {
				continue;
			}
			ServerLevel level = player.level();
			Vec3 before = WAS.put(player.getUUID(), player.position());
			Vec3 walk = before == null ? Vec3.ZERO : player.position().subtract(before).multiply(1.0, 0.0, 1.0);
			int blood = stage(player, BLOOD);
			if (blood > 0 && (tick / EVERY + player.getId()) % 5 == 0) {
				crows(level, player, blood);
			}
			if (blood >= 3) {
				dogs(level, player);
			}
			if (seenMalice(player) >= 2) {
				shopkeepers(level, player);
			}
			folk(level, player, walk);
		}
	}

	// ---- crows -----------------------------------------------------------------------------------------------------------

	/** By day under the open sky, a crow over {@code player} for each stage of blood. */
	private static void crows(ServerLevel level, ServerPlayer player, int blood) {
		if (Crow.TYPE == null || !FieldCrows.daylight(level) || !level.canSeeSky(player.blockPosition().above())) {
			return;
		}
		List<Crow> over = level.getEntitiesOfClass(Crow.class, player.getBoundingBox().inflate(CROW_REACH), c -> player.getUUID().equals(c.shadowing()));
		for (int stage = over.size() + 1; stage <= blood; stage++) {
			Crow crow = Crow.TYPE.create(level, EntitySpawnReason.EVENT);
			if (crow == null) {
				return;
			}
			// (out of everyone's view, on the wing: it's first seen flying in, not hanging in the sky where it was made)
			Vec3 at = OutOfView.spot(level, player.position(), CROW_COME, CROW_COME_SPREAD, (int) CROW_HIGH, 6, 16);
			if (at == null) {
				return;
			}
			Vec3 in = player.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize();
			crow.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(in.z, in.x)) - 90.0F, 0.0F);
			crow.setDeltaMovement(in.x * 0.4, 0.05, in.z * 0.4);
			crow.shadow(player, stage);
			level.addFreshEntity(crow);
		}
	}

	/** (Crow) Whether {@code crow} still has someone to shadow: in reach, by day, their blood at its stage still. */
	public static boolean keeps(ServerLevel level, Crow crow) {
		UUID id = crow.shadowing();
		Player p = id == null ? null : level.getPlayerByUUID(id);
		return p != null && p.isAlive() && !p.isSpectator() && crow.distanceTo(p) < CROW_REACH && FieldCrows.daylight(level)
			&& stage(p, BLOOD) >= crow.shadowStage();
	}

	// ---- dogs ------------------------------------------------------------------------------------------------------------

	/** Every tame dog near that isn't {@code player}'s own growls at them. */
	private static void dogs(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		for (Wolf wolf : level.getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(GROWL_RANGE),
			w -> w.isAlive() && w.isTame() && !w.isOwnedBy(player) && !w.isOrderedToSit() && w.hasLineOfSight(player))) {
			wolf.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (now < GROWLED.getOrDefault(wolf.getUUID(), 0L)) {
				continue;
			}
			GROWLED.put(wolf.getUUID(), now + GROWL_EVERY + wolf.getRandom().nextInt(40));
			level.playSound(null, wolf.blockPosition(), SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().growlSound().value(),
				SoundSource.NEUTRAL, 1.0F, 0.9F + wolf.getRandom().nextFloat() * 0.2F);
		}
		if (GROWLED.size() > 256) {
			GROWLED.values().removeIf(t -> t < now);
		}
	}

	// ---- shopkeepers -----------------------------------------------------------------------------------------------------

	/** A trader with work near {@code player}: they keep their eyes on them, and say so once a day. */
	private static void shopkeepers(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		long day = Deeds.today(level.getServer());
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WATCH_RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && works(v) && v.hasLineOfSight(player))) {
			WATCHING.put(v, new Watch(player.getUUID(), now + WATCH_TICKS));
			String key = v.getUUID() + "/" + player.getUUID();
			if (!Long.valueOf(day).equals(SAID.get(key)) && Mentions.may(level, v, player)) {
				Component words = Component.translatable("talk.jaymoskingdoms.karma.watch." + v.getRandom().nextInt(WATCH_LINES));
				if (Mentions.again(player, words)) {
					continue;
				}
				SAID.put(key, day);
				Speech.tell(level, v, player, words, Speech.YELLOW);
				Mentions.made(level, v, player, words);
				LastWords.slighted(v, player);
			}
		}
		if (SAID.size() > 512) {
			SAID.values().removeIf(d -> d < day);
		}
	}

	private static boolean works(Villager v) {
		var job = v.getVillagerData().profession();
		return !job.is(VillagerProfession.NONE) && !job.is(VillagerProfession.NITWIT);
	}

	/** Every tick: the watching shopkeepers keep their eyes on whoever they watch. */
	private static void watch() {
		for (Iterator<Map.Entry<Villager, Watch>> it = WATCHING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Watch> e = it.next();
			Villager v = e.getKey();
			Player p = v.level().getPlayerByUUID(e.getValue().player());
			if (!v.isAlive() || p == null || v.level().getGameTime() > e.getValue().until()) {
				it.remove();
				continue;
			}
			v.getLookControl().setLookAt(p, 30.0F, 30.0F);
		}
	}

	// ---- children, and folk in the way -----------------------------------------------------------------------------------

	private static void folk(ServerLevel level, ServerPlayer player, Vec3 walk) {
		long now = level.getGameTime();
		boolean bloody = seenBlood(player) >= 2;
		boolean walking = walk.lengthSqr() > WALKING * WALKING;
		Vec3 ahead = walking ? walk.normalize() : Vec3.ZERO;
		double reach = Math.max(CHILD_RANGE, WAY_NEAR);
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(reach), v -> v.isAlive() && !v.isSleeping()
			&& !v.isPassenger() && !Downed.isDowned(v))) {
			if (v.isBaby()) {
				if (McaCompat.family(v, player)) {
					continue;
				}
				if ((bloody || Opinions.frightened(v, player)) && v.hasLineOfSight(player)) {
					hide(level, v, player);
				} else if (Opinions.amused(v, player)) {
					trail(v, player, now);
				}
			} else if (walking && !Downed.isGuard(v) && v.distanceTo(player) < WAY_NEAR && Opinions.frightened(v, player)) {
				Vec3 to = v.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				if (to.dot(ahead) > 0.0) {
					// (ahead of them: off to whichever side they're already on)
					Vec3 side = new Vec3(-ahead.z, 0.0, ahead.x);
					if (side.dot(to) < 0.0) {
						side = side.scale(-1.0);
					}
					walk(v, v.position().add(side.scale(WAY_ASIDE)), 0.6F);
				}
			}
		}
		if (TRAILING.size() > 256) {
			TRAILING.values().removeIf(t -> t[1] < now);
		}
	}

	/** {@code child} hides behind the nearest grown villager, away from {@code player}; with nobody near, it runs. */
	private static void hide(ServerLevel level, Villager child, ServerPlayer player) {
		TRAILING.remove(child.getUUID());
		Villager behind = null;
		double best = BEHIND_RANGE * BEHIND_RANGE;
		for (Villager g : level.getEntitiesOfClass(Villager.class, child.getBoundingBox().inflate(BEHIND_RANGE),
			g -> g.isAlive() && !g.isBaby() && !g.isSleeping() && !Downed.isDowned(g))) {
			double d = g.distanceToSqr(child) + g.distanceToSqr(player) * 0.25;
			if (d < best && g.distanceToSqr(player) > 4.0) {
				best = d;
				behind = g;
			}
		}
		Vec3 to;
		if (behind != null) {
			Vec3 away = behind.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			to = behind.position().add(away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(1.2));
		} else {
			to = DefaultRandomPos.getPosAway(child, 10, 4, player.position());
		}
		if (to != null) {
			walk(child, to, 0.7F);
		}
	}

	/** {@code child} trails after {@code player} for a while, then loses interest for a while. */
	private static void trail(Villager child, ServerPlayer player, long now) {
		long[] t = TRAILING.get(child.getUUID());
		if (t == null || now > t[1]) {
			t = new long[] {now + TRAIL_TICKS, now + TRAIL_TICKS + TRAIL_REST};
			TRAILING.put(child.getUUID(), t);
		}
		if (now > t[0] || child.distanceTo(player) <= TRAIL_NEAR) {
			return;
		}
		walk(child, player.position(), 0.55F);
	}

	private static void walk(PathfinderMob m, Vec3 to, float speed) {
		if (m instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, speed, 1));
		} else {
			m.getNavigation().moveTo(to.x, to.y, to.z, speed);
		}
	}
}
