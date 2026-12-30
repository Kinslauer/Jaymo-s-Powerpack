package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.past.CaseRoom;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldLand;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The {@link Farwatch} at home, in their hold ({@link FarwatchHold}): a round table with a place for each, and behind each place a lamp, which burns
 * while whoever has that place lives. Most of them are in when you call; some are out looking. A few have somewhere of their own they'd rather be.
 */
public final class FarwatchStation {
	// ---- tuning ----
	/** They're in with somebody this near their place, and gone with nobody this near them (blocks). */
	private static final double IN = 60.0, OUT = 100.0;
	/** Any of them who has wandered this far from their place goes back to it (blocks). */
	private static final double STRAYS = 20.0;
	/** Whether one of them is away looking, each day. */
	private static final float AWAY = 0.3F;
	private static final int DAY = 24000;
	/** How far off the middle of the table somebody stands by their seat (blocks). */
	private static final double BY_SEAT = 7.6;

	/** On the hold: how many places its table has. */
	public static final AttachmentType<Integer> PLACES = AttachmentRegistry.create(JaymosPowers.id("farwatch_places"), b -> b.persistent(Codec.INT));

	/** Those who are in just now. */
	private static final List<Farwatch.Who> HOME = new ArrayList<>();

	private FarwatchStation() {
	}

	static void forget() {
		HOME.clear();
		OldRock.forget();
	}

	/** Whether {@code entity} is in the hold. */
	public static boolean inside(Entity entity) {
		return FarwatchHold.inside(entity);
	}

	/** Where {@code who} is when they're in, and which way they look: by their seat, or somewhere they'd rather be. */
	static HoldPlan.Spot spot(Farwatch.Who who) {
		return switch (who) {
			case OSKAR -> new HoldPlan.Spot(-55.5, HoldPlan.UPPER + 1.0, 0.5, 90.0F);
			case TARROW -> new HoldPlan.Spot(-4.5, HoldPlan.TRAINING + 1.0, 6.5, 180.0F);
			case HALLA -> new HoldPlan.Spot(0.5, HoldPlan.KEEP_LOOKOUT + 1.0, 12.5, 0.0F);
			case PELL -> new HoldPlan.Spot(-8.5, 1.0, -130.5, 180.0F);
			case CAEL -> new HoldPlan.Spot(56.5, HoldPlan.UPPER + 1.0, 0.5, -90.0F);
			case BRYONY -> new HoldPlan.Spot(0.5, HoldPlan.GARDEN_FLOOR + 1.0, HoldPlan.GARDEN_Z - 4.5, 180.0F);
			case IDRIS -> new HoldPlan.Spot(6.5, HoldPlan.WELL_FLOOR + 1.0, -14.5, 180.0F);
			default -> {
				double a = HoldPlan.place(who.ordinal(), Farwatch.Who.values().length);
				yield new HoldPlan.Spot(0.5 + Math.sin(a) * BY_SEAT, 1.0, 0.5 - Math.cos(a) * BY_SEAT, (float) Math.toDegrees(a));
			}
		};
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		OldRock.tick(server);
		ServerLevel hold = server.getTickCount() % 20 != 0 ? null : server.getLevel(FarwatchHold.LEVEL);
		if (hold == null || hold.players().isEmpty() && HOME.isEmpty() && !PatrolQuarters.in()) {
			return;
		}
		if (hold.players().isEmpty() || Incursion.falling(server)) {
			empty();
		} else {
			in(hold);
		}
	}

	/** They go: everyone's away, or nobody's looking. */
	static void empty() {
		List.copyOf(HOME).forEach(FarwatchStation::goes);
		HOME.clear();
		PatrolQuarters.empty();
	}

	private static void goes(Farwatch.Who who) {
		PathfinderMob mob = Farwatch.ABOUT.remove(who);
		if (mob != null) {
			mob.discard();
		}
		HOME.remove(who);
	}

	/** {@code who} has come in, and goes when the rest do. */
	static void home(Farwatch.Who who) {
		if (!HOME.contains(who)) {
			HOME.add(who);
		}
	}

	/** Whether {@code who} is out looking today. */
	private static boolean away(MinecraftServer server, Farwatch.Who who) {
		long day = server.overworld().getGameTime() / DAY;
		return RandomSource.create(day * 31L + who.ordinal() * 7919L).nextFloat() < AWAY;
	}

	/** Whether any player there is within {@code far} of {@code at}. */
	public static boolean near(ServerLevel hold, Vec3 at, double far) {
		for (ServerPlayer player : hold.players()) {
			if (!player.isSpectator() && player.position().distanceToSqr(at) < far * far) {
				return true;
			}
		}
		return false;
	}

	/** Everyone who's in, each at their place, and the lamps of the living lit. */
	private static void in(ServerLevel hold) {
		MinecraftServer server = hold.getServer();
		HOME.removeIf(who -> !Farwatch.ABOUT.containsKey(who));
		CaseRoom.tick(hold);
		PatrolQuarters.tick(hold);
		if (near(hold, FarwatchHold.at(new HoldPlan.Spot(0.5, 1.0, 0.5, 0.0F)), IN) && Loaded.made(hold, -16, -16, 16, 16)) {
			table(hold);
		}
		for (Farwatch.Who who : Farwatch.Who.values()) {
			if (Farwatch.ABOUT.containsKey(who) || Farwatch.roll(server).gone(who) || away(server, who) || PassTheBread.away(server, who)) {
				continue;
			}
			HoldPlan.Spot spot = spot(who);
			Vec3 at = FarwatchHold.at(spot);
			if (near(hold, at, IN) && Loaded.made(hold, BlockPos.containing(at)) && Farwatch.come(hold, who, at, spot.yaw()) != null) {
				HOME.add(who);
			}
		}
		for (Farwatch.Who who : List.copyOf(HOME)) {
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			if (mob == null || mob.level() != hold) {
				continue;
			}
			if (!near(hold, mob.position(), OUT)) {
				goes(who);
				continue;
			}
			ServerPlayer near = hold.getNearestPlayer(mob, 8.0) instanceof ServerPlayer p ? p : null;
			if (near != null) {
				mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
				if (mob.addTag("jaymospowers_farwatch_hailed")) {
					Farwatch.meet(near, who);
				}
			}
			Vec3 at = FarwatchHold.at(spot(who));
			if (mob.position().distanceToSqr(at) > STRAYS * STRAYS && mob.getNavigation().isDone()) {
				mob.getNavigation().moveTo(at.x, at.y, at.z, 0.7);
			}
		}
	}

	// ---------------------------------------------------------------- the table

	/** The lamps are as they should be, and there's a place for everybody. */
	private static void table(ServerLevel hold) {
		int many = Farwatch.Who.values().length;
		Integer before = hold.getAttached(PLACES);
		if (before == null || before != many) {
			if (before != null) {
				reset(hold, FarwatchHold.pos(0, 0, 0), HoldPlan.of(before), HoldPlan.of(many));
			}
			hold.setAttached(PLACES, many);
		}
		Farwatch.Roll roll = Farwatch.roll(hold.getServer());
		for (Farwatch.Who who : Farwatch.Who.values()) {
			int[] lamp = HoldPlan.lamp(who.ordinal(), many);
			lamp(hold, FarwatchHold.pos(lamp[0], HoldPlan.LAMP_UP, lamp[1]), !roll.gone(who));
		}
	}

	private static void lamp(ServerLevel hold, BlockPos at, boolean lit) {
		BlockState now = hold.getBlockState(at);
		// (only ever one of the two: whatever else somebody has put there stays)
		if (lit && now.is(Blocks.COAL_BLOCK) || !lit && now.is(Blocks.SHROOMLIGHT)) {
			hold.setBlockAndUpdate(at, (lit ? Blocks.SHROOMLIGHT : Blocks.COAL_BLOCK).defaultBlockState());
		}
	}

	/**
	 * The table at {@code c} (the middle of its floor) was laid by {@code was}, and there are more of them now: seats and lamps go where {@code is} has
	 * them, but for what somebody else has put there or taken away.
	 */
	static void reset(ServerLevel level, BlockPos c, HoldPlan was, HoldPlan is) {
		for (int x = -13; x <= 13; x++) {
			for (int z = -13; z <= 13; z++) {
				for (int y = 1; y <= HoldPlan.LAMP_UP; y++) {
					if (was.at(x, y, z) == is.at(x, y, z)) {
						continue;
					}
					BlockState now = level.getBlockState(c.offset(x, y, z)), then = HoldLand.state(was, x, y, z);
					if (now == then || now.is(Blocks.COAL_BLOCK) && then.is(Blocks.SHROOMLIGHT)) {
						level.setBlock(c.offset(x, y, z), HoldLand.state(is, x, y, z), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
		}
	}
}
