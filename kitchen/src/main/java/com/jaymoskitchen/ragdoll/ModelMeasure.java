package com.jaymoskitchen.ragdoll;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Measures a body from its model's parts, for mobs nobody measured beforehand (modded ones, GeckoLib ones): the trunk,
 * the head and where it hangs from, and each limb's joint, thickness and reach, as one {@link MeasuredRig} line. A
 * client that draws the mob reads its model (see {@code client/ragdoll/RigMeasure}) and hands the parts here; the server
 * keeps the line ({@link LearnedRigs}) and builds that mob's bodies from it from then on.
 * <p>
 * Parts are told apart by their names, as Ragdoll Deaths' JointNames does (Frostfleee, MIT, see LICENSE_ragdoll_deaths):
 * {@code head}, {@code body}, {@code right_arm}, {@code left_hind_leg}... GeckoLib's names are split the same way at
 * their capitals ({@code leftArm}, {@code LegFrontRight}, {@code armR}). A part with no such name (an ear, a jaw, a
 * pouch, a foot) is weighed with the part it hangs from; a limb inside a limb (a shin in a leg) is the same limb.
 * Nothing here touches Minecraft, so the ragdoll checks can measure a model too.
 */
public final class ModelMeasure {
	private ModelMeasure() {
	}

	/**
	 * A model part, in the mob's own space at rest (blocks, feet at y = 0, facing +Z, its right toward -X), at the
	 * model's own size: {@code parent} is the index of the part it hangs from (-1 at the top), {@code pivot} where it
	 * turns, {@code box} its own boxes' bounds (min x, y, z, max x, y, z), or null when it has none.
	 */
	public record Part(String name, int parent, float px, float py, float pz, float[] box) {
	}

	enum Role {
		HEAD, BODY, NECK, ARM, LEG, FRONT_LEG, HIND_LEG, MID_LEG, WING, TAIL, TENTACLE, FIN;

		boolean limb() {
			return this == ARM || leg();
		}

		boolean leg() {
			return this == LEG || this == FRONT_LEG || this == HIND_LEG || this == MID_LEG;
		}
	}

	/** The name cut into lower-case words: at underscores, dots, digits and capitals ({@code leftArm2} → left, arm). */
	static String[] words(String name) {
		List<String> out = new ArrayList<>();
		StringBuilder word = new StringBuilder();
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			boolean cut = !Character.isLetter(c);
			boolean upper = Character.isUpperCase(c);
			if (cut || upper && word.length() > 0 && !Character.isUpperCase(word.charAt(word.length() - 1))) {
				if (word.length() > 0) {
					out.add(word.toString().toLowerCase(Locale.ROOT));
					word.setLength(0);
				}
			}
			if (!cut) {
				word.append(c);
			}
		}
		if (word.length() > 0) {
			out.add(word.toString().toLowerCase(Locale.ROOT));
		}
		return out.toArray(new String[0]);
	}

	/** What a part is, by its name; null for anything that isn't a body, head, neck, limb, wing, tail or fin. */
	static Role role(String name) {
		String[] words = words(name);
		boolean front = false, hind = false, middle = false;
		Role found = null;
		for (String w : words) {
			switch (w) {
				case "front", "fore" -> front = true;
				case "hind", "back", "rear" -> hind = true;
				case "mid", "middle" -> middle = true;
				default -> {
				}
			}
			Role role = switch (w) {
				case "head", "skull" -> Role.HEAD;
				case "neck" -> Role.NECK;
				case "body", "torso", "chest", "belly", "abdomen", "pelvis", "hips", "waist", "stomach", "thorax" -> Role.BODY;
				case "arm", "arms", "forearm" -> Role.ARM;
				case "leg", "legs", "thigh", "foreleg" -> Role.LEG;
				case "wing", "wings" -> Role.WING;
				case "tail" -> Role.TAIL;
				case "tentacle" -> Role.TENTACLE;
				case "fin" -> Role.FIN;
				default -> null;
			};
			if (role != null && (found == null || rank(role) > rank(found))) {
				found = role;
			}
		}
		if (found == Role.LEG) {
			return middle ? Role.MID_LEG : front ? Role.FRONT_LEG : hind ? Role.HIND_LEG : Role.LEG;
		}
		if (found == Role.ARM && words.length > 0 && words[0].equals("fore")) {
			// (a "foreArm" hangs in an arm: still the arm)
			return Role.ARM;
		}
		return found;
	}

	/** A player's and a zombie's second skin, drawn just outside the parts they cover. */
	private static final java.util.Set<String> SECOND_SKIN = java.util.Set.of("hat", "jacket", "left_sleeve", "right_sleeve",
		"left_pants", "right_pants");

	/** Whether a part by this name is drawn hanging straight on a ragdoll (a head or a limb): measured so too. */
	public static boolean hangsStraight(String name) {
		Role role = role(name);
		return role != null && (role == Role.HEAD || role.limb());
	}

	/** In a name such as {@code tail_fin} or {@code head_neck} the narrower part wins. */
	private static int rank(Role role) {
		return switch (role) {
			case FIN, TENTACLE -> 5;
			case WING -> 4;
			case ARM, LEG, FRONT_LEG, HIND_LEG, MID_LEG -> 3;
			case TAIL, HEAD, NECK -> 2;
			case BODY -> 1;
		};
	}

	/** -1 for a part named right, 1 for left, 0 for neither ({@code armR}, {@code legL} count). */
	static int side(String name) {
		String[] words = words(name);
		for (String w : words) {
			if (w.equals("right") || w.equals("r")) {
				return -1;
			}
			if (w.equals("left") || w.equals("l")) {
				return 1;
			}
		}
		// "rightarm" and the like, run together
		String lower = name.toLowerCase(Locale.ROOT);
		if (lower.startsWith("right") || lower.endsWith("right")) {
			return -1;
		}
		if (lower.startsWith("left") || lower.endsWith("left")) {
			return 1;
		}
		return 0;
	}

	/** One measured piece of the body: a structural part and everything hanging from it that isn't one. */
	private static final class Piece {
		final int part;
		final Role role;
		final float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		int side;

		Piece(int part, Role role) {
			this.part = part;
			this.role = role;
		}

		boolean empty() {
			return box[0] > box[3];
		}

		void grow(float[] b) {
			for (int i = 0; i < 3; i++) {
				box[i] = Math.min(box[i], b[i]);
				box[i + 3] = Math.max(box[i + 3], b[i + 3]);
			}
		}

		float cx() {
			return (box[0] + box[3]) * 0.5F;
		}

		float cy() {
			return (box[1] + box[4]) * 0.5F;
		}

		float cz() {
			return (box[2] + box[5]) * 0.5F;
		}

		float volume() {
			return empty() ? 0.0F : (box[3] - box[0]) * (box[4] - box[1]) * (box[5] - box[2]);
		}
	}

	/**
	 * The {@link MeasuredRig} line for a body of {@code shape} ({@link RagdollRig.Shape#HUMANOID} or
	 * {@link RagdollRig.Shape#QUADRUPED}) from {@code parts}, or null when the model isn't built like one: a person needs
	 * a body, a head and a right and a left leg (arms if it has them, one a side); a beast a body and two front and two
	 * hind legs. {@code width} and {@code height}: the mob's standing size at the model's own size (its size over how much
	 * bigger its renderer draws it).
	 */
	public static String measure(String id, float width, float height, RagdollRig.Shape shape, List<Part> parts) {
		if (shape != RagdollRig.Shape.HUMANOID && shape != RagdollRig.Shape.QUADRUPED || parts.isEmpty() || !(width > 0.0F) || !(height > 0.0F)) {
			return null;
		}
		int n = parts.size();
		Role[] roles = new Role[n];
		for (int i = 0; i < n; i++) {
			roles[i] = role(parts.get(i).name());
		}
		// every part's piece: the nearest structural part above it (itself included), a limb in a like limb folded into it
		Piece[] owner = new Piece[n];
		List<Piece> pieces = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			int parent = parts.get(i).parent();
			if (parent >= i) {
				return null;
			}
			Piece above = parent < 0 ? null : owner[parent];
			Role role = roles[i];
			if (role == null || role == Role.NECK) {
				owner[i] = above;
			} else if (above != null && same(above.role, role)) {
				owner[i] = above;
			} else {
				Piece piece = new Piece(i, role);
				int side = side(parts.get(i).name());
				piece.side = side != 0 ? side : above != null && above.role.limb() ? above.side : 0;
				pieces.add(piece);
				owner[i] = piece;
			}
		}
		for (int i = 0; i < n; i++) {
			float[] box = parts.get(i).box();
			if (SECOND_SKIN.contains(parts.get(i).name())) {
				// a hat, a jacket, sleeves: drawn a little out from the body, no part of its size
				continue;
			}
			if (owner[i] != null && box != null && box.length == 6 && box[0] <= box[3] && box[1] <= box[4] && box[2] <= box[5]) {
				owner[i].grow(box);
			}
		}
		pieces.removeIf(Piece::empty);
		// the trunk: every body piece together (an upper and a lower body, a chest and hips)
		Piece trunk = null;
		Piece head = null;
		List<Piece> arms = new ArrayList<>(), legs = new ArrayList<>(), fronts = new ArrayList<>(), hinds = new ArrayList<>();
		float total = 0.0F;
		for (Piece p : pieces) {
			total += p.volume() * (p.role == Role.BODY ? 1.4F : 1.0F);
			switch (p.role) {
				case BODY -> {
					if (trunk == null) {
						trunk = new Piece(p.part, Role.BODY);
					}
					trunk.grow(p.box);
				}
				case HEAD -> {
					if (head == null || p.volume() > head.volume()) {
						head = p;
					}
				}
				case ARM -> arms.add(p);
				case LEG -> legs.add(p);
				case FRONT_LEG -> fronts.add(p);
				case HIND_LEG -> hinds.add(p);
				case MID_LEG -> {
					return null;
				}
				default -> {
				}
			}
		}
		if (trunk == null || !(total > 0.0F)) {
			return null;
		}
		// the head goes in front: a model drawn facing the other way is turned round
		boolean turn = head != null && head.cz() < trunk.cz() - 0.01F;
		if (turn) {
			for (Piece p : pieces) {
				turn(p.box);
			}
			turn(trunk.box);
		}
		Piece[] limbs;
		if (shape == RagdollRig.Shape.HUMANOID) {
			if (head == null || !fronts.isEmpty()) {
				return null;
			}
			List<Piece> walk = legs.isEmpty() ? hinds : legs;
			Piece[] pair = pair(walk, turn);
			if (pair == null) {
				return null;
			}
			Piece[] reach = arms.isEmpty() ? new Piece[2] : pair(arms, turn);
			if (reach == null) {
				return null;
			}
			limbs = new Piece[] {reach[0], reach[1], pair[0], pair[1]};
		} else {
			List<Piece> front = fronts, hind = hinds;
			if (front.isEmpty() && hind.isEmpty()) {
				if (arms.size() == 2 && legs.size() == 2) {
					// (some GeckoLib beasts call their front legs arms)
					front = arms;
					hind = legs;
				} else if (legs.size() == 4 && arms.isEmpty()) {
					List<Piece> sorted = new ArrayList<>(legs);
					sorted.sort((a, b) -> Float.compare(b.cz(), a.cz()));
					front = sorted.subList(0, 2);
					hind = sorted.subList(2, 4);
				}
			} else if (front.size() == 2 && hind.isEmpty() && legs.size() == 2) {
				hind = legs;
			} else if (hind.size() == 2 && front.isEmpty() && legs.size() == 2) {
				front = legs;
			}
			Piece[] f = pair(front, turn), h = pair(hind, turn);
			if (f == null || h == null) {
				return null;
			}
			limbs = new Piece[] {f[0], f[1], h[0], h[1]};
		}
		// the feet stand on the ground: a model drawn floating, or measured from the wrong place, is no body of ours
		float feet = Float.MAX_VALUE;
		for (int l = 2; l < 4; l++) {
			feet = Math.min(feet, limbs[l].box[1]);
		}
		if (shape == RagdollRig.Shape.QUADRUPED) {
			feet = Math.min(feet, Math.min(limbs[0].box[1], limbs[1].box[1]));
		}
		float tall = Math.max(trunk.box[4], head != null ? head.box[4] : trunk.box[4]);
		if (Math.abs(feet) > Math.max(0.2F, tall * 0.2F) || tall < 0.1F || tall > height * 3.0F + 1.0F) {
			return null;
		}
		StringBuilder line = new StringBuilder();
		line.append(id).append(" | ").append(fmt(width)).append(" | ").append(fmt(height)).append(" | ").append(shape.name());
		line.append(" | T ").append(fmt(trunk.cx())).append(' ').append(fmt(trunk.cy())).append(' ').append(fmt(trunk.cz()));
		line.append(' ').append(fmt(half(trunk, 0))).append(' ').append(fmt(half(trunk, 1))).append(' ').append(fmt(half(trunk, 2)));
		line.append(' ').append(fmt(trunk.volume() * 1.4F / total));
		if (head != null) {
			Part p = parts.get(head.part);
			float nx = p.px(), ny = p.py(), nz = p.pz();
			if (turn) {
				nx = -nx;
				nz = -nz;
			}
			line.append(" | H ").append(fmt(head.cx())).append(' ').append(fmt(head.cy())).append(' ').append(fmt(head.cz()));
			line.append(' ').append(fmt(half(head, 0))).append(' ').append(fmt(half(head, 1))).append(' ').append(fmt(half(head, 2)));
			line.append(' ').append(fmt(nx)).append(' ').append(fmt(ny)).append(' ').append(fmt(nz));
			line.append(' ').append(fmt(head.volume() / total));
		}
		String[] names = shape == RagdollRig.Shape.HUMANOID ? new String[] {"RA", "LA", "RL", "LL"} : new String[] {"FR", "FL", "BR", "BL"};
		for (int l = 0; l < 4; l++) {
			Piece limb = limbs[l];
			if (limb == null) {
				continue;
			}
			// hung from the joint, on the limb's own line: level with its pivot, kept within its box
			float py = Math.max(limb.box[1], Math.min(limb.box[4], parts.get(limb.part).py()));
			float reach = py - limb.box[1], over = limb.box[4] - py;
			if (reach < 0.02F) {
				return null;
			}
			line.append(" | ").append(names[l]).append(' ').append(fmt(limb.cx())).append(' ').append(fmt(py)).append(' ').append(fmt(limb.cz()));
			line.append(' ').append(fmt(half(limb, 0))).append(' ').append(fmt(half(limb, 2)));
			line.append(' ').append(fmt(reach)).append(' ').append(fmt(over)).append(' ').append(fmt(limb.volume() / total));
		}
		return line.toString();
	}

	/** Whether a part of {@code inner}'s kind inside one of {@code outer}'s is part of it (a shin in a leg, a chest in a body). */
	private static boolean same(Role outer, Role inner) {
		if (outer.leg() && inner.leg()) {
			return true;
		}
		return outer == inner && (outer == Role.ARM || outer == Role.BODY || outer == Role.HEAD || outer == Role.TAIL
			|| outer == Role.WING || outer == Role.TENTACLE || outer == Role.FIN);
	}

	/** A right and a left of {@code limbs} (right first), by name or else by where they hang; null unless exactly two. */
	private static Piece[] pair(List<Piece> limbs, boolean turned) {
		if (limbs.size() != 2) {
			return null;
		}
		Piece a = limbs.get(0), b = limbs.get(1);
		int sa = a.side, sb = b.side;
		if (sa == 0 || sb == 0 || sa == sb) {
			// by where they are: the right toward -X
			return a.cx() <= b.cx() ? new Piece[] {a, b} : new Piece[] {b, a};
		}
		Piece right = sa < 0 ? a : b, left = sa < 0 ? b : a;
		if (right.cx() > left.cx() + 0.01F) {
			// named for the other way round from where they hang (a model drawn mirrored): where they hang wins
			return new Piece[] {left, right};
		}
		return new Piece[] {right, left};
	}

	private static void turn(float[] box) {
		float x0 = -box[3], x1 = -box[0], z0 = -box[5], z1 = -box[2];
		box[0] = x0;
		box[3] = x1;
		box[2] = z0;
		box[5] = z1;
	}

	private static float half(Piece p, int axis) {
		return (p.box[axis + 3] - p.box[axis]) * 0.5F;
	}

	private static String fmt(float v) {
		if (Math.abs(v) < 1.0E-5F) {
			return "0";
		}
		String s = String.format(Locale.ROOT, "%.4f", v);
		s = s.replaceAll("0+$", "");
		return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
	}
}
