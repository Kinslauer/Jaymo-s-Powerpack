package vn.taczdof.limb;

import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.pojo.model.BonesItem;
import com.tacz.guns.client.resource.pojo.model.CubesItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The shared jam clear, drawn on any TaCZ gun's first-person model (Andy's gun jam picks, 2026-12-18, after the Tarkov clip
 * he sent): the gun cants towards you, the off hand comes up to the charging handle (a pistol's slide, from over the top;
 * a pump, a bolt or a revolver's hammer on guns worked by hand) and racks it back, the gun's bolt riding back with it, and
 * the gun rights itself. A feed jam drops the magazine first, racks twice, and pushes the magazine back in.
 * <p>
 * Everything is added on top of what the gun's own animation set this frame (TaCZ clears it after each draw), in the
 * model's own space: the root turned about the middle of the gun, the left hand's and the moving parts' offsets. The same
 * sums are in {@code tools/tacz_preview.py} ({@code jam_<kind>@<share>}), which draws the pose renders.
 */
public final class JamPose {
	/** How far the gun cants about its length (degrees), and how far it turns its side to you. */
	static final float CANT = 38.0F, TURN = 14.0F;
	/** How far a rack pulls back, as a share of the gun from muzzle to grip, and its least and most (blocks). */
	static final float TRAVEL_SHARE = 0.12F, TRAVEL_MIN = 0.02F, TRAVEL_MAX = 0.1F;
	/** A pistol's slide is taken from above it (blocks), and a dropped magazine hangs this far below (blocks). */
	static final float OVER_TOP = 0.035F, MAG_DROP = 0.2F;
	/** How far back up the arm its shoulder is from the fist (blocks): the arm keeps reaching back to it as the gun cants. */
	static final float SHOULDER = 0.6F;
	/** How the gun is worked: a long gun's handle, a pistol's slide from over the top, a pump pulled back where it's held. */
	public static final int RIFLE = 0, PISTOL = 1, PUMP = 2;

	/** The part racked, best first: a charging handle, a slide, a pump, a bolt, a revolver's hammer. */
	static final Pattern[] RACK = {
		Pattern.compile("^(?!.*carry).*(charg|pull_handle|bolthandle|bolt_pull|^handle$|_handle$).*"),
		Pattern.compile("^slide$"), Pattern.compile("^(?!.*(release|lock)).*slide.*"),
		Pattern.compile("^pump$|.*_pump$"),
		Pattern.compile("^bolt$"), Pattern.compile("^(?!.*(release|cover|rotate|fix|in_bolt)).*bolt.*"),
		Pattern.compile("^hammer$")};

	private static final Map<BedrockGunModel, Parts> PARTS = new WeakHashMap<>();

	private JamPose() {
	}

	/** The parts of a gun's model the clear moves, looked up once a model. */
	record Parts(@Nullable BedrockPart hand, @Nullable BedrockPart grip, @Nullable BedrockPart muzzle, @Nullable BedrockPart rack,
		@Nullable BedrockPart bolt, @Nullable BedrockPart mag) {
	}

	static Parts parts(BedrockGunModel model) {
		return PARTS.computeIfAbsent(model, m -> {
			List<String> names = new ArrayList<>(m.getIndexBones().keySet());
			String rack = null;
			for (Pattern p : RACK) {
				for (String n : names) {
					if (p.matcher(n.toLowerCase(Locale.ROOT)).matches()) {
						rack = n;
						break;
					}
				}
				if (rack != null) {
					break;
				}
			}
			BedrockPart rackPart = rack == null ? null : m.getNode(rack);
			BedrockPart bolt = null;
			for (String n : names) {
				if (n.equalsIgnoreCase("bolt") && !n.equals(rack)) {
					bolt = m.getNode(n);
				}
			}
			// a bolt inside the racked part (or holding it) moves with it already
			if (bolt != null && rackPart != null && (inside(bolt, rackPart) || inside(rackPart, bolt))) {
				bolt = null;
			}
			BedrockPart muzzle = m.getNode("muzzle_pos");
			if (muzzle == null) {
				muzzle = m.getNode("muzzle_flash");
			}
			return new Parts(m.getNode("lefthand_pos"), m.getNode("righthand_pos"), muzzle, rackPart, bolt, m.getNode("magazine"));
		});
	}

	private static boolean inside(BedrockPart part, BedrockPart in) {
		for (BedrockPart p = part.getParent(); p != null; p = p.getParent()) {
			if (p == in) {
				return true;
			}
		}
		return false;
	}

	/** How far along each piece of the clear is at {@code t} (0 to 1 of the whole), for a jam of {@code kind}. */
	public record Phases(float cant, float reachRack, float reachMag, float rack, float drop, boolean magHidden) {
		public static Phases at(int kind, float t) {
			if (kind == Jams.FEED) {
				float reachMag = Math.max(bump(t, 0.10F, 0.20F, 0.30F, 0.36F), bump(t, 0.62F, 0.70F, 0.82F, 0.90F));
				float reachRack = bump(t, 0.30F, 0.38F, 0.62F, 0.70F);
				float drop = bump(t, 0.20F, 0.30F, 0.72F, 0.82F);
				float rack = bump(t, 0.40F, 0.46F, 0.48F, 0.53F) + bump(t, 0.54F, 0.59F, 0.60F, 0.65F);
				return new Phases(bump(t, 0.0F, 0.12F, 0.88F, 1.0F), reachRack, reachMag, rack, drop, drop > 0.98F && reachRack > 0.5F);
			}
			return new Phases(bump(t, 0.0F, 0.2F, 0.8F, 1.0F), bump(t, 0.15F, 0.32F, 0.62F, 0.8F), 0.0F,
				bump(t, 0.36F, 0.47F, 0.5F, 0.6F), 0.0F, false);
		}
	}

	/** 0 before {@code a}, easing up to 1 by {@code b}, held to {@code c}, easing back to 0 by {@code d}. */
	static float bump(float t, float a, float b, float c, float d) {
		return ease(t, a, b) * (1.0F - ease(t, c, d));
	}

	static float ease(float t, float a, float b) {
		if (t <= a) {
			return 0.0F;
		}
		if (t >= b) {
			return 1.0F;
		}
		float x = (t - a) / (b - a);
		return x * x * (3.0F - 2.0F * x);
	}

	/** {@code model}'s clear at {@code t} (0 to 1) for a jam of {@code kind}, added to this frame's pose; {@code style} RIFLE, PISTOL or PUMP. */
	public static void apply(BedrockGunModel model, int kind, float t, int style) {
		BedrockPart root = model.getRootNode();
		Parts parts = parts(model);
		if (root == null || parts.hand == null || parts.grip == null) {
			return;
		}
		Phases ph = Phases.at(kind, t);
		Vector3f grip = pos(root, parts.grip), hand = chain(root, parts.hand).transformPosition(fist(false));
		Vector3f shoulder = shoulder(root, parts.hand, false);
		Vector3f gripFist = chain(root, parts.grip).transformPosition(fist(true));
		Vector3f gripShoulder = shoulder(root, parts.grip, true);
		Vector3f muzzle = parts.muzzle != null ? pos(root, parts.muzzle) : new Vector3f(grip).add(0.0F, 0.0F, -0.5F);
		Vector3f up = new Vector3f(0.0F, -1.0F, 0.0F);
		// along the gun, level (a pistol's grip sits below its muzzle)
		Vector3f back = new Vector3f(grip).sub(muzzle);
		float length = back.length();
		back.sub(new Vector3f(up).mul(back.dot(up)));
		if (length < 1.0E-4F || back.lengthSquared() < 1.0E-8F) {
			return;
		}
		back.normalize();
		float travel = Math.clamp(length * TRAVEL_SHARE, TRAVEL_MIN, TRAVEL_MAX);

		// the moving parts back, and where the hand takes hold of them
		Vector3f pull = new Vector3f(back).mul(travel * ph.rack);
		Vector3f hold;
		if (parts.rack != null && style == PUMP) {
			// the hand is on the pump already: it pulls it back
			hold = new Vector3f(hand).add(pull);
			nudge(root, parts.rack, pull);
		} else if (parts.rack != null) {
			hold = middle(model, root, parts.rack).add(pull);
			nudge(root, parts.rack, pull);
			// a pistol's slide from over the top, a charging handle or bolt from just above
			hold.add(new Vector3f(up).mul(OVER_TOP * (style == PISTOL ? 1.0F : 0.5F)));
		} else {
			// nothing to rack in the model: the hand goes over the top of the gun between the hands
			hold = new Vector3f(grip).add(hand).mul(0.5F).add(new Vector3f(up).mul(OVER_TOP)).add(pull);
		}
		if (parts.bolt != null) {
			nudge(root, parts.bolt, pull);
		}
		Vector3f dropped = new Vector3f(up).mul(-MAG_DROP * ph.drop);
		Vector3f magAt = parts.mag != null ? middle(model, root, parts.mag).add(dropped) : new Vector3f(hand).add(dropped);
		if (parts.mag != null) {
			nudge(root, parts.mag, dropped);
			if (ph.magHidden) {
				parts.mag.xScale = parts.mag.yScale = parts.mag.zScale = 0.0F;
			}
		}
		// the hand: from where the gun's animation has it to the handle (or the magazine)
		Vector3f move = new Vector3f(hold).sub(hand).mul(ph.reachRack).add(new Vector3f(magAt).sub(hand).mul(ph.reachMag));
		nudge(root, parts.hand, move);

		// the cant, about the middle of the gun
		Quaternionf q = new Quaternionf().rotateAxis((float) Math.toRadians(CANT * ph.cant), back.x, back.y, back.z)
			.premul(new Quaternionf().rotateAxis((float) Math.toRadians(TURN * ph.cant), up.x, up.y, up.z));
		Vector3f centre = new Vector3f(grip).add(muzzle).mul(0.5F);

		// both arms still reach back to their shoulders, which don't cant with the gun
		aim(root, parts.hand, false, new Vector3f(hand).add(move), shoulder, q, centre);
		aim(root, parts.grip, true, gripFist, gripShoulder, q, centre);

		if (ph.cant > 0.0F) {
			Vector3f turned = q.transform(new Vector3f(centre));
			Vector3f shift = new Vector3f(centre).sub(turned);
			own(root).transform(shift);
			root.offsetX += shift.x;
			root.offsetY += shift.y;
			root.offsetZ += shift.z;
			root.additionalQuaternion.mul(q);
		}
	}

	/**
	 * A point on the middle line of the first-person arm drawn on a hand part ({@code lefthand_pos}, {@code righthand_pos}),
	 * {@code along} pixels down it: TaCZ draws the player's own arm there as vanilla draws a hand (AvatarRenderer.renderHand:
	 * the arm's pivot 5 and 2 pixels off, turned 0.1 about z), turned over. The fist is 9 down, the arm's top -2.
	 */
	static Vector3f armPoint(boolean right, float along) {
		float side = right ? -1.0F : 1.0F;
		return new Matrix4f().rotateZ((float) Math.PI).translate(side * 5.0F / 16.0F, 2.0F / 16.0F, 0.0F).rotateZ(-0.1F * side)
			.transformPosition(new Vector3f(side / 16.0F, along / 16.0F, 0.0F));
	}

	static Vector3f fist(boolean right) {
		return armPoint(right, 9.0F);
	}

	/** Where the arm on {@code hand} comes from, {@link #SHOULDER} back up it from the fist, in the root's space. */
	static Vector3f shoulder(BedrockPart root, BedrockPart hand, boolean right) {
		Matrix4f m = chain(root, hand);
		Vector3f fist = m.transformPosition(fist(right));
		Vector3f arm = m.transformPosition(armPoint(right, -2.0F)).sub(fist).normalize();
		return arm.mul(SHOULDER).add(fist);
	}

	/**
	 * The arm on {@code hand} turned about its fist so it still reaches back to {@code shoulder} once the gun is canted by
	 * {@code q} about {@code centre} (the shoulder doesn't cant with it), and its fist put at {@code target} (before the cant).
	 */
	static void aim(BedrockPart root, BedrockPart hand, boolean right, Vector3f target, Vector3f shoulder, Quaternionf q, Vector3f centre) {
		Matrix4f m = chain(root, hand);
		Vector3f fist = m.transformPosition(fist(right));
		Vector3f arm = m.transformPosition(armPoint(right, -2.0F)).sub(fist).normalize();
		Vector3f seen = q.transform(new Vector3f(target).sub(centre)).add(centre);
		Vector3f want = new Quaternionf(q).conjugate().transform(new Vector3f(shoulder).sub(seen));
		if (want.lengthSquared() < 1.0E-8F) {
			return;
		}
		Quaternionf r = new Quaternionf().rotationTo(arm, want.normalize());
		Quaternionf node = m.get3x3(new Matrix3f()).getNormalizedRotation(new Quaternionf());
		// r is in the root's space; as a turn after the part's own: node^-1 * r * node
		hand.additionalQuaternion.mul(new Quaternionf(node).conjugate().mul(r).mul(node));
		nudge(root, hand, new Vector3f(target).sub(chain(root, hand).transformPosition(fist(right))));
	}

	/** {@code part} moved by {@code by} (in the root's space), through its parent's turn. */
	static void nudge(BedrockPart root, BedrockPart part, Vector3f by) {
		if (by.lengthSquared() < 1.0E-10F) {
			return;
		}
		Vector3f local = new Vector3f(by);
		BedrockPart parent = part.getParent();
		if (parent != null && parent != root) {
			Matrix3f turn = new Matrix3f();
			chain(root, parent).get3x3(turn);
			turn.invert().transform(local);
		}
		part.offsetX += local.x;
		part.offsetY += local.y;
		part.offsetZ += local.z;
	}

	/**
	 * The middle of what {@code part} and the parts under it draw (as the model file has them), in the root's space: a
	 * part's pivot needn't be anywhere near its cubes. Its pivot if it draws nothing.
	 */
	static Vector3f middle(BedrockGunModel model, BedrockPart root, BedrockPart part) {
		float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		java.util.ArrayDeque<BedrockPart> todo = new java.util.ArrayDeque<>();
		todo.add(part);
		while (!todo.isEmpty()) {
			BedrockPart p = todo.pop();
			todo.addAll(p.children);
			BonesItem bone = model.getBone(p.name);
			if (bone == null || bone.getCubes() == null) {
				continue;
			}
			for (CubesItem cube : bone.getCubes()) {
				List<Float> o = cube.getOrigin(), size = cube.getSize();
				if (o == null || size == null || o.size() < 3 || size.size() < 3) {
					continue;
				}
				for (int i = 0; i < 3; i++) {
					lo[i] = Math.min(lo[i], o.get(i));
					hi[i] = Math.max(hi[i], o.get(i) + size.get(i));
				}
			}
		}
		BonesItem own = model.getBone(part.name);
		if (lo[0] > hi[0] || own == null || own.getPivot() == null || own.getPivot().size() < 3) {
			return pos(root, part);
		}
		List<Float> pivot = own.getPivot();
		Vector3f c = new Vector3f(((lo[0] + hi[0]) * 0.5F - pivot.get(0)) / 16.0F, (pivot.get(1) - (lo[1] + hi[1]) * 0.5F) / 16.0F,
			((lo[2] + hi[2]) * 0.5F - pivot.get(2)) / 16.0F);
		return chain(root, part).transformPosition(c);
	}

	/** Where {@code part}'s origin is, in the root's space (before the root's own turn). */
	static Vector3f pos(BedrockPart root, BedrockPart part) {
		return chain(root, part).transformPosition(new Vector3f());
	}

	/** From the root's space to {@code part}'s (the root itself left out). */
	static Matrix4f chain(BedrockPart root, BedrockPart part) {
		List<BedrockPart> path = new ArrayList<>();
		for (BedrockPart p = part; p != null && p != root; p = p.getParent()) {
			path.add(p);
		}
		Matrix4f m = new Matrix4f();
		for (int i = path.size() - 1; i >= 0; i--) {
			BedrockPart p = path.get(i);
			m.translate(p.offsetX, p.offsetY, p.offsetZ);
			m.translate(p.x / 16.0F, p.y / 16.0F, p.z / 16.0F);
			m.rotateZ(p.zRot).rotateY(p.yRot).rotateX(p.xRot);
			m.rotate(p.additionalQuaternion);
			m.scale(p.xScale, p.yScale, p.zScale);
		}
		return m;
	}

	/** The root's own turn (its rotation and what's been added to it), as its offset is applied in its parent. */
	static Matrix3f own(BedrockPart root) {
		return new Matrix3f().rotateZ(root.zRot).rotateY(root.yRot).rotateX(root.xRot).rotate(root.additionalQuaternion);
	}
}
