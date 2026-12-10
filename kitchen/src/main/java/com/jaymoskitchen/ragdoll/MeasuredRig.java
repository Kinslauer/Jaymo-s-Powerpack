package com.jaymoskitchen.ragdoll;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * A body's true parts, measured from its model: the trunk's size and place, the head's and where it hangs from, and
 * each limb's joint, thickness and reach. Read from {@code jaymoskitchen/ragdoll/measured_rigs.txt}, which holds the
 * vanilla bodies Frostfleee measured for Ragdoll Deaths (MIT, see LICENSE_ragdoll_deaths), turned into our body space
 * by tools/ragdoll_rigs/convert_rigs.py (feet at y = 0, facing +Z, its right toward -X). A rig built from one
 * ({@link RagdollRig#of(RagdollRig.Shape, float, float, String)}) has its joints, limbs and trunk where the model has
 * them, in place of one of the shapes guessed from the standing size alone. Nothing here touches Minecraft, so the
 * ragdoll checks can read it too.
 */
public final class MeasuredRig {
	/** A box: its middle, its half sizes. */
	public record Box(float cx, float cy, float cz, float hx, float hy, float hz, float mass) {
	}

	/** A limb as it hangs: the joint it swings from, half its thickness across and front to back, its reach below and above. */
	public record Limb(float px, float py, float pz, float hx, float hz, float reach, float over, float mass) {
	}

	public final String id;
	public final float width, height;
	public final RagdollRig.Shape shape;
	public final Box trunk;
	/** The head, and its joint (the neck); null when the body has none. */
	public final Box head;
	public final float neckX, neckY, neckZ;
	/**
	 * A person's right arm, left arm, right leg, left leg (the arms null when the model's arms aren't limbs, an illager's
	 * crossed ones), or a beast's front right, front left, back right, back left legs.
	 */
	public final Limb[] limbs;

	private MeasuredRig(String id, float width, float height, RagdollRig.Shape shape, Box trunk, Box head, float[] neck,
		Limb[] limbs) {
		this.id = id;
		this.width = width;
		this.height = height;
		this.shape = shape;
		this.trunk = trunk;
		this.head = head;
		this.neckX = neck[0];
		this.neckY = neck[1];
		this.neckZ = neck[2];
		this.limbs = limbs;
	}

	private static final String FILE = "/jaymoskitchen/ragdoll/measured_rigs.txt";
	private static volatile Map<String, MeasuredRig> all;
	/**
	 * Bodies measured in play from their models (modded and GeckoLib mobs, see {@link ModelMeasure} and
	 * {@link LearnedRigs}): the server's, and on a client what the server sent it.
	 */
	private static final Map<String, MeasuredRig> LEARNED = new java.util.concurrent.ConcurrentHashMap<>();

	/** The measured body by id ("minecraft:cow", "minecraft:cow#baby"), or null. */
	public static MeasuredRig get(String id) {
		if (id == null) {
			return null;
		}
		MeasuredRig rig = all().get(id);
		return rig != null ? rig : LEARNED.get(id);
	}

	/** Whether a body of this id is measured already, beforehand or in play. */
	public static boolean known(String id) {
		return get(id) != null;
	}

	/**
	 * Keeps a body measured in play ({@link ModelMeasure#measure}'s line); false when the line doesn't read, or the mob was
	 * measured beforehand (those win).
	 */
	public static boolean learn(String line) {
		MeasuredRig rig = line == null ? null : parse(line.trim());
		if (rig == null || all().containsKey(rig.id)) {
			return false;
		}
		LEARNED.put(rig.id, rig);
		return true;
	}

	/** Forgets the bodies measured in play (leaving a server). */
	public static void forgetLearned() {
		LEARNED.clear();
	}

	/**
	 * Which measured body fits a mob of this type and standing size, given the shape it gets: its baby's for one much
	 * smaller than the measured grown one, when there is one; null if none was measured or it isn't of that shape.
	 */
	public static String fit(String typeId, float width, float height, RagdollRig.Shape shape) {
		MeasuredRig grown = get(typeId);
		if (grown == null) {
			return null;
		}
		MeasuredRig baby = get(typeId + "#baby");
		MeasuredRig pick = baby != null && height < grown.height * 0.75F ? baby : grown;
		return pick.shape == shape ? pick.id : null;
	}

	static Map<String, MeasuredRig> all() {
		Map<String, MeasuredRig> loaded = all;
		if (loaded == null) {
			loaded = new HashMap<>();
			try (InputStream in = MeasuredRig.class.getResourceAsStream(FILE)) {
				if (in != null) {
					read(in, loaded);
				}
			} catch (IOException | RuntimeException e) {
				// (a body then gets its guessed shape, as it always did)
			}
			all = loaded;
		}
		return loaded;
	}

	/** Reads measured bodies from {@code in} in place of the built-in ones (the ragdoll checks, which run without the jar). */
	public static void load(InputStream in) throws IOException {
		Map<String, MeasuredRig> loaded = new HashMap<>();
		read(in, loaded);
		all = loaded;
	}

	private static void read(InputStream in, Map<String, MeasuredRig> into) throws IOException {
		BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
		for (String line = reader.readLine(); line != null; line = reader.readLine()) {
			line = line.trim();
			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}
			MeasuredRig rig = parse(line);
			if (rig != null) {
				into.put(rig.id, rig);
			}
		}
	}

	static MeasuredRig parse(String line) {
		String[] groups = line.split("\\|");
		if (groups.length < 5) {
			return null;
		}
		try {
			String id = groups[0].trim();
			float width = Float.parseFloat(groups[1].trim()), height = Float.parseFloat(groups[2].trim());
			if (!(width > 0.0F && width < 64.0F && height > 0.0F && height < 64.0F)) {
				return null;
			}
			RagdollRig.Shape shape = RagdollRig.Shape.valueOf(groups[3].trim());
			Box trunk = null, head = null;
			float[] neck = new float[3];
			Limb[] limbs = new Limb[4];
			String[] names = shape == RagdollRig.Shape.HUMANOID ? new String[] {"RA", "LA", "RL", "LL"}
				: new String[] {"FR", "FL", "BR", "BL"};
			for (int g = 4; g < groups.length; g++) {
				String[] t = groups[g].trim().split("\\s+");
				float[] v = new float[t.length - 1];
				for (int i = 1; i < t.length; i++) {
					v[i - 1] = Float.parseFloat(t[i]);
					if (!Float.isFinite(v[i - 1])) {
						return null;
					}
				}
				switch (t[0]) {
					case "T" -> trunk = new Box(v[0], v[1], v[2], v[3], v[4], v[5], v[6]);
					case "H" -> {
						head = new Box(v[0], v[1], v[2], v[3], v[4], v[5], v[9]);
						neck = new float[] {v[6], v[7], v[8]};
					}
					default -> {
						for (int i = 0; i < 4; i++) {
							if (names[i].equals(t[0])) {
								limbs[i] = new Limb(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]);
							}
						}
					}
				}
			}
			int legs = shape == RagdollRig.Shape.HUMANOID ? 2 : 0;
			for (int i = legs; i < 4; i++) {
				if (limbs[i] == null) {
					return null;
				}
			}
			if (trunk == null || (shape != RagdollRig.Shape.HUMANOID && shape != RagdollRig.Shape.QUADRUPED)
				|| (shape == RagdollRig.Shape.HUMANOID && (head == null || (limbs[0] == null) != (limbs[1] == null)))) {
				return null;
			}
			return new MeasuredRig(id, width, height, shape, trunk, head, neck, limbs);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
