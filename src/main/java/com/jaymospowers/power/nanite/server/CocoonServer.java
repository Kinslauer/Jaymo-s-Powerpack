package com.jaymospowers.power.nanite.server;

import com.jaymospowers.core.TeamTime;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.block.NaniteCocoonBlockEntity;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymoskitchen.corpse.PlayerCorpses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/**
 * Nanite Cocoons (Andy's pick s5, from Nanotech Body): die with nanites in you and they close round everything you carried,
 * what your body would have been left holding, in a cocoon beside it. In lava it forms on the nearest solid ground (within
 * {@link #SEARCH} blocks); in the void or in mid-air, where you last stood.
 *
 * <p>You, or anyone on your side, open it with a right-click and everything goes into your inventory. Andy's change to the
 * mod's: "looters can cut it open, given time". Anyone else holds right-click on it for {@link #CUT_TICKS} ticks (half that
 * with a blade), and Kingdoms' looters cut at it as long; cut through, it spills everything. Left alone it knits shut again.
 *
 * <p>While it's out there part of you is in it: each cocoon holds {@link EnergyRules#COCOON} of your energy (see
 * {@link EnergyRules#max}), and up to {@link #MOST} can be out at once; a death past that leaves everything on your body.
 *
 * <p>The world keeps every cocoon (by owner, {@link NanoAttachments#COCOONS_WORLD}); each player online has their own list
 * ({@link NanoAttachments#COCOONS}) for their energy, the scan and the beam over their cocoons (client CocoonLook).
 */
public final class CocoonServer {
	private CocoonServer() {
	}

	public static final int MOST = 2;
	/** How long it takes to cut one open bare-handed (ticks), and how much faster a blade goes through it. */
	public static final int CUT_TICKS = 600;
	public static final int BLADE = 2;
	/** Cuts this far apart (ticks) are one long cut; past it, it starts knitting shut, a tick for every two left alone. */
	private static final int CUT_GAP = 12;
	/** How far from a death in lava solid ground is looked for (blocks). */
	public static final int SEARCH = 16;
	private static final DustParticleOptions CUBES = new DustParticleOptions(0xD38FFA, 0.7F);

	/** Where each player with nanites last stood on solid ground, out of lava (for a death in the void, in mid-air, or in lava). */
	private static final Map<UUID, GlobalPos> STOOD = new HashMap<>();
	/** Players to tell, once they're back, where their cocoon is. */
	private static final Map<UUID, GlobalPos> TELL = new HashMap<>();

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(CocoonServer::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STOOD.remove(handler.getPlayer().getUUID()));
	}

	// ------------------------------------------------------------------ the world's list

	private static Map<String, List<GlobalPos>> world(final MinecraftServer server) {
		final Map<String, List<GlobalPos>> all = server.overworld().getAttached(NanoAttachments.COCOONS_WORLD);
		return all != null ? all : Map.of();
	}

	/** Where this player's cocoons are (the world's list). */
	public static List<GlobalPos> of(final MinecraftServer server, final UUID owner) {
		return world(server).getOrDefault(owner.toString(), List.of());
	}

	private static void put(final MinecraftServer server, final UUID owner, final List<GlobalPos> cocoons) {
		final Map<String, List<GlobalPos>> all = new HashMap<>(world(server));
		if (cocoons.isEmpty()) {
			all.remove(owner.toString());
		} else {
			all.put(owner.toString(), List.copyOf(cocoons));
		}
		server.overworld().setAttached(NanoAttachments.COCOONS_WORLD, Map.copyOf(all));
	}

	/** The player's own copy (for their game, and their energy), when it's out of date. */
	private static void mirror(final ServerPlayer player) {
		final List<GlobalPos> cocoons = of(player.level().getServer(), player.getUUID());
		if (!Objects.equals(player.getAttachedOrElse(NanoAttachments.COCOONS, List.of()), cocoons)) {
			player.setAttached(NanoAttachments.COCOONS, List.copyOf(cocoons));
		}
	}

	// ------------------------------------------------------------------ dying

	private static boolean forms(final ServerPlayer player) {
		return NanoAttachments.get(player).feature(NanoFeatures.COCOON) && !player.isSpectator()
			&& of(player.level().getServer(), player.getUUID()).size() < MOST;
	}

	/**
	 * A dead player's body is about to appear with everything they carried (Kitchen's PlayerCorpses, which other parts of the
	 * pack hand their own pieces to first): with nanites in them it all goes into a cocoon, and the body is left bare. With
	 * nowhere at all for a cocoon it stays on the body.
	 */
	public static void body(final ServerPlayer player) {
		final PlayerCorpses.Holder holder = (PlayerCorpses.Holder) player;
		final List<ItemStack> things = new ArrayList<>();
		for (ItemStack stack : holder.jaymoskitchen$hotbar()) {
			if (!stack.isEmpty()) {
				things.add(stack);
			}
		}
		if (forms(player) && place(player, things)) {
			holder.jaymoskitchen$setHotbar(List.of(), 0);
		}
	}

	/** A player is dying where no body is left, and their inventory is about to drop: into a cocoon instead. True when it was. */
	public static boolean gather(final ServerPlayer player) {
		if (!forms(player)) {
			return false;
		}
		final Inventory inventory = player.getInventory();
		final List<ItemStack> things = new ArrayList<>();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (!inventory.getItem(slot).isEmpty()) {
				things.add(inventory.getItem(slot));
			}
		}
		final ItemStack box = InsideServer.box(player); // (the pocket's box, that was inside them)
		if (!box.isEmpty()) {
			things.add(box);
		}
		if (!place(player, things)) {
			return false;
		}
		InsideServer.boxTaken(player);
		inventory.clearContent();
		return true;
	}

	/** The cocoon forms round these things (copies of them). False with nothing to keep, or nowhere for it. */
	private static boolean place(final ServerPlayer player, final List<ItemStack> things) {
		if (things.isEmpty()) {
			return false;
		}
		final GlobalPos spot = spot(player);
		final ServerLevel level = spot == null ? null : player.level().getServer().getLevel(spot.dimension());
		if (level == null || !level.setBlock(spot.pos(), NanoBlocks.NANITE_COCOON.defaultBlockState(), 3)
			|| !(level.getBlockEntity(spot.pos()) instanceof NaniteCocoonBlockEntity cocoon)) {
			return false;
		}
		cocoon.fill(player.getUUID(), player.getGameProfile().name(), things, level.getGameTime());
		final List<GlobalPos> cocoons = new ArrayList<>(of(level.getServer(), player.getUUID()));
		cocoons.add(spot);
		put(level.getServer(), player.getUUID(), cocoons);
		mirror(player);
		level.sendParticles(CUBES, spot.pos().getX() + 0.5, spot.pos().getY() + 0.4, spot.pos().getZ() + 0.5, 40, 0.45, 0.35, 0.45, 0.05);
		level.playSound(null, spot.pos(), NanoSounds.GATHER, SoundSource.PLAYERS, 0.9F, 0.8F);
		TELL.put(player.getUUID(), spot);
		NaniteBody.event("[nanotech] {} died: a nanite cocoon with {} stacks at {} in {}", player.getName().getString(), things.size(),
			spot.pos().toShortString(), spot.dimension().identifier());
		return true;
	}

	/** Where a dying player's cocoon goes (null: nowhere at all). */
	private static @Nullable GlobalPos spot(final ServerPlayer player) {
		final ServerLevel level = player.level();
		final BlockPos death = player.blockPosition();
		final GlobalPos stood = STOOD.get(player.getUUID());
		// the void, or nothing under you (killed in mid-air): where you last stood
		if (death.getY() < level.getMinY() || !groundBelow(level, death)) {
			if (stood != null) {
				final ServerLevel there = level.getServer().getLevel(stood.dimension());
				final BlockPos free = there == null ? null : free(there, stood.pos(), 3);
				if (free != null) {
					return GlobalPos.of(stood.dimension(), free);
				}
			}
			if (death.getY() < level.getMinY()) {
				return null;
			}
		}
		// in lava (or fire): the nearest solid ground beside it
		if (hot(level, death) || hot(level, death.above())) {
			final BlockPos bank = bank(level, death);
			if (bank != null) {
				return GlobalPos.of(level.dimension(), bank);
			}
			if (stood != null && stood.dimension() == level.dimension()) {
				final BlockPos free = free(level, stood.pos(), 3);
				if (free != null) {
					return GlobalPos.of(level.dimension(), free);
				}
			}
		}
		final BlockPos free = free(level, death, 3);
		return free == null ? null : GlobalPos.of(level.dimension(), free);
	}

	private static boolean hot(final ServerLevel level, final BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.LAVA) || level.getBlockState(pos).is(BlockTags.FIRE);
	}

	/** Is there something solid within a few blocks under this spot? */
	private static boolean groundBelow(final ServerLevel level, final BlockPos pos) {
		for (int down = 1; down <= 5; down++) {
			final BlockPos below = pos.below(down);
			if (below.getY() < level.getMinY()) {
				return false;
			}
			if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) || !level.getFluidState(below).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** A spot a cocoon could go: a block it can take the place of (air, grass, water), not lava, on something solid if it must be. */
	private static boolean fits(final ServerLevel level, final BlockPos pos, final boolean needsGround) {
		if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) {
			return false;
		}
		final BlockState state = level.getBlockState(pos);
		if (!state.canBeReplaced() || hot(level, pos)) {
			return false;
		}
		return !needsGround || level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
	}

	/** The nearest spot on solid ground beside a lava pool (nearest first). */
	private static @Nullable BlockPos bank(final ServerLevel level, final BlockPos from) {
		return nearest(level, from, from.offset(-SEARCH, -4, -SEARCH), from.offset(SEARCH, 8, SEARCH), true);
	}

	/** The nearest free spot around this one (it if it's free), on the ground if there is one, within this many blocks. */
	private static @Nullable BlockPos free(final ServerLevel level, final BlockPos from, final int reach) {
		if (fits(level, from, true)) {
			return from;
		}
		final BlockPos grounded = nearest(level, from, from.offset(-reach, -reach - 2, -reach), from.offset(reach, reach, reach), true);
		return grounded != null ? grounded : nearest(level, from, from.offset(-reach, -reach, -reach), from.offset(reach, reach, reach), false);
	}

	private static @Nullable BlockPos nearest(final ServerLevel level, final BlockPos from, final BlockPos least, final BlockPos most, final boolean needsGround) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(least, most)) {
			final double distance = pos.distSqr(from);
			if (distance < bestDistance && fits(level, pos, needsGround)) {
				best = pos.immutable();
				bestDistance = distance;
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ opening, and cutting open

	/** Someone right-clicked a cocoon: its owner and their side open it; anyone else cuts at it a moment more. */
	public static void use(final ServerLevel level, final BlockPos pos, final ServerPlayer player) {
		if (!(level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon) || player.isSpectator()) {
			return;
		}
		if (friend(level, cocoon, player)) {
			open(level, pos, cocoon, player);
		} else {
			cut(level, pos, cocoon, player);
		}
	}

	/** Its owner, or someone on their side: their scoreboard team, or their party while they're online. */
	private static boolean friend(final ServerLevel level, final NaniteCocoonBlockEntity cocoon, final ServerPlayer player) {
		final UUID owner = cocoon.owner();
		if (owner == null || owner.equals(player.getUUID())) {
			return true;
		}
		final PlayerTeam team = player.getTeam();
		if (team != null && team == level.getScoreboard().getPlayersTeam(cocoon.ownerName())) {
			return true;
		}
		final ServerPlayer online = level.getServer().getPlayerList().getPlayer(owner);
		return online != null && TeamTime.allied(player, online);
	}

	private static void open(final ServerLevel level, final BlockPos pos, final NaniteCocoonBlockEntity cocoon, final ServerPlayer opener) {
		final boolean own = cocoon.owner() == null || cocoon.owner().equals(opener.getUUID());
		final List<ItemStack> things = cocoon.takeAll();
		final int stacks = things.size();
		for (ItemStack stack : things) {
			opener.getInventory().add(stack);
			if (!stack.isEmpty()) {
				final ItemEntity rest = opener.createItemStackToDrop(stack, false, false); // (at your feet)
				if (rest != null) {
					level.addFreshEntity(rest);
				}
			}
		}
		gone(level, pos, cocoon.owner());
		level.playSound(null, pos, NanoSounds.ABSORB, SoundSource.PLAYERS, 0.9F, 1.1F);
		if (own) {
			mirror(opener);
			NanoAttachments.setEnergy(opener, NanoAttachments.energy(opener) + EnergyRules.COCOON);
			opener.sendOverlayMessage(Txt.t("cocoon.opened", "Your things are back, and so is the energy it held"));
		} else {
			opener.sendOverlayMessage(Txt.t("cocoon.opened_for", "%s's things: %s stacks, yours to carry back", whose(level, cocoon), stacks));
		}
	}

	/**
	 * (2026-12-23) Andy: "no mention of player names": whose {@code cocoon} it is, by their character's name while they're
	 * on (the account name it keeps is only for finding their team), else as it was kept.
	 */
	private static String whose(final ServerLevel level, final NaniteCocoonBlockEntity cocoon) {
		final java.util.UUID owner = cocoon.owner();
		final ServerPlayer them = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		return them != null ? com.jaymospowers.core.Names.real(them).getString() : cocoon.ownerName();
	}

	/** One moment of cutting at someone else's cocoon (the use button held brings one every few ticks). */
	private static void cut(final ServerLevel level, final BlockPos pos, final NaniteCocoonBlockEntity cocoon, final ServerPlayer cutter) {
		final ItemStack held = cutter.getMainHandItem();
		final boolean blade = held.is(ItemTags.SWORDS) || held.is(ItemTags.AXES);
		if (cutting(level, pos, cocoon, blade ? BLADE : 1)) {
			for (ItemStack stack : loot(level, pos)) {
				Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
			}
			cutter.sendOverlayMessage(Txt.t("cocoon.cut", "%s's cocoon comes apart", whose(level, cocoon)));
			return;
		}
		cutter.sendOverlayMessage(Txt.t("cocoon.cutting", "Cutting into %s's cocoon: %s%%", whose(level, cocoon), cocoon.cut() * 100 / CUT_TICKS));
	}

	/** The time since the last cut goes toward opening it, {@code speed} times over. True once it's cut through. */
	private static boolean cutting(final ServerLevel level, final BlockPos pos, final NaniteCocoonBlockEntity cocoon, final int speed) {
		final long now = level.getGameTime();
		final long gap = now - cocoon.lastCut();
		if (gap <= 0L) {
			return false;
		}
		// a long cut goes on; left alone, it has knitted some of the way shut since
		final int cut = gap <= CUT_GAP ? cocoon.cut() + (int) gap * speed : Math.max(0, cocoon.cut() - (int) Math.min(CUT_TICKS, gap / 2L)) + speed;
		if (cocoon.cut() == 0) {
			tell(level, cocoon.owner(), Txt.t("cocoon.being_cut", "Someone is cutting into your cocoon"));
		}
		cocoon.cut(cut, now);
		sparks(level, pos, cut);
		return cut >= CUT_TICKS;
	}

	/** Cubes flying off it where it's cut, and how far through it is (the game's own cracks). */
	private static void sparks(final ServerLevel level, final BlockPos pos, final int cut) {
		level.destroyBlockProgress(-pos.hashCode(), pos, Math.clamp(cut * 10L / CUT_TICKS, 0, 9));
		level.sendParticles(CUBES, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 3, 0.25, 0.2, 0.25, 0.05);
		level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 0.6F, 1.3F + level.getRandom().nextFloat() * 0.3F);
	}

	private static void tell(final ServerLevel level, final @Nullable UUID owner, final Component what) {
		final ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		if (player != null) {
			player.sendOverlayMessage(what);
		}
	}

	/** The block goes, with a burst of its cubes, and it's off its owner's list. */
	private static void gone(final ServerLevel level, final BlockPos pos, final @Nullable UUID owner) {
		level.destroyBlockProgress(-pos.hashCode(), pos, -1);
		level.removeBlock(pos, false);
		forget(level, pos, owner);
		level.sendParticles(CUBES, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 40, 0.4, 0.4, 0.4, 0.15);
	}

	/** A cocoon's gone (opened, or removed some other way): off its owner's list. */
	public static void forget(final ServerLevel level, final BlockPos pos, final @Nullable UUID owner) {
		if (owner == null) {
			return;
		}
		final List<GlobalPos> cocoons = new ArrayList<>(of(level.getServer(), owner));
		if (cocoons.remove(GlobalPos.of(level.dimension(), pos))) {
			put(level.getServer(), owner, cocoons);
			final ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
			if (player != null) {
				mirror(player);
			}
		}
	}

	// ------------------------------------------------------------------ for Kingdoms' looters (by name: its PowersCompat)

	/** Every cocoon in this world whose spot is loaded right now. */
	public static List<BlockPos> loaded(final ServerLevel level) {
		final List<BlockPos> out = new ArrayList<>();
		for (List<GlobalPos> cocoons : world(level.getServer()).values()) {
			for (GlobalPos cocoon : cocoons) {
				if (cocoon.dimension() == level.dimension() && level.isLoaded(cocoon.pos())) {
					out.add(cocoon.pos());
				}
			}
		}
		return out;
	}

	/** Whose cocoon this is, or null (no cocoon there). */
	public static @Nullable UUID owner(final ServerLevel level, final BlockPos pos) {
		return level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon ? cocoon.owner() : null;
	}

	public static String ownerName(final ServerLevel level, final BlockPos pos) {
		return level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon ? cocoon.ownerName() : "";
	}

	/** How long it has been lying there (ticks). */
	public static long age(final ServerLevel level, final BlockPos pos) {
		return level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon ? level.getGameTime() - cocoon.since() : 0L;
	}

	/** Looters came by it with nobody there: true the one time they get to try it. */
	public static boolean passed(final ServerLevel level, final BlockPos pos) {
		return level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon && cocoon.pass();
	}

	/** Someone who isn't a player cuts at it: true once they're through (then {@link #loot} it). */
	public static boolean chip(final ServerLevel level, final BlockPos pos) {
		return level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon && cutting(level, pos, cocoon, 1);
	}

	/** Cut open: everything in it, for whoever cut it. The cocoon's gone and its owner is told. */
	public static List<ItemStack> loot(final ServerLevel level, final BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon)) {
			return List.of();
		}
		final List<ItemStack> things = cocoon.takeAll();
		gone(level, pos, cocoon.owner());
		level.playSound(null, pos, NanoSounds.SCATTER, SoundSource.PLAYERS, 1.0F, 0.9F);
		tell(level, cocoon.owner(), Txt.t("cocoon.robbed", "Someone has cut your cocoon open"));
		return things;
	}

	// ------------------------------------------------------------------ every tick

	private static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tick(player);
		}
	}

	public static void tick(final ServerPlayer player) {
		if (player.isAlive() && player.onGround() && !player.isInLava() && !player.isSpectator() && NanoAttachments.get(player).absorbed()) {
			STOOD.put(player.getUUID(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
		}
		if ((player.level().getGameTime() + player.getId()) % 20 == 0) {
			mirror(player);
		}
		final GlobalPos told = TELL.get(player.getUUID());
		if (told != null && player.isAlive() && player.tickCount > 40) {
			TELL.remove(player.getUUID());
			player.sendOverlayMessage(where(player, told));
		}
	}

	/** Which way it lies and how far, as you'd say it (and that a scan shows it). */
	private static Component where(final ServerPlayer player, final GlobalPos cocoon) {
		if (cocoon.dimension() != player.level().dimension()) {
			return Txt.t("cocoon.where_other", "Your nanites closed round your things where you died, in another world. A scan there shows them");
		}
		final Vec3 to = Vec3.atCenterOf(cocoon.pos()).subtract(player.position());
		final int blocks = (int) Math.round(to.horizontalDistance());
		return switch (Direction.getApproximateNearest(to.x, 0.0, to.z)) {
			case NORTH -> Txt.t("cocoon.where_north", "Your nanites closed round your things %s blocks north. A scan shows them", blocks);
			case SOUTH -> Txt.t("cocoon.where_south", "Your nanites closed round your things %s blocks south. A scan shows them", blocks);
			case EAST -> Txt.t("cocoon.where_east", "Your nanites closed round your things %s blocks east. A scan shows them", blocks);
			default -> Txt.t("cocoon.where_west", "Your nanites closed round your things %s blocks west. A scan shows them", blocks);
		};
	}
}
