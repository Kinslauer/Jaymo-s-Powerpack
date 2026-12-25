package com.jaymoskingdoms;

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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Someone in the living world mourned you (Andy's Z Fighter beat sheet Y6, wave 6 q42 to q44, all on the suggestions). One
 * who starts back from the afterlife (Jaymo's Powers calls {@link #mourn}) had a life before it, and someone in it:
 * <ul>
 * <li><b>Who</b> (q42): a grown villager (MCA) of the town nearest where they come back, chosen once that town is about
 * them, who knew them before they died. They keep a small grave for them at the edge of town, where the town lays its
 * dead (a stone with a plaque bearing their name, a mound before it), and tend it now and then: they walk out to it, stand
 * over it a while, weep, and lay a flower by it.</li>
 * <li><b>The shock</b> (q43): the first time they see them, they drop what they hold, step back with a hand to their
 * mouth, and say so over their head; then ask, as a hail (answered on the hail wheel or with a right click), whether it's
 * really them. Yes: they weep, hold them, and are a friend from then on (MCA's hearts). No: they say sorry, and from then
 * on stop and stare after them whenever they pass.</li>
 * <li><b>The grave, after</b> (q44): it stays, and they still tend it. Break any part of it and it comes up whole, the
 * stone with the name on it handed back, named; it isn't put back.</li>
 * </ul>
 */
public final class Mourners {
	/** The stages: no one chosen yet; mourning; the question asked; a friend; told they were mistaken. */
	static final int WAITING = 0, MOURNING = 1, ASKED = 2, FRIEND = 3, MISTAKEN = 4;
	/** The town is looked for this far from where they come back; chosen once someone is this near its seat. */
	static final double TOWN_REACH = 2048.0, TOWN_NEAR = 96.0;
	/** Their mourner is one of the grown folk this near the town's seat. */
	static final double FOLK_NEAR = 48.0;
	/** They see the one they mourned this near, ask again (no answer) after this long (ticks), and wait this long for one. */
	static final double SEE_NEAR = 16.0, ASK_NEAR = 8.0;
	static final long ASK_AGAIN = 1200L, SHOCK_TICKS = 50L;
	/** A visit to the grave: once a day, by day, while someone is this near it; how long they stand there, how long they may walk. */
	static final double TEND_NEAR = 48.0, TEND_REACH = 64.0;
	static final long TEND_TICKS = 220L, TEND_WALK = 400L;
	/** Mistaken: they stop and stare this long, no oftener than this. */
	static final long STARE_TICKS = 100L, STARE_AGAIN = 400L;
	/** Hearts that make a friend of them (MCA's, with the one they mourned). */
	static final int FRIEND_HEARTS = 60;
	/** Flowers laid by one grave at most. */
	static final int FLOWERS_MOST = 3;
	static final int LINES = 3;
	static final String L = "mourners.jaymoskingdoms.";

	/** One mourned: who, by what name, where they come back, the town, the mourner (and their name), the grave's stone, how far along, the day last tended, the grave broken; {@code taken}: not dead but carried off by a camp, for all they knew (no grave, other words). */
	record Mourning(UUID player, BlockPos back, int town, Optional<UUID> mourner, String mournerName, Optional<BlockPos> stone, int stage,
		long tended, boolean broken, boolean taken) {
		static final Codec<Mourning> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("player").forGetter(Mourning::player),
			BlockPos.CODEC.fieldOf("back").forGetter(Mourning::back),
			Codec.INT.optionalFieldOf("town", -1).forGetter(Mourning::town),
			UUIDUtil.CODEC.optionalFieldOf("mourner").forGetter(Mourning::mourner),
			Codec.STRING.optionalFieldOf("mourner_name", "").forGetter(Mourning::mournerName),
			BlockPos.CODEC.optionalFieldOf("stone").forGetter(Mourning::stone),
			Codec.INT.optionalFieldOf("stage", WAITING).forGetter(Mourning::stage),
			Codec.LONG.optionalFieldOf("tended", -1L).forGetter(Mourning::tended),
			Codec.BOOL.optionalFieldOf("broken", false).forGetter(Mourning::broken),
			Codec.BOOL.optionalFieldOf("taken", false).forGetter(Mourning::taken)).apply(i, Mourning::new));

		Mourning stage(int to) {
			return new Mourning(player, back, town, mourner, mournerName, stone, to, tended, broken, taken);
		}
	}

	/** On the Overworld: everyone mourned. Saved. */
	static final AttachmentType<List<Mourning>> MOURNED = AttachmentRegistry.create(JaymosKingdoms.id("mourned"),
		builder -> builder.persistent(Mourning.CODEC.listOf()));

	/** A visit to the grave under way: where they stand, what they face, when it ends (game time), whether they've got there. */
	private static final class Tend {
		final BlockPos spot, stone;
		final long until;
		boolean there;

		Tend(BlockPos spot, BlockPos stone, long until) {
			this.spot = spot;
			this.stone = stone;
			this.until = until;
		}
	}

	/** Mourners busy at a grave, caught in the shock, or staring (their brains wait): until when (game time). */
	private static final Map<UUID, Long> HELD = new HashMap<>();
	private static final Map<UUID, Tend> TENDING = new HashMap<>();
	/** Whom each mourner stares at while held (the one they mourned). */
	private static final Map<UUID, UUID> FACING = new HashMap<>();
	/** When each mourner may ask again, or stare again. */
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private Mourners() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Mourners::tick);
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) ->
			!(world instanceof ServerLevel level) || !broken(level, player, pos));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			TENDING.clear();
			FACING.clear();
			NEXT.clear();
		});
	}

	/** Whether {@code mob} is a mourner at a grave, in the shock, or staring: their brain waits ({@link Workers}). */
	static boolean busy(Entity mob) {
		return HELD.containsKey(mob.getUUID());
	}

	/**
	 * Called by Jaymo's Powers (reflection) when {@code player} starts back from the afterlife: someone in the town nearest
	 * {@code back} (where they'll come back) mourned them.
	 */
	public static void mourn(ServerPlayer player, BlockPos back) {
		mourn(player, back, false);
	}

	/**
	 * (Andy's story picks, 2026-12-25: "Someone had given you up") {@code player} got out of a camp at {@code back}: a neighbour
	 * from before, in the town nearest it, had given them up. No grave, and they gave your coat away; else as {@link #mourn}.
	 */
	static void givenUp(ServerPlayer player, BlockPos back) {
		mourn(player, back, true);
	}

	private static void mourn(ServerPlayer player, BlockPos back, boolean taken) {
		ServerLevel level = Factions.level(player.level().getServer());
		List<Mourning> all = new ArrayList<>(level.getAttachedOrElse(MOURNED, List.of()));
		all.removeIf(m -> m.player().equals(player.getUUID()));
		all.add(new Mourning(player.getUUID(), back.immutable(), -1, Optional.empty(), "", Optional.empty(), WAITING, -1L, false, taken));
		level.setAttached(MOURNED, List.copyOf(all));
	}

	private static void put(ServerLevel level, Mourning m) {
		List<Mourning> all = new ArrayList<>(level.getAttachedOrElse(MOURNED, List.of()));
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).player().equals(m.player())) {
				all.set(i, m);
				level.setAttached(MOURNED, List.copyOf(all));
				return;
			}
		}
	}

	/** Where {@code m}'s words are: for one buried, or for one a camp carried off. */
	private static String lines(Mourning m) {
		return m.taken() ? L + "taken." : L;
	}

	private static @Nullable Mourning of(ServerLevel level, UUID player) {
		for (Mourning m : level.getAttachedOrElse(MOURNED, List.of())) {
			if (m.player().equals(player)) {
				return m;
			}
		}
		return null;
	}

	/** Their name as they'd be known (their character's). */
	private static String name(MinecraftServer server, UUID id) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		String n = p == null ? null : CharacterNames.character(p);
		return n != null && !n.isBlank() ? n : p != null ? CharacterNames.nameOf(p).getString() : "";
	}

	// ---------------------------------------------------------------- each tick

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		List<Mourning> all = level.getAttachedOrElse(MOURNED, List.of());
		long now = level.getGameTime();
		if (!HELD.isEmpty()) {
			held(level, now);
		}
		if (all.isEmpty() || now % 10 != 3) {
			return;
		}
		for (Mourning m : List.copyOf(all)) {
			if (m.stage() == WAITING) {
				if (now % 100 == 3) {
					choose(level, m);
				}
				continue;
			}
			if (m.mourner().isEmpty() || !(level.getEntity(m.mourner().get()) instanceof Villager v) || !v.isAlive()) {
				continue;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(m.player());
			boolean near = owner != null && owner.level() == level && owner.isAlive() && !owner.isSpectator()
				&& owner.distanceTo(v) <= SEE_NEAR && v.hasLineOfSight(owner);
			if (near && meet(level, m, v, owner, now)) {
				continue;
			}
			if (now % 100 == 3 && m.stone().isEmpty() && !m.broken() && !m.taken()) {
				// no room for the grave when they were chosen: looked for again
				regrave(level, m);
			} else if (now % 20 == 3 && m.stone().isPresent() && !m.broken() && !HELD.containsKey(v.getUUID())) {
				tend(level, m, v, now);
			}
		}
	}

	/** The town nearest where they come back; once someone is near it, the one who mourns them, and the grave. */
	private static void choose(ServerLevel level, Mourning m) {
		MinecraftServer server = level.getServer();
		Faction town = m.town() >= 0 ? Factions.get(server, m.town()) : null;
		if (town == null || town.fallen()) {
			double best = TOWN_REACH * TOWN_REACH;
			town = null;
			for (Faction f : Factions.all(server)) {
				double d = f.seat().distSqr(m.back());
				if (!f.fallen() && f.type() != FactionType.BARBARIAN && d < best) {
					best = d;
					town = f;
				}
			}
			if (town == null) {
				return;
			}
		}
		BlockPos seat = town.seat();
		if (level.getNearestPlayer(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, TOWN_NEAR, false) == null
			|| !Loaded.made(level, seat)) {
			if (m.town() != town.id()) {
				put(level, new Mourning(m.player(), m.back(), town.id(), Optional.empty(), "", Optional.empty(), WAITING, -1L, false, m.taken()));
			}
			return;
		}
		Villager chosen = null;
		double best = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(seat).inflate(FOLK_NEAR, 16.0, FOLK_NEAR),
			v -> v.isAlive() && McaCompat.isMca(v) && McaCompat.adult(v) && !ZFighterFolk.is(v))) {
			// (fixed by who they are: the same one would be chosen again)
			double d = Math.floorMod(v.getUUID().hashCode() ^ m.player().hashCode(), 1000);
			if (d < best) {
				best = d;
				chosen = v;
			}
		}
		if (chosen == null) {
			return;
		}
		BlockPos stone = m.taken() ? null : Bearers.slot(level, town);
		if (stone != null) {
			stone = grave(level, town, stone, name(server, m.player()));
		}
		put(level, new Mourning(m.player(), m.back(), town.id(), Optional.of(chosen.getUUID()), chosen.getName().getString(),
			Optional.ofNullable(stone), MOURNING, -1L, false, m.taken()));
		JaymosKingdoms.LOGGER.debug("{} mourns {} in {} (grave at {})", chosen.getName().getString(), m.player(), town.name(), stone);
	}

	// ---------------------------------------------------------------- the grave

	private static void regrave(ServerLevel level, Mourning m) {
		Faction town = Factions.get(level.getServer(), m.town());
		if (town == null || level.getNearestPlayer(town.seat().getX() + 0.5, town.seat().getY(), town.seat().getZ() + 0.5, TOWN_NEAR, false) == null) {
			return;
		}
		BlockPos stone = Bearers.slot(level, town);
		if (stone != null && (stone = grave(level, town, stone, name(level.getServer(), m.player()))) != null) {
			put(level, new Mourning(m.player(), m.back(), m.town(), m.mourner(), m.mournerName(), Optional.of(stone), m.stage(), m.tended(), false, m.taken()));
		}
	}

	/**
	 * The grave at {@code stone}: the stone (the town's own: cobble in a village, stone brick in a realm, sandstone in the
	 * desert, andesite in the Blossom land), the plaque on its face with the name, earth turned under it, and a mound before
	 * it where there's room. The stone's place; null if there's no room after all.
	 */
	private static @Nullable BlockPos grave(ServerLevel level, Faction town, BlockPos stone, String name) {
		BlockPos plaque = stone.south(), foot = plaque.south();
		if (!level.getBlockState(stone).canBeReplaced() || !level.getBlockState(plaque).canBeReplaced()) {
			return null;
		}
		level.setBlock(stone, stoneOf(level, town).defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockState(plaque.below()).is(BlockTags.DIRT)) {
			level.setBlock(plaque.below(), Blocks.COARSE_DIRT.defaultBlockState(), Block.UPDATE_ALL);
		}
		BlockState sign = Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH);
		level.setBlock(plaque, sign, Block.UPDATE_ALL);
		if (level.getBlockEntity(plaque) instanceof SignBlockEntity board) {
			List<Component> lines = List.of(Component.empty(), Component.literal(name), Component.translatable(L + "plaque"), Component.empty());
			board.setText(new SignText(lines, lines, DyeColor.BLACK, false), SignTextSlot.FRONT);
			board.setWaxed(true);
			board.setChanged();
			level.sendBlockUpdated(plaque, sign, sign, Block.UPDATE_ALL);
		}
		BlockState under = level.getBlockState(foot.below());
		if (level.getBlockState(foot).canBeReplaced() && level.getBlockState(foot.above()).isAir() && (under.is(BlockTags.DIRT) || under.is(BlockTags.SAND))) {
			level.setBlock(foot, Graves.GRAVE.defaultBlockState(), Block.UPDATE_ALL);
		}
		level.playSound(null, stone, SoundEvents.STONE_PLACE, SoundSource.NEUTRAL, 0.8F, 0.9F);
		return stone.immutable();
	}

	/** The stone a town would raise: as its graveyard's headstones, as a whole block. */
	private static Block stoneOf(ServerLevel level, Faction town) {
		Climate climate = Climate.at(level, town.seat());
		if (climate == Climate.CHERRY) {
			return Blocks.POLISHED_ANDESITE;
		}
		if (climate == Climate.DESERT || climate == Climate.BADLANDS) {
			return Blocks.CHISELED_SANDSTONE;
		}
		return town.type() == FactionType.VILLAGE ? Blocks.MOSSY_COBBLESTONE : Blocks.CHISELED_STONE_BRICKS;
	}

	/**
	 * (A block about to be broken by {@code player}) if it's part of someone's grave of ours, the grave comes up whole and
	 * the stone is handed back with the name on it. Whether it was one (the break itself is then ours, not the game's).
	 */
	private static boolean broken(ServerLevel level, net.minecraft.world.entity.player.Player player, BlockPos pos) {
		if (level != Factions.level(level.getServer())) {
			return false;
		}
		for (Mourning m : level.getAttachedOrElse(MOURNED, List.of())) {
			if (m.stone().isEmpty() || m.broken()) {
				continue;
			}
			BlockPos stone = m.stone().get(), plaque = stone.south(), foot = plaque.south();
			if (!pos.equals(stone) && !pos.equals(plaque) && !(pos.equals(foot) && level.getBlockState(foot).is(Graves.GRAVE))) {
				continue;
			}
			BlockState was = level.getBlockState(stone);
			if (level.getBlockState(plaque).getBlock() instanceof WallSignBlock) {
				level.setBlock(plaque, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			if (level.getBlockState(foot).is(Graves.GRAVE)) {
				level.setBlock(foot, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			if (!was.isAir()) {
				level.destroyBlock(stone, false, player);
				ItemStack named = new ItemStack(was.getBlock().asItem());
				String name = name(level.getServer(), m.player());
				named.set(DataComponents.CUSTOM_NAME, Component.translatable(L + "stone", name));
				named.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable(L + "stone.lore", m.mournerName()))));
				Block.popResource(level, stone, named);
			}
			put(level, new Mourning(m.player(), m.back(), m.town(), m.mourner(), m.mournerName(), m.stone(), m.stage(), m.tended(), true, m.taken()));
			return true;
		}
		return false;
	}

	// ---------------------------------------------------------------- tending it

	/** Once a day, by day, while someone is near the grave: they walk out to it, stand over it, weep, and leave a flower. */
	private static void tend(ServerLevel level, Mourning m, Villager v, long now) {
		long day = now / 24000L, time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		BlockPos stone = m.stone().get();
		if (m.tended() >= day || time < 1000L || time > 11000L || v.isSleeping() || v.getTarget() != null || McaCompat.busy(v)
			|| v.distanceToSqr(Vec3.atCenterOf(stone)) > TEND_REACH * TEND_REACH
			|| level.getNearestPlayer(stone.getX() + 0.5, stone.getY(), stone.getZ() + 0.5, TEND_NEAR, false) == null
			|| !Loaded.made(level, stone)) {
			return;
		}
		BlockPos spot = null;
		BlockPos foot = stone.south(2);
		for (BlockPos at : new BlockPos[] {foot.south(), stone.south().east(), stone.south().west(), foot.east(), foot.west()}) {
			if (clear(level, at)) {
				spot = at;
				break;
			}
		}
		if (spot == null) {
			return;
		}
		put(level, new Mourning(m.player(), m.back(), m.town(), m.mourner(), m.mournerName(), m.stone(), m.stage(), day, m.broken(), m.taken()));
		TENDING.put(v.getUUID(), new Tend(spot, stone, now + TEND_WALK + TEND_TICKS));
		HELD.put(v.getUUID(), now + TEND_WALK + TEND_TICKS);
		v.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.5);
	}

	private static boolean clear(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
	}

	/** Those held: at the grave (walking there, then standing over it), in the shock, or staring after them. */
	private static void held(ServerLevel level, long now) {
		for (var it = HELD.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Entity found = level.getEntity(e.getKey());
			if (!(found instanceof Villager v) || !v.isAlive() || now >= e.getValue()) {
				it.remove();
				TENDING.remove(e.getKey());
				FACING.remove(e.getKey());
				if (found instanceof Villager v) {
					v.setShiftKeyDown(false);
				}
				continue;
			}
			UUID facing = FACING.get(v.getUUID());
			if (facing != null && level.getServer().getPlayerList().getPlayer(facing) instanceof ServerPlayer p && p.level() == level) {
				v.getNavigation().stop();
				v.getLookControl().setLookAt(p, 30.0F, 30.0F);
				continue;
			}
			Tend tend = TENDING.get(v.getUUID());
			if (tend == null) {
				continue;
			}
			if (!tend.there) {
				if (v.distanceToSqr(Vec3.atBottomCenterOf(tend.spot)) < 1.6 * 1.6) {
					arrive(level, v, tend, now);
				} else if (now % 40 == 0) {
					v.getNavigation().moveTo(tend.spot.getX() + 0.5, tend.spot.getY(), tend.spot.getZ() + 0.5, 0.5);
				}
				continue;
			}
			v.getNavigation().stop();
			v.getLookControl().setLookAt(tend.stone.getX() + 0.5, tend.stone.getY() + 0.5, tend.stone.getZ() + 0.5);
		}
	}

	/** At the grave: head bowed over it, tears (before they've seen them again), a flower laid. */
	private static void arrive(ServerLevel level, Villager v, Tend tend, long now) {
		tend.there = true;
		HELD.put(v.getUUID(), now + TEND_TICKS);
		v.getNavigation().stop();
		v.setShiftKeyDown(true);
		Mourning m = null;
		for (Mourning each : level.getAttachedOrElse(MOURNED, List.of())) {
			if (each.mourner().isPresent() && each.mourner().get().equals(v.getUUID())) {
				m = each;
				break;
			}
		}
		boolean back = m != null && m.stage() == FRIEND;
		RandomSource random = level.getRandom();
		Chats.emote(level, v, back ? Chats.Emote.HUM : Chats.Emote.CRY);
		if (m != null) {
			Chats.later(level, v, Component.translatable(L + (back ? "tend.back." : "tend.") + random.nextInt(LINES), name(level.getServer(), m.player())),
				Speech.WHITE, 40, null);
		}
		// a flower by the mound, if there's earth for one and not too many there already
		BlockPos foot = tend.stone.south(2);
		int flowers = 0;
		for (BlockPos p : BlockPos.betweenClosed(foot.offset(-1, 0, -1), foot.offset(1, 0, 1))) {
			if (level.getBlockState(p).is(BlockTags.SMALL_FLOWERS)) {
				flowers++;
			}
		}
		if (flowers >= FLOWERS_MOST) {
			return;
		}
		Block[] kinds = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY, Blocks.LILY_OF_THE_VALLEY};
		for (BlockPos at : new BlockPos[] {foot.east(), foot.west(), tend.stone.south().east(), tend.stone.south().west()}) {
			if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).is(BlockTags.DIRT)) {
				level.setBlock(at, kinds[random.nextInt(kinds.length)].defaultBlockState(), Block.UPDATE_ALL);
				level.playSound(null, at, SoundEvents.GRASS_PLACE, SoundSource.NEUTRAL, 0.6F, 1.0F);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- seeing them again

	/** {@code owner} is in sight of their mourner: the shock and the question, or (mistaken) a stare. Whether they were held. */
	private static boolean meet(ServerLevel level, Mourning m, Villager v, ServerPlayer owner, long now) {
		RandomSource random = level.getRandom();
		switch (m.stage()) {
			case MOURNING -> {
				shock(level, m, v, owner, now);
				return true;
			}
			case ASKED -> {
				if (NEXT.getOrDefault(v.getUUID(), 0L) > now || HELD.containsKey(v.getUUID())) {
					return false;
				}
				if (owner.distanceTo(v) > ASK_NEAR) {
					// they come closer first (the question is asked face to face)
					HELD.put(v.getUUID(), now + 40L);
					FACING.remove(v.getUUID());
					TENDING.remove(v.getUUID());
					v.getNavigation().moveTo(owner, 0.6);
					return true;
				}
				ask(level, m, v, owner, now);
				return true;
			}
			case MISTAKEN -> {
				if (NEXT.getOrDefault(v.getUUID(), 0L) <= now && !HELD.containsKey(v.getUUID()) && !v.isSleeping() && v.getTarget() == null) {
					// they stop and stare after them
					NEXT.put(v.getUUID(), now + STARE_AGAIN);
					HELD.put(v.getUUID(), now + STARE_TICKS);
					FACING.put(v.getUUID(), owner.getUUID());
					TENDING.remove(v.getUUID());
					if (random.nextInt(3) == 0) {
						Speech.say(level, v, Component.translatable(lines(m) + "stare." + random.nextInt(LINES)), Speech.WHITE, Chats.RANGE);
					}
					return true;
				}
				return false;
			}
			default -> {
				return false;
			}
		}
	}

	/** They drop what they hold, step back, a hand to their mouth; then the question. */
	private static void shock(ServerLevel level, Mourning m, Villager v, ServerPlayer owner, long now) {
		RandomSource random = level.getRandom();
		TENDING.remove(v.getUUID());
		HELD.put(v.getUUID(), now + SHOCK_TICKS + 10L);
		FACING.put(v.getUUID(), owner.getUUID());
		v.setShiftKeyDown(false);
		ItemStack held = v.getMainHandItem();
		if (!held.isEmpty()) {
			ItemEntity drop = new ItemEntity(level, v.getX(), v.getEyeY() - 0.4, v.getZ(), held.copy());
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
		// a step back, away from them
		Vec3 away = v.position().subtract(owner.position()).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		v.setDeltaMovement(away.x * 0.28, 0.05, away.z * 0.28);
		Chats.emote(level, v, Chats.Emote.GASP);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.7F, 1.3F);
		Speech.say(level, v, Component.translatable(lines(m) + "shock." + random.nextInt(LINES), name(level.getServer(), m.player())), Speech.WHITE, Chats.RANGE);
		put(level, m.stage(ASKED));
		NEXT.put(v.getUUID(), now + SHOCK_TICKS);
		JaymosKingdoms.LOGGER.debug("{} saw {} again", v.getName().getString(), owner.getGameProfile().name());
	}

	/** "Is it really you?": a hail, answered on the hail wheel or with a right click. */
	private static void ask(ServerLevel level, Mourning m, Villager v, ServerPlayer owner, long now) {
		NEXT.put(v.getUUID(), now + ASK_AGAIN);
		HELD.put(v.getUUID(), now + 200L);
		FACING.put(v.getUUID(), owner.getUUID());
		Introductions.learn(owner, v);
		String name = name(level.getServer(), m.player());
		ZFighterFolk.ask(owner, v, Component.translatable(lines(m) + "ask", name),
			List.of(Component.translatable(L + "answer.yes"), Component.translatable(L + "answer.no")), List.of(true, true), pick -> {
				HELD.remove(v.getUUID());
				FACING.remove(v.getUUID());
				Mourning now2 = of(level, m.player());
				if (now2 == null || now2.stage() != ASKED || pick < 0) {
					return;
				}
				if (pick == 0) {
					yes(level, now2, v, owner);
				} else {
					no(level, now2, v, owner);
				}
			});
	}

	/** It's them: they weep, then hold them, and are a friend from then on. */
	private static void yes(ServerLevel level, Mourning m, Villager v, ServerPlayer owner) {
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		put(level, m.stage(FRIEND));
		int hearts = McaCompat.heartsOf(v, owner);
		if (hearts < FRIEND_HEARTS) {
			McaCompat.hearts(v, owner, FRIEND_HEARTS - hearts);
		}
		// (held, so their brain waits, but free to step close: no stare)
		HELD.put(v.getUUID(), now + 200L);
		FACING.remove(v.getUUID());
		v.getLookControl().setLookAt(owner, 30.0F, 30.0F);
		Chats.say(level, v, Component.translatable(lines(m) + "yes." + random.nextInt(LINES), name(level.getServer(), m.player())), Speech.WHITE, Chats.Emote.CRY);
		// then close, and their arms round them
		Chats.later(level, v, Component.translatable(lines(m) + "hold." + random.nextInt(LINES)), Speech.WHITE, 90, Chats.Emote.EMBRACE);
		Vec3 to = owner.position().add(v.position().subtract(owner.position()).horizontal().normalize().scale(0.8));
		v.getNavigation().moveTo(to.x, to.y, to.z, 0.5);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.6F, 1.0F);
		if (m.taken()) {
			// (they gave yours away: theirs, then)
			owner.getInventory().placeItemBackInInventory(new ItemStack(net.minecraft.world.item.Items.LEATHER_CHESTPLATE), net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** Not them, they're told: sorry, and they stare after them. */
	private static void no(ServerLevel level, Mourning m, Villager v, ServerPlayer owner) {
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		put(level, m.stage(MISTAKEN));
		HELD.put(v.getUUID(), now + STARE_TICKS);
		FACING.put(v.getUUID(), owner.getUUID());
		NEXT.put(v.getUUID(), now + STARE_AGAIN);
		Chats.say(level, v, Component.translatable(lines(m) + "no." + random.nextInt(LINES)), Speech.WHITE, Chats.Emote.RUB_HEAD);
	}
}
