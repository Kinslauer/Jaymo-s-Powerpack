package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Tornado;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Missing after a tornado (Andy's Disasterpiece picks, n-missing; our own twist): the tornado twin of the quake rescue
 * ({@link QuakeRescue}). One of a town's grown folk caught in a funnel and lifted high in it ({@link #CARRY_AT}) is carried
 * off: lost in the debris, then dropped out of the sky well downwind ({@link #FAR_MIN}-{@link #FAR_MAX} blocks), from
 * high enough that they're downed (the downed rules: Powers downs them rather than kill them) or only hurt. A neighbour
 * asks whoever will to find them ({@link Quest#RESCUE}, target {@code missing:<uuid>}), telling where they were taken and
 * that the storm went off with them. The storm tore open a chest or two where it took them, and their goods lie along the
 * way it went, there for the salvaging. Animals it lifts are carried off a shorter way and dropped alive, to wander lost.
 * <p>Found (a player near them, and they're on their feet: come to, or tended), they thank you and walk home; the one who
 * found them goes back to the neighbour for the reward. Left a day, the town's own search finds them and the quest is
 * taken back.
 */
public final class TornadoMissing {
	/** Lifted this high in the core (blocks over the ground it stood on), it's carried off. */
	public static final double CARRY_AT = 7.0;
	/** Folk are dropped this far downwind (blocks), animals this far; so many tries at a spot. */
	static final int FAR_MIN = 90, FAR_MAX = 200, ANIMAL_MIN = 30, ANIMAL_MAX = 90, TRIES = 8;
	/** The most folk and animals one funnel carries off. */
	static final int FOLK_MOST = 1, ANIMALS_MOST = 4;
	/** A villager this near a settlement's seat (blocks) is its own. */
	static final double TOWN = 96.0;
	/** Dropped from this high (blocks), and the share dropped high enough to be downed (only with Powers, which downs them). */
	static final int DROP_DOWNED = 26, DROP_HURT = 12;
	static final float DOWNED_SHARE = 0.5F;
	/** The goods: from this many of the town's chests and barrels this near where they were taken, so many stacks each, one every so many blocks along the way. */
	static final int CHESTS = 2, STACKS = 3, GOODS_EVERY = 20;
	static final double CHESTS_NEAR = 24.0;
	/** How often the missing are looked at, how often they call out to anyone near, how near counts as found. */
	static final int CHECK = 40, CALL = 200;
	static final double HEAR = 24.0, FOUND = 6.0;
	/** Walking home after: a leg this long at a time (blocks), and home once this near the seat. */
	static final int LEG = 14;
	static final double HOME_NEAR = 24.0;
	/** Left this long, the town's own search finds them. */
	static final long SEARCH_FINDS = 24_000L;
	/** The pay for finding someone. */
	static final int EMERALDS = 8, HEARTS = 10, REPUTATION = 30, STANDING = 10;

	/** On someone missing: since when, who asked for them, their town, and whether they've been found (and are walking home). */
	public record Missing(long since, UUID asker, int faction, boolean found) {
		static final Codec<Missing> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("since").forGetter(Missing::since),
				UUIDUtil.CODEC.fieldOf("asker").forGetter(Missing::asker),
				Codec.INT.fieldOf("faction").forGetter(Missing::faction),
				Codec.BOOL.optionalFieldOf("found", false).forGetter(Missing::found))
			.apply(i, Missing::new));
	}

	static final AttachmentType<Missing> MISSING = AttachmentRegistry.create(JaymosKingdoms.id("tornado_missing"),
		builder -> builder.persistent(Missing.CODEC));

	private static final Map<UUID, ServerLevel> NOW = new HashMap<>();
	/** What each funnel (by id) has carried off: folk, animals. */
	private static final Map<Integer, int[]> CARRIED = new HashMap<>();

	private TornadoMissing() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.hasAttached(MISSING)) {
				NOW.put(entity.getUUID(), level);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> NOW.remove(entity.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(TornadoMissing::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NOW.clear();
			CARRIED.clear();
		});
	}

	/**
	 * {@code e} is in funnel {@code t}'s core, {@code lifted} blocks up: if it's high enough and one the funnel can still carry
	 * off, it's carried off and dropped far downwind. True if it was (the funnel lets go of it).
	 */
	public static boolean carry(ServerLevel level, Tornado t, Entity e, double lifted) {
		if (t.size <= Tornado.DUST_DEVIL || lifted < CARRY_AT || level != Factions.level(level.getServer())) {
			return false;
		}
		if (CARRIED.size() > 64) {
			CARRIED.clear();
		}
		int[] carried = CARRIED.computeIfAbsent(t.id, k -> new int[2]);
		RandomSource random = level.getRandom();
		if (e instanceof Villager v) {
			if (carried[0] >= FOLK_MOST || v.isBaby() || Downed.isDowned(v) || v.hasAttached(MISSING) || v.hasAttached(QuakeRescue.TRAPPED)) {
				return false;
			}
			Faction f = Factions.near(level.getServer(), v.blockPosition(), TOWN);
			if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
				return false;
			}
			BlockPos taken = BlockPos.containing(v.getX(), v.getY() - lifted, v.getZ());
			BlockPos drop = dropSpot(level, t, taken, FAR_MIN, FAR_MAX, random);
			if (drop == null) {
				return false;
			}
			carried[0]++;
			boolean downed = FabricLoader.getInstance().isModLoaded("jaymospowers") && random.nextFloat() < DOWNED_SHARE;
			fall(v, drop, downed ? DROP_DOWNED : DROP_HURT);
			goods(level, f, taken, drop, random);
			Villager asker = asker(level, f, v);
			v.setAttached(MISSING, new Missing(level.getGameTime(), asker == null ? v.getUUID() : asker.getUUID(), f.id(), false));
			NOW.put(v.getUUID(), level);
			if (asker != null) {
				ask(level, f, asker, v, taken);
			}
			return true;
		}
		if (e instanceof Animal a && carried[1] < ANIMALS_MOST && !(a instanceof TamableAnimal tame && tame.isTame())
			&& !(a instanceof AbstractHorse horse && horse.isTamed())) {
			BlockPos taken = BlockPos.containing(a.getX(), a.getY() - lifted, a.getZ());
			BlockPos drop = dropSpot(level, t, taken, ANIMAL_MIN, ANIMAL_MAX, random);
			if (drop == null) {
				return false;
			}
			carried[1]++;
			fall(a, drop, DROP_HURT / 2);
			return true;
		}
		return false;
	}

	/** Out of the storm, over {@code drop}: it falls the last {@code height} blocks. */
	private static void fall(Entity e, BlockPos drop, int height) {
		e.stopRiding();
		e.teleportTo(drop.getX() + 0.5, drop.getY() + height, drop.getZ() + 0.5);
		e.setDeltaMovement(0.0, -0.4, 0.0);
		e.resetFallDistance();
		e.syncVelocity = true;
		if (e instanceof net.minecraft.world.entity.Mob m) {
			m.getNavigation().stop();
			m.dropLeash();
		}
	}

	/** Open ground well downwind of {@code taken} (the way the funnel's going), between {@code min} and {@code max} off, with nobody to see it fall; null if none. */
	private static @Nullable BlockPos dropSpot(ServerLevel level, Tornado t, BlockPos taken, int min, int max, RandomSource random) {
		double speed = Math.sqrt(t.vx * t.vx + t.vz * t.vz);
		double heading = speed > 1.0E-4 ? Math.atan2(t.vz, t.vx) : random.nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < TRIES; i++) {
			double a = heading + (random.nextDouble() - 0.5) * 0.9, d = Mth.nextInt(random, min, max) * (1.0 - i * 0.08);
			int x = taken.getX() + Mth.floor(Math.cos(a) * d), z = taken.getZ() + Mth.floor(Math.sin(a) * d);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (!level.getFluidState(ground.below()).isEmpty() || !level.getFluidState(ground).isEmpty() || ground.getY() <= level.getMinY() + 1) {
				continue;
			}
			return ground;
		}
		return null;
	}

	/** A chest or two near where they were taken torn open: their goods laid along the way the storm went. */
	private static void goods(ServerLevel level, Faction f, BlockPos taken, BlockPos drop, RandomSource random) {
		List<ItemStack> torn = new ArrayList<>();
		int chests = 0;
		int cx = taken.getX() >> 4, cz = taken.getZ() >> 4, reach = Mth.ceil(CHESTS_NEAR / 16.0);
		search:
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
					if (!(be instanceof Container c) || !be.getBlockPos().closerThan(taken, CHESTS_NEAR) || c.isEmpty()) {
						continue;
					}
					int took = 0;
					for (int slot = random.nextInt(c.getContainerSize()), n = 0; n < c.getContainerSize() && took < STACKS; n++, slot = (slot + 1) % c.getContainerSize()) {
						ItemStack stack = c.getItem(slot);
						if (!stack.isEmpty()) {
							torn.add(c.removeItemNoUpdate(slot));
							took++;
						}
					}
					if (took > 0) {
						be.setChanged();
						if (++chests >= CHESTS) {
							break search;
						}
					}
				}
			}
		}
		if (torn.isEmpty()) {
			return;
		}
		Vec3 from = Vec3.atCenterOf(taken), to = Vec3.atCenterOf(drop);
		double length = from.distanceTo(to);
		int spots = Math.max(1, (int)(length / GOODS_EVERY));
		for (int i = 0; i < torn.size(); i++) {
			double along = (1 + i % spots) / (double)(spots + 1);
			int x = Mth.floor(Mth.lerp(along, from.x, to.x) + (random.nextDouble() - 0.5) * 6.0);
			int z = Mth.floor(Mth.lerp(along, from.z, to.z) + (random.nextDouble() - 0.5) * 6.0);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			ItemEntity item = new ItemEntity(level, x + 0.5, y + 6.0, z + 0.5, torn.get(i));
			item.setUnlimitedLifetime();
			level.addFreshEntity(item);
		}
	}

	/** A grown neighbour at home to ask for them. */
	private static @Nullable Villager asker(ServerLevel level, Faction f, Villager missing) {
		for (Villager n : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(TOWN),
				n -> n != missing && n.isAlive() && !n.isBaby() && !Quests.offering(n) && !n.hasAttached(MISSING) && !Downed.isDowned(n))) {
			return n;
		}
		return null;
	}

	private static void ask(ServerLevel level, Faction f, Villager asker, Villager missing, BlockPos taken) {
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(asker.getVillagerData().profession().value()).getPath();
		Quest.Giver who = new Quest.Giver(asker.getUUID(), asker.getName().getString(), f.id(), false, job);
		Quest.Objective o = new Quest.Objective("missing:" + missing.getUUID(), 1, 0, Optional.of(taken), Optional.of(missing.getUUID()),
			missing.getName().getString(), f.name(), false);
		Quest.Reward r = new Quest.Reward(EMERALDS, List.of(), Optional.empty(), Optional.empty(), HEARTS, REPUTATION, STANDING);
		Quests.offerNow(level, asker, new Quest(UUID.randomUUID().toString(), Quest.RESCUE, "relief.missing.tornado", who, o, r, 0L));
	}

	/** A rescue quest's objective is someone a tornado carried off (not a captive, nor someone under rubble). */
	static boolean lost(Quest q) {
		return q.objective().target().startsWith("missing:");
	}

	private static void tick(MinecraftServer server) {
		if (NOW.isEmpty() || server.getTickCount() % CHECK != 0) {
			return;
		}
		for (Map.Entry<UUID, ServerLevel> e : List.copyOf(NOW.entrySet())) {
			ServerLevel level = e.getValue();
			Missing m = level.getEntity(e.getKey()) instanceof Villager v && v.isAlive() ? v.getAttached(MISSING) : null;
			if (m == null) {
				NOW.remove(e.getKey());
				continue;
			}
			Villager v = (Villager)level.getEntity(e.getKey());
			Faction f = Factions.get(server, m.faction());
			if (f == null || f.fallen()) {
				v.removeAttached(MISSING);
				NOW.remove(v.getUUID());
				continue;
			}
			long now = level.getGameTime();
			if (m.found()) {
				homeward(level, v, f);
				continue;
			}
			Player near = level.getNearestPlayer(v, FOUND);
			if (near instanceof ServerPlayer sp && !sp.isSpectator() && !Downed.isDowned(v)) {
				found(level, v, m, sp);
				continue;
			}
			if (now - m.since() >= SEARCH_FINDS) {
				searchFinds(level, v, m, f);
				continue;
			}
			if (now % CALL < CHECK && level.getNearestPlayer(v, HEAR) != null) {
				Speech.say(level, v, Component.translatable(Downed.isDowned(v) ? "relief.jaymoskingdoms.missing.weak" : "relief.jaymoskingdoms.missing.call"),
					Speech.RED, HEAR);
			}
		}
	}

	/** Found, on their feet: thanks, the quest's done for whoever found them, and they set off home. */
	private static void found(ServerLevel level, Villager v, Missing m, ServerPlayer finder) {
		v.setAttached(MISSING, new Missing(m.since(), m.asker(), m.faction(), true));
		Speech.say(level, v, Component.translatable("relief.jaymoskingdoms.missing.found"), Speech.GOLD, HEAR);
		Quests.rescued(finder, v);
	}

	/** Walking home, a leg at a time; home, they're no longer missing. */
	private static void homeward(ServerLevel level, Villager v, Faction f) {
		BlockPos seat = f.seat();
		if (v.blockPosition().closerThan(seat, HOME_NEAR)) {
			v.removeAttached(MISSING);
			NOW.remove(v.getUUID());
			return;
		}
		if (Downed.isDowned(v)) {
			return;
		}
		Vec3 to = Vec3.atBottomCenterOf(seat).subtract(v.position());
		double d = Math.sqrt(to.x * to.x + to.z * to.z);
		double leg = Math.min(LEG, d);
		int x = Mth.floor(v.getX() + to.x / d * leg), z = Mth.floor(v.getZ() + to.z / d * leg);
		if (!Loaded.made(level, x, z)) {
			return;
		}
		BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), 0.6F, 2);
	}

	/** Left a day, the town's own search finds them (brought home where nobody sees it); whoever asked takes the quest back. */
	private static void searchFinds(ServerLevel level, Villager v, Missing m, Faction f) {
		if (level.getNearestPlayer(v, 64.0) != null) {
			// they'll be found walking home instead
			v.setAttached(MISSING, new Missing(m.since(), m.asker(), m.faction(), true));
		} else if (Loaded.made(level, f.seat()) && level.getNearestPlayer(f.seat().getX(), f.seat().getY(), f.seat().getZ(), 64.0, false) == null) {
			BlockPos home = f.seat();
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home.getX(), home.getZ());
			v.teleportTo(home.getX() + 0.5, y, home.getZ() + 0.5);
			v.removeAttached(MISSING);
			NOW.remove(v.getUUID());
		} else {
			return;
		}
		if (level.getEntity(m.asker()) instanceof Villager asker) {
			Quests.withdraw(asker, "relief.missing");
		}
	}
}
