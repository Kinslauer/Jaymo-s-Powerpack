package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.529) Andy (2026-11-04): "a magically attuned kingdom using golems like these for everyday things".
 * <p>
 * A share of realms ({@link #REALM_SHARE}; never a purist's, never a camp) are <b>golemworks</b>: their folk are attuned
 * (each glows faintly to the attuned, {@link Mana}, and can be asked about their magic), and the realm keeps its own town
 * golems ({@link TownGolem}) about its seat: {@link #ROSTER} of each kind (lamp wardens, menders, and a throne golem knelt
 * into its throne in the realm's throne room, only if it has one: {@link #buildThrone}). When a player first comes near, the whole roster
 * is built at once; after that a lost golem is rebuilt one at a time, one every {@link #REBUILD_TICKS}. Whether a realm is
 * one is drawn once from who it is, so it never changes; an op can set it with {@code /kingdom golemworks on|off} at a seat.
 * <p>
 * Also here: a mender's watch ({@link #sparedByMender}).
 */
public final class Golemworks {
	/** How often a realm is a golemworks. */
	static final float REALM_SHARE = 0.15F;
	/** How many of each golem a golemworks keeps. */
	static final Map<TownGolem.Kind, Integer> ROSTER = new EnumMap<>(Map.of(TownGolem.Kind.GILT, 2, TownGolem.Kind.VERDANT, 2,
		TownGolem.Kind.DIAMOND, 1));
	/** How often seats near players are looked at (ticks), how near a player must be, and a lost golem's rebuild time. */
	static final int CHECK_TICKS = 200;
	static final double PLAYER_NEAR = 96.0;
	static final long REBUILD_TICKS = 6000L;
	/** Lamp wardens and menders are set down this far from the seat; the throne golem this far from its ruler's place in the throne room. Counted this far. */
	static final int SET_MIN = 6, SET_MAX = 20, THRONE_MIN = 3, THRONE_MAX = 7;
	static final double COUNT_RANGE = 64.0;
	/** Its folk: attuned this near the seat, with a power of 1 to this. */
	static final double FOLK_RANGE = 64.0;
	static final int FOLK_POWER = 2;
	/** A mender keeps one from dying this near, at most once in this long (ticks), and leaves them this much health. */
	static final double WATCH_RANGE = 12.0;
	static final long WATCH_EVERY = 6000L;
	static final float WATCH_HEALTH = 4.0F;

	static final String ON = "1", OFF = "0";
	/** Faction id → "1"/"0" (its draw, or an op's), on the Overworld. */
	static final AttachmentType<Map<String, String>> WORKS = AttachmentRegistry.create(JaymosKingdoms.id("golemworks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));
	/** Faction id → game time a golem was last built there. */
	static final AttachmentType<Map<String, Long>> BUILT = AttachmentRegistry.create(JaymosKingdoms.id("golemworks_built"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** When a mender last mended this one (game time; not saved). */
	static final AttachmentType<Long> MENDED = AttachmentRegistry.create(JaymosKingdoms.id("golem_mended"));
	/** When a mender last kept this one from dying (game time). */
	static final AttachmentType<Long> WATCHED = AttachmentRegistry.create(JaymosKingdoms.id("golem_watched"),
		builder -> builder.persistent(Codec.LONG));

	private Golemworks() {
	}

	static void register() {
		TownGolem.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_TICKS == 0) {
				tick(server);
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !sparedByMender(entity));
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("golemworks").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("on").executes(c -> set(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> set(c.getSource(), false))))));
	}

	private static int set(CommandSourceStack source, boolean on) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			return 0;
		}
		Faction f = Factions.around(source.getServer(), player.level(), player.blockPosition(), COUNT_RANGE);
		if (f == null) {
			source.sendFailure(Component.translatable("golem.jaymoskingdoms.works.none"));
			return 0;
		}
		ServerLevel store = Factions.level(source.getServer());
		Map<String, String> next = new HashMap<>(store.getAttachedOrElse(WORKS, Map.of()));
		next.put(Integer.toString(f.id()), on ? ON : OFF);
		store.setAttached(WORKS, Map.copyOf(next));
		source.sendSuccess(() -> Component.translatable(on ? "golem.jaymoskingdoms.works.on" : "golem.jaymoskingdoms.works.off", f.name()), true);
		return 1;
	}

	/** {@code f} is a golemworks. */
	public static boolean is(MinecraftServer server, @Nullable Faction f) {
		if (f == null || f.fallen() || !f.type().isRealm()) {
			return false;
		}
		ServerLevel store = Factions.level(server);
		Map<String, String> map = store.getAttachedOrElse(WORKS, Map.of());
		String key = Integer.toString(f.id());
		String v = map.get(key);
		if (v == null) {
			v = draw(f) ? ON : OFF;
			Map<String, String> next = new HashMap<>(map);
			next.put(key, v);
			store.setAttached(WORKS, Map.copyOf(next));
		}
		return ON.equals(v);
	}

	private static boolean draw(Faction f) {
		if (f.type() == FactionType.BARBARIAN || Tempers.of(f) == Tempers.Temper.PURIST) {
			return false;
		}
		long mix = (f.seat().asLong() ^ 0x2545F4914F6CDD1DL) * 0x9E3779B97F4A7C15L + ((long)f.id() << 13);
		mix ^= mix >>> 31;
		return Math.floorMod(mix, 1000L) < (long)(REALM_SHARE * 1000);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(Level.OVERWORLD);
		if (level == null || level.players().isEmpty()) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen() || !com.jaymoskingdoms.Loaded.made(level, f.seat())) {
				continue;
			}
			BlockPos seat = f.seat();
			if (level.getNearestPlayer(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, PLAYER_NEAR, false) == null || !is(server, f)) {
				continue;
			}
			attuneFolk(level, f);
			keepRoster(level, f);
		}
	}

	/** Its folk round the seat are attuned (a faint glow, a little power). */
	private static void attuneFolk(ServerLevel level, Faction f) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(f.seat()).inflate(FOLK_RANGE),
			e -> e.isAlive() && !Mana.attuned(e) && (e instanceof Villager && !Barbarians.isCampVillager(e) || e instanceof Folk folk && folk.factionId() == f.id()))) {
			int power = 1 + Math.floorMod(e.getUUID().hashCode(), FOLK_POWER);
			e.setAttached(Mana.ATTUNED, true);
			e.setAttached(Mana.POWER, Math.max(power, ManaFolk.power(e)));
		}
	}

	private static void keepRoster(ServerLevel level, Faction f) {
		List<TownGolem> golems = level.getEntitiesOfClass(TownGolem.class, new AABB(f.seat()).inflate(COUNT_RANGE),
			g -> g.isAlive() && g.faction() == f.id());
		Map<TownGolem.Kind, Integer> have = new EnumMap<>(TownGolem.Kind.class);
		for (TownGolem g : golems) {
			have.merge(g.kind(), 1, Integer::sum);
		}
		ServerLevel store = Factions.level(level.getServer());
		Map<String, Long> built = store.getAttachedOrElse(BUILT, Map.of());
		String key = Integer.toString(f.id());
		Long last = built.get(key);
		long now = level.getGameTime();
		boolean first = last == null;
		if (!first && now - last < REBUILD_TICKS) {
			return;
		}
		boolean any = false;
		for (TownGolem.Kind kind : TownGolem.Kind.values()) {
			int missing = ROSTER.getOrDefault(kind, 0) - have.getOrDefault(kind, 0);
			for (int i = 0; i < missing; i++) {
				if (build(level, f, kind)) {
					any = true;
					if (!first) {
						break;
					}
				}
			}
			if (any && !first) {
				break;
			}
		}
		if (any || first) {
			Map<String, Long> next = new HashMap<>(built);
			next.put(key, now);
			store.setAttached(BUILT, Map.copyOf(next));
		}
	}

	private static boolean build(ServerLevel level, Faction f, TownGolem.Kind kind) {
		if (kind == TownGolem.Kind.DIAMOND) {
			return buildThrone(level, f);
		}
		BlockPos seat = f.seat();
		for (int tries = 0; tries < 12; tries++) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			int r = SET_MIN + level.getRandom().nextInt(SET_MAX - SET_MIN + 1);
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				seat.offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r)));
			if (!level.getBlockState(at.below()).isSolid() || Math.abs(at.getY() - seat.getY()) > 12) {
				continue;
			}
			TownGolem golem = TownGolem.make(level, kind, seat, f.id(), null);
			if (golem == null) {
				return false;
			}
			// the others look about at random
			float yaw = level.getRandom().nextFloat() * 360.0F;
			golem.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
			golem.setYHeadRot(yaw);
			golem.setYBodyRot(yaw);
			if (!level.noCollision(golem)) {
				continue;
			}
			level.addFreshEntity(golem);
			level.sendParticles(ParticleTypes.ENCHANT, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 20, 0.4, 0.8, 0.4, 0.5);
			return true;
		}
		return false;
	}

	/**
	 * Andy (2026-12-11): "the throne golem should NOT be spawning outside of a throne room, if there is no throne room or
	 * grandhall. then no throne golem." The throne golem is built only in its realm's throne room: the room its keep was
	 * made in ({@link Factions#keep}: the castle's throne room, or the great room of the seat it took in its town, a grand
	 * seat's or a tenshu's), knelt there as a second throne beside the ruler's place, facing down the hall. That room is its
	 * home, so it kneels there again after a fight. A realm with no keep, a keep whose throne room is open to the sky (fallen
	 * in), or a room with no floor clear and high enough for it, has no throne golem at all.
	 */
	private static boolean buildThrone(ServerLevel level, Faction f) {
		BlockPos at = throneSpot(level, f);
		if (at == null) {
			return false;
		}
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		TownGolem golem = TownGolem.make(level, TownGolem.Kind.DIAMOND, at, f.id(), null);
		if (golem == null || keep == null) {
			return false;
		}
		// it faces down the hall (toward the door), as the ruler's own throne does, so whoever sits in it looks over the room
		BlockPos toward = keep.hall().distManhattan(at) > 2 ? keep.hall() : keep.gate();
		float yaw = toward.equals(at) ? 0.0F : (float)(Mth.atan2(toward.getZ() - at.getZ(), toward.getX() - at.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		golem.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		golem.setYHeadRot(yaw);
		golem.setYBodyRot(yaw);
		if (!level.noCollision(golem)) {
			return false;
		}
		level.addFreshEntity(golem);
		// a realm's throne golem kneels in its throne room as its throne, and stays one
		golem.setThrone(true);
		level.sendParticles(ParticleTypes.ENCHANT, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 20, 0.4, 0.8, 0.4, 0.5);
		return true;
	}

	/**
	 * Where {@code f}'s throne golem kneels: a spot in its throne room {@link #THRONE_MIN} to {@link #THRONE_MAX} blocks
	 * from where its ruler stands at the throne ({@link Castle.Keep#throne}), on the same floor (within a block up or down),
	 * under a roof, on solid floor, with room for its body, and in plain sight of the ruler's place (so it's in the same
	 * room, not through a wall). The nearest such spot is taken. Null if there's none: then there's no throne golem.
	 */
	static @Nullable BlockPos throneSpot(ServerLevel level, Faction f) {
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep == null) {
			return null;
		}
		BlockPos king = keep.throne();
		if (!com.jaymoskingdoms.Loaded.made(level, king.offset(-THRONE_MAX, 0, -THRONE_MAX), king.offset(THRONE_MAX, 0, THRONE_MAX))
			|| level.canSeeSky(king)) {
			// (the throne room is in land not yet loaded, or it's open to the sky: no room to kneel in)
			return null;
		}
		TownGolem probe = TownGolem.make(level, TownGolem.Kind.DIAMOND, king, f.id(), null);
		if (probe == null) {
			return null;
		}
		// (its body at its kind's size)
		probe.refreshDimensions();
		Vec3 kingEye = Vec3.atBottomCenterOf(king).add(0.0, 1.5, 0.0);
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -THRONE_MAX; dx <= THRONE_MAX; dx++) {
			for (int dz = -THRONE_MAX; dz <= THRONE_MAX; dz++) {
				double flat = Math.sqrt(dx * dx + dz * dz);
				if (flat < THRONE_MIN || flat > THRONE_MAX || flat >= bestD) {
					continue;
				}
				for (int dy = -1; dy <= 1; dy++) {
					BlockPos at = king.offset(dx, dy, dz);
					if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP) || level.canSeeSky(at)) {
						continue;
					}
					probe.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
					if (!level.noCollision(probe) || level.containsAnyLiquid(probe.getBoundingBox())) {
						continue;
					}
					Vec3 eye = Vec3.atBottomCenterOf(at).add(0.0, 1.5, 0.0);
					if (level.clip(new ClipContext(kingEye, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, probe)).getType() != HitResult.Type.MISS) {
						continue;
					}
					best = at.immutable();
					bestD = flat;
					break;
				}
			}
		}
		probe.discard();
		return best;
	}

	/**
	 * A town's golem (Andy, 2026-12-11: "the guards treat town golems as enemies for some reason"): a town golem
	 * ({@link TownGolem}, a realm's or one a player set down) or an iron golem of the vanilla kind (a clockwork golem, an
	 * earth Sorcerer's golem and a goblin robot are their own things, and a rogue clockwork is a foe).
	 */
	public static boolean townGolem(@Nullable Entity e) {
		return e instanceof TownGolem || e != null && e.getType() == EntityTypes.IRON_GOLEM;
	}

	/**
	 * One of a town's own people, whom its golems keep and who never take them for a foe: a villager (MCA's too, its guards
	 * among them) that isn't a camp's, or a realm's folk (not a raider, a chief or an orc).
	 */
	public static boolean townsOwn(@Nullable Entity e) {
		if (e instanceof Folk folk) {
			return folk.role() != Folk.BARBARIAN && folk.role() != Folk.CHIEF && folk.style() != FactionType.BARBARIAN && !Orcs.isOrc(folk);
		}
		return e instanceof Villager v && !Barbarians.isCampVillager(v) && !Orcs.isOrc(v);
	}

	/**
	 * {@code a} and {@code b} are never each other's foe: one is a town's golem ({@link #townGolem}) and the other one of a
	 * town's own ({@link #townsOwn}). The cause of the guards going for the golems: a guard's stray arrow or swing hit a golem,
	 * the golem's hurt-by goal set it on that guard, and MCA's guards (and the {@link Comrades}) take anything set on one of
	 * them for a foe, so the guards and the golems fought on. Now a town's own never go for its golems
	 * ({@code McaGuardFoesMixin}, {@link Comrades#candidates}, {@link Folk}'s goals), their shots pass over them
	 * ({@code ProjectileAlliesMixin}), and the golems never turn on them ({@link TownGolem#canAttack}, {@code IronGolemPeaceMixin}).
	 */
	public static boolean atPeace(@Nullable Entity a, @Nullable Entity b) {
		return a != null && b != null && (townGolem(a) && townsOwn(b) || townGolem(b) && townsOwn(a));
	}

	/**
	 * A mender's watch: {@code dying}, one a mender looks after within {@link #WATCH_RANGE}, is kept alive (at
	 * {@link #WATCH_HEALTH}, with a moment's Regeneration and Resistance) if no mender has done so for them lately.
	 */
	static boolean sparedByMender(LivingEntity dying) {
		if (!(dying.level() instanceof ServerLevel level) || dying instanceof TownGolem) {
			return false;
		}
		long now = level.getGameTime();
		Long last = dying.getAttached(WATCHED);
		if (last != null && now - last < WATCH_EVERY) {
			return false;
		}
		for (TownGolem g : level.getEntitiesOfClass(TownGolem.class, dying.getBoundingBox().inflate(WATCH_RANGE),
			g -> g.isAlive() && g.kind() == TownGolem.Kind.VERDANT && g.watches(dying))) {
			dying.setAttached(WATCHED, now);
			dying.setHealth(WATCH_HEALTH);
			dying.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1), g);
			dying.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 60, 2), g);
			level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, dying.getX(), dying.getY() + 1.0, dying.getZ(), 30, 0.4, 0.6, 0.4, 0.3);
			level.playSound(null, dying.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.2F, 1.4F);
			return true;
		}
		return false;
	}
}
