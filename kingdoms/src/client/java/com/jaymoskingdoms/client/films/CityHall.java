package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The throne room of the capital the teaser's city is staged in, as its blocks have it: the chair and which way it
 * faces, then the aisle out from it until the room ends (a wall, a shut door, the open sky), with the room's width and
 * its ceiling at every step. The court, the king alone and the camera in both are set out from this.
 */
final class CityHall {
	/** The furthest down a hall the film reads, and how far to either side. */
	static final int LONG = 48, WIDE = 14;
	/** How high a seated king's face is over his chair's foot. */
	static final double KING_FACE = 1.12;
	/** The king as the film has him: one of the pack's faces in the pack's royal clothes, a full beard; and his crown. */
	static final String KING = TeaserField.FACES[4] + "+royal/king_1+full", CROWN = "jaymoskingdoms:royal_crown";

	private final TeaserCity city;
	private boolean read;
	/** Where the king sits (the throne's chair, or where he stands if it has none), and the way from it into the hall. */
	BlockPos seat;
	Direction into = Direction.NORTH;
	/** Block by block out from the chair along the aisle: where a walker's feet are, how far the room reaches to the left and to the right, and its ceiling over the floor. */
	private double[] aisle = new double[0], roomLeft = new double[0], roomRight = new double[0], ceiling = new double[0];
	/** The hall's own place: the chair's middle, ahead down the aisle, heights from the chair's foot. */
	Place court;

	CityHall(TeaserCity city) {
		this.city = city;
		this.seat = city.throne;
		this.court = new Place(this.seat.getX() + 0.5, this.seat.getY(), this.seat.getZ() + 0.5, 0.0, -1.0);
	}

	/** Reads the room (once: the first scene set in it does). */
	void read() {
		if (this.read) {
			return;
		}
		this.read = true;
		TeaserCity c = this.city;
		BlockPos throne = c.throne;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos p = throne.relative(d);
			BlockState state = c.f.level.getBlockState(p);
			if (state.getBlock() instanceof StairBlock) {
				this.seat = p;
				this.into = state.getValue(StairBlock.FACING).getOpposite();
				break;
			}
		}
		if (this.seat == throne) {
			// (no chair: the hall's middle says which way the room runs)
			this.into = Direction.getApproximateNearest(c.hallMid.getX() - throne.getX(), 0, c.hallMid.getZ() - throne.getZ());
		}
		int sx = this.into.getStepX(), sz = this.into.getStepZ(), y = throne.getY();
		List<double[]> rows = new ArrayList<>();
		for (int d = 1; d <= LONG; d++) {
			int x = this.seat.getX() + sx * d, z = this.seat.getZ() + sz * d;
			double feet = c.footing(x, z, y, 2);
			if (Double.isNaN(feet) || !c.roofed(x, TeaserCity.cell(feet), z, 24)) {
				break;
			}
			y = TeaserCity.cell(feet);
			double[] row = {feet, 0.0, 0.0, 0.0};
			for (int side = -1; side <= 1; side += 2) {
				int k = 1;
				// (to the left of someone looking down the hall from the chair, and to their right)
				while (k <= WIDE && c.top(x - sz * k * side, y + 1, z + sx * k * side) <= 0.0 && c.top(x - sz * k * side, y, z + sx * k * side) <= TeaserCity.STEP) {
					k++;
				}
				row[side < 0 ? 1 : 2] = k - 0.5;
			}
			int high = 2;
			while (high < 24 && c.top(x, y + high, z) <= 0.0) {
				high++;
			}
			row[3] = y + high - feet;
			rows.add(row);
		}
		int n = rows.size();
		this.aisle = new double[n];
		this.roomLeft = new double[n];
		this.roomRight = new double[n];
		this.ceiling = new double[n];
		for (int i = 0; i < n; i++) {
			this.aisle[i] = rows.get(i)[0];
			this.roomLeft[i] = rows.get(i)[1];
			this.roomRight[i] = rows.get(i)[2];
			this.ceiling[i] = rows.get(i)[3];
		}
		this.court = new Place(this.seat.getX() + 0.5, this.seat.getY(), this.seat.getZ() + 0.5, sx, sz);
		JaymosKingdoms.LOGGER.info("lore film teaser_city: chair {} facing {}, hall {} long, {} wide, {} high", this.seat.toShortString(), this.into, n,
			n == 0 ? 0 : this.roomLeft[n / 2] + this.roomRight[n / 2], n == 0 ? 0 : this.ceiling[n / 2]);
	}

	/** Where someone sat on the throne has their feet: the chair's middle, a little forward on it. */
	Vec3 throne() {
		return this.court.at(0.14, 0.0, 0.0);
	}

	/** How long the hall is from the chair (blocks). */
	int length() {
		return this.aisle.length;
	}

	private int row(double d) {
		return Mth.clamp((int)Math.round(d) - 1, 0, this.aisle.length - 1);
	}

	/** The hall's floor {@code d} blocks out from the chair, over the chair's foot. */
	double floor(double d) {
		return this.aisle.length == 0 ? 0.0 : this.aisle[this.row(d)] - this.seat.getY();
	}

	/** A point of the hall: {@code d} out from the chair along the aisle, {@code s} to the right of someone walking up to it, {@code up} over the floor there. */
	Vec3 at(double d, double s, double up) {
		return this.court.at(d, -s, this.floor(d) + up);
	}

	/** The room's height over its floor {@code d} out from the chair. */
	double headroom(double d) {
		return this.aisle.length == 0 ? 3.0 : this.ceiling[this.row(d)];
	}

	/** How far the room reaches {@code d} out from the chair, to the right of someone walking up to it ({@code side} over zero) or to their left. */
	double room(double d, int side) {
		// (the hall's left, seen from the chair, is the right of someone walking up to it)
		return this.aisle.length == 0 ? 3.0 : side > 0 ? this.roomLeft[this.row(d)] : this.roomRight[this.row(d)];
	}

	/** {@code s} blocks to the right of the aisle (of someone walking up it) at {@code d}, kept inside the room. */
	double within(double d, double s) {
		return this.aisle.length == 0 ? s : Mth.clamp(s, -(this.room(d, -1) - 0.8), this.room(d, 1) - 0.8);
	}
}
