package com.jaymospowers.power.zfighter.pod;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** One thing out in deep space that isn't a ship somebody flies: a rock, a wreck, a raider, a bolt, a place. The same for everyone out there ({@link SpaceField}). */
final class SpaceBody {
	final int id;
	final int kind;
	double x, y, z, vx, vy, vz;
	double r;
	double hp, maxHp;
	/** A rock's ore world, a place's number, a world's index; a raider's shot wait; a wreck's strip progress. */
	int ore, wait, progress;
	int life;
	/** What the client draws a wreck as ({@code SpaceSignals}: 0 a derelict pod). */
	int look;
	boolean chief, done;
	/** Shot down (rather than gone some other way). */
	boolean beaten;
	/** Which place it belongs to and which of that place's things it is, or -1. */
	int place = -1, slot = -1;
	/** A raider's: the hauler it's at rather than a ship, where it keeps to when nobody's near, and how long everyone has been out of its reach (ticks). */
	@Nullable SpaceBody haul;
	@Nullable Vec3 keeps;
	int lost;
	/** A flying ship's ({@link SpaceFlyer}): how it flies, how much longer it runs out for and where to, and its jinking. */
	@Nullable ShipHandling fly;
	int running, jinkFor;
	@Nullable Vec3 runTo;
	Vec3 jink = Vec3.ZERO;
	/** A bolt of the Patrol's, which only finds raiders. */
	boolean friend;
	/** A cutter's: the pilot it has come for (null: here to help). An outrider's: the raid ship it's with; and hers, whether she's been roused. */
	@Nullable PodSpace after;
	@Nullable SpaceBody with;
	boolean roused;
	/** The raiders' big ship's: she herself, in blocks, while a ship is near ({@link RaidShips}). */
	net.minecraft.world.entity.@Nullable Entity built;

	SpaceBody(int id, int kind, double x, double y, double z, double r) {
		this.id = id;
		this.kind = kind;
		this.x = x;
		this.y = y;
		this.z = z;
		this.r = r;
	}

	/** Whether it is a ship flown by somebody of its own. */
	boolean flies() {
		return this.kind == PodFlight.RAIDER || this.kind == PodFlight.CUTTER;
	}

	Vec3 pos() {
		return new Vec3(this.x, this.y, this.z);
	}

	void drift(Vec3 way) {
		this.vx = way.x;
		this.vy = way.y;
		this.vz = way.z;
	}
}
