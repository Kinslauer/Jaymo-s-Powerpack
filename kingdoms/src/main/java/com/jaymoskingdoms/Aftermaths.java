package com.jaymoskingdoms;

import com.jaymoskingdoms.wild.Wild;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's A-Life picks a1-a2, 2026-12-18) What's left where a fight nobody saw ({@link Meetings}) happened, kept on paper
 * until a player comes within {@link Board#APPEAR} blocks and the spot isn't in their plain view, then put there:
 * <ul>
 * <li>the dead as Kitchen corpses in their own gear (stripped if bandits won), while the fight is less than
 * {@link #DEAD_FOR} ticks old: the dead people were finished by the beasts that won ({@link PowersCompat#executeBy}), so
 * they're found as any of the beasts' kills are;</li>
 * <li>the downed, still down for what's left of {@link #DOWN_FOR} ticks, if it was that recent ({@link PowersCompat#knockOut});</li>
 * <li>the goods that weren't carried off, spilled; a broken cart where a carter fell: its dead horse, and its boards and
 * staves on the ground (there's no broken-cart model to put there);</li>
 * <li>crows come to the bodies by day on their own ({@code wild.HuntWays}).</li>
 * <li>the downed who come round know the word of it first-hand ({@link RoadWord#SAW}).</li>
 * </ul>
 * From then on it's the world's: it rots on the Kitchen clock (counted from when it's found), and looters and bearers deal
 * with it as with any body (a2). A record nobody came near in {@link #FORGET} ticks is forgotten.
 */
final class Aftermaths {
	static final int EVERY = 40;
	/** The dead are found if the fight is younger than this (ticks): a Kitchen body's time before it rots. */
	static final long DEAD_FOR = 12000L;
	/** The downed are found still down if the fight is younger than this (ticks); and lie the rest of it. */
	static final long DOWN_FOR = 6000L;
	/** A fight's leavings nobody came near are forgotten after this (ticks). */
	static final long FORGET = 36000L;
	/** At most this many kept. */
	static final int MOST = 48;
	/** How far about the spot the fallen lie (blocks). */
	static final int SCATTER = 4;

	/** One who fell: what, from where, their saved self (empty: a name on paper), {@link Meetings.Fate}, and robbed of their gear. */
	record Lost(String kind, int home, CompoundTag body, String fate, boolean stripped) {
		static final Codec<Lost> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("kind").forGetter(Lost::kind),
				Codec.INT.optionalFieldOf("home", -1).forGetter(Lost::home),
				CompoundTag.CODEC.optionalFieldOf("body", new CompoundTag()).forGetter(Lost::body),
				Codec.STRING.fieldOf("fate").forGetter(Lost::fate),
				Codec.BOOL.optionalFieldOf("stripped", false).forGetter(Lost::stripped))
			.apply(i, Lost::new));
	}

	/** A fight's leavings: where and when, the fallen, goods spilled, a cart broken, the kind of beast that won (or ""), the winners' board kind. */
	record Aftermath(BlockPos at, long when, List<Lost> lost, List<ItemStack> goods, boolean cart, String beast, String winner, String word) {
		static final Codec<Aftermath> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("at").forGetter(Aftermath::at),
				Codec.LONG.fieldOf("when").forGetter(Aftermath::when),
				Lost.CODEC.listOf().fieldOf("lost").forGetter(Aftermath::lost),
				ItemStack.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Aftermath::goods),
				Codec.BOOL.optionalFieldOf("cart", false).forGetter(Aftermath::cart),
				Codec.STRING.optionalFieldOf("beast", "").forGetter(Aftermath::beast),
				Codec.STRING.optionalFieldOf("winner", "").forGetter(Aftermath::winner),
				Codec.STRING.optionalFieldOf("word", "").forGetter(Aftermath::word))
			.apply(i, Aftermath::new));
	}

	/** On the Overworld: fights' leavings not yet found. Saved. */
	static final AttachmentType<List<Aftermath>> LEFT = AttachmentRegistry.create(JaymosKingdoms.id("board_aftermaths"),
		builder -> builder.persistent(Aftermath.CODEC.listOf()));

	private Aftermaths() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Aftermaths::tick);
	}

	/** A fight's leavings at {@code at}, to be found. */
	static void leave(ServerLevel level, BlockPos at, List<Lost> lost, List<ItemStack> goods, boolean cart, String beast, String winner, long now,
		String word) {
		List<ItemStack> kept = new ArrayList<>();
		for (ItemStack s : goods) {
			if (!s.isEmpty()) {
				kept.add(s.copy());
			}
		}
		List<Aftermath> all = new ArrayList<>(level.getAttachedOrElse(LEFT, List.of()));
		all.add(new Aftermath(at.immutable(), now, List.copyOf(lost), List.copyOf(kept), cart, beast, winner, word));
		while (all.size() > MOST) {
			all.removeFirst();
		}
		level.setAttached(LEFT, List.copyOf(all));
	}

	/** The fights' leavings not yet found. */
	static List<Aftermath> all(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(LEFT, List.of());
	}

	/** {@code e} (read back from a record) no longer one of a record's: off the band, the errand, the journey. */
	static void unmark(Entity e) {
		e.removeAttached(Bands.BAND_OF);
		e.removeAttached(Envoys.ENVOY);
		e.removeAttached(Elders.JOURNEY);
		e.removeAttached(Emigrants.MOVE);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 13) {
			return;
		}
		List<Aftermath> all = level.getAttachedOrElse(LEFT, List.of());
		if (all.isEmpty()) {
			return;
		}
		List<Aftermath> next = new ArrayList<>();
		boolean changed = false;
		for (Aftermath a : all) {
			long age = now - a.when();
			if (age > FORGET) {
				changed = true;
				continue;
			}
			Vec3 spot = Vec3.atBottomCenterOf(a.at());
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a.at());
			if (!Board.near(level, spot, Board.APPEAR) || !level.isPositionEntityTicking(ground) || Board.inPlainView(level, ground)) {
				next.add(a);
				continue;
			}
			changed = true;
			try {
				show(level, a, age);
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("[board] a fight's leavings at {} couldn't be put there", a.at(), e);
			}
		}
		if (changed) {
			level.setAttached(LEFT, List.copyOf(next));
		}
	}

	/** {@code a} put in the world, {@code age} ticks after the fight. */
	private static void show(ServerLevel level, Aftermath a, long age) {
		RandomSource random = level.getRandom();
		for (Lost l : a.lost()) {
			Meetings.Fate fate = fate(l.fate());
			if (fate == Meetings.Fate.KILLED ? age >= DEAD_FOR : age >= DOWN_FOR) {
				// (rotted away, or got up and went on long since)
				continue;
			}
			BlockPos at = near(level, a.at(), random);
			Entity e = put(level, l, at);
			if (!(e instanceof LivingEntity living)) {
				continue;
			}
			if (l.stripped() && l.body().isEmpty()) {
				// (one made now for a name on paper: robbed as those who were made were)
				Meetings.strip(living, new ArrayList<>());
			}
			if (fate == Meetings.Fate.KILLED) {
				kill(level, living, a.beast());
			} else {
				PowersCompat.knockOut(level, living, (int)Math.max(600L, DOWN_FOR - age));
				if (!a.word().isEmpty()) {
					// (Andy's w1) one who was there tells of it first-hand
					living.setAttached(RoadWord.SAW, a.word());
				}
			}
		}
		for (ItemStack s : a.goods()) {
			Block.popResource(level, near(level, a.at(), random), s.copy());
		}
		if (a.cart()) {
			// the cart broke open: its horse dead in the traces, its boards and staves about
			BlockPos at = near(level, a.at(), random);
			Mob horse = EntityTypes.HORSE.spawn(level, at, EntitySpawnReason.EVENT);
			if (horse != null) {
				horse.kill(level);
			}
			Block.popResource(level, at, new ItemStack(Items.OAK_PLANKS, 2 + random.nextInt(3)));
			Block.popResource(level, at, new ItemStack(Items.STICK, 2 + random.nextInt(3)));
			Block.popResource(level, at, new ItemStack(Items.BARREL));
		}
		JaymosKingdoms.LOGGER.debug("[board] a fight's leavings found at {} ({} ticks on): {} fallen", a.at(), age, a.lost().size());
	}

	private static Meetings.Fate fate(String name) {
		try {
			return Meetings.Fate.valueOf(name);
		} catch (IllegalArgumentException e) {
			return Meetings.Fate.DOWNED;
		}
	}

	/** Ground near {@code at}, a little way about it. */
	private static BlockPos near(ServerLevel level, BlockPos at, RandomSource random) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			at.offset(random.nextInt(SCATTER * 2 + 1) - SCATTER, 0, random.nextInt(SCATTER * 2 + 1) - SCATTER));
	}

	/** The one in {@code l} in the world at {@code at}: their saved self, or one made for their name; null if neither can be. */
	private static @Nullable Entity put(ServerLevel level, Lost l, BlockPos at) {
		if (l.body().isEmpty()) {
			return BandKits.make(level, l.home(), at, l.kind(), at);
		}
		Entity e = Meetings.load(level, l.body());
		if (e == null) {
			return null;
		}
		unmark(e);
		e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, e.getYRot(), e.getXRot());
		if (e instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		return level.addFreshEntity(e) ? e : null;
	}

	/** {@code living} dead: a person finished by the beast that won (so it's their kill), a beast simply dead. */
	private static void kill(ServerLevel level, LivingEntity living, String beast) {
		if (!Meetings.person(kindOf(living)) || beast.isEmpty()) {
			living.kill(level);
			return;
		}
		EntityType<? extends Mob> type = switch (beast) {
			case "wolf" -> Wild.FERAL_WOLF != null ? Wild.FERAL_WOLF : EntityTypes.WOLF;
			case "skeleton" -> EntityTypes.SKELETON;
			default -> EntityTypes.ZOMBIE;
		};
		Mob by = type.create(level, EntitySpawnReason.EVENT);
		if (by == null) {
			living.kill(level);
			return;
		}
		by.snapTo(living.getX(), living.getY(), living.getZ(), 0.0F, 0.0F);
		PowersCompat.knockOut(level, living, 200);
		PowersCompat.executeBy(level, living, by);
		if (living.isAlive()) {
			living.kill(level);
		}
	}

	/** A rough kind for one put back, for {@link Meetings#person}. */
	private static String kindOf(LivingEntity e) {
		EntityType<?> t = e.getType();
		return t == EntityTypes.WOLF || Wild.FERAL_WOLF != null && t == Wild.FERAL_WOLF ? "wolf" : t == EntityTypes.ZOMBIE ? "zombie"
			: t == EntityTypes.SKELETON ? "skeleton" : "person";
	}
}
