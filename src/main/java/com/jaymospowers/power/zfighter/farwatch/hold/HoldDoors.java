package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The hall of doors (Andy's picks, 2026-12-30: "gates": doors that go to worlds you've been to and days that are kept, "by the Waydial's rules"): use the glass
 * of any of the round doors, choose as on a Waydial, and the gate stands in front of it. No Waydial's needed; you wait as long for the next as with one.
 */
public final class HoldDoors {
	/** The big one at the end is the last of them. */
	static final int MANY = HoldPlan.DOORS_SIDE * 2 + 1;
	private static final double REACH = 12.0;

	/** Which door each player used last. */
	private static final Map<UUID, Integer> USED = new HashMap<>();

	private HoldDoors() {
	}

	static void forget() {
		USED.clear();
	}

	/** Which door the glass at {@code pos} is in, or -1. */
	static int door(Level level, BlockPos pos) {
		int y = pos.getY() - HoldLand.BASE, x = pos.getX(), z = pos.getZ();
		if (y < 1 || y > HoldPlan.DOORS_HIGH || z < HoldPlan.DOORS_FRONT || z > HoldPlan.DOORS_BACK || !level.getBlockState(pos).is(Blocks.STAINED_GLASS.pick(DyeColor.PURPLE))) {
			return -1;
		}
		if (z == HoldPlan.DOORS_BACK) {
			return MANY - 1;
		}
		if (Math.abs(x) != HoldPlan.DOORS_WIDE + 1) {
			return -1;
		}
		int along = Math.clamp(Math.round((z - HoldPlan.DOORS_FIRST) / (float) HoldPlan.DOORS_NEXT), 0, HoldPlan.DOORS_SIDE - 1);
		return along * 2 + (x < 0 ? 0 : 1);
	}

	/** Where the gate of door {@code i} stands: in front of its glass, facing the hall, with room to walk through it. */
	static ArsenalStanding.End end(int i) {
		if (i == MANY - 1) {
			return new ArsenalStanding.End(FarwatchHold.LEVEL, FarwatchHold.at(new HoldPlan.Spot(0.5, 1.0, HoldPlan.DOORS_BACK - 2.1, 0.0F)), 180.0F);
		}
		HoldPlan.Spot way = HoldPlan.way(i);
		double out = i % 2 == 0 ? -0.6 : 0.6;
		return new ArsenalStanding.End(FarwatchHold.LEVEL, FarwatchHold.at(new HoldPlan.Spot(way.x() + out, way.y(), way.z(), 0.0F)), way.yaw() + 180.0F);
	}

	/** {@code player} has used door {@code i}: they're asked where it's to go. */
	static void use(ServerPlayer player, int i) {
		USED.put(player.getUUID(), i);
		WorldDoors.ask(player, WorldDoors.GATE);
	}

	/** Where a gate {@code player} opens here stands: the door they used, while they're still by it; else null. */
	public static ArsenalStanding.@Nullable End by(ServerPlayer player) {
		Integer used = FarwatchHold.inside(player) ? USED.get(player.getUUID()) : null;
		ArsenalStanding.End end = used == null ? null : end(used);
		Vec3 at = player.position();
		return end != null && end.pos().distanceTo(at) < REACH ? end : null;
	}
}
