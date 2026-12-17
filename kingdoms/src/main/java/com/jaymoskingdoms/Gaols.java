package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A realm's cell block under its seat, in place of the one stone pit every prisoner was put in (Andy, 2026-12-17: "the single
 * room we have now is not going to cut it"; his picks c1 to c6 on the realm cells page, after Sword Hero's prisons).
 *
 * <p><b>The story.</b> A realm that keeps the law keeps somewhere to hold those who break it. The cells are cut into the
 * stone under the seat, in the realm's own stone and wood ({@link Palette}): a turning stair goes down from a trapdoor by the
 * seat into the <b>court room</b>, where the ruler hears cases from a raised seat under the realm's banner, the accused at the
 * rail before it and benches for whoever comes to watch; through a door, the <b>guard room</b>, the jailer's desk and chair,
 * a hook for his keys, a barrel of bread, his bed, and a locked chest for what is taken off prisoners; and through another
 * door the <b>corridor</b>, cells down both sides behind iron bars, each with an iron door, a straw bed, a bucket and nothing
 * else. Torches burn in the corridor, never in the cells. The block grows with the realm ({@link #cols}): a fiefdom keeps
 * four cells, a kingdom eight, a capital twelve, and a realm that grows has the corridor dug on.
 *
 * <p><b>Who goes in.</b> One prisoner to a cell while there are empty ones, then two to a cell ({@link #lockUp}). Everything
 * that locks a player up uses it: a bust ({@link Busts}), striking one of the town's people ({@link HeldBack}), stolen goods
 * ({@link StolenGoods}), the Sentenced start ({@link StoryHard}), the blight's quarantine
 * ({@link BlightQuarantine}) and the carousing night in the cells ({@link Carousing}). A village keeps no cell block: its
 * lock-up is the old stone pit under its seat ({@link Speakeasy#cell}), the low-budget cell (Andy's pick c7).
 *
 * <p><b>The jailer.</b> One of the realm's guards is named its jailer ({@link #TAG}), as the Crowned Sun's names its
 * headsman. He goes down and keeps to the guard room. He walks the corridor on rounds ({@link #ROUNDS_EVERY}), brings each
 * prisoner bread and water morning and evening, and carries the cell key ({@link #key}) in his pockets, where a pickpocket
 * can lift it like anything else. A lost key is cut again the next morning. Whoever holds the key opens a cell door with it,
 * prisoner or not; a prisoner who walks out before their time is breaking out, as before ({@link Busts}). The straw bed is a
 * place to lie down, not a place to wake up: it never sets where you come back.
 */
public final class Gaols {
	// ---- the layout (blocks, from the stair shaft's middle at the court floor) -------------------------------------
	/** The court floor this far under the seat, tried again this much deeper (so many times) if the ground there is taken. */
	static final int DEPTH = 16, DEPTH_STEP = 6, TRIES = 3;
	/** Cells to a side of the corridor: a fiefdom, a kingdom, a capital (Andy's pick c2: 4, 8 and 12 cells). */
	static final int COLS_FIEF = 2, COLS_KINGDOM = 4, COLS_CAPITAL = 6;
	/** The rooms: the court's and the guard room's x from the shaft's middle, their half width (z), their inside height. */
	static final int COURT_X = 3, GUARD_X = 11, ROOM_LEN = 7, ROOM_HALF = 3, ROOM_H = 4;
	/** The corridor: from this x, three wide, three high; the first cell's inside from this x, each this far on from the last. */
	static final int CORRIDOR_X = 19, CELLS_X = 20, CELL_STEP = 4, CELL_H = 3;
	/** A cell's front (bars and door) this far from the corridor's middle; its inside to this far; the stand this far. */
	static final int FRONT_Z = 2, BACK_Z = 5, STAND_Z = 4;
	/** The stair shaft's turn (clockwise round its middle column). */
	private static final int[][] RING = {{-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}};
	/** Where the stair shaft may stand, from the seat (x, z), tried in turn. */
	private static final int[][] SHAFT_SPOTS = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {4, 2}, {4, -2}, {-4, 2}, {-4, -2}, {2, 4}, {-2, 4}, {2, -4}, {-2, -4}};
	/** The trapdoor's floor no more than this above or below the seat; the stair needs at least this many steps. */
	static final int HATCH_RISE = 4, LEAST_STEPS = 6;
	/** Wear in the walls. */
	static final float MOSSY = 0.15F, CRACKED = 0.12F;

	// ---- the jailer ------------------------------------------------------------------------------------------------------
	public static final String TAG = "jaymoskingdoms.jailer";
	/** How often the realms are looked over (ticks); how near a player must be to the seat; how near the seat a guard is named. */
	static final int SWEEP = 100;
	static final double PLAYER_NEAR = 96.0, NAME_RANGE = 48.0, JAILER_RANGE = 160.0;
	/** How often he's driven (ticks), his pace, how close is there; how long he may take going down before he's put there. */
	static final int DRIVE = 20;
	static final float WALK = 0.5F;
	static final double ARRIVE = 2.2;
	static final long DOWN_TICKS = 20L * 40, ROUNDS_EVERY = 20L * 180, STEP_GIVE_UP = 20L * 30;
	/** Meals: morning and evening (time of day, each this long a window); bread and water this close to a prisoner. */
	static final long MORNING = 1000L, EVENING = 12000L, MEAL_WINDOW = 2000L;
	static final double HAND_REACH = 4.0;
	/** A cell door opened to let one out swings shut after this (ticks). */
	static final long SHUT_AFTER = 20L * 8;
	/** How long he stays at a cell he was called to before going back to his desk (ticks). */
	static final long CALLED_STAY = 20L * 10;
	/** Lines each (lang {@code gaol.jaymoskingdoms.jailer.<key>.<n>}). */
	static final int LINES = 3;
	static final double SPEECH = 16.0;

	/**
	 * A realm's cells: the stair shaft's middle at the court floor ({@code at}), how many cells to a side ({@code cols}; 0: a
	 * village's pit, {@code at} its prisoner's spot), the key that opens them, and the trapdoor at the top of the stair.
	 */
	record Gaol(int realm, BlockPos at, int cols, long key, BlockPos hatch) {
		static final Codec<Gaol> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Gaol::realm),
			BlockPos.CODEC.fieldOf("at").forGetter(Gaol::at),
			Codec.INT.fieldOf("cols").forGetter(Gaol::cols),
			Codec.LONG.fieldOf("key").forGetter(Gaol::key),
			BlockPos.CODEC.fieldOf("hatch").forGetter(Gaol::hatch)
		).apply(i, Gaol::new));

		boolean pit() {
			return this.cols <= 0;
		}

		int cells() {
			return this.cols * 2;
		}

		/** The first x inside cell column {@code col}. */
		int cellX(int col) {
			return this.at.getX() + CELLS_X + col * CELL_STEP;
		}

		/** The side of cell {@code i}: -1 north of the corridor, +1 south. */
		static int side(int i) {
			return i % 2 == 0 ? -1 : 1;
		}

		/** Where a prisoner of cell {@code i} stands ({@code second}: the one put in with another). */
		BlockPos stand(int i, boolean second) {
			int s = side(i);
			return new BlockPos(this.cellX(i / 2) + (second ? 2 : 1), this.at.getY(), this.at.getZ() + s * STAND_Z);
		}

		/** The lower half of cell {@code i}'s door. */
		BlockPos door(int i) {
			return new BlockPos(this.cellX(i / 2) + 1, this.at.getY(), this.at.getZ() + side(i) * FRONT_Z);
		}

		/** In the corridor before cell {@code i}'s door. */
		BlockPos before(int i) {
			return new BlockPos(this.cellX(i / 2) + 1, this.at.getY(), this.at.getZ() + side(i) * (FRONT_Z - 1));
		}

		/** The cell {@code pos} is in, or -1. */
		int cellOf(BlockPos pos) {
			if (this.pit() || pos.getY() < this.at.getY() || pos.getY() > this.at.getY() + CELL_H - 1) {
				return -1;
			}
			int dz = pos.getZ() - this.at.getZ();
			int s = dz <= -(FRONT_Z + 1) && dz >= -BACK_Z ? -1 : dz >= FRONT_Z + 1 && dz <= BACK_Z ? 1 : 0;
			int dx = pos.getX() - this.cellX(0);
			if (s == 0 || dx < 0 || dx % CELL_STEP == CELL_STEP - 1) {
				return -1;
			}
			int col = dx / CELL_STEP;
			return col < this.cols ? col * 2 + (s < 0 ? 0 : 1) : -1;
		}

		/** The cell whose door {@code pos} is part of, or -1. */
		int doorOf(BlockPos pos) {
			for (int i = 0; i < this.cells(); i++) {
				BlockPos d = this.door(i);
				if (pos.equals(d) || pos.equals(d.above())) {
					return i;
				}
			}
			return -1;
		}

		/** The whole block, walls and all. */
		AABB box() {
			if (this.pit()) {
				return new AABB(this.at).inflate(3.0);
			}
			int x0 = this.at.getX() - 2, x1 = this.at.getX() + CELLS_X + this.cols * CELL_STEP;
			return new AABB(x0, this.at.getY() - 1, this.at.getZ() - BACK_Z - 1, x1 + 1, this.at.getY() + ROOM_H + 1, this.at.getZ() + BACK_Z + 2);
		}

		/** Where the jailer keeps to: his chair at the desk. */
		BlockPos post() {
			return this.at.offset(GUARD_X + 3, 0, -1);
		}

		/** The far end of the corridor. */
		BlockPos corridorEnd() {
			return new BlockPos(this.cellX(this.cols - 1) + 1, this.at.getY(), this.at.getZ());
		}

		/** The evidence chest in the guard room (its east half; the west half is {@link #chest2}). */
		BlockPos chest() {
			return this.at.offset(GUARD_X + ROOM_LEN - 1, 0, -ROOM_HALF);
		}

		BlockPos chest2() {
			return this.chest().west();
		}

		/** Where the accused stands in the court room: at the rail, facing the bench. */
		BlockPos rail() {
			return this.at.offset(COURT_X + 3, 0, -1);
		}

		/** The ruler's seat on the bench (the stair block on the dais). */
		BlockPos bench() {
			return this.at.offset(COURT_X + 3, 1, -ROOM_HALF);
		}

		/** Where whoever brought the accused in stands, beside the rail. */
		BlockPos dock() {
			return this.at.offset(COURT_X + 5, 0, 0);
		}
	}

	/** On the Overworld: every realm's cells (and every village's pit), by faction id. Saved. */
	static final AttachmentType<Map<String, Gaol>> GAOLS = AttachmentRegistry.create(JaymosKingdoms.id("gaols"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Gaol.CODEC)));
	/** On a jailer: the day he found his key gone (a new one is cut the next morning). Saved. */
	static final AttachmentType<Long> KEY_GONE = AttachmentRegistry.create(JaymosKingdoms.id("jailer_key_gone"),
		builder -> builder.persistent(Codec.LONG));

	/** CALLED: down the corridor to one cell (a prisoner's scene, a wall heard dug at, a cellmate telling on someone: {@link Breakouts}). */
	private enum Duty { DOWN, POST, ROUNDS_OUT, ROUNDS_BACK, MEAL, CALLED }

	/** What a jailer is about (not saved: he starts at his post). */
	private static final class Jailer {
		Duty duty = Duty.POST;
		long since, nextRounds;
		final List<Integer> meal = new ArrayList<>();
		long lastMeal = -1L;
		/** CALLED: to which cell, why, and when he got there (-1: not yet). */
		int called = -1;
		String why = "";
		long there = -1L;
	}

	private static final Map<UUID, Jailer> JAILERS = new HashMap<>();
	/** Cell doors opened to let someone out, and when they swing shut (game time), by door. */
	private static final Map<BlockPos, Long> SHUTTING = new HashMap<>();

	private Gaols() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Gaols::tick);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			ServerLevel server = sp.level();
			BlockPos pos = hit.getBlockPos();
			BlockState state = server.getBlockState(pos);
			if (state.is(BlockTags.BEDS) && cellAt(server, pos) != null
				|| state.is(Blocks.HAY_BLOCK) && sp.hasAttached(Busts.JAILED) && sp.position().distanceTo(Vec3.atCenterOf(pos)) < 3.0) {
				// (Andy's pick h4) lying down to wait for the hearing: black, and the jailer comes for you straight away
				if (Hearings.rest(sp)) {
					return InteractionResult.SUCCESS;
				}
				// the straw bed: a place to lie down, never one to wake up in
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gaol.straw").withStyle(ChatFormatting.GRAY));
				return InteractionResult.SUCCESS;
			}
			if (state.is(Blocks.IRON_DOOR) && useKey(sp, pos)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JAILERS.clear();
			SHUTTING.clear();
		});
	}

	// ---- the cells -------------------------------------------------------------------------------------------------------

	/** Every realm's cells and village's pit, by faction id. */
	private static Map<String, Gaol> all(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(GAOLS, Map.of());
	}

	private static void put(MinecraftServer server, Gaol g) {
		ServerLevel level = Factions.level(server);
		Map<String, Gaol> map = new HashMap<>(level.getAttachedOrElse(GAOLS, Map.of()));
		map.put(Integer.toString(g.realm()), g);
		level.setAttached(GAOLS, Map.copyOf(map));
	}

	/** How many cells to a side {@code f} keeps: by its size (a village none: it keeps the pit). */
	static int cols(MinecraftServer server, Faction f) {
		if (!f.type().isRealm()) {
			return 0;
		}
		if (f.type() == FactionType.FIEFDOM) {
			return COLS_FIEF;
		}
		return TownSmelteries.capital(server, f) ? COLS_CAPITAL : COLS_KINGDOM;
	}

	/** {@code f}'s cells, dug (or dug on, if the realm has grown) first. */
	static Gaol of(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		Gaol g = all(server).get(Integer.toString(f.id()));
		int want = cols(server, f);
		if (want <= 0) {
			// a village: the old stone pit under its seat
			Underworld.Den d = Underworld.den(server, f.id());
			BlockPos known = g != null && g.pit() ? g.at() : d == null ? null : d.cell().orElse(null);
			BlockPos cell = Speakeasy.cell(level, f, known);
			if (d != null) {
				Underworld.putCell(server, d, cell);
			}
			if (g == null || !g.at().equals(cell)) {
				g = new Gaol(f.id(), cell, 0, 0L, cell);
				put(server, g);
			}
			return g;
		}
		if (g == null || g.pit()) {
			g = dig(level, f, want);
			put(server, g);
		} else if (g.cols() < want) {
			build(level, f, g, g.cols(), want);
			g = new Gaol(g.realm(), g.at(), want, g.key(), g.hatch());
			put(server, g);
		}
		return g;
	}

	/** The cells of whichever realm's block holds {@code pos}, and which cell; null if it's in none. */
	record At(Gaol gaol, int cell) {
	}

	static @Nullable At cellAt(ServerLevel level, BlockPos pos) {
		for (Gaol g : all(level.getServer()).values()) {
			int i = g.cellOf(pos);
			if (i >= 0) {
				return new At(g, i);
			}
		}
		return null;
	}

	static @Nullable At doorAt(ServerLevel level, BlockPos pos) {
		for (Gaol g : all(level.getServer()).values()) {
			if (!g.pit()) {
				int i = g.doorOf(pos);
				if (i >= 0) {
					return new At(g, i);
				}
			}
		}
		return null;
	}

	/**
	 * Shuts {@code player} in one of {@code f}'s cells: an empty one if there is one, else in with whoever is alone; with
	 * {@code with} (where a fellow prisoner stands), in that one's cell. The door is shut on them; returns where they stand.
	 * The caller puts them there and keeps the sentence ({@link Busts#JAILED}).
	 */
	static BlockPos lockUp(ServerLevel level, Faction f, ServerPlayer player, @Nullable BlockPos with) {
		Gaol g = of(level, f);
		if (g.pit()) {
			Speakeasy.cellDoor(level, g.at());
			return g.at();
		}
		int[] held = held(level, f, g, player.getUUID());
		int pick = with == null ? -1 : g.cellOf(with);
		if (pick < 0) {
			RandomSource random = level.getRandom();
			int least = Integer.MAX_VALUE;
			int start = random.nextInt(held.length);
			for (int n = 0; n < held.length; n++) {
				int i = (start + n) % held.length;
				if (held[i] < least) {
					least = held[i];
					pick = i;
				}
			}
		}
		shutDoor(level, g.door(pick));
		SHUTTING.remove(g.door(pick));
		return g.stand(pick, held[pick] % 2 == 1);
	}

	/**
	 * (Andy's pick h1: NPC crooks are held before their hearing too, {@link Hearings}) {@code crook} shut in one of {@code f}'s
	 * cells as a player is; returns where they stand.
	 */
	static BlockPos lockUpMob(ServerLevel level, Faction f, Mob crook) {
		Gaol g = of(level, f);
		if (g.pit()) {
			Speakeasy.cellDoor(level, g.at());
			return g.at();
		}
		int[] held = held(level, f, g, crook.getUUID());
		RandomSource random = level.getRandom();
		int pick = 0, least = Integer.MAX_VALUE, start = random.nextInt(held.length);
		for (int n = 0; n < held.length; n++) {
			int i = (start + n) % held.length;
			if (held[i] < least) {
				least = held[i];
				pick = i;
			}
		}
		shutDoor(level, g.door(pick));
		SHUTTING.remove(g.door(pick));
		return g.stand(pick, held[pick] % 2 == 1);
	}

	/** How many are held in each of {@code g}'s cells (players and crooks), leaving out {@code except}. */
	private static int[] held(ServerLevel level, Faction f, Gaol g, UUID except) {
		int[] held = new int[g.cells()];
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (!p.getUUID().equals(except) && jail != null && jail.realm() == f.id()) {
				int i = g.cellOf(jail.cell());
				if (i >= 0) {
					held[i]++;
				}
			}
		}
		for (BlockPos at : Hearings.crookCells(level.getServer(), f.id(), except)) {
			int i = g.cellOf(at);
			if (i >= 0) {
				held[i]++;
			}
		}
		return held;
	}

	/** {@code f}'s cells as they stand (dug or not yet), or null if they never were. */
	static @Nullable Gaol known(MinecraftServer server, int realm) {
		return all(server).get(Integer.toString(realm));
	}

	/** {@code f}'s jailer, if he's about (loaded and alive); else null. */
	static @Nullable PathfinderMob jailerOf(ServerLevel level, Faction f) {
		for (UUID id : JAILERS.keySet()) {
			if (level.getEntity(id) instanceof PathfinderMob mob && mob.isAlive() && mob instanceof Worker w && w.factionId() == f.id()
				&& mob.entityTags().contains(TAG)) {
				return mob;
			}
		}
		return null;
	}

	/** The lower half of the door of the cell a prisoner stands in at {@code cell} (a realm's cell, or a village's pit). */
	static BlockPos door(ServerLevel level, BlockPos cell) {
		At at = cellAt(level, cell);
		return at != null ? at.gaol().door(at.cell()) : Speakeasy.doorAt(cell);
	}

	/** The door of the cell at {@code cell} swings open: a prisoner let out (a realm's cell door swings shut again after a while). */
	static void open(ServerLevel level, BlockPos cell) {
		At at = cellAt(level, cell);
		if (at == null) {
			Speakeasy.openDoor(level, cell);
			level.playSound(null, Speakeasy.doorAt(cell), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
			return;
		}
		BlockPos d = at.gaol().door(at.cell());
		setDoor(level, d, true);
		level.playSound(null, d, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
		SHUTTING.put(d, level.getGameTime() + SHUT_AFTER);
	}

	private static void shutDoor(ServerLevel level, BlockPos low) {
		if (level.getBlockState(low).is(Blocks.IRON_DOOR) && level.getBlockState(low).getValue(DoorBlock.OPEN)) {
			level.playSound(null, low, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.8F);
		}
		setDoor(level, low, false);
	}

	private static void setDoor(ServerLevel level, BlockPos low, boolean open) {
		for (BlockPos p : new BlockPos[] {low, low.above()}) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.IRON_DOOR) && state.getValue(DoorBlock.OPEN) != open) {
				level.setBlock(p, state.setValue(DoorBlock.OPEN, open), Block.UPDATE_CLIENTS);
			}
		}
	}

	// ---- the key ---------------------------------------------------------------------------------------------------------

	/** A key to {@code g}'s cells. */
	static ItemStack key(Gaol g, Faction f) {
		ItemStack key = new ItemStack(Locks.KEY);
		key.set(Locks.LOCK_ID, g.key());
		key.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.cell_key", f.name()).withStyle(ChatFormatting.WHITE));
		return key;
	}

	static boolean isKey(ItemStack stack, Gaol g) {
		if (!stack.is(Locks.KEY)) {
			return false;
		}
		Long id = stack.get(Locks.LOCK_ID);
		return id != null && id == g.key();
	}

	/** {@code player} turns the cell key in the door at {@code pos}: it swings open, or shut. False if it's no cell door or they hold no key to it. */
	static boolean useKey(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		At at = doorAt(level, pos);
		if (at == null || !isKey(player.getMainHandItem(), at.gaol())) {
			return false;
		}
		BlockPos d = at.gaol().door(at.cell());
		boolean open = level.getBlockState(d).is(Blocks.IRON_DOOR) && level.getBlockState(d).getValue(DoorBlock.OPEN);
		setDoor(level, d, !open);
		SHUTTING.remove(d);
		level.playSound(null, d, open ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
		level.playSound(null, d, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6F, 1.4F);
		if (!open) {
			// (Andy's picks b1, b5) whoever is behind it is free to walk out: a crook let out, and the one who did it seen or not
			Breakouts.opened(player, at.gaol(), at.cell());
		}
		return true;
	}

	/** Cell {@code i}'s door swings open and stays open (a lock picked from outside, {@link Breakouts}). */
	static void openCell(ServerLevel level, Gaol g, int i) {
		if (g.pit()) {
			Speakeasy.openDoor(level, g.at());
			level.playSound(null, Speakeasy.doorAt(g.at()), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
			return;
		}
		BlockPos d = g.door(i);
		setDoor(level, d, true);
		SHUTTING.remove(d);
		level.playSound(null, d, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
	}

	// ---- the jailer called down the corridor (Breakouts) -------------------------------------------------------------

	/** Ticks before {@code f}'s jailer next walks the cells; -1 if he isn't about. */
	static long nextRounds(ServerLevel level, Faction f) {
		PathfinderMob jailer = jailerOf(level, f);
		Jailer j = jailer == null ? null : JAILERS.get(jailer.getUUID());
		return j == null ? -1L : Math.max(0L, j.nextRounds - level.getGameTime());
	}

	/** Whether {@code f}'s jailer is up and walking the corridor (rounds, a meal, called to a cell), not at his desk. */
	static boolean walking(ServerLevel level, Faction f) {
		PathfinderMob jailer = jailerOf(level, f);
		Jailer j = jailer == null ? null : JAILERS.get(jailer.getUUID());
		return j != null && j.duty != Duty.POST && j.duty != Duty.DOWN;
	}

	/**
	 * {@code f}'s jailer is called to cell {@code cell} ({@code why}: "stir", "dig", "inform"): he leaves his desk, walks
	 * there, and {@link Breakouts#came} has him deal with it. False if he isn't about, or is busy with a hearing or down the
	 * stair.
	 */
	static boolean call(ServerLevel level, Faction f, int cell, String why) {
		PathfinderMob jailer = jailerOf(level, f);
		Jailer j = jailer == null ? null : JAILERS.get(jailer.getUUID());
		if (j == null || j.duty == Duty.DOWN || Hearings.busy(jailer) || Downed.isDowned(jailer) || jailer.getTarget() != null) {
			return false;
		}
		if (j.duty == Duty.CALLED && j.there < 0L) {
			// (on his way to one already)
			return j.called == cell;
		}
		j.duty = Duty.CALLED;
		j.called = cell;
		j.why = why;
		j.there = -1L;
		j.since = level.getGameTime();
		return true;
	}

	/** Whether {@code player} holds a key to the cells whose door is at {@code pos} (in their main hand). */
	static boolean holdsKeyTo(ServerPlayer player, BlockPos pos) {
		At at = doorAt(player.level(), pos);
		return at != null && isKey(player.getMainHandItem(), at.gaol());
	}

	// ---- digging the cells -------------------------------------------------------------------------------------------------

	/** {@code f}'s cell block, dug under its seat: the shaft's middle at the court floor, found, then everything built. */
	private static Gaol dig(ServerLevel level, Faction f, int cols) {
		BlockPos seat = f.seat();
		level.getChunk(seat);
		Underworld.Den den = Underworld.den(level.getServer(), f.id());
		AABB denRoom = den == null ? null : Speakeasy.room(den.hatch()).inflate(2.0);
		BlockPos at = null, hatch = null;
		search:
		for (int t = 0; t < TRIES; t++) {
			int y = seat.getY() - DEPTH - t * DEPTH_STEP;
			if (y - 2 <= level.getMinY() + 4) {
				break;
			}
			for (int[] spot : SHAFT_SPOTS) {
				BlockPos c = new BlockPos(seat.getX() + spot[0], y, seat.getZ() + spot[1]);
				if (!clear(level, c, denRoom)) {
					continue;
				}
				BlockPos h = hatch(level, c, seat);
				if (h != null) {
					at = c;
					hatch = h;
					break search;
				}
			}
		}
		if (at == null) {
			// nowhere clear: the first spot at the deepest try, built round whatever is in the way
			int y = Math.max(level.getMinY() + 8, seat.getY() - DEPTH - (TRIES - 1) * DEPTH_STEP);
			at = new BlockPos(seat.getX() + SHAFT_SPOTS[0][0], y, seat.getZ() + SHAFT_SPOTS[0][1]);
			BlockPos h = hatch(level, at, seat);
			hatch = h != null ? h : fallbackHatch(level, at, seat);
		}
		Gaol g = new Gaol(f.id(), at, cols, level.getRandom().nextLong() | 1L, hatch);
		shaft(level, g);
		rooms(level, f, g);
		build(level, f, g, 0, cols);
		JaymosKingdoms.LOGGER.info("Dug {}'s cells under its seat at {} ({} cells)", f.name(), at, cols * 2);
		return g;
	}

	/** Nothing with a block entity and no water or lava where the whole block (grown to a capital's) would go. */
	private static boolean clear(ServerLevel level, BlockPos c, @Nullable AABB denRoom) {
		int x0 = c.getX() - 3, x1 = c.getX() + CELLS_X + COLS_CAPITAL * CELL_STEP + 1;
		int z0 = c.getZ() - BACK_Z - 2, z1 = c.getZ() + BACK_Z + 2;
		int y0 = c.getY() - 2, y1 = c.getY() + ROOM_H + 1;
		if (denRoom != null && denRoom.intersects(new AABB(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1))) {
			return false;
		}
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				for (int y = y0; y <= y1; y++) {
					p.set(x, y, z);
					if (level.getBlockEntity(p) != null || !level.getFluidState(p).isEmpty()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** The ring cell of the shaft at {@code c} nearest the seat. */
	private static int nearest(BlockPos c, BlockPos seat) {
		int best = 0;
		double least = Double.MAX_VALUE;
		for (int i = 0; i < RING.length; i++) {
			double d = Math.pow(c.getX() + RING[i][0] - seat.getX(), 2) + Math.pow(c.getZ() + RING[i][1] - seat.getZ(), 2);
			if (d < least) {
				least = d;
				best = i;
			}
		}
		return best;
	}

	/**
	 * Where the stair from the shaft at {@code c} comes up: the floor's spot (the trapdoor goes in the block under it) in the
	 * ring cell nearest the seat, the highest open floor within a few blocks of the seat's height (looked for from above, so a
	 * cave underneath is never taken for it); null if there's none, or something with a block entity, water or lava stands in
	 * the shaft's way.
	 */
	private static @Nullable BlockPos hatch(ServerLevel level, BlockPos c, BlockPos seat) {
		int[] r = RING[nearest(c, seat)];
		int x = c.getX() + r[0], z = c.getZ() + r[1];
		int lowest = Math.max(c.getY() + LEAST_STEPS + 2, seat.getY() - HATCH_RISE);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int top = -1;
		for (int y = seat.getY() + HATCH_RISE; y >= lowest; y--) {
			BlockState below = level.getBlockState(p.set(x, y - 1, z));
			if (level.getBlockState(p.set(x, y, z)).isAir() && level.getBlockState(p.set(x, y + 1, z)).isAir()
				&& !below.isAir() && !below.canBeReplaced() && below.getFluidState().isEmpty() && level.getBlockEntity(p.set(x, y - 1, z)) == null) {
				top = y;
				break;
			}
		}
		if (top < 0) {
			return null;
		}
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				for (int y = c.getY() - 1; y < top; y++) {
					p.set(c.getX() + dx, y, c.getZ() + dz);
					if (level.getBlockEntity(p) != null || !level.getFluidState(p).isEmpty()) {
						return null;
					}
				}
			}
		}
		return new BlockPos(x, top, z);
	}

	/** With no open floor found: the ground's top over the shaft's ring cell nearest the seat. */
	private static BlockPos fallbackHatch(ServerLevel level, BlockPos c, BlockPos seat) {
		int[] r = RING[nearest(c, seat)];
		int x = c.getX() + r[0], z = c.getZ() + r[1];
		int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return new BlockPos(x, Math.max(top, c.getY() + LEAST_STEPS + 2), z);
	}

	/**
	 * The turning stair from the court floor up to the trapdoor: a 3x3 shaft round a middle column, one step a block up each
	 * turn of the way, so it reaches the ring cell under the trapdoor two below the floor above; a ladder takes the last two.
	 */
	private static void shaft(ServerLevel level, Gaol g) {
		RandomSource random = level.getRandom();
		Palette pal = Palette.at(level, g.at());
		BlockPos c = g.at();
		int cx = c.getX(), y0 = c.getY(), cz = c.getZ();
		int top = g.hatch().getY();
		int t = -1;
		for (int i = 0; i < RING.length; i++) {
			if (cx + RING[i][0] == g.hatch().getX() && cz + RING[i][1] == g.hatch().getZ()) {
				t = i;
			}
		}
		if (t < 0) {
			t = 0;
		}
		int n = top - 2 - y0;
		// the shell, the middle column, the floor, everything inside cleared
		for (int y = y0 - 1; y <= top - 1; y++) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
					if (edge) {
						if (y >= top - 1) {
							shore(level, cx + dx, y, cz + dz, wall(pal, random));
						} else {
							set(level, cx + dx, y, cz + dz, wall(pal, random));
						}
					} else if (dx == 0 && dz == 0) {
						set(level, cx, y, cz, pal.wall());
					} else if (y == y0 - 1) {
						set(level, cx + dx, y, cz + dz, pal.floor());
					} else if (y == top - 1) {
						// the floor above is the ceiling, but for the trapdoor
						shore(level, cx + dx, y, cz + dz, pal.wall());
					} else {
						set(level, cx + dx, y, cz + dz, Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		// the steps
		BlockState stairs = woodStairs(pal);
		for (int k = 1; k <= n; k++) {
			int i = Math.floorMod(t - n + k, RING.length);
			int j = Math.floorMod(i + 1, RING.length);
			Direction up = dir(RING[j][0] - RING[i][0], RING[j][1] - RING[i][1]);
			set(level, cx + RING[i][0], y0 + k - 1, cz + RING[i][1], stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, up)
				.setValue(BlockStateProperties.HALF, Half.BOTTOM));
		}
		// torches on the middle column every few steps up, across the turn from the step at their height (no dark to spawn in)
		for (int y = y0 + 2; y <= top - 4; y += 5) {
			int i = Math.floorMod(t - n + (y - y0 + 1) + 4, RING.length);
			if (i % 2 == 0) {
				i = Math.floorMod(i + 1, RING.length);
			}
			set(level, cx + RING[i][0], y, cz + RING[i][1], Blocks.WALL_TORCH.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, dir(RING[i][0], RING[i][1])));
		}
		// the last two up: a ladder under the trapdoor, on the shaft's outer wall
		int[] r = RING[t];
		int hx = cx + r[0], hz = cz + r[1];
		Direction facing = r[0] != 0 ? (r[0] > 0 ? Direction.WEST : Direction.EAST) : (r[1] > 0 ? Direction.NORTH : Direction.SOUTH);
		set(level, hx, top - 2, hz, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
		set(level, hx, top - 1, hz, pal.trapdoor().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
			.setValue(BlockStateProperties.HALF, Half.TOP).setValue(BlockStateProperties.OPEN, false));
		// the way into the court: through the shaft's east wall, where the first two steps aren't
		int s1 = Math.floorMod(t - n + 1, RING.length), s2 = Math.floorMod(t - n + 2, RING.length);
		int door = 0;
		for (int dz : new int[] {0, -1, 1}) {
			int i = ringIndex(1, dz);
			if (i != s1 && i != s2) {
				door = dz;
				break;
			}
		}
		set(level, cx + 2, y0, cz + door, Blocks.AIR.defaultBlockState());
		set(level, cx + 2, y0 + 1, cz + door, Blocks.AIR.defaultBlockState());
	}

	private static int ringIndex(int dx, int dz) {
		for (int i = 0; i < RING.length; i++) {
			if (RING[i][0] == dx && RING[i][1] == dz) {
				return i;
			}
		}
		return 0;
	}

	private static Direction dir(int dx, int dz) {
		return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
	}

	/** The court room and the guard room, furnished, and the doors between them. */
	private static void rooms(ServerLevel level, Faction f, Gaol g) {
		RandomSource random = level.getRandom();
		Palette pal = Palette.at(level, g.at());
		int cx = g.at().getX(), y = g.at().getY(), cz = g.at().getZ();
		BlockState woodStairs = woodStairs(pal);
		// the court
		int c0 = cx + COURT_X;
		room(level, pal, random, c0, c0 + ROOM_LEN - 1, cz - ROOM_HALF, cz + ROOM_HALF, y, y + ROOM_H - 1, pal.floor());
		// (the shaft's east wall is the court's west wall: its doorway is cut again)
		for (int dz = -1; dz <= 1; dz++) {
			if (level.getBlockState(new BlockPos(cx + 2, y, cz + dz)).isAir()) {
				set(level, cx + 2, y, cz + dz, Blocks.AIR.defaultBlockState());
			}
		}
		// the bench: a raised seat on the north side under the realm's banner, the rail before it, the lectern, the benches
		for (int dx = 2; dx <= 4; dx++) {
			set(level, c0 + dx, y, cz - ROOM_HALF, pal.trim());
		}
		set(level, c0 + 3, y + 1, cz - ROOM_HALF, woodStairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		BlockState banner = byName(f.color().getName() + "_wall_banner");
		if (!banner.isAir()) {
			set(level, c0 + 3, y + 3, cz - ROOM_HALF, banner.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		}
		set(level, c0 + 2, y, cz - 1, pal.fence());
		set(level, c0 + 4, y, cz - 1, pal.fence());
		set(level, c0 + 1, y, cz - 2, Blocks.LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		for (int dx = 1; dx <= 5; dx++) {
			set(level, c0 + dx, y, cz + 1, woodStairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
			set(level, c0 + dx, y, cz + 3, woodStairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		}
		hangLantern(level, c0 + 1, y + ROOM_H - 1, cz);
		hangLantern(level, c0 + 5, y + ROOM_H - 1, cz);
		// the guard room
		int g0 = cx + GUARD_X;
		room(level, pal, random, g0, g0 + ROOM_LEN - 1, cz - ROOM_HALF, cz + ROOM_HALF, y, y + ROOM_H - 1, pal.planks());
		BlockState slab = pal.woodSlab().hasProperty(BlockStateProperties.SLAB_TYPE)
			? pal.woodSlab().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP) : pal.woodSlab();
		set(level, g0 + 2, y, cz - 2, slab);
		set(level, g0 + 3, y, cz - 2, slab);
		set(level, g0 + 3, y, cz - 1, woodStairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		set(level, g0 + 4, y + 1, cz - ROOM_HALF, Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		set(level, g0, y, cz - ROOM_HALF, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		// the evidence chest, a double one (a prisoner's things go in it while they're held, Hearings)
		BlockPos chest = g.chest(), chest2 = g.chest2();
		BlockState evidence = Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
		set(level, chest.getX(), chest.getY(), chest.getZ(), evidence.setValue(BlockStateProperties.CHEST_TYPE, ChestType.LEFT));
		set(level, chest2.getX(), chest2.getY(), chest2.getZ(), evidence.setValue(BlockStateProperties.CHEST_TYPE, ChestType.RIGHT));
		// (the evidence chest takes the cell key: Locks keeps it shut to everyone else)
		for (BlockPos half : new BlockPos[] {chest, chest2}) {
			Locks.put(level, half, new Locks.Fitted(g.key(), Locks.kind(g.key()), Locks.FORGED_LEVEL + 1, f.id(), true, false));
		}
		bed(level, g0 + ROOM_LEN - 3, y, cz + ROOM_HALF, Direction.EAST, byName("red_bed"));
		hangLantern(level, g0 + 3, y + ROOM_H - 1, cz);
		// the doors: court to guard room, guard room to the corridor
		BlockState door = byName(woodName(pal) + "_door");
		if (door.isAir()) {
			door = Blocks.SPRUCE_DOOR.defaultBlockState();
		}
		woodDoor(level, cx + GUARD_X - 1, y, cz, door);
		woodDoor(level, cx + CORRIDOR_X - 1, y, cz, door);
	}

	/** Cell columns {@code from} to {@code to} (not including it), and the corridor before them; the corridor's end wall after the last. */
	private static void build(ServerLevel level, Faction f, Gaol g, int from, int to) {
		RandomSource random = level.getRandom();
		Palette pal = Palette.at(level, g.at());
		int y = g.at().getY(), cz = g.at().getZ();
		int x0 = from == 0 ? g.at().getX() + CORRIDOR_X : g.cellX(from) - 1;
		int x1 = g.cellX(to - 1) + 3;
		// the corridor: cleared, cobbled; its walls come from the cells' fronts, its end wall after the last cell
		for (int x = x0; x <= x1; x++) {
			for (int dz = -1; dz <= 1; dz++) {
				set(level, x, y - 1, cz + dz, floor(pal, random));
				for (int yy = y; yy < y + CELL_H; yy++) {
					set(level, x, yy, cz + dz, Blocks.AIR.defaultBlockState());
				}
				set(level, x, y + CELL_H, cz + dz, wall(pal, random));
			}
		}
		for (int dz = -2; dz <= 2; dz++) {
			for (int yy = y - 1; yy <= y + CELL_H; yy++) {
				set(level, x1 + 1, yy, cz + dz, wall(pal, random));
			}
		}
		BlockState bars = Blocks.IRON_BARS.defaultBlockState().setValue(BlockStateProperties.EAST, true).setValue(BlockStateProperties.WEST, true);
		BlockState straw = byName("yellow_bed");
		for (int col = from; col < to; col++) {
			int xs = g.cellX(col);
			for (int s : new int[] {-1, 1}) {
				int front = cz + s * FRONT_Z;
				// the shell: a pillar either side, the back wall, the floor and the ceiling
				for (int x = xs - 1; x <= xs + 3; x++) {
					for (int d = FRONT_Z; d <= BACK_Z + 1; d++) {
						int z = cz + s * d;
						boolean shell = x == xs - 1 || x == xs + 3 || d == FRONT_Z || d == BACK_Z + 1;
						set(level, x, y - 1, z, floor(pal, random));
						for (int yy = y; yy < y + CELL_H; yy++) {
							set(level, x, yy, z, shell ? wall(pal, random) : Blocks.AIR.defaultBlockState());
						}
						set(level, x, y + CELL_H, z, wall(pal, random));
					}
				}
				// the front: bars either side, an iron door in the middle with bars over it
				for (int yy = y; yy < y + CELL_H; yy++) {
					set(level, xs, yy, front, bars);
					set(level, xs + 2, yy, front, bars);
				}
				set(level, xs + 1, y + 2, front, bars);
				BlockState iron = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, s < 0 ? Direction.SOUTH : Direction.NORTH)
					.setValue(DoorBlock.OPEN, false);
				set(level, xs + 1, y, front, iron.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
				set(level, xs + 1, y + 1, front, iron.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
				// inside: the straw bed along the back, a bucket in the other corner
				bed(level, xs, y, cz + s * (BACK_Z - 1), s < 0 ? Direction.NORTH : Direction.SOUTH, straw);
				set(level, xs + 2, y, cz + s * BACK_Z, Blocks.CAULDRON.defaultBlockState());
			}
			// a torch on the pillar between this cell and the last, on the corridor side, north and south by turns
			int s = col % 2 == 0 ? -1 : 1;
			set(level, xs - 1, y + 2, cz + s * (FRONT_Z - 1), Blocks.WALL_TORCH.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, s < 0 ? Direction.SOUTH : Direction.NORTH));
		}
		if (from > 0) {
			JaymosKingdoms.LOGGER.info("Dug {}'s cells on to {} cells", f.name(), to * 2);
		}
	}

	/** A room: x0..x1, z0..z1, y0..y1 inside, cleared, floored, walled and roofed round. */
	private static void room(ServerLevel level, Palette pal, RandomSource random, int x0, int x1, int z0, int z1, int y0, int y1, BlockState floor) {
		for (int x = x0 - 1; x <= x1 + 1; x++) {
			for (int z = z0 - 1; z <= z1 + 1; z++) {
				for (int y = y0 - 1; y <= y1 + 1; y++) {
					boolean inside = x >= x0 && x <= x1 && z >= z0 && z <= z1 && y >= y0 && y <= y1;
					if (inside) {
						set(level, x, y, z, Blocks.AIR.defaultBlockState());
					} else if (y == y0 - 1 && x >= x0 && x <= x1 && z >= z0 && z <= z1) {
						set(level, x, y, z, floor);
					} else {
						set(level, x, y, z, wall(pal, random));
					}
				}
			}
		}
	}

	private static void woodDoor(ServerLevel level, int x, int y, int z, BlockState door) {
		BlockState d = door.setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.OPEN, false);
		set(level, x, y, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(level, x, y + 1, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	private static void bed(ServerLevel level, int x, int y, int z, Direction facing, BlockState bed) {
		if (!bed.hasProperty(BlockStateProperties.BED_PART)) {
			return;
		}
		BlockState foot = bed.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
		set(level, x, y, z, foot.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		set(level, x + facing.getStepX(), y, z + facing.getStepZ(), foot.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	private static void hangLantern(ServerLevel level, int x, int y, int z) {
		set(level, x, y, z, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
	}

	/** A wall stone from the realm's palette, worn here and there. */
	private static BlockState wall(Palette pal, RandomSource random) {
		float r = random.nextFloat();
		return r < MOSSY ? pal.mossy() : r < MOSSY + CRACKED ? pal.cracked() : pal.wall();
	}

	/** The corridor's and the cells' floor: the realm's path stone, its wall stone between. */
	private static BlockState floor(Palette pal, RandomSource random) {
		return random.nextFloat() < 0.3F ? pal.mossy() : pal.path();
	}

	/** The palette's wood's name (oak, spruce, ...), from its planks. */
	private static String woodName(Palette pal) {
		String name = BuiltInRegistries.BLOCK.getKey(pal.planks().getBlock()).getPath();
		return name.endsWith("_planks") ? name.substring(0, name.length() - "_planks".length()) : "spruce";
	}

	private static BlockState woodStairs(Palette pal) {
		BlockState s = byName(woodName(pal) + "_stairs");
		return s.isAir() ? Blocks.SPRUCE_STAIRS.defaultBlockState() : s;
	}

	private static BlockState byName(String name) {
		return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(name)).map(Block::defaultBlockState).orElse(Blocks.AIR.defaultBlockState());
	}

	/** Sets a block, leaving anything with a block entity be. */
	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		BlockPos p = new BlockPos(x, y, z);
		if (level.getBlockEntity(p) != null && !state.hasBlockEntity()) {
			return;
		}
		if (level.getBlockEntity(p) != null && level.getBlockState(p).getBlock() == state.getBlock()) {
			return;
		}
		level.setBlock(p, state, Block.UPDATE_CLIENTS);
	}

	/** A wall stone where there's air or water (a cave, an aquifer, the floor above), so the shaft stays sealed. */
	private static void shore(ServerLevel level, int x, int y, int z, BlockState wall) {
		BlockPos p = new BlockPos(x, y, z);
		BlockState state = level.getBlockState(p);
		if (level.getBlockEntity(p) == null && (state.isAir() || !level.getFluidState(p).isEmpty() || state.canBeReplaced())) {
			level.setBlock(p, wall, Block.UPDATE_CLIENTS);
		}
	}

	// ---- the tick: cells dug where players are, jailers named and at their work, doors swinging shut --------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!SHUTTING.isEmpty()) {
			for (Iterator<Map.Entry<BlockPos, Long>> it = SHUTTING.entrySet().iterator(); it.hasNext();) {
				Map.Entry<BlockPos, Long> e = it.next();
				if (now >= e.getValue()) {
					if (level.isLoaded(e.getKey())) {
						shutDoor(level, e.getKey());
					}
					it.remove();
				}
			}
		}
		if (now % DRIVE == 0) {
			drive(level, now);
		}
		if (now % SWEEP != 0) {
			return;
		}
		boolean dug = false;
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			Vec3 seat = Vec3.atBottomCenterOf(f.seat());
			if (level.getNearestPlayer(seat.x, seat.y, seat.z, PLAYER_NEAR, false) == null && !holds(server, f)) {
				continue;
			}
			Gaol g = all(server).get(Integer.toString(f.id()));
			if ((g == null || g.pit() || g.cols() < cols(server, f)) && !dug) {
				// (one realm's cells dug a sweep, so no tick digs more than one)
				g = of(level, f);
				dug = true;
			}
			if (g != null && !g.pit()) {
				jailer(level, f, g, now);
			}
		}
	}

	/** Whether anyone is serving time in {@code f}'s cells. */
	private static boolean holds(MinecraftServer server, Faction f) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (jail != null && jail.realm() == f.id()) {
				return true;
			}
		}
		return false;
	}

	/** {@code f}'s jailer: named from its guards if it has none, given his key, sent down to his post. */
	private static void jailer(ServerLevel level, Faction f, Gaol g, long now) {
		AABB around = new AABB(f.seat()).inflate(JAILER_RANGE);
		PathfinderMob jailer = null;
		for (Worker w : Workers.near(level, around, w -> w.mob().isAlive() && w.factionId() == f.id() && w.mob().entityTags().contains(TAG))) {
			if (jailer == null) {
				jailer = w.mob();
			} else {
				// one jailer to a realm
				w.mob().removeTag(TAG);
				JAILERS.remove(w.mob().getUUID());
			}
		}
		if (jailer == null) {
			Vec3 seat = Vec3.atBottomCenterOf(f.seat());
			List<Worker> guards = Workers.near(level, new AABB(f.seat()).inflate(NAME_RANGE),
				w -> w.mob().isAlive() && w.factionId() == f.id() && w.role() == Folk.GUARD && !w.mob().entityTags().contains(Headsmen.TAG)
					&& !Downed.isDowned(w.mob()));
			if (guards.isEmpty()) {
				return;
			}
			guards.sort(java.util.Comparator.comparingDouble(w -> w.mob().distanceToSqr(seat)));
			jailer = guards.get(0).mob();
			jailer.addTag(TAG);
			jailer.setPersistenceRequired();
			give(level, jailer, key(g, f));
			Jailer j = new Jailer();
			j.duty = g.box().contains(jailer.position()) ? Duty.POST : Duty.DOWN;
			j.since = now;
			j.nextRounds = now + ROUNDS_EVERY;
			JAILERS.put(jailer.getUUID(), j);
			JaymosKingdoms.LOGGER.debug("{} named jailer of {}", jailer.getName().getString(), f.name());
		}
		keepKey(level, f, g, jailer);
		Jailer j = JAILERS.computeIfAbsent(jailer.getUUID(), id -> {
			Jailer fresh = new Jailer();
			fresh.since = now;
			fresh.nextRounds = now + ROUNDS_EVERY;
			return fresh;
		});
		if (j.duty != Duty.DOWN && !g.box().inflate(2.0).contains(jailer.position()) && !Downed.isDowned(jailer) && jailer.getTarget() == null) {
			// strayed out (or never went down): back to his post
			j.duty = Duty.DOWN;
			j.since = now;
		}
		jailer.setHomeTo(g.post(), 12);
	}

	/** The cell key is in the jailer's pockets; one lifted is cut again the next morning. */
	private static void keepKey(ServerLevel level, Faction f, Gaol g, PathfinderMob jailer) {
		if (!NpcPockets.has(jailer)) {
			return;
		}
		for (ItemStack stack : NpcPockets.pockets(level, jailer)) {
			if (isKey(stack, g)) {
				jailer.removeAttached(KEY_GONE);
				return;
			}
		}
		long day = Math.floorDiv(level.getServer().overworld().getOverworldClockTime(), 24000L);
		Long gone = jailer.getAttached(KEY_GONE);
		if (gone == null) {
			jailer.setAttached(KEY_GONE, day);
		} else if (day > gone) {
			give(level, jailer, key(g, f));
			jailer.removeAttached(KEY_GONE);
		}
	}

	/** {@code stack} into the first empty pocket of {@code mob}'s, kept there through the pockets' daily roll. */
	private static void give(ServerLevel level, Mob mob, ItemStack stack) {
		if (!NpcPockets.has(mob)) {
			return;
		}
		List<ItemStack> pockets = NpcPockets.pockets(level, mob);
		for (int i = 0; i < NpcPockets.SLOTS; i++) {
			if (i >= pockets.size() || pockets.get(i).isEmpty()) {
				NpcPockets.set(mob, i, stack);
				NpcPockets.slip(mob, i, true);
				return;
			}
		}
		NpcPockets.set(mob, NpcPockets.SLOTS - 1, stack);
		NpcPockets.slip(mob, NpcPockets.SLOTS - 1, true);
	}

	/** Every jailer at his work. */
	private static void drive(ServerLevel level, long now) {
		if (JAILERS.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		long time = Math.floorMod(server.overworld().getOverworldClockTime(), 24000L);
		long day = Math.floorDiv(server.overworld().getOverworldClockTime(), 24000L);
		for (Iterator<Map.Entry<UUID, Jailer>> it = JAILERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Jailer> e = it.next();
			if (!(level.getEntity(e.getKey()) instanceof PathfinderMob jailer) || !jailer.isAlive() || !jailer.entityTags().contains(TAG)) {
				if (level.getEntity(e.getKey()) == null) {
					// (unloaded, or gone: the sweep picks him up again)
					it.remove();
				}
				continue;
			}
			if (Downed.isDowned(jailer) || jailer.getTarget() != null || Hearings.busy(jailer)) {
				continue;
			}
			Faction f = jailer instanceof Worker w ? Factions.get(server, w.factionId()) : null;
			Gaol g = f == null ? null : all(server).get(Integer.toString(f.id()));
			if (g == null || g.pit()) {
				continue;
			}
			step(level, f, g, jailer, e.getValue(), now, time, day);
		}
	}

	private static void step(ServerLevel level, Faction f, Gaol g, PathfinderMob jailer, Jailer j, long now, long time, long day) {
		switch (j.duty) {
			case DOWN -> {
				// to the trapdoor by the seat, and down
				BlockPos hatch = g.hatch();
				if (jailer.distanceToSqr(Vec3.atBottomCenterOf(hatch)) <= ARRIVE * ARRIVE * 2 || now - j.since > DOWN_TICKS) {
					Vec3 post = Vec3.atBottomCenterOf(g.post());
					level.playSound(null, hatch, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 1.0F);
					jailer.getNavigation().stop();
					jailer.teleportTo(post.x, post.y, post.z);
					j.duty = Duty.POST;
					j.since = now;
				} else {
					walk(jailer, hatch);
				}
			}
			case POST -> {
				long slot = time >= EVENING && time < EVENING + MEAL_WINDOW ? 1 : time >= MORNING && time < MORNING + MEAL_WINDOW ? 0 : -1;
				if (slot >= 0 && j.lastMeal != day * 2 + slot) {
					j.lastMeal = day * 2 + slot;
					j.meal.clear();
					j.meal.addAll(occupied(level.getServer(), f, g));
					// (Andy's pick b8) mealtime finds an empty cell
					Breakouts.looked(level, f, g, jailer);
					if (!j.meal.isEmpty()) {
						j.duty = Duty.MEAL;
						j.since = now;
						say(level, jailer, "meal");
						return;
					}
				}
				if (now >= j.nextRounds) {
					j.nextRounds = now + ROUNDS_EVERY;
					j.duty = Duty.ROUNDS_OUT;
					j.since = now;
					if (level.getRandom().nextInt(3) == 0) {
						say(level, jailer, "rounds");
					}
					// (Andy's pick b8) so do his rounds, and a wall dug at
					Breakouts.looked(level, f, g, jailer);
					return;
				}
				if (jailer.distanceToSqr(Vec3.atBottomCenterOf(g.post())) > ARRIVE * ARRIVE) {
					walk(jailer, g.post());
				}
			}
			case ROUNDS_OUT -> {
				if (arrived(jailer, g.corridorEnd()) || now - j.since > STEP_GIVE_UP) {
					j.duty = Duty.ROUNDS_BACK;
					j.since = now;
				} else {
					walk(jailer, g.corridorEnd());
				}
			}
			case ROUNDS_BACK -> {
				if (arrived(jailer, g.post()) || now - j.since > STEP_GIVE_UP) {
					j.duty = Duty.POST;
					j.since = now;
				} else {
					walk(jailer, g.post());
				}
			}
			case CALLED -> {
				BlockPos before = g.before(Math.max(0, Math.min(g.cells() - 1, j.called)));
				if (j.there < 0L && (arrived(jailer, before) || now - j.since > STEP_GIVE_UP)) {
					j.there = now;
					jailer.getNavigation().stop();
					Breakouts.came(level, f, g, jailer, j.called, j.why);
				} else if (j.there < 0L) {
					walk(jailer, before);
				} else if (now - j.there > CALLED_STAY) {
					j.duty = Duty.ROUNDS_BACK;
					j.since = now;
					j.called = -1;
				}
			}
			case MEAL -> {
				if (j.meal.isEmpty()) {
					j.duty = Duty.ROUNDS_BACK;
					j.since = now;
					return;
				}
				int cell = j.meal.getFirst();
				BlockPos before = g.before(cell);
				if (arrived(jailer, before) || now - j.since > STEP_GIVE_UP) {
					feed(level, f, g, jailer, cell);
					j.meal.removeFirst();
					j.since = now;
				} else {
					walk(jailer, before);
				}
			}
		}
	}

	/** The cells with someone in them, in the order they stand down the corridor. */
	private static List<Integer> occupied(MinecraftServer server, Faction f, Gaol g) {
		List<Integer> out = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (jail != null && jail.realm() == f.id()) {
				int i = g.cellOf(jail.cell());
				if (i >= 0 && !out.contains(i)) {
					out.add(i);
				}
			}
		}
		// (and the crooks held: an empty one is found at the meal, Breakouts)
		for (BlockPos at : Hearings.crookCells(server, f.id(), new UUID(0L, 0L))) {
			int i = g.cellOf(at);
			if (i >= 0 && !out.contains(i)) {
				out.add(i);
			}
		}
		out.sort(Integer::compare);
		return out;
	}

	/** Bread and water through the bars to whoever is in cell {@code cell}. */
	private static void feed(ServerLevel level, Faction f, Gaol g, PathfinderMob jailer, int cell) {
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (jail == null || jail.realm() != f.id() || g.cellOf(jail.cell()) != cell || p.level() != level
				|| p.distanceToSqr(Vec3.atBottomCenterOf(g.before(cell))) > HAND_REACH * HAND_REACH * 4) {
				continue;
			}
			jailer.getLookControl().setLookAt(p, 30.0F, 30.0F);
			for (ItemStack stack : new ItemStack[] {new ItemStack(Items.BREAD), PotionContents.createItemStack(Items.POTION, Potions.WATER)}) {
				if (!p.getInventory().add(stack)) {
					p.spawnAtLocation(level, stack);
				}
			}
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 1.0F);
		}
	}

	private static boolean arrived(Mob mob, BlockPos to) {
		return mob.distanceToSqr(Vec3.atBottomCenterOf(to)) <= ARRIVE * ARRIVE;
	}

	private static void walk(PathfinderMob mob, BlockPos to) {
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 1);
		} else {
			mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.8);
		}
	}

	private static void say(ServerLevel level, PathfinderMob jailer, String key) {
		Speech.say(level, jailer, Component.translatable("gaol.jaymoskingdoms.jailer." + key + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH);
	}
}
