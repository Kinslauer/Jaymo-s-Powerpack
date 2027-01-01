package com.jaymospowers.power.web.reef;

import com.jaymospowers.power.web.pall.PallBody;
import com.jaymospowers.power.web.pall.PallParts;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Unburied, the headless giant that hangs in the dark out past the King's seat ({@code Unburied}; Andy's pick, 2026-12-29), in blocks: the
 * {@link PallBody}'s own bones with no head on them, lying back on nothing with its arms out and its feet trailing. It's pale where the
 * Pallbearer is plated, and its red veins show. {@link ReefShape} puts it in the land as it makes it. Nothing here knows the game.
 * <p>
 * On it are {@link #SEATS} level places with room for a sleeper's cocoon and for somebody to stand at it, and a neck that ends in the air.
 */
public final class UnburiedShape {
	// ---- tuning ----
	/** Blocks to a unit of its model: somewhat bigger than the one that walks. */
	private static final float SCALE = 1.0F;
	/** How far its neck is raised above lying flat (radians), and how far out from the middle and how high its hips are. */
	private static final float RAISED = 0.30F;
	static final int FAR = 820, HIGH = 232;
	/** Where the cocoons are: on which bone, and where on it (to its left, up it, and how far forward to look for its skin from). */
	private static final float[][] PLACES = {{PallBody.CHEST, 11.0F, 27.0F}, {PallBody.CHEST, -11.0F, 27.0F}, {PallBody.CHEST, 0.0F, 5.0F}, {PallBody.THIGH, 0.0F, -16.0F},
		{PallBody.THIGH + 1, 0.0F, -16.0F}, {PallBody.SHIN, 0.0F, -18.0F}, {PallBody.SHIN + 1, 0.0F, -18.0F}, {PallBody.FOREARM, 0.0F, -18.0F}, {PallBody.FOREARM + 1, 0.0F, -18.0F},
		{PallBody.PELVIS, 0.0F, 2.0F}};
	public static final int SEATS = PLACES.length;
	/** Half the side of the level place each has, and how much room there is over it. */
	private static final int PAD = 2, ROOM = 5;
	/** What the body is drawn in: nothing there, kept clear, and what it's made of. */
	private static final byte NONE = 0, CLEAR = 1, FLESH = 2, SINEW = 3, PLATE = 4, RAW = 5, MARROW = 6, LIT = 7;

	/** The one body, worked out once: it's the same wherever it is. */
	private static volatile UnburiedShape body;

	private final int lowX, lowY, lowZ, wide, tall, deep;
	private final byte[] cells;
	/** Each seat's block (where a cocoon's foot goes), from its hips; and where the thread hangs from. */
	private final int[][] seats = new int[SEATS][];
	private final int[] neck;

	private record Box(int bone, Vector3f low, Vector3f high, byte what) {
	}

	/** What's come off its armour, by bone, depth and side: the plates of its right breast, left thigh, right shin and right forearm. */
	private static final java.util.Set<Integer> GONE = java.util.Set.of(key(PallBody.CHEST, 9, -1), key(PallBody.THIGH, -4, -1), key(PallBody.SHIN + 1, -1, -1), key(PallBody.SHIN + 1, -10, -1),
		key(PallBody.FOREARM + 1, -7, -1), key(PallBody.ARM, -7, -1));

	private static int key(int bone, int depth, int side) {
		return bone * 1000 + depth * 10 + side;
	}

	/** Whether {@code b} of {@link PallParts} is the giant itself and not what it wears: its long limbs, its trunk, and its feet and hands. */
	private static boolean bare(int[] b) {
		int bone = b[0];
		return bone >= PallBody.FOOT && bone < PallBody.ARM || bone >= PallBody.HAND || bone == PallBody.PELVIS && b[4] == 28 || bone == PallBody.CHEST && (b[4] == 20 || b[4] == 40)
			|| bone >= PallBody.THIGH && b[5] >= 34 || (bone == PallBody.SHIN || bone == PallBody.SHIN + 1) && b[5] == 11;
	}

	/** Out of the model's {@link PallParts}: what each bone carries, but for its head and its cloak, and with the stump of a neck. */
	private static List<Box> boxes() {
		List<Box> all = new ArrayList<>();
		for (int[] b : PallParts.BOXES) {
			if (b[0] == PallBody.HEAD || b[0] == PallBody.CLOAK) {
				continue;
			}
			if (GONE.contains(key(b[0], b[3], Integer.signum(b[1])))) {
				continue;
			}
			all.add(new Box(b[0], new Vector3f(b[1], b[2], b[3]), new Vector3f(b[1] + b[4], b[2] + b[5], b[3] + b[6]), bare(b) ? FLESH : PLATE));
		}
		all.add(new Box(PallBody.CHEST, new Vector3f(-7.0F, 38.0F, -6.0F), new Vector3f(7.0F, 50.0F, 8.0F), RAW));
		return all;
	}

	private UnburiedShape() {
		PallBody pose = new PallBody();
		PallBody.Stance s = new PallBody.Stance();
		// (its legs a little bent and apart and trailing, its arms thrown wide)
		s.feet[0].set(PallBody.HIPS + 11.0F, 4.0F, -15.0F);
		s.feet[1].set(-PallBody.HIPS - 5.0F, 1.0F, 7.0F);
		s.tips[0] = s.tips[1] = 0.9F;
		s.hands[0].set(74.0F, 112.0F, -12.0F);
		s.hands[1].set(-70.0F, 78.0F, -16.0F);
		s.reach[0] = s.reach[1] = 1.0F;
		s.lean = -0.12F;
		s.tilt = 0.07F;
		pose.pose(s);
		// lying back: its front is up, and its neck end the higher
		Quaternionf lies = new Quaternionf().rotateX(-(float) Math.PI / 2.0F + RAISED);
		Vector3f hips = new Vector3f(pose.at[PallBody.PELVIS]);
		for (int i = 0; i < PallBody.BONES; i++) {
			pose.at[i].sub(hips).rotate(lies).mul(SCALE);
			pose.turn[i].premul(lies);
		}
		List<Box> boxes = boxes();
		Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE), p = new Vector3f();
		for (Box box : boxes) {
			corners(pose, box, p, low, high);
		}
		this.lowX = (int) Math.floor(low.x) - PAD - 1;
		this.lowY = (int) Math.floor(low.y) - 1;
		this.lowZ = (int) Math.floor(low.z) - PAD - 1;
		this.wide = (int) Math.ceil(high.x) + PAD + 2 - this.lowX;
		this.tall = (int) Math.ceil(high.y) + ROOM + 3 - this.lowY;
		this.deep = (int) Math.ceil(high.z) + PAD + 2 - this.lowZ;
		this.cells = new byte[this.wide * this.tall * this.deep];
		for (Box box : boxes) {
			this.carve(pose, box, p);
		}
		for (int i = 0; i < SEATS; i++) {
			this.seats[i] = this.seat(pose.from((int) PLACES[i][0], 0.0F, 0.0F, 0.0F), new Vector3f(PLACES[i][1], PLACES[i][2], 0.0F).mul(SCALE).rotate(pose.turn[(int) PLACES[i][0]]));
		}
		Vector3f end = new Vector3f(0.0F, 51.5F, 1.0F).mul(SCALE).rotate(pose.turn[PallBody.CHEST]).add(pose.at[PallBody.CHEST]);
		this.neck = new int[] {Math.round(end.x), Math.round(end.y), Math.round(end.z)};
	}

	public static UnburiedShape get() {
		UnburiedShape made = body;
		if (made == null) {
			body = made = new UnburiedShape();
		}
		return made;
	}

	private static void corners(PallBody pose, Box box, Vector3f p, Vector3f low, Vector3f high) {
		for (int i = 0; i < 8; i++) {
			p.set((i & 1) == 0 ? box.low.x : box.high.x, (i & 2) == 0 ? box.low.y : box.high.y, (i & 4) == 0 ? box.low.z : box.high.z).mul(SCALE).rotate(pose.turn[box.bone]).add(pose.at[box.bone]);
			low.min(p);
			high.max(p);
		}
	}

	private int cell(int x, int y, int z) {
		int i = x - this.lowX, j = y - this.lowY, k = z - this.lowZ;
		return i < 0 || j < 0 || k < 0 || i >= this.wide || j >= this.tall || k >= this.deep ? -1 : (i * this.deep + k) * this.tall + j;
	}

	/** Every block whose middle is in {@code box}. */
	private void carve(PallBody pose, Box box, Vector3f p) {
		Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
		corners(pose, box, p, low, high);
		Quaternionf back = new Quaternionf(pose.turn[box.bone]).conjugate();
		for (int x = (int) Math.floor(low.x); x <= high.x; x++) {
			for (int z = (int) Math.floor(low.z); z <= high.z; z++) {
				for (int y = (int) Math.floor(low.y); y <= high.y; y++) {
					p.set(x, y, z).sub(pose.at[box.bone]).rotate(back).div(SCALE);
					if (p.x < box.low.x || p.y < box.low.y || p.z < box.low.z || p.x >= box.high.x || p.y >= box.high.y || p.z >= box.high.z) {
						continue;
					}
					int i = this.cell(x, y, z);
					float edge = Math.min(Math.min(p.x - box.low.x, box.high.x - p.x), Math.min(p.z - box.low.z, box.high.z - p.z));
					byte what = box.what;
					if (what == FLESH) {
						// ribs and sinew along it, and here and there a vein
						float winds = p.x * 0.35F + (float) Math.sin(p.y * 0.21F + box.bone) * 2.2F + p.z * 0.35F;
						what = Math.abs(winds - Math.round(winds / 5.5F) * 5.5F) < 0.22F ? RAW : box.bone == PallBody.CHEST && Math.floorMod((int) p.y, 5) < 2 ? MARROW : Math.floorMod((int) (p.y * 0.4F + p.x), 4) == 0 ? SINEW : FLESH;
					} else if (what == RAW) {
						// (cut through: wet round the outside, and a light still going in the middle of it)
						what = edge > 4.0F ? LIT : edge > 2.0F ? RAW : FLESH;
					} else if (Math.floorMod((int) p.y, 12) == 0) {
						what = RAW;
					}
					if (this.cells[i] == NONE || box.what != FLESH) {
						this.cells[i] = what;
					}
				}
			}
		}
	}

	/** A level place on the skin over there, and the block a cocoon's foot goes in. */
	private int[] seat(Vector3f bone, Vector3f off) {
		int x = Math.round(bone.x + off.x), z = Math.round(bone.z + off.z), top = this.lowY;
		for (int y = this.lowY; y < this.lowY + this.tall; y++) {
			int i = this.cell(x, y, z);
			if (i >= 0 && this.cells[i] != NONE && this.cells[i] != CLEAR) {
				top = y;
			}
		}
		for (int dx = -PAD; dx <= PAD; dx++) {
			for (int dz = -PAD; dz <= PAD; dz++) {
				boolean corner = Math.abs(dx) == PAD && Math.abs(dz) == PAD;
				for (int y = top - 3; y <= top + ROOM; y++) {
					int i = this.cell(x + dx, y, z + dz);
					if (i >= 0 && !corner) {
						this.cells[i] = y > top ? CLEAR : y == top ? MARROW : this.cells[i] == NONE || this.cells[i] == CLEAR ? SINEW : this.cells[i];
					}
				}
			}
		}
		return new int[] {x, top + 1, z};
	}

	// ---------------------------------------------------------------- in the land

	/** Which way round it lies there ({@code quarter} turns), and back. */
	private static int[] turned(int[] at, int quarter) {
		return switch (quarter & 3) {
			case 1 -> new int[] {-at[2], at[1], at[0]};
			case 2 -> new int[] {-at[0], at[1], -at[2]};
			case 3 -> new int[] {at[2], at[1], -at[0]};
			default -> at.clone();
		};
	}

	int[] seat(int i, int quarter) {
		return turned(this.seats[i], quarter);
	}

	int[] neck(int quarter) {
		return turned(this.neck, quarter);
	}

	/** How far from its hips any of it is, along the ground. */
	int reach() {
		return Math.max(Math.max(-this.lowX, this.lowX + this.wide), Math.max(-this.lowZ, this.lowZ + this.deep));
	}

	/** What of it is over {@code x}, {@code z} from its hips (at {@code hips} high), into {@code out}: {@link ReefShape}'s numbers, from {@code bottom} up. */
	void lay(int x, int z, int quarter, int hips, int bottom, byte[] out) {
		int[] at = turned(new int[] {x, 0, z}, -quarter);
		int i = this.cell(at[0], this.lowY, at[2]);
		if (i < 0) {
			return;
		}
		for (int j = 0; j < this.tall; j++) {
			int y = this.lowY + j + hips - bottom;
			byte what = this.cells[i + j];
			if (what > CLEAR && y > 0 && y < out.length) {
				out[y] = switch (what) {
					case FLESH -> ReefShape.PALE;
					case SINEW -> ReefShape.SINEW;
					case PLATE -> ReefShape.LIVING;
					case RAW -> ReefShape.VEIN;
					case LIT -> ReefShape.LIT;
					default -> ReefShape.MARROW;
				};
			}
		}
	}

	/** (What {@code tools/unburied_look.py} draws) Every block of it that shows: {@code x y z what}. And its seats and its neck. */
	public static void main(String[] args) {
		UnburiedShape shape = get();
		StringBuilder out = new StringBuilder();
		int many = 0;
		for (int x = shape.lowX; x < shape.lowX + shape.wide; x++) {
			for (int z = shape.lowZ; z < shape.lowZ + shape.deep; z++) {
				for (int y = shape.lowY; y < shape.lowY + shape.tall; y++) {
					byte what = shape.cells[shape.cell(x, y, z)];
					if (what <= CLEAR) {
						continue;
					}
					many++;
					boolean shows = false;
					for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
						int i = shape.cell(x + d[0], y + d[1], z + d[2]);
						shows |= i < 0 || shape.cells[i] <= CLEAR;
					}
					if (shows) {
						out.append(x).append(' ').append(y).append(' ').append(z).append(' ').append(what).append('\n');
					}
				}
			}
		}
		System.out.print(out);
		for (int[] seat : shape.seats) {
			System.out.println("seat " + seat[0] + " " + seat[1] + " " + seat[2]);
		}
		System.out.println("neck " + shape.neck[0] + " " + shape.neck[1] + " " + shape.neck[2]);
		System.out.println("blocks " + many + " of " + shape.wide + "x" + shape.tall + "x" + shape.deep + " from " + shape.lowX + " " + shape.lowY + " " + shape.lowZ);
	}
}
