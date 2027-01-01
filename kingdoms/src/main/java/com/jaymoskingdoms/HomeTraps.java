package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.ChestNoise;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Homes trapped against thieves with what comes out of nanite nests (Andy's nanite pick n2: "trapped homes may use them
 * against thieves"). Once a nest has taken root in this world and its creatures' leavings are about, a few of the houses and
 * shops of a fiefdom or a kingdom keep one or the other by a chest, for good:
 * <ul>
 * <li>a <b>Moss Trap</b> in the floor before the chest: a square of purple moss. At night, when the doors are locked
 * ({@link NightLocks}), it snaps on whoever isn't welcome there and doesn't sneak over it, and the snap wakes the house. By
 * day, and under the household and its guests, it is only moss.</li>
 * <li>a <b>Sentry Eye</b> in the wall across from it, watching for people. A theft it sees is a theft its household saw, asleep
 * or not ({@link #saw}). Stay out of its sight, put something in its way, or turn it to watch for something else.</li>
 * </ul>
 * Either can be dug up and carried off like any block. Both blocks are Jaymo's Powers'; nothing is laid without it.
 */
public final class HomeTraps {
	// ---- tuning ----
	/** One house door in this many has something behind it, and one shop door. */
	static final int HOMES_PER = 7, SHOPS_PER = 4;
	/** How far across the room an eye may be from its chest (blocks), and how far it sees (Powers' SentryEyeBlock.RANGE, and a little for the thief's girth). */
	static final int ACROSS = 6;
	static final double SEES = 9.0;
	/** How far from the thief a sleeper hears a trap snap, and how far from the eye its household may be (blocks). */
	static final double HEARD = 16.0, HOUSEHOLD = 24.0;
	private static final long SALT = 0x6D6F7373L;

	/** On the Overworld: each door already looked behind (packed), and the eye hung there (0: none). Saved, not synced. */
	static final AttachmentType<Map<String, Long>> LAID = AttachmentRegistry.create(JaymosKingdoms.id("home_traps"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Powers' two blocks, or null without it. */
	private static @Nullable Block trap, eye;

	private HomeTraps() {
	}

	static void register() {
		PowersCompat.mossTrapThieves(HomeTraps::snaps);
		// (once every mod has registered its blocks)
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			trap = block("moss_trap");
			eye = block("sentry_eye");
		});
	}

	private static @Nullable Block block(String name) {
		Optional<Block> found = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("jaymosnanites", name));
		return found.orElse(null);
	}

	/** A Moss Trap or a Sentry Eye, whoever set it ({@link TinkerPerks} takes them apart, {@link Notice} spots them). */
	public static boolean isTrap(BlockState state) {
		return trap != null && state.is(trap) || eye != null && state.is(eye);
	}

	/** A Moss Trap that hasn't sprung. */
	public static boolean isMossTrap(BlockState state) {
		return trap != null && state.is(trap) && !state.getValue(BlockStateProperties.OPEN);
	}

	// ---- laying them ----------------------------------------------------------------------------------------------------

	/** The night lock goes on {@code door}: once in its life, what's behind it may be given a trap. */
	static void behind(ServerLevel level, Faction f, BlockPos door, AABB house, boolean shop) {
		if (trap == null || eye == null || f.type() != FactionType.KINGDOM && f.type() != FactionType.FIEFDOM) {
			return;
		}
		long roll = HashCommon.mix(door.asLong() ^ level.getSeed() ^ SALT) >>> 1;
		if (roll % (shop ? SHOPS_PER : HOMES_PER) != 0L || !PowersCompat.nestsKnown(level)) {
			return;
		}
		String key = Long.toString(door.asLong());
		Map<String, Long> laid = level.getAttachedOrElse(LAID, Map.of());
		if (laid.containsKey(key)) {
			return;
		}
		long hung = 0L;
		boolean moss = (roll >>> 20) % 2L == 0L;
		for (BlockPos chest : chests(level, house)) {
			if (moss && layTrap(level, chest)) {
				break;
			}
			BlockPos at = moss ? null : hangEye(level, chest);
			if (at != null) {
				hung = at.asLong();
				break;
			}
		}
		Map<String, Long> next = new HashMap<>(laid);
		next.put(key, hung);
		level.setAttached(LAID, next);
	}

	/** The household's chests and barrels in {@code house} (never one a player set down). */
	private static List<BlockPos> chests(ServerLevel level, AABB house) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos from = BlockPos.containing(house.minX, house.minY, house.minZ), to = BlockPos.containing(house.maxX - 1.0E-3, house.maxY - 1.0E-3, house.maxZ - 1.0E-3);
		if (!Loaded.made(level, from, to)) {
			return out;
		}
		for (BlockPos p : BlockPos.betweenClosed(from, to)) {
			Block block = level.getBlockState(p).getBlock();
			if ((block instanceof ChestBlock || block instanceof BarrelBlock) && !Placed.any(level, p)) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	/** Where someone stands to open {@code chest}: clear, with a whole floor nobody but the town laid; null for nowhere. */
	private static @Nullable BlockPos before(ServerLevel level, BlockPos chest) {
		BlockState state = level.getBlockState(chest);
		Direction faces = state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(state.getOptionalValue(BlockStateProperties.FACING).orElse(Direction.NORTH));
		List<Direction> ways = new ArrayList<>();
		if (faces.getAxis().isHorizontal()) {
			ways.add(faces);
		}
		if (!(state.getBlock() instanceof ChestBlock)) {
			Direction.Plane.HORIZONTAL.forEach(ways::add);
		}
		for (Direction d : ways) {
			BlockPos stand = chest.relative(d), floor = stand.below();
			if (level.getBlockState(stand).isAir() && level.getBlockState(stand.above()).isAir() && whole(level, floor)) {
				return stand;
			}
		}
		return null;
	}

	/** A plain whole block of the building's own: nothing kept in it, no one's placed work. */
	private static boolean whole(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isSolidRender() && !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0.0F && !Placed.any(level, pos);
	}

	/** A kept Moss Trap in the floor before {@code chest}. */
	static boolean layTrap(ServerLevel level, BlockPos chest) {
		BlockPos stand = before(level, chest);
		if (trap == null || stand == null || !(trap.getStateDefinition().getProperty("kept") instanceof Property<?> kept)) {
			return false;
		}
		level.setBlock(stand.below(), with(trap.defaultBlockState(), kept, "true"), Block.UPDATE_ALL);
		return true;
	}

	/** A Sentry Eye in the wall across from {@code chest}, looking at whoever opens it: where, or null for no wall that will do. */
	static @Nullable BlockPos hangEye(ServerLevel level, BlockPos chest) {
		BlockPos stand = before(level, chest);
		if (eye == null || stand == null || !(eye.getStateDefinition().getProperty("watch") instanceof Property<?> watch)) {
			return null;
		}
		for (int up = 1; up >= 0; up--) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos p = stand.above(up);
				int far = 0;
				while (far < ACROSS && level.getBlockState(p.relative(d)).isAir()) {
					p = p.relative(d);
					far++;
				}
				BlockPos wall = p.relative(d);
				if (far >= 1 && whole(level, wall)) {
					level.setBlock(wall, with(eye.defaultBlockState().setValue(BlockStateProperties.FACING, d.getOpposite()), watch, "players"), Block.UPDATE_ALL);
					return wall;
				}
			}
		}
		return null;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
	}

	// ---- what they do ---------------------------------------------------------------------------------------------------

	/** (Powers' Moss Trap asks) Does a kept trap at {@code pos} snap on {@code player}? If so the house wakes at the noise. */
	private static boolean snaps(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		if (level != Factions.level(level.getServer()) || !NightLocks.night(level)) {
			return false;
		}
		Faction f = Theft.lawAt(level, pos);
		if (f == null || !unwelcome(player, f)) {
			return false;
		}
		LivingEntity sleeper = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(HEARD), x -> x.isAlive() && x.isSleeping())) {
			if (sleeper == null || v.distanceToSqr(player) < sleeper.distanceToSqr(player)) {
				sleeper = v;
			}
		}
		if (sleeper != null) {
			ChestNoise.wakeBy(level, sleeper, player, pos);
		}
		return true;
	}

	/** Neither of the realm's trusted, nor its friend, nor anyone's guest tonight. */
	static boolean unwelcome(ServerPlayer player, Faction f) {
		return !player.isCreative() && !Theft.exempt(player, f) && Reputation.get(player, f.id()) < Trespass.FRIEND_REP && !Trespass.guest(player);
	}

	/**
	 * Whoever bears witness for a Sentry Eye that has {@code player} in sight now: the nearest of the people it hangs there for,
	 * awake or asleep ({@link Theft} wakes them). Null for no such eye.
	 */
	static @Nullable LivingEntity saw(ServerLevel level, Faction f, ServerPlayer player) {
		Map<String, Long> laid = level.getAttachedOrElse(LAID, Map.of());
		if (eye == null || laid.isEmpty()) {
			return null;
		}
		for (long packed : laid.values()) {
			if (packed == 0L) {
				continue;
			}
			BlockPos at = BlockPos.of(packed);
			if (!at.closerToCenterThan(player.position(), SEES) || !Loaded.made(level, at)) {
				continue;
			}
			BlockState state = level.getBlockState(at);
			if (!state.is(eye) || !state.getValue(BlockStateProperties.POWERED)) {
				continue;
			}
			Villager best = null;
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at).inflate(HOUSEHOLD), x -> x.isAlive() && !x.isBaby())) {
				Faction law = Theft.lawAt(level, v.blockPosition());
				if (law != null && law.id() == f.id() && (best == null || v.distanceToSqr(player) < best.distanceToSqr(player))) {
					best = v;
				}
			}
			return best;
		}
		return null;
	}
}
