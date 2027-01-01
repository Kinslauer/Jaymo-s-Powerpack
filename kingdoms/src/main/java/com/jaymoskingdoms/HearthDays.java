package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Hearthstead village's own days, our remake for MCA's villagers of what its life code did for vanilla's (Andy's picks,
 * 2026-12-02), round its landmark lots:
 * <ul>
 * <li><b>Bandstand</b>: on even evenings two of the village play a tune on the bandstand, notes rising, and folk gather
 * round to listen.</li>
 * <li><b>Campfire circle</b>: other evenings (every evening with no bandstand) folk sit round its fire and talk, as a
 * band's camp does ({@link CampSuppers}).</li>
 * <li><b>School</b>: six mornings in seven the children go to school and sit facing the librarian, who teaches.</li>
 * <li><b>Observatory</b>: on clear nights the cartographer goes up and watches the stars, and can be asked what's coming ({@link SkyWatchers}).</li>
 * <li><b>Kite hill</b>: on fine afternoons children run about the hill flying kites.</li>
 * <li><b>Wishing well</b>: now and then by day someone passing tosses a coin in, the land's own coin
 * ({@link Currencies#at}; never an emerald), and makes a wish. The coin is gone into the water.</li>
 * </ul>
 * Each takes only folk with nothing else to do ({@link Routines#freeOf}), and lets them go for anything that needs them.
 */
public final class HearthDays {
	static final int EVERY = 20;
	/** Landmarks are looked for round players this often (ticks). */
	static final int LANDMARK_TICKS = 600;
	/** Folk are drawn to a landmark from this far; it's reached within {@link #AT}. */
	static final double DRAWN = 40.0, AT = 3.0;
	static final int MUSICIANS = 2, LISTENERS = 6, AROUND_FIRE = 6, PUPILS = 8, KITES = 3;
	/** The hours (time of day). */
	static final long EVENING_FROM = 12000L, EVENING_TO = 13500L, SCHOOL_FROM = 1000L, SCHOOL_TO = 5000L,
		STARS_FROM = 13000L, STARS_TO = 17000L, KITES_FROM = 6000L, KITES_TO = 11000L, WISH_FROM = 2000L, WISH_TO = 11000L;
	/** A wish at a given well is made one check in this many. */
	static final int WISH_CHANCE = 180;
	/** Lines each kind of moment has ({@code hearth.jaymoskingdoms.<kind>.<n>}). */
	static final int LINES = 4;
	static final double SPEECH_RANGE = 12.0;
	static final String KITE_TAG = "jaymoskingdoms.hearth_kite";
	/** A tune for the bandstand: pitches on the note block scale (0 to 24). */
	static final int[] TUNE = {12, 14, 16, 12, 16, 17, 19, 19, 17, 16, 14, 12, 7, 12, 14, 12};

	enum Kind {
		PLAY("bandstand", "concert"), LISTEN("bandstand", "concert"), FIRESIDE("campfire_circle", "campfire"), TEACH("school", "school"),
		LEARN("school", "pupil"), STARS("observatory", "stars"), KITE("kite_hill", "kites"), WISH("wishing_well", "wish");

		final String lot, lines;

		Kind(String lot, String lines) {
			this.lot = lot;
			this.lines = lines;
		}
	}

	/** One of the village's landmark lots: its kind ({@code bandstand}...), its box, and which way it was turned. */
	record Mark(String lot, BoundingBox box, Rotation turn) {
		BlockPos middle() {
			return this.box.getCenter().atY(this.box.minY() + 1);
		}

		String key() {
			return this.lot + "@" + this.box.getCenter().asLong();
		}
	}

	private static final class Act {
		final Kind kind;
		final Mark mark;
		final BlockPos spot;
		boolean there;
		int beat;
		Display.@Nullable ItemDisplay kite;

		Act(Kind kind, Mark mark, BlockPos spot) {
			this.kind = kind;
			this.mark = mark;
			this.spot = spot;
		}
	}

	private static final Map<UUID, Act> ACTS = new HashMap<>();
	private static final Set<UUID> LIVE_KITES = new HashSet<>();
	/** Coins in the air over a well, and when each is gone into the water. */
	private static final Map<ItemEntity, Long> COINS = new HashMap<>();
	static final long COIN_TICKS = 30L;
	private static List<Mark> marks = List.of();
	private static long marksAt = Long.MIN_VALUE;

	private HearthDays() {
	}

	static void register() {
		if (!Hearthstead.LOADED) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(HearthDays::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a kite left over from before a restart)
			if (entity instanceof Display.ItemDisplay && entity.entityTags().contains(KITE_TAG) && !LIVE_KITES.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Act a : ACTS.values()) {
				if (a.kite != null) {
					a.kite.discard();
				}
			}
			ACTS.clear();
			LIVE_KITES.clear();
			COINS.keySet().forEach(ItemEntity::discard);
			COINS.clear();
			marks = List.of();
			marksAt = Long.MIN_VALUE;
		});
	}

	/** {@code v} is at one of a village's moments here. */
	public static boolean busy(Villager v) {
		return ACTS.containsKey(v.getUUID());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		if (level.players().isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		COINS.entrySet().removeIf(e -> {
			if (e.getValue() <= now || e.getKey().isRemoved()) {
				e.getKey().discard();
				return true;
			}
			return false;
		});
		if (now - marksAt >= LANDMARK_TICKS) {
			marks = landmarks(level);
			marksAt = now;
			watchers(level);
		}
		long t = Royals.timeOfDay(level);
		long day = Production.day(server);
		for (Iterator<Map.Entry<UUID, Act>> it = ACTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Act> e = it.next();
			Villager v = level.getEntity(e.getKey()) instanceof Villager found ? found : null;
			Act a = e.getValue();
			if (v == null || !v.isAlive() || !going(level, a.kind, a.mark, t, day) || v.getTarget() != null || v.hurtTime > 0 || v.isSleeping()
				|| Approaches.talking(v) || McaCompat.panicking(v)) {
				end(v, a);
				it.remove();
				continue;
			}
			if (!carryOn(level, v, a, t)) {
				end(v, a);
				it.remove();
			}
		}
		for (Mark m : marks) {
			if (!Loaded.made(level, m.box().minX(), m.box().minZ(), m.box().maxX(), m.box().maxZ())) {
				continue;
			}
			for (Kind k : Kind.values()) {
				if (k.lot.equals(m.lot()) && going(level, k, m, t, day)) {
					gather(level, k, m, t);
				}
			}
		}
	}

	/** The cartographer of a village with an observatory is the one to ask how long there is left ({@link SkyWatchers#SUMS_TAG}), and the observatory has its telescope and sphere ({@link Observatory}). */
	private static void watchers(ServerLevel level) {
		for (Mark m : marks) {
			if (m.lot().equals(Kind.STARS.lot) && Loaded.made(level, m.box().minX(), m.box().minZ(), m.box().maxX(), m.box().maxZ())) {
				Observatory.fit(level, m.box(), m.turn());
				for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(m.middle()).inflate(DRAWN),
					v -> v.isAlive() && v.getVillagerData().profession().is(VillagerProfession.CARTOGRAPHER))) {
					v.addTag(SkyWatchers.SUMS_TAG);
				}
			}
		}
	}

	// ---- when ----------------------------------------------------------------------------------------------------------

	/** Whether {@code kind}'s moment is on at {@code m} at {@code t} on {@code day}. */
	private static boolean going(ServerLevel level, Kind kind, Mark m, long t, long day) {
		return switch (kind) {
			case PLAY, LISTEN -> t >= EVENING_FROM && t < EVENING_TO && day % 2 == 0 && !level.isRainingAt(m.middle().above(2));
			case FIRESIDE -> t >= EVENING_FROM && t < EVENING_TO && (day % 2 == 1 || !hasNear(m, "bandstand")) && !level.isRainingAt(m.middle().above(2));
			case TEACH, LEARN -> t >= SCHOOL_FROM && t < SCHOOL_TO && day % 7 != 6;
			case STARS -> t >= STARS_FROM && t < STARS_TO && !level.isRaining() && !level.isThundering();
			case KITE -> t >= KITES_FROM && t < KITES_TO && !level.isRaining();
			case WISH -> t >= WISH_FROM && t < WISH_TO;
		};
	}

	private static boolean hasNear(Mark m, String lot) {
		for (Mark o : marks) {
			if (o.lot().equals(lot) && o.box().getCenter().closerThan(m.box().getCenter(), 160.0)) {
				return true;
			}
		}
		return false;
	}

	// ---- who -----------------------------------------------------------------------------------------------------------

	/** Tops up {@code kind}'s folk at {@code m} from those free nearby. */
	private static void gather(ServerLevel level, Kind kind, Mark m, long t) {
		int want = switch (kind) {
			case PLAY -> MUSICIANS;
			case LISTEN -> count(Kind.PLAY, m) > 0 ? LISTENERS : 0;
			case FIRESIDE -> AROUND_FIRE;
			case TEACH, STARS -> 1;
			case LEARN -> count(Kind.TEACH, m) > 0 ? PUPILS : 0;
			case KITE -> KITES;
			case WISH -> level.getRandom().nextInt(WISH_CHANCE) == 0 ? 1 : 0;
		};
		int have = count(kind, m);
		if (have >= want) {
			return;
		}
		BlockPos middle = m.middle();
		List<Villager> near = level.getEntitiesOfClass(Villager.class, new AABB(middle).inflate(DRAWN), v -> v.isAlive() && fits(level, kind, v, t));
		near.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(middle))));
		RandomSource random = level.getRandom();
		for (Villager v : near) {
			if (have >= want) {
				break;
			}
			BlockPos spot = spot(level, kind, m, have, random);
			ACTS.put(v.getUUID(), new Act(kind, m, spot));
			have++;
		}
	}

	private static int count(Kind kind, Mark m) {
		int n = 0;
		for (Act a : ACTS.values()) {
			if (a.kind == kind && a.mark.equals(m)) {
				n++;
			}
		}
		return n;
	}

	/** {@code v} can be taken for {@code kind}: free, and the right one for it. */
	private static boolean fits(ServerLevel level, Kind kind, Villager v, long t) {
		if (ACTS.containsKey(v.getUUID()) || HearthWork.busy(v) || Routines.busy(v) || !Routines.idle(v) || Meals.eating(v)) {
			return false;
		}
		Holder<VillagerProfession> trade = v.getVillagerData().profession();
		return switch (kind) {
			case TEACH -> trade.is(VillagerProfession.LIBRARIAN);
			case STARS -> trade.is(VillagerProfession.CARTOGRAPHER);
			case LEARN, KITE -> v.isBaby();
			case PLAY, WISH -> !v.isBaby() && Routines.freeOf(v, t);
			case LISTEN, FIRESIDE -> Routines.freeOf(v, t);
		};
	}

	/** Where the {@code n}th of {@code kind} stands at {@code m}. */
	private static BlockPos spot(ServerLevel level, Kind kind, Mark m, int n, RandomSource random) {
		BlockPos middle = m.middle();
		BlockPos glass = kind == Kind.STARS ? Observatory.telescope(level, m.box(), m.turn()) : null;
		if (glass != null) {
			// (by the telescope, on the side away from the sphere)
			BlockPos by = glass.relative(m.turn().rotate(Direction.WEST));
			return Construction.standable(level, by, 2);
		}
		BlockPos at = switch (kind) {
			case PLAY, TEACH, STARS, WISH -> middle.offset(n, 0, 0);
			case LISTEN, LEARN, FIRESIDE -> {
				double a = n * (Math.PI * 2.0 / 7.0) + random.nextDouble() * 0.3;
				int r = kind == Kind.LEARN ? 3 : 4;
				yield middle.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
			}
			case KITE -> middle.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4);
		};
		return Construction.standable(level, at, 4);
	}

	// ---- doing ---------------------------------------------------------------------------------------------------------

	/** One step of {@code v}'s part; false if it can't go on. */
	private static boolean carryOn(ServerLevel level, Villager v, Act a, long t) {
		Vec3 spot = Vec3.atBottomCenterOf(a.spot);
		if (!a.there) {
			if (v.position().distanceToSqr(spot) <= AT * AT) {
				a.there = true;
				v.getNavigation().stop();
			} else {
				BehaviorUtils.setWalkAndLookTargetMemories(v, a.spot, a.kind == Kind.KITE ? 0.7F : 0.5F, 1);
				return true;
			}
		}
		RandomSource random = v.getRandom();
		a.beat++;
		BlockPos middle = a.mark.middle();
		switch (a.kind) {
			case PLAY -> {
				v.getLookControl().setLookAt(middle.getX() + 4, v.getEyeY(), middle.getZ());
				v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				int pitch = TUNE[a.beat % TUNE.length];
				SoundEvent sound = (v.getUUID().hashCode() & 1) == 0 ? SoundEvents.NOTE_BLOCK_FLUTE.value() : SoundEvents.NOTE_BLOCK_GUITAR.value();
				level.playSound(null, v.getX(), v.getY(), v.getZ(), sound, SoundSource.NEUTRAL, 1.0F, (float) Math.pow(2.0, (pitch - 12) / 12.0));
				level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getEyeY() + 0.6, v.getZ(), 0, pitch / 24.0, 0.0, 0.0, 1.0);
			}
			case LISTEN -> {
				v.getLookControl().setLookAt(middle.getX() + 0.5, middle.getY() + 1.5, middle.getZ() + 0.5);
				say(level, v, a, random, 40);
			}
			case FIRESIDE -> {
				Vec3 fire = fire(level, a.mark);
				if (!GroundSeats.sitting(v)) {
					GroundSeats.sitDown(v, fire);
				}
				say(level, v, a, random, 30);
			}
			case TEACH -> {
				v.getLookControl().setLookAt(middle.getX() + 0.5, v.getEyeY(), middle.getZ() + 3.5);
				if (random.nextInt(6) == 0) {
					v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					level.playSound(null, v.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.6F, 1.0F);
				}
				say(level, v, a, random, 8);
			}
			case LEARN -> {
				Vec3 teacher = Vec3.atCenterOf(middle);
				if (!GroundSeats.sitting(v)) {
					GroundSeats.sitDown(v, teacher);
				}
				say(level, v, a, random, 50);
			}
			case STARS -> {
				// looking up, turning slowly across the sky
				double turn = a.beat * 0.15;
				v.getLookControl().setLookAt(v.getX() + Math.cos(turn) * 4.0, v.getEyeY() + 12.0, v.getZ() + Math.sin(turn) * 4.0);
				say(level, v, a, random, 30);
			}
			case KITE -> kite(level, v, a, random);
			case WISH -> {
				wish(level, v, a);
				return false;
			}
		}
		return true;
	}

	private static void say(ServerLevel level, Villager v, Act a, RandomSource random, int oneIn) {
		if (random.nextInt(oneIn) == 0) {
			Speech.say(level, v, Component.translatable("hearth.jaymoskingdoms." + a.kind.lines + "." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		}
	}

	/** The fire at the middle of a campfire circle (a lit campfire in it), else its middle. */
	private static Vec3 fire(ServerLevel level, Mark m) {
		BoundingBox b = m.box();
		for (BlockPos p : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), Math.min(b.maxY(), b.minY() + 4), b.maxZ())) {
			if (level.getBlockState(p).getBlock() instanceof CampfireBlock) {
				return Vec3.atCenterOf(p);
			}
		}
		return Vec3.atCenterOf(m.middle());
	}

	/** A child runs about the hill with a kite flying high behind, on the wind. */
	private static void kite(ServerLevel level, Villager v, Act a, RandomSource random) {
		if (a.kite == null || a.kite.isRemoved()) {
			a.kite = newKite(level, v, random);
			if (a.kite == null) {
				return;
			}
		}
		if (a.beat % 5 == 0) {
			BlockPos run = Construction.standable(level, a.mark.middle().offset(random.nextInt(11) - 5, 0, random.nextInt(11) - 5), 4);
			BehaviorUtils.setWalkAndLookTargetMemories(v, run, 0.7F, 1);
		}
		double sway = Math.sin(a.beat * 0.6) * 1.5;
		a.kite.snapTo(v.getX() - 4.0 + sway, v.getY() + 8.0 + Math.sin(a.beat * 0.9), v.getZ() + 2.0, a.kite.getYRot() + 6.0F, 0.0F);
	}

	private static Display.@Nullable ItemDisplay newKite(ServerLevel level, Villager v, RandomSource random) {
		Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		if (display == null) {
			return null;
		}
		String[] colours = {"red", "yellow", "light_blue", "lime", "orange", "magenta", "white"};
		Item banner = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(colours[random.nextInt(colours.length)] + "_banner"));
		CompoundTag tag = new CompoundTag();
		ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), new ItemStack(banner == Items.AIR ? Items.PAPER : banner))
			.result().ifPresent(item -> tag.put("item", item));
		tag.putString("item_display", "fixed");
		tag.putInt("teleport_duration", EVERY);
		CompoundTag transform = new CompoundTag();
		transform.put("translation", floats(0.0F, 0.0F, 0.0F));
		// tilted into the wind
		transform.put("left_rotation", floats(-0.38268343F, 0.0F, 0.0F, 0.9238795F));
		transform.put("scale", floats(1.2F, 1.2F, 1.2F));
		transform.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
		tag.put("transformation", transform);
		display.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		display.addTag(KITE_TAG);
		display.snapTo(v.getX() - 4.0, v.getY() + 8.0, v.getZ() + 2.0, 0.0F, 0.0F);
		if (!level.addFreshEntity(display)) {
			return null;
		}
		LIVE_KITES.add(display.getUUID());
		return display;
	}

	/** A coin tossed into the well, a splash, and the wish said. */
	private static void wish(ServerLevel level, Villager v, Act a) {
		BlockPos middle = a.mark.middle();
		v.getLookControl().setLookAt(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5);
		v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Item coin = Currencies.at(level, middle).item();
		ItemEntity thrown = new ItemEntity(level, v.getX(), v.getEyeY() - 0.2, v.getZ(), new ItemStack(coin));
		Vec3 to = Vec3.atCenterOf(middle).subtract(thrown.position()).normalize().scale(0.25);
		thrown.setDeltaMovement(to.x, 0.25, to.z);
		thrown.setNeverPickUp();
		// (gone into the water a moment later: it isn't left lying about)
		if (level.addFreshEntity(thrown)) {
			COINS.put(thrown, level.getGameTime() + COIN_TICKS);
		}
		level.playSound(null, middle, SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.4F, 1.6F);
		level.sendParticles(ParticleTypes.SPLASH, middle.getX() + 0.5, middle.getY() + 0.5, middle.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.05);
		Speech.say(level, v, Component.translatable("hearth.jaymoskingdoms.wish." + v.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}

	private static void end(@Nullable Villager v, Act a) {
		if (a.kite != null) {
			LIVE_KITES.remove(a.kite.getUUID());
			a.kite.discard();
		}
		if (v != null && (a.kind == Kind.FIRESIDE || a.kind == Kind.LEARN)) {
			GroundSeats.standUp(v);
		}
	}

	// ---- where ---------------------------------------------------------------------------------------------------------

	/** The landmark lots of the Hearthstead villages round the players. */
	private static List<Mark> landmarks(ServerLevel level) {
		Set<String> lots = new HashSet<>();
		for (Kind k : Kind.values()) {
			lots.add(k.lot);
		}
		Map<String, Mark> out = new HashMap<>();
		for (ServerPlayer player : level.players()) {
			for (StructureStart start : VillagePieces.starts(level, player, HearthVillages::is).values()) {
				for (StructurePiece piece : start.getPieces()) {
					String lot = HearthVillages.lot(Seats.name(piece));
					if (lots.contains(lot)) {
						Mark m = new Mark(lot, piece.getBoundingBox(), piece.getRotation());
						out.put(m.key(), m);
					}
				}
			}
		}
		return new ArrayList<>(out.values());
	}

	private static ListTag floats(float... values) {
		ListTag list = new ListTag();
		for (float value : values) {
			list.add(FloatTag.valueOf(value));
		}
		return list;
	}
}
