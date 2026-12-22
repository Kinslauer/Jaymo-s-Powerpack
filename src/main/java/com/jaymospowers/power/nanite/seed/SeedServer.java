package com.jaymospowers.power.nanite.seed;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.nanite.Txt;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.SlipRules;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The world's side of Seed Nanites (see SeedRules): putting them in, lifting what they're in and what happens to it
 * after, your own seeded walls opening for you, telling players' games where seeded things are, and tidying up after
 * seeded blocks that something else took away.
 */
public final class SeedServer {
	private SeedServer() {
	}

	/** How far around a player their game is told about seeded spots (blocks). */
	private static final int TELL_ACROSS = 72;
	private static final int TELL_UP = 48;
	/** Pushing into your own seeded wall this long (ticks) opens it; crouched still on your own seeded floor, this long. */
	private static final int OPEN_AFTER = 4;
	private static final int SINK_AFTER = 8;
	/** A spot that opened stays open at least this long (ticks). */
	private static final int OPEN_AT_LEAST = 10;

	/** Who's carrying what (player to the mass's id in their world). */
	private static final Map<UUID, Integer> CARRYING = new HashMap<>();
	/** What each player's game was last told: which world, how up to date, and around where. */
	private record Told(ResourceKey<Level> dimension, int version, BlockPos around) {
	}

	private static final Map<UUID, Told> TOLD = new HashMap<>();
	/** Each player pushing into their own wall (or crouching on their own floor): for how long. */
	private static final Map<UUID, int[]> PUSHING = new HashMap<>();
	/** When each open spot opened (game time). */
	private static final Map<Long, Long> OPENED_AT = new HashMap<>();
	private static int sweep;

	public static void init() {
		SeedPayloads.register();
		SeedMoves.init();
		NaniteMass.init();
		ServerPlayNetworking.registerGlobalReceiver(SeedPayloads.Act.TYPE, (payload, context) -> act(context.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(SeedServer::tick);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel serverLevel) {
				broken(serverLevel, player, pos);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			TOLD.remove(handler.getPlayer().getUUID());
			PUSHING.remove(handler.getPlayer().getUUID());
			CARRYING.remove(handler.getPlayer().getUUID());
		});
	}

	// ---------------------------------------------------------------- putting them in

	/** A Seed Nanite used on a block. */
	public static InteractionResult seedBlock(final ServerPlayer player, final BlockPos pos, final Direction face, final ItemStack stack) {
		final ServerLevel level = player.level();
		final BlockState state = level.getBlockState(pos);
		if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, face, stack)) {
			return InteractionResult.FAIL;
		}
		if (!SeedRules.seedableBlock(level, pos, state)) {
			player.sendOverlayMessage(Txt.t("seed_server.nanites_cant_get_into_that", "Nanites can't get into that"));
			return InteractionResult.FAIL;
		}
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed already = seeds.get(pos.asLong());
		if (already != null) {
			player.sendOverlayMessage((already.owner().equals(player.getUUID()) ? Txt.t("seed.already_yours", "Your nanites are already in that")
				: Txt.t("seed.already_someones", "Someone else's nanites are already in that")));
			return InteractionResult.FAIL;
		}
		seeds.put(level, pos.asLong(), new SeedData.Seed(player.getUUID(), false, Optional.empty()));
		stack.consume(1, player);
		level.playSound(null, pos, NanoSounds.ABSORB, SoundSource.PLAYERS, 0.45F, 1.6F + player.getRandom().nextFloat() * 0.2F);
		effect(level, pos, SeedPayloads.Effect.SEEDED, Block.getId(state));
		if (!NanoAttachments.get(player).absorbed()) {
			player.sendOverlayMessage(Txt.t("seed_server.in_it_nanites_like_these", "In it. (Nanites like these only answer to someone with nanites of their own)"));
		}
		NaniteBody.event("[nanotech] {} put seed nanites into {} at {}", player.getName().getString(), state.getBlock().getName().getString(), pos.toShortString());
		return InteractionResult.SUCCESS;
	}

	/** A Seed Nanite used on water: they spread through the whole pond (the nearest {@link SeedRules#MOST_WATER} blocks of it). */
	public static InteractionResult seedWater(final ServerPlayer player, final BlockPos pos, final ItemStack stack) {
		final ServerLevel level = player.level();
		if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, Direction.UP, stack)) {
			return InteractionResult.FAIL;
		}
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed already = seeds.get(pos.asLong());
		if (already != null) {
			player.sendOverlayMessage((already.owner().equals(player.getUUID()) ? Txt.t("seed.water_already_yours", "Your nanites are already in this water")
				: Txt.t("seed.water_already_someones", "Someone else's nanites are already in this water")));
			return InteractionResult.FAIL;
		}
		final List<BlockPos> body = new ArrayList<>();
		final Set<Long> seen = new HashSet<>();
		final ArrayDeque<BlockPos> next = new ArrayDeque<>();
		next.add(pos);
		seen.add(pos.asLong());
		while (!next.isEmpty() && body.size() < SeedRules.MOST_WATER) {
			final BlockPos at = next.poll();
			body.add(at);
			for (Direction dir : Direction.values()) {
				final BlockPos to = at.relative(dir);
				if (seen.add(to.asLong()) && Loaded.made(level, to) && SeedRules.seedableWater(level.getBlockState(to)) && seeds.get(to.asLong()) == null) {
					next.add(to);
				}
			}
		}
		for (BlockPos at : body) {
			seeds.put(level, at.asLong(), new SeedData.Seed(player.getUUID(), true, Optional.empty()));
		}
		stack.consume(1, player);
		level.playSound(null, pos, NanoSounds.ABSORB, SoundSource.PLAYERS, 0.5F, 1.4F);
		level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.8F, 1.2F);
		effect(level, pos, SeedPayloads.Effect.SEEDED, Block.getId(level.getBlockState(pos)));
		player.sendOverlayMessage((NanoAttachments.get(player).absorbed() ? Txt.t("seed.water_spread", "Nanites spread through %s blocks of water", body.size())
			: Txt.t("seed.water_spread_not_yours", "Nanites spread through %s blocks of water (they only answer to someone with nanites of their own)", body.size())));
		NaniteBody.event("[nanotech] {} put seed nanites into {} blocks of water at {}", player.getName().getString(), body.size(), pos.toShortString());
		return InteractionResult.SUCCESS;
	}

	/** A seeded block broken by hand: its nanites drop out with it (not in creative). */
	private static void broken(final ServerLevel level, final net.minecraft.world.entity.player.Player player, final BlockPos pos) {
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed seed = seeds.remove(level, pos.asLong());
		if (seed != null && !player.isCreative()) {
			Block.popResource(level, pos, new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
		}
	}

	// ---------------------------------------------------------------- moving them

	private static @Nullable NaniteMass carried(final ServerPlayer player) {
		final Integer id = CARRYING.get(player.getUUID());
		if (id == null) {
			return null;
		}
		if (player.level().getEntity(id) instanceof NaniteMass mass && mass.isOwnedBy(player.getUUID()) && mass.mode() == NaniteMass.CARRIED) {
			return mass;
		}
		CARRYING.remove(player.getUUID());
		return null;
	}

	private static void act(final ServerPlayer player, final SeedPayloads.Act act) {
		if (!SeedRules.canControl(player) || com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return;
		}
		final NaniteMass mass = carried(player);
		switch (act.action()) {
			case SeedPayloads.Act.LIFT -> {
				if (mass == null) {
					lift(player, act.pos(), act.amount());
				}
			}
			case SeedPayloads.Act.PLACE -> {
				if (mass != null) {
					place(player, mass);
				}
			}
			case SeedPayloads.Act.THROW -> {
				if (mass != null && NanoServer.spendShot(player, EnergyRules.SEED_THROW)) {
					mass.launch(player);
					CARRYING.remove(player.getUUID());
					player.level().playSound(null, mass.blockPosition(), NanoSounds.SCATTER, SoundSource.PLAYERS, 0.8F, 0.75F);
				}
			}
			case SeedPayloads.Act.BACK -> {
				if (mass != null) {
					mass.sendBack();
					CARRYING.remove(player.getUUID());
					player.level().playSound(null, mass.blockPosition(), NanoSounds.STRAND, SoundSource.PLAYERS, 0.6F, 1.1F);
				}
			}
			case SeedPayloads.Act.NEARER -> {
				if (mass != null) {
					mass.reach(-0.75F);
				}
			}
			case SeedPayloads.Act.FARTHER -> {
				if (mass != null) {
					mass.reach(0.75F);
				}
			}
			default -> {
			}
		}
	}

	/**
	 * Lifts the player's seeded mass here: the blocks joined to this one (up to {@link SeedRules#MOST_LIFTED}, nearest
	 * first), or this much of their seeded water. They come out of the world and float in front of the player.
	 */
	private static void lift(final ServerPlayer player, final BlockPos pos, final int amount) {
		final ServerLevel level = player.level();
		if (player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > SeedRules.REACH + 2.0 || !Loaded.made(level, pos) || !level.mayInteract(player, pos)) {
			return;
		}
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed seed = seeds.get(pos.asLong());
		if (seed == null || !seed.owner().equals(player.getUUID()) || seed.open().isPresent()) {
			return;
		}
		final boolean water = seed.water();
		final int most = water ? Mth.clamp(amount, 1, SeedRules.MOST_LIFTED) : SeedRules.MOST_LIFTED;
		final List<BlockPos> mass = new ArrayList<>();
		final Set<Long> seen = new HashSet<>();
		final ArrayDeque<BlockPos> next = new ArrayDeque<>();
		next.add(pos);
		seen.add(pos.asLong());
		while (!next.isEmpty() && mass.size() < most) {
			final BlockPos at = next.poll();
			final BlockState state = level.getBlockState(at);
			if (water ? !SeedRules.seedableWater(state) : state.isAir()) {
				continue;
			}
			mass.add(at);
			for (Direction dir : Direction.values()) {
				final BlockPos to = at.relative(dir);
				final SeedData.Seed there = seen.add(to.asLong()) ? seeds.get(to.asLong()) : null;
				if (there != null && there.owner().equals(player.getUUID()) && there.water() == water && there.open().isEmpty() && Loaded.made(level, to)) {
					next.add(to);
				}
			}
		}
		if (mass.isEmpty()) {
			return;
		}
		if (!NanoServer.spend(player, EnergyRules.SEED_LIFT + mass.size() * EnergyRules.SEED_PER_BLOCK)) {
			return;
		}
		final List<BlockState> states = new ArrayList<>(mass.size());
		for (BlockPos at : mass) {
			states.add(level.getBlockState(at));
		}
		if (!water) {
			// someone else's blocks in a settlement, lifted out: the same crime as breaking them (Andy's nanite pick H1)
			// (one crime for the lift: the first block it would be a crime to break)
			for (int i = 0; i < mass.size(); i++) {
				if (Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("Theft", "lifted",
					new Class<?>[] {ServerPlayer.class, ServerLevel.class, BlockPos.class, BlockState.class}, false, player, level, mass.get(i), states.get(i)))) {
					break;
				}
			}
		}
		final List<BlockState> left = new ArrayList<>(mass.size());
		for (int i = 0; i < mass.size(); i++) {
			seeds.remove(level, mass.get(i).asLong());
			left.add(water ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : SeedRules.leftBehind(states.get(i)));
		}
		setAll(level, mass, left);
		final NaniteMass lifted = NaniteMass.lift(level, player, mass, states, water);
		CARRYING.put(player.getUUID(), lifted.getId());
		level.playSound(null, pos, water ? net.minecraft.sounds.SoundEvents.BUCKET_FILL : states.getFirst().getSoundType().getBreakSound(),
			SoundSource.BLOCKS, 0.8F, 1.1F);
		level.playSound(null, pos, NanoSounds.GATHER, SoundSource.PLAYERS, 0.5F, 1.3F);
		NaniteBody.event("[nanotech] {} lifted {} {} at {}", player.getName().getString(), mass.size(), water ? "blocks of water" : "blocks",
			pos.toShortString());
	}

	/**
	 * Changes these blocks all at once: each one goes in (or out) quietly, nothing around it reacting yet and nothing
	 * dropping, and only then is everything around them told, the usual way. One at a time, taking the dirt out from under
	 * a lifted flower knocked the flower off as an item, though it was lifted too (and it came back when the mass was set
	 * down: a copy), and setting a mass down could knock off one of its own blocks before the one holding it up was in.
	 * (Null spots are skipped.)
	 */
	public static void setAll(final ServerLevel level, final List<BlockPos> spots, final List<BlockState> states) {
		final BlockState[] before = new BlockState[spots.size()];
		for (int i = 0; i < spots.size(); i++) {
			final BlockPos at = spots.get(i);
			if (at != null) {
				before[i] = level.getBlockState(at);
				level.setBlock(at, states.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
		for (int i = 0; i < spots.size(); i++) {
			final BlockPos at = spots.get(i);
			if (at == null) {
				continue;
			}
			// (what the game does after any change: the blocks around are updated, then their shapes)
			final BlockState now = level.getBlockState(at);
			level.updateNeighborsAt(at, before[i].getBlock());
			before[i].updateIndirectNeighbourShapes(level, at, Block.UPDATE_CLIENTS);
			now.updateNeighbourShapes(level, at, Block.UPDATE_CLIENTS);
			now.updateIndirectNeighbourShapes(level, at, Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * After setting down blocks of a mass: any that couldn't stay where they went (a flower with nothing under it) has
	 * broken off the usual way; its Seed Nanites drop out with it.
	 */
	public static void dropFallen(final ServerLevel level, final List<BlockPos> spots, final List<BlockState> placed) {
		final SeedData seeds = SeedData.of(level);
		for (int i = 0; i < spots.size(); i++) {
			final BlockPos at = spots.get(i);
			if (at != null && !level.getBlockState(at).is(placed.get(i).getBlock()) && seeds.get(at.asLong()) != null) {
				seeds.remove(level, at.asLong());
				Block.popResource(level, at, new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
			}
		}
	}

	/** Sets down (or pours) what the player's carrying against the block they're looking at. */
	private static void place(final ServerPlayer player, final NaniteMass mass) {
		final ServerLevel level = player.level();
		final Vec3 eye = player.getEyePosition();
		final BlockHitResult hit = SeedRules.aim(level, player, eye, eye.add(player.getLookAngle().scale(SeedRules.REACH)), ClipContext.Fluid.NONE);
		if (hit.getType() == HitResult.Type.MISS) {
			player.sendOverlayMessage(Txt.t("seed_server.look_at_where_it_should", "Look at where it should go"));
			return;
		}
		if (!level.mayInteract(player, hit.getBlockPos().relative(hit.getDirection()))) {
			return;
		}
		// (every spot it would take has to be somewhere the player may build: spawn protection, say)
		final Component refused = mass.placeAt(level, hit, spot -> level.mayInteract(player, spot));
		if (refused == null) {
			CARRYING.remove(player.getUUID());
		} else {
			player.sendOverlayMessage(refused);
		}
	}

	/** Something to see at a seeded spot, for everyone near it. */
	public static void effect(final ServerLevel level, final BlockPos pos, final int kind, final int state) {
		final SeedPayloads.Effect effect = new SeedPayloads.Effect(kind, pos.immutable(), state);
		for (ServerPlayer player : PlayerLookup.around(level, Vec3.atCenterOf(pos), 64.0)) {
			if (ServerPlayNetworking.canSend(player, SeedPayloads.Effect.TYPE)) {
				ServerPlayNetworking.send(player, effect);
			}
		}
	}

	/**
	 * A secret hatch at {@code pos} opening or shutting (Kingdoms calls this for a den's hatch and a keep's panic room's): its
	 * shut look parts like a curtain, the way a nanite wall does (client: HatchCurtain).
	 */
	public static void curtain(final ServerLevel level, final BlockPos pos, final BlockState state, final boolean opening) {
		final BlockState shut = state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)
			? state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN, false) : state;
		effect(level, pos, opening ? SeedPayloads.Effect.CURTAIN_OPEN : SeedPayloads.Effect.CURTAIN_SHUT, net.minecraft.world.level.block.Block.getId(shut));
	}

	/** An echo (a Chrono's, the Mad Tinkerer's) stepping out of the air: cubes pour in and fuse into it (client: EchoPour). */
	public static void echoPour(final net.minecraft.world.entity.Entity echo) {
		if (echo.level() instanceof ServerLevel level) {
			effect(level, echo.blockPosition(), SeedPayloads.Effect.ECHO_POUR, echo.getId());
		}
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(final MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			final SeedData seeds = level.getAttached(SeedData.SEEDS);
			if (seeds == null) {
				continue;
			}
			closeWhenClear(level, seeds);
			if (server.getTickCount() % 20 == 0) {
				tidy(level, seeds);
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			final SeedData seeds = player.level().getAttached(SeedData.SEEDS);
			tell(player, seeds);
			if (seeds != null && !seeds.isEmpty()) {
				openForOwner(player, seeds);
			}
		}
	}

	/** Tells a player's game where the seeded spots around them are, when that's changed or they've moved on. */
	private static void tell(final ServerPlayer player, final @Nullable SeedData seeds) {
		if (!ServerPlayNetworking.canSend(player, SeedPayloads.Near.TYPE)) {
			return;
		}
		final Told was = TOLD.get(player.getUUID());
		final BlockPos at = player.blockPosition();
		final int version = seeds != null ? seeds.version : -1;
		if (was != null && was.dimension() == player.level().dimension() && was.version() == version
			&& Math.abs(was.around().getX() - at.getX()) < 16 && Math.abs(was.around().getZ() - at.getZ()) < 16 && Math.abs(was.around().getY() - at.getY()) < 16) {
			return;
		}
		final LongArrayList positions = new LongArrayList();
		final List<Byte> flags = new ArrayList<>();
		if (seeds != null) {
			for (Long2ObjectMap.Entry<SeedData.Seed> entry : seeds.all().long2ObjectEntrySet()) {
				final long pos = entry.getLongKey();
				if (Math.abs(BlockPos.getX(pos) - at.getX()) > TELL_ACROSS || Math.abs(BlockPos.getZ(pos) - at.getZ()) > TELL_ACROSS
					|| Math.abs(BlockPos.getY(pos) - at.getY()) > TELL_UP) {
					continue;
				}
				final SeedData.Seed seed = entry.getValue();
				positions.add(pos);
				flags.add((byte) ((seed.owner().equals(player.getUUID()) ? SeedPayloads.MINE : 0) | (seed.water() ? SeedPayloads.WATER : 0)
					| (seed.open().isPresent() ? SeedPayloads.OPEN : 0)));
				if (positions.size() >= 8192) {
					break;
				}
			}
		}
		final byte[] flagArray = new byte[flags.size()];
		for (int i = 0; i < flagArray.length; i++) {
			flagArray[i] = flags.get(i);
		}
		ServerPlayNetworking.send(player, new SeedPayloads.Near(positions.toLongArray(), flagArray));
		TOLD.put(player.getUUID(), new Told(player.level().dimension(), version, at));
	}

	/**
	 * Your own seeded walls let you through: push into one a moment and the blocks in your way open (their cubes
	 * slide aside) and close behind you once you're clear. Crouch still a moment on your own seeded floor to sink
	 * through it, or jump up into your own seeded ceiling.
	 */
	private static void openForOwner(final ServerPlayer player, final SeedData seeds) {
		final int[] pushing = PUSHING.computeIfAbsent(player.getUUID(), k -> new int[3]);
		if (!SeedRules.canControl(player) || !SlipRules.slipForm(NanoAttachments.get(player).form()) || player.isPassenger()) {
			pushing[0] = pushing[1] = pushing[2] = 0;
			return;
		}
		final ServerLevel level = player.level();
		final Input input = player.getLastClientInput();
		final AABB box = player.getBoundingBox();
		// through a wall: pushing straight into it with the keys
		final double forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		final double strafe = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		double wishX = strafe * Mth.cos(yaw) - forward * Mth.sin(yaw);
		double wishZ = forward * Mth.cos(yaw) + strafe * Mth.sin(yaw);
		final double wish = Math.sqrt(wishX * wishX + wishZ * wishZ);
		List<BlockPos> wall = List.of();
		if (wish > 0.1) {
			wishX /= wish;
			wishZ /= wish;
			wall = ownSolid(player, seeds, box.deflate(0.0, 0.05, 0.0).move(wishX * 0.3, 0.05, wishZ * 0.3));
		}
		pushing[0] = wall.isEmpty() ? 0 : pushing[0] + 1;
		if (pushing[0] >= OPEN_AFTER) {
			open(level, seeds, wall);
		}
		// down through a floor: crouched and still on it
		List<BlockPos> floor = List.of();
		if (input.shift() && wish < 0.1 && player.onGround()) {
			floor = ownSolid(player, seeds, new AABB(box.minX + 0.05, box.minY - 0.3, box.minZ + 0.05, box.maxX - 0.05, box.minY - 0.01, box.maxZ - 0.05));
		}
		pushing[1] = floor.isEmpty() ? 0 : pushing[1] + 1;
		if (pushing[1] >= SINK_AFTER) {
			open(level, seeds, floor);
		}
		// up through a ceiling: jumping into it
		List<BlockPos> ceiling = List.of();
		if (input.jump()) {
			ceiling = ownSolid(player, seeds, new AABB(box.minX + 0.05, box.maxY + 0.01, box.minZ + 0.05, box.maxX - 0.05, box.maxY + 0.35, box.maxZ - 0.05));
		}
		pushing[2] = ceiling.isEmpty() ? 0 : pushing[2] + 1;
		if (pushing[2] >= 2) {
			open(level, seeds, ceiling);
		}
	}

	/** The player's own seeded blocks (not water, not already open) touching this box. */
	private static List<BlockPos> ownSolid(final ServerPlayer player, final SeedData seeds, final AABB box) {
		List<BlockPos> found = null;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			final SeedData.Seed seed = seeds.get(pos.asLong());
			if (seed != null && !seed.water() && seed.open().isEmpty() && seed.owner().equals(player.getUUID())
				&& !player.level().getBlockState(pos).getCollisionShape(player.level(), pos).isEmpty()) {
				if (found == null) {
					found = new ArrayList<>();
				}
				found.add(pos.immutable());
			}
		}
		return found != null ? found : List.of();
	}

	private static void open(final ServerLevel level, final SeedData seeds, final List<BlockPos> spots) {
		for (BlockPos pos : spots) {
			final SeedData.Seed seed = seeds.get(pos.asLong());
			final BlockState state = level.getBlockState(pos);
			if (seed == null || seed.open().isPresent() || state.isAir()) {
				continue;
			}
			seeds.put(level, pos.asLong(), seed.withOpen(state));
			// (quietly: nothing around it is told, so nothing falls or pops off while it's away)
			level.setBlock(pos, SeedRules.leftBehind(state), Block.UPDATE_CLIENTS);
			OPENED_AT.put(pos.asLong(), level.getGameTime());
			effect(level, pos, SeedPayloads.Effect.OPENED, Block.getId(state));
			level.playSound(null, pos, NanoSounds.SCATTER, SoundSource.BLOCKS, 0.35F, 1.4F + level.getRandom().nextFloat() * 0.2F);
		}
	}

	/** Open spots close again once nothing's in them (after a moment). */
	private static void closeWhenClear(final ServerLevel level, final SeedData seeds) {
		if (seeds.open.isEmpty()) {
			return;
		}
		final long now = level.getGameTime();
		for (long pos : seeds.open.toLongArray()) {
			final BlockPos at = BlockPos.of(pos);
			if (!Loaded.made(level, at)) {
				continue;
			}
			final Long openedAt = OPENED_AT.get(pos);
			if (openedAt != null && now - openedAt < OPEN_AT_LEAST) {
				continue;
			}
			if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(0.05), e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
				continue;
			}
			final SeedData.Seed seed = seeds.get(pos);
			if (seed == null || seed.open().isEmpty()) {
				seeds.open.remove(pos);
				continue;
			}
			final BlockState stored = seed.open().get();
			if (SeedRules.roomAt(level, at)) {
				level.setBlock(at, SeedRules.settled(stored, level.getFluidState(at).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER)),
					Block.UPDATE_CLIENTS);
				seeds.put(level, pos, seed.withOpen(null));
				effect(level, at, SeedPayloads.Effect.CLOSED, Block.getId(stored));
			} else {
				// something else took its place: the block (and its seed) drop out
				Block.dropResources(stored, level, at);
				Block.popResource(level, at, new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
				seeds.remove(level, pos);
			}
			OPENED_AT.remove(pos);
		}
	}

	/** A few seeded spots at a time: any whose block (or water) something else took away are let go. */
	private static void tidy(final ServerLevel level, final SeedData seeds) {
		if (seeds.isEmpty()) {
			return;
		}
		final long[] all = seeds.all().keySet().toLongArray();
		for (int k = 0; k < Math.min(128, all.length); k++) {
			sweep = (sweep + 1) % all.length;
			final long pos = all[sweep];
			final BlockPos at = BlockPos.of(pos);
			if (!Loaded.made(level, at)) {
				continue;
			}
			final SeedData.Seed seed = seeds.get(pos);
			if (seed == null || seed.open().isPresent()) {
				continue;
			}
			final BlockState state = level.getBlockState(at);
			if (state.is(net.minecraft.world.level.block.Blocks.MOVING_PISTON)) {
				continue; // being pushed there by a piston right now: it'll be a block again in a moment
			}
			if (seed.water() ? !SeedRules.seedableWater(state) : state.isAir() || !SeedRules.seedableBlock(level, at, state)) {
				seeds.remove(level, pos);
			}
		}
	}

	/** (For the tests: is this player carrying something?) */
	public static boolean carrying(final ServerPlayer player) {
		return carried(player) != null;
	}
}
