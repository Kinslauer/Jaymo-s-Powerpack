package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.BlossomBlocks;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.seas.Mohknee;
import com.mojang.math.Transformation;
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
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The full moon festival of the blossom folk (Andy's pick: "Rice cakes, lanterns and dancing by the water, once a month, all
 * night"). On the night of every full moon a town or village of Mohknee rings its bell once it's dark, and its people get
 * up, or stay up, and go down to the nearest open water ({@link #shore}; to the square, if it has none). Each sets a paper
 * lantern afloat; then they dance in a ring that turns till morning, or stand by the water with a rice cake. One plays the
 * flute. The children run about until midnight and are sent to bed. At first light all go home.
 * <p>
 * A player who comes is given a rice cake (and {@link Festivals#WELCOME_REP}) once a night, and may set a paper lantern of
 * their own afloat there: use one on the water.
 * <p>
 * It isn't kept under a blood moon, in the rain, at war or while the town is under attack or its guards are called out; the
 * guards, the archers and the ruler keep their usual night. A festival day still going on in the evening
 * ({@link Festivals}) is finished first. Who's at it stays out of bed by {@link #keepsUp} ({@code VillagerFestivalMixin}).
 * Nothing is saved: a town loaded halfway through the night takes it up again.
 */
public final class MoonFestival {
	/** The night it's kept, by the time of day; the children's bedtime. */
	static final long FROM = 12600L, TILL = 23000L, CHILDREN_TILL = 18000L;
	/** Looked at this often (ticks); whether a town is fit to keep it, this often. */
	static final int EVERY = 20, FIT_EVERY = 200;
	/** How far folk are drawn from, how many at most, and the chance each look that a free one comes. */
	static final double DRAWN = 96.0;
	static final int MOST = 24;
	static final float JOIN_CHANCE = 0.15F;
	/** How often a sleeper is called before they're let be. */
	static final int CALLS = 3;
	/** The water: looked for this far from the bell, this far above or below it, and the walk back from it to dry land. */
	static final int WATER_SEARCH = 64, WATER_STEP = 2, WATER_HIGH = 12, SHORE_WALK = 12;
	/** The ring of dancers: how far from the water its middle is, its size, how many it holds and its turn each look (radians). */
	static final int RING_BACK = 5, RING_MOST = 10;
	static final double RING = 3.0, TURN = 0.22;
	/** Lanterns on the water at most (a town), how long each burns (ticks), its size and how far it drifts a look (blocks). */
	static final int AFLOAT_MOST = 16, BURNS_MIN = 2400, BURNS_MORE = 2400;
	static final float LANTERN_SIZE = 0.6F;
	static final double DRIFT = 0.22;
	static final String AFLOAT_TAG = "jaymoskingdoms.afloat";
	/** One given up on the way there after this long (ticks). */
	static final int TRAVEL_TICKS = 1200;
	/** One with something else on (a word with somebody, a fright) keeps their place this long (ticks). */
	static final int AWAY_TICKS = 600;
	static final float WALK = 0.6F, DANCE = 0.45F, RUN = 0.8F;
	static final float SAY_CHANCE = 0.015F, ACT_CHANCE = 0.35F;
	static final double SPEECH_RANGE = 12.0, GUEST = 16.0, LAUNCH_REACH = 5.0, LAUNCH_NEAR = 24.0;
	static final int LINES = 4, CHEER = 4;

	enum Part {
		LANTERN, DANCE, CAKES, MUSIC, PLAY;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Where it's held: the middle of the ring, the water's edge, and the water a lantern is set down on (null without any). */
	record Ground(BlockPos ring, BlockPos edge, @Nullable BlockPos water) {
	}

	private static final class Goer {
		Part part;
		BlockPos to;
		/** When they set out for where their part is; whether they've got there. */
		long since;
		boolean there;
		/** When they were last free to be at it. */
		long free;
		/** Their place in the ring. */
		double angle;

		Goer(Part part, BlockPos to, long since) {
			this.part = part;
			this.to = to;
			this.since = since;
			this.free = since;
		}
	}

	private static final class Afloat {
		final Display.BlockDisplay lantern;
		final long out;
		double heading;

		Afloat(Display.BlockDisplay lantern, long out, double heading) {
			this.lantern = lantern;
			this.out = out;
			this.heading = heading;
		}
	}

	private static final class Night {
		final long day;
		final Ground ground;
		final Map<UUID, Goer> goers = new HashMap<>();
		final Map<UUID, Integer> called = new HashMap<>();
		final Set<UUID> guests = new HashSet<>();
		final List<Afloat> afloat = new ArrayList<>();
		@Nullable UUID musician;
		double turn;
		boolean fit = true;
		long fitAt;

		Night(long day, Ground ground, long now) {
			this.day = day;
			this.ground = ground;
			this.fitAt = now;
		}
	}

	/** Town id → the festival it's keeping tonight. */
	private static final Map<Integer, Night> NIGHTS = new HashMap<>();
	/** Everyone at one. */
	private static final Set<UUID> UP = new HashSet<>();
	/** The lanterns on the water that are ours to put out. */
	private static final Set<UUID> LIT = new HashSet<>();

	private MoonFestival() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MoonFestival::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NIGHTS.clear();
			UP.clear();
			LIT.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a lantern kept from a night that's over)
			if (entity instanceof Display.BlockDisplay && entity.entityTags().contains(AFLOAT_TAG) && !LIT.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		UseItemCallback.EVENT.register((player, level, hand) -> launch(player, hand));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> launch(player, hand));
	}

	// ---- asked by others ------------------------------------------------------------------------------------------------

	/** {@code v} is at a full moon festival just now. */
	static boolean going(LivingEntity v) {
		return UP.contains(v.getUUID());
	}

	/** {@code f} is keeping the full moon just now. */
	static boolean keeping(Faction f) {
		Night night = NIGHTS.get(f.id());
		return night != null && night.fit;
	}

	/** {@code at} is within {@code range} of where a town is keeping the full moon just now. */
	static boolean near(ServerLevel level, BlockPos at, double range) {
		if (NIGHTS.isEmpty() || level != Factions.level(level.getServer())) {
			return false;
		}
		for (Night night : NIGHTS.values()) {
			if (night.fit && night.ground.ring().closerThan(at, range)) {
				return true;
			}
		}
		return false;
	}

	/** {@code body} isn't sent to bed by the hour: they're at the festival. True if the brain's hours are to be left alone. */
	public static boolean keepsUp(LivingEntity body) {
		if (UP.isEmpty() || !UP.contains(body.getUUID())) {
			return false;
		}
		if (body instanceof Villager v && v.getBrain().isActive(Activity.REST)) {
			v.getBrain().setActiveActivityIfPossible(Activity.IDLE);
		}
		return true;
	}

	// ---- when and who -----------------------------------------------------------------------------------------------------

	/** The hours of a full moon night, and not one of the blood moons. */
	static boolean tonight(ServerLevel level) {
		long t = Royals.timeOfDay(level);
		return t >= FROM && t < TILL && !Moons.blood(level.getServer()) && Lycans.fullMoon(level, level.getOverworldClockTime());
	}

	/** {@code f} is one of the blossom folk's own places on Mohknee: of a clan, or a village among its cherries not sworn yet. */
	static boolean keeps(ServerLevel level, Faction f) {
		return !f.fallen() && (BlossomClans.of(level.getServer(), f) != null
			|| f.type() == FactionType.VILLAGE && Mohknee.on(level, f.seat()) && BlossomVillages.blossom(level, f));
	}

	private static boolean fit(ServerLevel level, Faction f, BlockPos ground) {
		MinecraftServer server = level.getServer();
		return !level.isRainingAt(ground.above()) && !Festivals.keeping(level, f) && !Economy.atWar(server, f)
			&& !Economy.underAttack(server, f) && !TownAlert.on(level, f.id());
	}

	/** One of the townsfolk, its workers too: not a guard or its ruler, a visitor, or anyone's prisoner. */
	private static boolean townsfolk(Villager v) {
		if (!v.isAlive() || v.isNoAi() || v instanceof Worker w && w.role() >= 0 && !Worker.isWork(w.role()) || StreetFolk.guard(v) || Visitors.is(v) || Captives.bound(v)
			|| Arrests.held(v) || Downed.isDowned(v)) {
			return false;
		}
		return true;
	}

	/** {@code v} has nothing else on: a town's worker once its day's work is over ({@link Homes#bedtime}), anyone else as of an evening. */
	private static boolean free(ServerLevel level, Villager v) {
		if (v instanceof Worker w && w.role() >= 0) {
			return Homes.bedtime(level) && !w.isCarrying() && !Rickshaws.onDuty(v) && Routines.idle(v) && !Meals.eating(v);
		}
		return Routines.freeOf(v, Routines.NIGHT);
	}

	// ---- where ------------------------------------------------------------------------------------------------------------

	/** The nearest open water to {@code seat} with a bank to stand on, or the square itself. Loaded land only. */
	static Ground ground(ServerLevel level, BlockPos seat) {
		for (int r = WATER_STEP; r <= WATER_SEARCH; r += WATER_STEP) {
			for (int dx = -r; dx <= r; dx += WATER_STEP) {
				// (the ring of the square this far out: both ends of each column, and all of the first and last)
				int step = Math.abs(dx) == r ? WATER_STEP : 2 * r;
				for (int dz = -r; dz <= r; dz += step) {
					if (open(level, seat, seat.getX() + dx, seat.getZ() + dz)) {
						Ground found = shore(level, seat, seat.getX() + dx, seat.getZ() + dz);
						if (found != null) {
							return found;
						}
					}
				}
			}
		}
		BlockPos square = Construction.standable(level, seat, 3);
		return new Ground(square, square, null);
	}

	/** The water on top at ({@code x}, {@code z}), or null: dry, roofed over, or not loaded. */
	private static @Nullable BlockPos water(ServerLevel level, int x, int z) {
		if (!Loaded.made(level, x, z)) {
			return null;
		}
		BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
		return level.getFluidState(top).is(FluidTags.WATER) && level.getBlockState(top).getCollisionShape(level, top).isEmpty() ? top : null;
	}

	/** A pool about five across or more, not a ditch or a paddy. */
	private static boolean open(ServerLevel level, BlockPos seat, int x, int z) {
		BlockPos mid = water(level, x, z);
		if (mid == null || Math.abs(mid.getY() - seat.getY()) > WATER_HIGH) {
			return false;
		}
		int wet = 0;
		for (int dx = -2; dx <= 2; dx += 2) {
			for (int dz = -2; dz <= 2; dz += 2) {
				BlockPos at = water(level, x + dx, z + dz);
				wet += at != null && at.getY() == mid.getY() ? 1 : 0;
			}
		}
		return wet >= 6;
	}

	/** From the water at ({@code x}, {@code z}) back toward {@code seat}: the first bank to stand on, and the ring behind it. */
	private static @Nullable Ground shore(ServerLevel level, BlockPos seat, int x, int z) {
		Vec3 from = new Vec3(x + 0.5, 0.0, z + 0.5);
		Vec3 back = new Vec3(seat.getX() + 0.5, 0.0, seat.getZ() + 0.5).subtract(from);
		if (back.lengthSqr() < 1.0) {
			return null;
		}
		back = back.normalize();
		BlockPos wet = water(level, x, z);
		for (int i = 1; i <= SHORE_WALK && wet != null; i++) {
			BlockPos column = BlockPos.containing(from.add(back.scale(i)));
			BlockPos more = water(level, column.getX(), column.getZ());
			if (more != null) {
				wet = more;
				continue;
			}
			BlockPos edge = bank(level, column, wet.getY() + 1);
			if (edge == null) {
				return null;
			}
			for (int off = RING_BACK; off > 0; off--) {
				BlockPos ring = bank(level, BlockPos.containing(Vec3.atCenterOf(edge).add(back.scale(off))), edge.getY());
				if (ring != null) {
					return new Ground(ring, edge, wet);
				}
			}
			return new Ground(edge, edge, wet);
		}
		return null;
	}

	/**
	 * Open ground to stand on in {@code column}, within a step or two of {@code y}: firm ground under it, room for a body,
	 * no water. Looked for at that height, not from the sky down, so a roof, a cart or a bough over the shore doesn't hide it.
	 */
	private static @Nullable BlockPos bank(ServerLevel level, BlockPos column, int y) {
		if (!Loaded.made(level, column.getX(), column.getZ())) {
			return null;
		}
		for (int dy = 2; dy >= -2; dy--) {
			BlockPos at = new BlockPos(column.getX(), y + dy, column.getZ());
			BlockPos under = at.below();
			if (level.getBlockState(under).isFaceSturdy(level, under, net.minecraft.core.Direction.UP) && level.getFluidState(under).isEmpty()
				&& level.getFluidState(at).isEmpty() && level.getBlockState(at).getCollisionShape(level, at).isEmpty()
				&& level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
				return at;
			}
		}
		return null;
	}

	// ---- the night --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % EVERY != 7) {
			return;
		}
		if (!tonight(level)) {
			if (!NIGHTS.isEmpty()) {
				List.copyOf(NIGHTS.keySet()).forEach(id -> over(level, id));
			}
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (level.isPositionEntityTicking(f.seat()) && keeps(level, f)) {
				look(level, f);
			} else if (NIGHTS.containsKey(f.id())) {
				over(level, f.id());
			}
		}
		// (a town that's gone altogether)
		for (int id : List.copyOf(NIGHTS.keySet())) {
			if (Factions.get(server, id) == null) {
				over(level, id);
			}
		}
	}

	/** One look at {@code f}'s festival, begun if it isn't yet. */
	static void look(ServerLevel level, Faction f) {
		long now = level.getGameTime(), day = Festivals.day(level);
		Night night = NIGHTS.get(f.id());
		if (night != null && night.day != day) {
			over(level, f.id());
			night = null;
		}
		if (night == null) {
			if (!fit(level, f, f.seat())) {
				return;
			}
			night = new Night(day, ground(level, f.seat()), now);
			NIGHTS.put(f.id(), night);
			level.playSound(null, f.seat(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 0.8F);
			Heard.tell(level, Vec3.atCenterOf(f.seat()), 64.0, Component.translatable("message.jaymoskingdoms.moon_festival", f.name()));
		}
		if (now - night.fitAt >= FIT_EVERY) {
			night.fitAt = now;
			night.fit = fit(level, f, night.ground.ring());
		}
		drift(level, night, now);
		if (!night.fit) {
			// (home, till the rain's over or the danger past)
			for (UUID id : List.copyOf(night.goers.keySet())) {
				leave(level, night, id);
			}
			return;
		}
		boolean late = Royals.timeOfDay(level) >= CHILDREN_TILL;
		night.turn += TURN;
		for (Iterator<Map.Entry<UUID, Goer>> it = night.goers.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Goer> e = it.next();
			Goer g = e.getValue();
			boolean stays = level.getEntity(e.getKey()) instanceof Villager v && townsfolk(v) && !v.isSleeping() && !(v.isBaby() && late)
				&& (free(level, v) ? step(level, night, v, g, now) : now - g.free <= AWAY_TICKS);
			if (!stays) {
				it.remove();
				left(level, e.getKey());
			}
		}
		if (night.goers.size() < MOST) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(DRAWN), MoonFestival::townsfolk)) {
				if (night.goers.size() >= MOST) {
					break;
				}
				if (UP.contains(v.getUUID()) || Festivals.going(v) || v.isBaby() && late || level.getRandom().nextFloat() >= JOIN_CHANCE) {
					continue;
				}
				if (v.isSleeping()) {
					// (called out of bed, a few times at most: one who has been and gone back to it is let sleep)
					if (night.called.merge(v.getUUID(), 1, Integer::sum) > CALLS) {
						continue;
					}
					v.stopSleeping();
				}
				if (Frights.covering(v.getUUID()) != null) {
					// (only on the way in for the night, and frightened of nothing: they come here instead)
					Frights.calm(v.getUUID());
				}
				if (free(level, v)) {
					join(level, night, v, now);
				}
			}
		}
		guests(level, f, night);
	}

	/** {@code v} comes along: the first to play, the children to run about, the rest to set a lantern on the water. */
	static void join(ServerLevel level, Night night, Villager v, long now) {
		night.called.put(v.getUUID(), CALLS);
		Part part;
		if (v.isBaby()) {
			part = Part.PLAY;
		} else if (night.musician == null || !night.goers.containsKey(night.musician)) {
			night.musician = v.getUUID();
			part = Part.MUSIC;
		} else {
			part = night.ground.water() == null ? after(night, v) : Part.LANTERN;
		}
		Goer g = new Goer(part, night.ground.ring(), now);
		night.goers.put(v.getUUID(), g);
		UP.add(v.getUUID());
		keepsUp(v);
		begin(level, night, v, g, part, now);
		McaCompat.cheer(v, CHEER);
	}

	/** What a grown-up does once their lantern is afloat: into the ring while there's room, or a rice cake by the water. */
	private static Part after(Night night, Villager v) {
		long dancing = night.goers.values().stream().filter(g -> g.part == Part.DANCE).count();
		return dancing < RING_MOST && v.getRandom().nextInt(3) != 0 ? Part.DANCE : Part.CAKES;
	}

	private static void begin(ServerLevel level, Night night, Villager v, Goer g, Part part, long now) {
		RandomSource random = level.getRandom();
		g.part = part;
		g.since = now;
		g.there = false;
		BlockPos ring = night.ground.ring(), edge = night.ground.edge();
		g.to = switch (part) {
			case MUSIC -> ring;
			case DANCE -> {
				// (into the widest gap in the ring)
				g.angle = gap(night, g);
				yield place(level, night, g);
			}
			case LANTERN -> dry(level, night, edge, 1);
			case CAKES -> dry(level, night, edge, 4);
			case PLAY -> dry(level, night, ring, 6);
		};
		hold(v, part == Part.CAKES ? cake() : null);
		walk(v, g.to, v.isBaby() || random.nextInt(6) == 0 ? RUN : WALK);
	}

	/** The middle of the widest gap between those dancing. */
	private static double gap(Night night, Goer but) {
		double[] at = night.goers.values().stream().filter(g -> g != but && g.part == Part.DANCE).mapToDouble(g -> g.angle).sorted().toArray();
		if (at.length == 0) {
			return 0.0;
		}
		double best = 0.0, mid = 0.0;
		for (int i = 0; i < at.length; i++) {
			double next = i + 1 < at.length ? at[i + 1] : at[0] + Mth.TWO_PI;
			if (next - at[i] > best) {
				best = next - at[i];
				mid = at[i] + best / 2.0;
			}
		}
		return mid % Mth.TWO_PI;
	}

	/** Where {@code g}'s place in the ring is now. */
	private static BlockPos place(ServerLevel level, Night night, Goer g) {
		double a = g.angle + night.turn;
		return Construction.standable(level, BlockPos.containing(Vec3.atBottomCenterOf(night.ground.ring()).add(Math.cos(a) * RING, 0.0, Math.sin(a) * RING)), 1);
	}

	/** Somewhere dry within {@code spread} of {@code near}. */
	private static BlockPos dry(ServerLevel level, Night night, BlockPos near, int spread) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 4; i++) {
			BlockPos at = bank(level, near.offset(random.nextInt(spread * 2 + 1) - spread, 0, random.nextInt(spread * 2 + 1) - spread), near.getY());
			if (at != null) {
				return at;
			}
		}
		return near;
	}

	/** One look at {@code v}; false once they're done for the night. */
	private static boolean step(ServerLevel level, Night night, Villager v, Goer g, long now) {
		keepsUp(v);
		g.free = now;
		RandomSource random = level.getRandom();
		if (!v.blockPosition().closerThan(g.to, 2.5)) {
			if (!g.there && now - g.since > TRAVEL_TICKS) {
				return false;
			}
			if (g.part != Part.DANCE || !g.there) {
				if (v.getNavigation().isDone() || g.there) {
					walk(v, g.to, v.isBaby() ? RUN : WALK);
				}
				return true;
			}
		} else {
			g.there = true;
		}
		BlockPos water = night.ground.water();
		switch (g.part) {
			case LANTERN -> {
				look(v, water);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				afloat(level, night, Vec3.atBottomCenterOf(water), outward(night), now);
				begin(level, night, v, g, after(night, v), now);
			}
			case DANCE -> {
				// (the whole ring steps round together, arms up every other step)
				g.to = place(level, night, g);
				walk(v, g.to, DANCE);
				if ((now / EVERY & 1L) == 0L) {
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				}
			}
			case CAKES -> {
				look(v, water == null ? night.ground.ring() : water);
				if (random.nextFloat() < ACT_CHANCE / 3.0F) {
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, cake()), v.getX(), v.getEyeY() - 0.2, v.getZ(), 5, 0.1, 0.1, 0.1, 0.03);
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.4F, 1.0F);
				}
				if (random.nextInt(60) == 0) {
					// (a while by the water, then another lantern, or the ring)
					begin(level, night, v, g, water != null && random.nextBoolean() ? Part.LANTERN : after(night, v), now);
				}
			}
			case MUSIC -> {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				// (the flute, over the five notes of an old tune)
				int[] tune = {0, 1, 5, 7, 8, 12};
				int note = tune[random.nextInt(tune.length)];
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.RECORDS, 1.0F,
					(float)Math.pow(2.0, (note - 12) / 12.0));
				level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY() + 2.2, v.getZ(), 1, 0.0, 0.0, 0.0, note / 24.0);
			}
			case PLAY -> {
				if (v.getNavigation().isDone()) {
					g.to = dry(level, night, night.ground.ring(), 6);
					walk(v, g.to, RUN);
				}
			}
		}
		if (random.nextFloat() < SAY_CHANCE) {
			Speech.say(level, v, Component.translatable("festival.jaymoskingdoms.moon." + g.part.key() + "." + random.nextInt(LINES)), Speech.GOLD, SPEECH_RANGE);
		}
		return true;
	}

	/** Who has come to see it is given a rice cake by one of those there, and thanked for coming, once a night. */
	private static void guests(ServerLevel level, Faction f, Night night) {
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || night.guests.contains(p.getUUID()) || !p.blockPosition().closerThan(night.ground.ring(), GUEST) || Reputation.get(p, f.id()) < 0) {
				continue;
			}
			Villager by = null;
			for (Map.Entry<UUID, Goer> e : night.goers.entrySet()) {
				if (e.getValue().there && level.getEntity(e.getKey()) instanceof Villager v && !v.isBaby() && (by == null || v.distanceToSqr(p) < by.distanceToSqr(p))) {
					by = v;
				}
			}
			if (by == null) {
				continue;
			}
			night.guests.add(p.getUUID());
			Reputation.change(p, f, Festivals.WELCOME_REP);
			look(by, p.blockPosition());
			p.getInventory().placeItemBackInInventory(new ItemStack(cake()), net.minecraft.util.Prediction.SERVER_ONLY);
			Speech.sayTo(level, by, p, Component.translatable("festival.jaymoskingdoms.moon.guest." + level.getRandom().nextInt(LINES)), Speech.GOLD);
		}
	}

	// ---- the lanterns on the water ----------------------------------------------------------------------------------------

	/** Away from the bank, over the water (radians). */
	private static double outward(Night night) {
		BlockPos edge = night.ground.edge(), water = night.ground.water();
		return Math.atan2(water.getZ() - edge.getZ(), water.getX() - edge.getX());
	}

	/** A paper lantern set down on the water at {@code at}, drifting off toward {@code heading}. The oldest goes out if there are too many. */
	private static void afloat(ServerLevel level, Night night, Vec3 at, double heading, long now) {
		BlockPos wet = water(level, Mth.floor(at.x), Mth.floor(at.z));
		if (wet == null) {
			return;
		}
		while (night.afloat.size() >= AFLOAT_MOST) {
			out(level, night.afloat.removeFirst());
		}
		RandomSource random = level.getRandom();
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		d.setBlockState(BlossomBlocks.PAPER_LANTERN.defaultBlockState());
		d.addTag(AFLOAT_TAG);
		d.setBrightnessOverride(new Brightness(15, 15));
		d.setPosRotInterpolationDuration(EVERY);
		d.setTransformation(new Transformation(new Vector3f(-LANTERN_SIZE / 2.0F, -0.06F, -LANTERN_SIZE / 2.0F), new Quaternionf(),
			new Vector3f(LANTERN_SIZE), new Quaternionf()));
		d.snapTo(at.x, surface(level, wet), at.z, 0.0F, 0.0F);
		LIT.add(d.getUUID());
		if (level.addFreshEntity(d)) {
			night.afloat.add(new Afloat(d, now + BURNS_MIN + random.nextInt(BURNS_MORE), heading + (random.nextDouble() - 0.5)));
			level.playSound(null, at.x, d.getY(), at.z, SoundEvents.BOAT_PADDLE_WATER, SoundSource.NEUTRAL, 0.3F, 1.4F);
		} else {
			LIT.remove(d.getUUID());
		}
	}

	private static double surface(ServerLevel level, BlockPos wet) {
		FluidState water = level.getFluidState(wet);
		return wet.getY() + water.getHeight(level, wet);
	}

	/** Each lantern a little farther out, turning where it meets the bank; those burnt down go out. */
	private static void drift(ServerLevel level, Night night, long now) {
		RandomSource random = level.getRandom();
		for (Iterator<Afloat> it = night.afloat.iterator(); it.hasNext();) {
			Afloat a = it.next();
			Display.BlockDisplay d = a.lantern;
			if (now >= a.out || d.isRemoved()) {
				it.remove();
				out(level, a);
				continue;
			}
			a.heading += (random.nextDouble() - 0.5) * 0.4;
			double x = d.getX() + Math.cos(a.heading) * DRIFT, z = d.getZ() + Math.sin(a.heading) * DRIFT;
			BlockPos wet = water(level, Mth.floor(x), Mth.floor(z));
			if (wet == null || Math.abs(surface(level, wet) - d.getY()) > 0.6) {
				a.heading += Math.PI * (0.6 + random.nextDouble() * 0.8);
				continue;
			}
			d.setPos(x, surface(level, wet), z);
		}
	}

	private static void out(ServerLevel level, Afloat a) {
		LIT.remove(a.lantern.getUUID());
		if (!a.lantern.isRemoved()) {
			level.sendParticles(ParticleTypes.SMOKE, a.lantern.getX(), a.lantern.getY() + 0.3, a.lantern.getZ(), 3, 0.05, 0.05, 0.05, 0.005);
			a.lantern.discard();
		}
	}

	/** A player's own paper lantern, used on the water by a festival: set afloat with the rest. */
	private static InteractionResult launch(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (NIGHTS.isEmpty() || !(player instanceof ServerPlayer p) || p.isSpectator() || !held.is(BlossomBlocks.PAPER_LANTERN.asItem())
			|| !(p.pick(LAUNCH_REACH, 1.0F, true) instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) {
			return InteractionResult.PASS;
		}
		return launch(p, held, hit.getLocation());
	}

	static InteractionResult launch(ServerPlayer p, ItemStack held, Vec3 at) {
		ServerLevel level = p.level();
		if (level != Factions.level(level.getServer())) {
			return InteractionResult.PASS;
		}
		BlockPos wet = water(level, Mth.floor(at.x), Mth.floor(at.z));
		if (wet == null || Math.abs(surface(level, wet) - at.y) > 0.3) {
			return InteractionResult.PASS;
		}
		for (Night night : NIGHTS.values()) {
			if (!night.fit || night.ground.water() == null || !night.ground.water().closerThan(wet, LAUNCH_NEAR)) {
				continue;
			}
			if (p.getCooldowns().isOnCooldown(held)) {
				return InteractionResult.FAIL;
			}
			p.getCooldowns().addCooldown(held, 10);
			afloat(level, night, at, Math.atan2(at.z - p.getZ(), at.x - p.getX()), level.getGameTime());
			held.consume(1, p);
			return InteractionResult.SUCCESS_SERVER;
		}
		return InteractionResult.PASS;
	}

	// ---- going home -------------------------------------------------------------------------------------------------------

	private static void leave(ServerLevel level, Night night, UUID id) {
		night.goers.remove(id);
		left(level, id);
	}

	private static void left(ServerLevel level, UUID id) {
		UP.remove(id);
		if (level.getEntity(id) instanceof Villager v) {
			hold(v, null);
			// (and their own hours again, at once)
			v.getBrain().updateActivityFromSchedule(level.environmentAttributes(), level.getGameTime(), v.position());
		}
	}

	/** Town {@code id}'s festival is over: everyone home, the lanterns out. */
	static void over(ServerLevel level, int id) {
		Night night = NIGHTS.remove(id);
		if (night == null) {
			return;
		}
		List.copyOf(night.goers.keySet()).forEach(who -> leave(level, night, who));
		night.afloat.forEach(a -> out(level, a));
		night.afloat.clear();
	}

	// ---- small things -----------------------------------------------------------------------------------------------------

	/** Kitchen's sweet rice cake, or bread without it. */
	static Item cake() {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskitchen", "rice_cake")).orElse(Items.BREAD);
	}

	/** {@code what} in {@code v}'s hand for show ({@link WorkScenes#marked}), or nothing of ours; their own things are let be. */
	private static void hold(Villager v, @Nullable Item what) {
		if (WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
		if (what != null && v.getMainHandItem().isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(what));
		}
	}

	private static void look(Villager v, BlockPos at) {
		v.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
	}

	private static void walk(Villager v, BlockPos to, float speed) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, speed, 0);
	}

	// ---- for the tests ----------------------------------------------------------------------------------------------------

	static int goers(Faction f) {
		Night night = NIGHTS.get(f.id());
		return night == null ? 0 : night.goers.size();
	}

	static int afloat(Faction f) {
		Night night = NIGHTS.get(f.id());
		return night == null ? 0 : night.afloat.size();
	}
}
