package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Recruiting halls (Andy's Villager Legion pick r1; the idea only, our own design and code): a hall in a realm's town,
 * flying the realm's banners at its door, where a recruiter sells a whole squad of the town's levy at once.
 * <ul>
 * <li><b>The hall.</b> A kingdom's or a fiefdom's builders put it up once the town has its barracks and archery range
 * ({@link #FROM_SIZE} people), through their usual projects ({@link Buildings#register}): drawn here in the town's own
 * materials ({@link Buildings.Kit}), a timber hall on a stone plinth with a porch, two banners in the realm's colours either
 * side of its door and one over the muster roll inside, woven with the realm's arms when it's finished ({@link #built}). A
 * village builds nothing new: its recruiter keeps its tavern, else its archery range, else stands by its bell; a village that
 * belongs to a realm has that realm's banner hung by its door ({@link #hangBanner}).</li>
 * <li><b>The recruiter.</b> One grown townsperson of the hall's town ({@link #RECRUITER}), picked when nobody holds the post
 * and kept near the hall's door by day. Hailed (the talk wheel's Hire a squad, {@link Hails.Act#RECRUIT_SQUAD}), they
 * show today's squad: {@link #SQUAD} of the levy, for {@link #PRICE} in the town's coin (to its realm's treasury) and
 * {@link #BREAD} bread.</li>
 * <li><b>Who may hire.</b> A sworn member of the town's realm, of its overlord, or of a realm allied with either; anyone
 * else the town thinks no worse than neutral of ({@link Reputation#WELCOME} or better). Nobody at war with it.</li>
 * <li><b>Limits.</b> One squad a day for each player at each hall, and {@link #STOCK} squads a day at a town's hall
 * ({@link #VILLAGE_STOCK} at a village's). A company with less room than a squad gets as many as it has room for, for
 * that share of the price. Kept on the Overworld ({@link #POSTS}).</li>
 * <li><b>The squad.</b> New grown villagers who come out of the hall's door, signed on to your company as a coin signing
 * does ({@link Company#signRecruit}: wages, morale, kinds by kit, today's wage in the price), raised as militia in the
 * realm's tree in its levy kit ({@link Ranks#rise}). With room for another group, they're put in one named after the town
 * ({@link CompanyGroups#MOST}); the second squad from the same town joins the first's group.</li>
 * </ul>
 * Needs MCA, as the company does. The recruiters are looked to every {@link #SWEEP} ticks, only at halls a player is near.
 */
public final class RecruitingHalls {
	/** The building's catalogue id, and the town size (villagers plus folk) it's put up from. */
	public static final String ID = "recruiting_hall";
	static final int FROM_SIZE = 34;
	/** A squad's size; the squads a town's hall and a village's raise a day. */
	static final int SQUAD = 6, STOCK = 3, VILLAGE_STOCK = 2;
	/** A whole squad's price: 24 silver's worth (an emerald's worth is two silver), and the bread to feed them on the road. */
	static final long PRICE = Money.worth(12);
	static final int BREAD = 32;
	/** How often the recruiters are looked to (ticks), and only at a hall a player is this near (blocks). */
	static final int SWEEP = 600;
	static final double PLAYER_NEAR = 96.0;
	/** A new recruiter is picked from those this near the hall; the one holding the post is looked for this near it. */
	static final double PICK_NEAR = 24.0, FIND_NEAR = Economy.POPULATION_RANGE;
	/** By day the recruiter walks back to the door from farther than this (blocks), at this pace. */
	static final double MUSTER_NEAR = 6.0;
	static final float WALK = 0.5F;
	/** Lines per kind of thing the recruiter says. */
	static final int LINES = 3;

	/** On the recruiter: the faction whose hall they keep. Saved. */
	public static final AttachmentType<Integer> RECRUITER = AttachmentRegistry.create(JaymosKingdoms.id("recruiter"),
		builder -> builder.persistent(Codec.INT));

	/** A hall's day: the day, the squads raised that day, the players who raised one, and whether its realm's banner is hung (villages). */
	record Post(long day, int sold, List<String> buyers, boolean flagged) {
		static final Post NONE = new Post(-1L, 0, List.of(), false);
		static final Codec<Post> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.optionalFieldOf("day", -1L).forGetter(Post::day),
			Codec.INT.optionalFieldOf("sold", 0).forGetter(Post::sold),
			Codec.STRING.listOf().optionalFieldOf("buyers", List.of()).forGetter(Post::buyers),
			Codec.BOOL.optionalFieldOf("flagged", false).forGetter(Post::flagged)).apply(i, Post::new));

		/** As of {@code day}: a new day starts with nothing sold. */
		Post on(long day) {
			return this.day == day ? this : new Post(day, 0, List.of(), this.flagged);
		}

		Post sold(String buyer) {
			List<String> buyers = new ArrayList<>(this.buyers);
			buyers.add(buyer);
			return new Post(this.day, this.sold + 1, List.copyOf(buyers), this.flagged);
		}

		Post flag() {
			return new Post(this.day, this.sold, this.buyers, true);
		}
	}

	/** Every hall's day (faction id → post). Saved on the Overworld. */
	static final AttachmentType<Map<String, Post>> POSTS = AttachmentRegistry.create(JaymosKingdoms.id("recruiting_posts"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Post.CODEC)));

	/**
	 * Where a faction's recruiter keeps their post: its recruiting hall (a village's tavern or archery range: null for one
	 * that stands by its bell), its middle, and the realm whose levy it raises (the village's own faction for a free one).
	 */
	record Hall(Faction town, Works.@Nullable Built built, BlockPos centre, Faction realm) {
	}

	/** A hall's door, the spot just outside it, and which way is out. */
	record Door(BlockPos door, BlockPos outside, Direction out) {
	}

	/** The door of each hall found so far (by the building's corner). */
	private static final Map<Long, Door> DOORS = new HashMap<>();

	private RecruitingHalls() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RecruitingHalls::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DOORS.clear());
	}

	// ---- the hall's design ------------------------------------------------------------------------------------------

	/**
	 * The recruiting hall (9 x 10): a timber hall on a stone plinth, its door in the middle of the front, under a gabled roof
	 * that runs out over a porch on two posts. Either side of the door hangs a banner in the realm's colours (its arms woven
	 * on when it's finished, {@link #built}); inside, benches where recruits wait, a counter with the muster roll on a
	 * lectern, and behind it the realm's banner, weapons racked, a chest and a barrel. Door on the north side, as every
	 * design in {@link Buildings}.
	 */
	static Blueprint draw(ServerLevel level, Faction faction, long variant) {
		Buildings.Kit k = Buildings.Kit.of(level, faction, variant, variant);
		Buildings.Sketch s = new Buildings.Sketch(ID, 9, 10, 12);
		Palette p = k.p;
		DyeColor field = Outfits.heraldry(faction, level.getServer()).field();
		BlockState banner = Buildings.Sketch.facing(Blocks.WALL_BANNER.pick(field), Direction.NORTH);
		boolean stoneLower = k.classic || k.chance(0.6);
		// the floor: a stone plinth under the hall, the porch in front paved
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 10; z++) {
				boolean edge = z >= 1 && (x == 0 || x == 8 || z == 1 || z == 9);
				s.set(x, 0, z, z == 0 ? p.floor() : edge ? p.wall() : p.floor());
			}
		}
		// the walls: logs at the corners, a course of stone, then the timber frame's infill, a beam along the top
		for (int x = 0; x < 9; x++) {
			for (int z = 1; z < 10; z++) {
				if (!(x == 0 || x == 8 || z == 1 || z == 9)) {
					continue;
				}
				boolean corner = (x == 0 || x == 8) && (z == 1 || z == 9);
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, corner ? p.log() : y == 1 && stoneLower ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : k.infill);
				}
				s.set(x, 4, z, corner ? p.log() : Buildings.Sketch.lying(p.log(), z == 1 || z == 9 ? Direction.Axis.X : Direction.Axis.Z));
			}
		}
		// posts in the middle of the long walls, so the frame shows
		for (int y = 1; y <= 3; y++) {
			s.set(0, y, 5, p.log());
			s.set(8, y, 5, p.log());
		}
		s.door(4, 1, 1, Direction.NORTH, k.door);
		// windows down the sides
		for (int[] w : new int[][] {{0, 3}, {0, 7}, {8, 3}, {8, 7}}) {
			s.set(w[0], 2, w[1], k.pane);
		}
		// the porch's two posts and the realm's banners either side of the door
		for (int x : new int[] {0, 8}) {
			for (int y = 1; y <= 3; y++) {
				s.set(x, y, 0, p.fence());
			}
		}
		s.set(2, 3, 0, banner);
		s.set(6, 3, 0, banner);
		// the roof, over the porch too
		s.gableX(0, 8, 0, 9, 4, k.roofStairs, k.roofSlab, k.infill);
		// inside: benches along the walls where recruits wait (seats anyone may take, Spots)
		for (int z : new int[] {2, 3}) {
			s.set(1, 1, z, Buildings.Sketch.stair(k.woodStairs, Direction.WEST));
			s.set(7, 1, z, Buildings.Sketch.stair(k.woodStairs, Direction.EAST));
			s.spot(1, 1, z, "seat", Direction.EAST);
			s.spot(7, 1, z, "seat", Direction.WEST);
		}
		// a runner of the realm's colour from the door to the counter
		s.set(4, 1, 2, k.carpet);
		s.set(4, 1, 3, k.carpet);
		// the counter, the muster roll on a lectern in the middle of it
		for (int x = 2; x <= 6; x++) {
			s.set(x, 1, 5, x == 4 ? Buildings.Sketch.facing(Blocks.LECTERN, Direction.NORTH) : Buildings.Sketch.upsideDown(k.woodStairs, Direction.SOUTH));
		}
		// behind it: the realm's banner on the back wall, weapons racked, the hall's stores
		s.set(4, 3, 8, banner);
		BlockState rack = Displays.rack(Direction.NORTH);
		if (rack != null) {
			s.set(2, 2, 8, rack);
			s.set(6, 2, 8, rack);
		}
		s.set(7, 1, 8, Buildings.Sketch.facing(Blocks.CHEST, Direction.WEST));
		s.set(1, 1, 8, Blocks.BARREL.defaultBlockState());
		if (k.chance(0.5)) {
			s.set(1, 1, 7, Blocks.BARREL.defaultBlockState());
		}
		// light: torches on the side walls, and a lantern by the door on the porch
		s.set(1, 3, 4, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.EAST));
		s.set(7, 3, 4, Buildings.Sketch.facing(Blocks.WALL_TORCH, Direction.WEST));
		s.set(k.pickInt(1, 7), 1, 0, Blocks.LANTERN.defaultBlockState());
		return s.done();
	}

	/** A building finished ({@link Construction}): a recruiting hall's banners take its realm's arms. */
	static void built(ServerLevel level, Faction f, String entry, BlockPos min, BlockPos max) {
		if (!ID.equals(entry)) {
			return;
		}
		ItemStack arms = Outfits.banner(level, f);
		DyeColor field = Outfits.heraldry(f, level.getServer()).field();
		for (BlockPos p : BlockPos.betweenClosed(min, max)) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof AbstractBannerBlock) {
				weave(level, p.immutable(), state, field, arms);
			}
		}
	}

	/** The banner at {@code at} made {@code field}'s colour (as it stands or hangs), bearing {@code arms}. */
	private static void weave(ServerLevel level, BlockPos at, BlockState state, DyeColor field, ItemStack arms) {
		Block kind = state.getBlock() instanceof WallBannerBlock ? Blocks.WALL_BANNER.pick(field) : Blocks.BANNER.pick(field);
		BlockState put = kind.withPropertiesOf(state);
		if (put != state) {
			level.setBlock(at, put, Block.UPDATE_ALL);
		}
		if (level.getBlockEntity(at) instanceof BannerBlockEntity be) {
			be.applyComponentsFromItemStack(arms);
			be.setChanged();
			level.sendBlockUpdated(at, put, put, Block.UPDATE_ALL);
		}
	}

	// ---- where the post is ------------------------------------------------------------------------------------------

	/** Where {@code f}'s recruiter keeps their post, or null: a realm without its hall standing, a camp, a fallen one. */
	static @Nullable Hall hall(MinecraftServer server, Faction f) {
		if (f.fallen()) {
			return null;
		}
		if (f.type().isRealm()) {
			Works.Built b = CivicHalls.nearestBuilt(server, f, ID, f.seat());
			return b == null ? null : new Hall(f, b, CivicHalls.center(b), f);
		}
		if (f.type() != FactionType.VILLAGE) {
			return null;
		}
		Faction lord = f.overlord() < 0 ? null : Factions.get(server, f.overlord());
		Faction realm = lord != null && lord.type().isRealm() && !lord.fallen() ? lord : f;
		Works.Built b = CivicHalls.nearestBuilt(server, f, Planner.TAVERN, f.seat());
		if (b == null) {
			b = CivicHalls.nearestBuilt(server, f, CivicHalls.ARCHERY_RANGE, f.seat());
		}
		return new Hall(f, b, b == null ? f.seat() : CivicHalls.center(b), realm);
	}

	/**
	 * The hall's door and the spot just outside it (where the recruiter stands and a squad comes out), found once the
	 * building's ground is loaded: the way out of the door that leaves the building's footprint soonest (our hall's door
	 * opens onto its porch, inside the footprint). Null with no building, or no door found (the middle does then).
	 */
	private static @Nullable Door door(ServerLevel level, Hall hall) {
		Works.Built b = hall.built();
		if (b == null) {
			return null;
		}
		long key = b.min().asLong();
		Door known = DOORS.get(key);
		if (known != null) {
			return known;
		}
		BlockPos top = b.top();
		if (!Loaded.made(level, b.min(), top)) {
			return null;
		}
		int y0 = b.min().getY(), y1 = Math.min(top.getY(), y0 + 3);
		for (BlockPos p : BlockPos.betweenClosed(b.min().getX(), y0, b.min().getZ(), top.getX(), y1, top.getZ())) {
			BlockState state = level.getBlockState(p);
			if (!(state.getBlock() instanceof DoorBlock) || state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.LOWER) {
				continue;
			}
			Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
			Door best = null;
			int bestSteps = Integer.MAX_VALUE;
			for (Direction out : new Direction[] {facing, facing.getOpposite()}) {
				BlockPos step = p;
				for (int n = 1; n <= 4; n++) {
					step = step.relative(out);
					boolean inside = step.getX() >= b.min().getX() && step.getX() <= top.getX() && step.getZ() >= b.min().getZ() && step.getZ() <= top.getZ();
					if (!inside) {
						if (n < bestSteps) {
							best = new Door(p.immutable(), step.immutable(), out);
							bestSteps = n;
						}
						break;
					}
				}
			}
			if (best != null) {
				DOORS.put(key, best);
				return best;
			}
		}
		return null;
	}

	/** Where the squad musters and the recruiter stands: just outside the hall's door, else its middle. */
	private static BlockPos muster(ServerLevel level, Hall hall) {
		Door door = door(level, hall);
		return door == null ? hall.centre() : door.outside();
	}

	// ---- the recruiter ----------------------------------------------------------------------------------------------

	/** The recruiters are looked to: one picked where nobody holds the post, and by day walked back to the hall's door. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SWEEP != 0 || !McaCompat.LOADED) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long time = Royals.timeOfDay(level);
		boolean day = time >= Jobs.WORK_FROM && time < Jobs.WORK_TO;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() && f.type() != FactionType.VILLAGE) {
				continue;
			}
			Hall hall = hall(server, f);
			if (hall == null || !level.isPositionEntityTicking(hall.centre()) || !playerNear(level, hall.centre())) {
				continue;
			}
			Villager recruiter = recruiter(level, f, hall.centre());
			if (recruiter == null) {
				recruiter = appoint(level, f, hall.centre());
			}
			BlockPos muster = muster(level, hall);
			if (recruiter != null && day && !recruiter.isSleeping() && recruiter.blockPosition().distSqr(muster) > MUSTER_NEAR * MUSTER_NEAR
				&& !recruiter.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET) && !playerTalking(level, recruiter)) {
				recruiter.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(muster, WALK, 1));
			}
			if (f.type() == FactionType.VILLAGE && hall.realm().id() != f.id() && hall.built() != null && !post(server, f).flagged()) {
				// (a village of a realm's: its banner by the door, once)
				if (hangBanner(level, hall)) {
					putPost(server, f, post(server, f).flag());
				}
			}
		}
	}

	private static boolean playerNear(ServerLevel level, BlockPos at) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().distSqr(at) <= PLAYER_NEAR * PLAYER_NEAR) {
				return true;
			}
		}
		return false;
	}

	/** Someone is close by {@code v}, likely talking with them: they aren't walked off just now. */
	private static boolean playerTalking(ServerLevel level, Villager v) {
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(v) <= Menus.REACH * Menus.REACH) {
				return true;
			}
		}
		return false;
	}

	/** {@code f}'s recruiter, if one is about the hall at {@code centre}; one no longer fit for the post gives it up. */
	private static @Nullable Villager recruiter(ServerLevel level, Faction f, BlockPos centre) {
		Villager found = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(centre).inflate(FIND_NEAR),
			c -> c.isAlive() && Integer.valueOf(f.id()).equals(c.getAttached(RECRUITER)))) {
			if (!fit(v) || found != null) {
				v.removeAttached(RECRUITER);
				continue;
			}
			found = v;
		}
		return found;
	}

	/** A grown townsperson near the hall at {@code centre} takes up the post: one of no trade first, the nearest. */
	private static @Nullable Villager appoint(ServerLevel level, Faction f, BlockPos centre) {
		Villager best = null;
		double bestScore = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(centre).inflate(PICK_NEAR),
			c -> c.isAlive() && c instanceof VillagerEntityMCA && !c.hasAttached(RECRUITER) && fit(c))) {
			boolean idle = v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.NITWIT);
			double score = v.blockPosition().distSqr(centre) + (idle ? 0.0 : PICK_NEAR * PICK_NEAR * 4.0);
			if (score < bestScore) {
				best = v;
				bestScore = score;
			}
		}
		if (best != null) {
			best.setAttached(RECRUITER, f.id());
			JaymosKingdoms.LOGGER.debug("{} has a new recruiter, {}", f.name(), best.getName().getString());
		}
		return best;
	}

	/** {@code v} can keep the post: grown, and nobody's soldier, hired hand, guard, ruler, drifter, visitor or crew. */
	private static boolean fit(Villager v) {
		return !v.isBaby() && !Company.soldier(v) && !McaBridge.mercenary(v) && !Downed.isGuard(v) && !Rulers.is(v) && !Drifters.is(v)
			&& !Visitors.is(v) && !Crewmen.tagged(v);
	}

	/** {@code player} can hail {@code who} for a squad: a recruiter of a standing town (with MCA). */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		if (!McaCompat.LOADED || !(who instanceof Villager v) || !v.isAlive() || v.isBaby()) {
			return false;
		}
		Integer id = v.getAttached(RECRUITER);
		if (id == null || Company.soldier(v) || McaBridge.mercenary(v)) {
			return false;
		}
		Faction f = Factions.get(player.level().getServer(), id);
		return f != null && !f.fallen();
	}

	// ---- who may hire -----------------------------------------------------------------------------------------------

	/**
	 * Why {@code player} can't raise a squad at {@code hall} ("war", "standing"), or null if they may: sworn to its town, its
	 * realm or a realm allied with either; else at war with neither, and the town thinks no worse than neutral of them.
	 */
	static @Nullable String refusal(ServerPlayer player, Hall hall) {
		MinecraftServer server = player.level().getServer();
		Faction mine = Factions.of(server, player.getUUID());
		if (mine != null) {
			for (Faction them : hall.town().id() == hall.realm().id() ? List.of(hall.town()) : List.of(hall.town(), hall.realm())) {
				if (mine.id() == them.id() || Relations.between(mine, them) == Relation.ALLIED) {
					return null;
				}
			}
			for (Faction them : List.of(hall.town(), hall.realm())) {
				if (Relations.atWar(mine, them)) {
					return "war";
				}
			}
		}
		return Reputation.get(player, hall.town().id()) >= Reputation.WELCOME ? null : "standing";
	}

	// ---- the day's book ---------------------------------------------------------------------------------------------

	static Post post(MinecraftServer server, Faction f) {
		return Factions.level(server).getAttachedOrElse(POSTS, Map.of()).getOrDefault(Integer.toString(f.id()), Post.NONE);
	}

	private static void putPost(MinecraftServer server, Faction f, Post post) {
		ServerLevel level = Factions.level(server);
		Map<String, Post> all = new HashMap<>(level.getAttachedOrElse(POSTS, Map.of()));
		all.put(Integer.toString(f.id()), post);
		// (halls of towns that are gone are forgotten)
		all.keySet().removeIf(k -> {
			Faction g = Factions.get(server, Integer.parseInt(k));
			return g == null || g.fallen();
		});
		level.setAttached(POSTS, Map.copyOf(all));
	}

	// ---- the squad on offer -----------------------------------------------------------------------------------------

	/** Today's terms for one player: how many, for how much, how much bread; and why they can't (a menu label's key), or null. */
	private record Terms(int size, long price, int bread, int left, @Nullable Component cannot) {
	}

	private static Terms terms(ServerLevel level, ServerPlayer player, Hall hall) {
		MinecraftServer server = level.getServer();
		Post post = post(server, hall.town()).on(Production.day(server));
		int stock = hall.town().type().isRealm() ? STOCK : VILLAGE_STOCK;
		int left = Math.max(0, stock - post.sold());
		int room = Company.room(server, player);
		int size = Math.min(SQUAD, room);
		long price = size <= 0 ? PRICE : (PRICE * size + SQUAD - 1) / SQUAD;
		int bread = size <= 0 ? BREAD : (BREAD * size + SQUAD - 1) / SQUAD;
		Component cannot = null;
		if (left <= 0) {
			cannot = Component.translatable("recruit.jaymoskingdoms.menu.sold_out");
		} else if (post.buyers().contains(player.getUUID().toString())) {
			cannot = Component.translatable("recruit.jaymoskingdoms.menu.had_today");
		} else if (size <= 0) {
			cannot = Component.translatable("recruit.jaymoskingdoms.menu.full", Company.MOST);
		} else if (!Money.canPay(player, hall.town(), price)) {
			cannot = Component.translatable("recruit.jaymoskingdoms.menu.short", Money.text(hall.town(), price));
		} else if (!player.hasInfiniteMaterials() && player.getInventory().countItem(Items.BREAD) < bread) {
			cannot = Component.translatable("recruit.jaymoskingdoms.menu.bread", bread);
		}
		return new Terms(size, price, bread, left, cannot);
	}

	/** {@code player} hailed {@code mob}, a recruiter: today's squad on the talk card, or why not. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || !offered(player, v)) {
			return;
		}
		Faction f = Factions.get(level.getServer(), v.getAttached(RECRUITER));
		Hall hall = f == null ? null : hall(level.getServer(), f);
		if (hall == null) {
			say(level, v, player, "no_hall");
			return;
		}
		String why = refusal(player, hall);
		if (why != null) {
			say(level, v, player, "refuse");
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.recruiting." + why, hall.town().name()).withStyle(ChatFormatting.GRAY));
			return;
		}
		Terms t = terms(level, player, hall);
		Component words = Component.translatable("recruit.jaymoskingdoms.words." + level.getRandom().nextInt(LINES), t.size() > 0 ? t.size() : SQUAD,
			hall.town().name(), Money.text(hall.town(), t.price()), t.bread(), t.left());
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(t.cannot() != null ? t.cannot()
				: Component.translatable("recruit.jaymoskingdoms.menu.hire", t.size(), Money.text(hall.town(), t.price()), t.bread()), t.cannot() == null,
			p -> hire(level, p, v)));
		choices.add(Menus.Choice.of(Component.translatable("recruit.jaymoskingdoms.menu.leave"), p -> say(level, v, p, "bye")));
		Menus.ask(player, v, words, choices);
	}

	/** {@code player} takes today's squad from {@code recruiter}: everything checked again, paid, and the squad comes out. */
	private static void hire(ServerLevel level, ServerPlayer player, Villager recruiter) {
		if (!offered(player, recruiter)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, recruiter.getAttached(RECRUITER));
		Hall hall = f == null ? null : hall(server, f);
		if (hall == null || refusal(player, hall) != null) {
			return;
		}
		Terms t = terms(level, player, hall);
		if (t.cannot() != null) {
			player.sendOverlayMessage(t.cannot().copy().withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!Money.charge(player, hall.town(), t.price())) {
			player.sendOverlayMessage(Component.translatable("recruit.jaymoskingdoms.menu.short", Money.text(hall.town(), t.price())).withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!player.hasInfiniteMaterials()) {
			takeBread(player, t.bread());
		}
		// (the coin to the realm's treasury, kept in emeralds' worth; a free village keeps no purse)
		long emeralds = t.price() / Money.UNIT;
		if (hall.realm().type().isRealm() && emeralds > 0L) {
			Factions.update(server, hall.realm().id(), x -> x.withTreasury(x.treasury() + emeralds));
		}
		putPost(server, hall.town(), post(server, hall.town()).on(Production.day(server)).sold(player.getUUID().toString()));
		String group = group(server, player, hall.town());
		BlockPos muster = muster(level, hall);
		int joined = 0;
		for (int i = 0; i < t.size(); i++) {
			if (recruit(level, player, hall, muster, group)) {
				joined++;
			}
		}
		say(level, recruiter, player, "hired");
		level.playSound(null, muster, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 1.0F, 0.9F);
		player.sendOverlayMessage((group.isEmpty()
			? Component.translatable("message.jaymoskingdoms.recruiting.hired", joined, hall.town().name())
			: Component.translatable("message.jaymoskingdoms.recruiting.hired_group", joined, hall.town().name(), group)).withStyle(ChatFormatting.GOLD));
		JaymosKingdoms.LOGGER.info("{} raised {} of {}'s levy for {}", player.getName().getString(), joined, hall.town().name(), Money.text(hall.town(), t.price()).getString());
	}

	/** One of the squad: a new grown villager by the hall's door, signed on, raised as militia in the realm's levy kit. */
	private static boolean recruit(ServerLevel level, ServerPlayer player, Hall hall, BlockPos muster, String group) {
		BlockPos at = Construction.standable(level, muster, 3);
		Vec3 spot = Vec3.atBottomCenterOf(at).add((level.getRandom().nextDouble() - 0.5) * 0.8, 0.0, (level.getRandom().nextDouble() - 0.5) * 0.8);
		if (!(McaCompat.visitor(level, spot, null, false) instanceof VillagerEntityMCA v)) {
			return false;
		}
		v.setPersistenceRequired();
		// (raised in the realm's tree: its colours and its levy's kit, Ranks)
		Ranks.enlist(v, hall.realm());
		if (!Company.signRecruit(level, player, v, group)) {
			v.discard();
			return false;
		}
		// (they're strangers to you, but sworn: as much regard as a coin signing asks, and enough that MCA keeps them on, Drifters)
		net.conczin.mca.entity.ai.Memories memories = v.getVillagerBrain().getMemoriesForPlayer(player);
		memories.setHearts(Math.max(memories.getHearts(), Math.max(Company.SIGN_HEARTS, Drifters.keptHearts())));
		Ranks.rise(v, true);
		v.getLookControl().setLookAt(player);
		return true;
	}

	/** Takes {@code n} bread from {@code player}'s inventory (counted beforehand). */
	private static void takeBread(ServerPlayer player, int n) {
		int left = n;
		for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(Items.BREAD)) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		player.getInventory().setChanged();
	}

	/**
	 * The company group a squad from {@code town} goes in: the group already named after it, else a new one (with room for
	 * another, {@link CompanyGroups#MOST}), else none ("").
	 */
	static String group(MinecraftServer server, ServerPlayer player, Faction town) {
		String name = groupName(town.name());
		if (name == null) {
			return "";
		}
		Company.Roll r = Company.roll(server, player.getUUID().toString());
		for (Company.Group g : r.groups()) {
			if (g.name().equalsIgnoreCase(name)) {
				return g.name();
			}
		}
		return r.groups().size() < CompanyGroups.MOST ? name : "";
	}

	/** A town's name as a group may be called ({@link CompanyGroups#cleanName}): what it can't hold left out, cut to fit; null if nothing's left. */
	static @Nullable String groupName(String town) {
		StringBuilder kept = new StringBuilder();
		for (int i = 0; i < town.length(); i++) {
			char c = town.charAt(i);
			if (Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '\'' || c == '_') {
				kept.append(c);
			}
		}
		String name = kept.toString().trim().replaceAll("\\s+", " ");
		if (name.length() > CompanyGroups.NAME_MOST) {
			name = name.substring(0, CompanyGroups.NAME_MOST).trim();
		}
		return CompanyGroups.cleanName(name);
	}

	// ---- a village's banner -----------------------------------------------------------------------------------------

	/**
	 * A village of a realm's: the realm's banner hung on the wall beside its recruiter's building's door, outside, where
	 * there's room. True once it's hung (or there's nowhere it can go: it isn't tried again).
	 */
	private static boolean hangBanner(ServerLevel level, Hall hall) {
		Door door = door(level, hall);
		if (door == null) {
			return hall.built() != null && Loaded.made(level, hall.built().min(), hall.built().top());
		}
		Direction out = door.out();
		ItemStack arms = Outfits.banner(level, hall.realm());
		DyeColor field = Outfits.heraldry(hall.realm(), level.getServer()).field();
		BlockState banner = Blocks.WALL_BANNER.pick(field).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, out);
		for (Direction side : new Direction[] {out.getClockWise(), out.getCounterClockWise()}) {
			for (int up : new int[] {2, 1}) {
				BlockPos wall = door.door().relative(side).above(up);
				BlockPos at = wall.relative(out);
				if (level.getBlockState(at).isAir() && level.getBlockState(wall).isFaceSturdy(level, wall, out) && banner.canSurvive(level, at)) {
					level.setBlock(at, banner, Block.UPDATE_ALL);
					weave(level, at, banner, field, arms);
					return true;
				}
			}
		}
		return true;
	}

	private static void say(ServerLevel level, Villager v, ServerPlayer to, String what) {
		Speech.sayTo(level, v, to, Component.translatable("speech.jaymoskingdoms.recruiter." + what + "." + level.getRandom().nextInt(LINES)), Speech.WHITE);
	}
}
