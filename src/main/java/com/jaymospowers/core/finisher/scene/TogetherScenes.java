package com.jaymospowers.core.finisher.scene;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Two players finishing someone together (Andy's picks, 2027-01-01): one lifts them, the other puts them down, and the two
 * bump fists over it. Each does their own half their own way, so a scene is made of both: how the first lifts (a hand, or
 * from further off on web lines, tendrils or the Octo Core's arms) and how the second strikes (a fist, a web slinger's heel,
 * or what's in their hand). The second comes from the right; from the left it's all played the other way round
 * ({@link Stage#left}).
 */
public final class TogetherScenes {
	/** How the first of them has hold of whoever it is, and what the second puts them down with: what the kinds are named for. */
	public enum Lift { HAND, WEB, SUIT, ARMS }

	public enum Strike { FIST, HEEL, WEAPON }

	/** The ticks of it: taken hold of, struck out of the air, on the floor, and the two fists meeting. */
	public static final int HELD = 7, STRUCK = 27, DOWN = 31, BUMP = 53, LENGTH = 64;

	private static final Map<String, Scene> ALL = new LinkedHashMap<>();

	private TogetherScenes() {
	}

	/** The scene of this name (a {@code Finishers.Kind}'s), or null. */
	public static Scene of(String name) {
		return ALL.get(name);
	}

	public static Iterable<Scene> all() {
		return ALL.values();
	}

	static {
		for (Lift lift : Lift.values()) {
			for (Strike strike : Strike.values()) {
				Scene s = new Scene("T_" + lift + "_" + strike, LENGTH, DOWN);
				ALL.put(s.name, s);
				boolean near = lift == Lift.HAND;
				if (lift == Lift.WEB) {
					s.line(2, STRUCK, 3);
				}
				lifts(s, near);
				lifted(s, near);
				strikes(s, strike, near ? 0.62F : 1.65F, near ? 0.45F : 1.15F);
				s.ends(true, 0);
			}
		}
	}

	private static void lifts(Scene s, boolean near) {
		s.me.at(0).stand();
		if (near) {
			// by the collar, one-handed: the other may be full
			s.me.at(4).pos(0.45F, 0).left(-72, 4, 10).right(10, 16, 0).bend(20, -12).crouch(30, 0);
			s.me.at(HELD).left(-78, 2, 12).bend(18, -10).crouch(38, 0);
			s.me.at(15).pos(0.1F, 0).left(-128, 2, 6).right(5, 22, 0).bend(-6, 10).crouch(8, 0).head(-18);
			s.me.at(STRUCK - 2).left(-130, 2, 6).bend(-8, 12);
			s.me.at(STRUCK + 2).pos(-0.05F, 0).left(-60, 30, 0).bend(-4, 4).head(5);
		} else {
			s.me.at(3).arms(-85, 10).bend(12, 0).crouch(22, 0);
			s.me.at(HELD).arms(-78, 12).bend(-4, 0).crouch(36, 0);
			s.me.at(15).right(-122, 14, 0).left(-122, 14, 0).bend(-16, 0).crouch(16, 0).head(-18);
			s.me.at(STRUCK - 2).right(-126, 12, 0).left(-126, 12, 0).bend(-18, 0);
			s.me.at(STRUCK + 2).right(-40, 24, 0).left(-40, 24, 0).bend(10, 0).head(5);
		}
		// (a look down at them, and round to the other)
		s.me.at(38).pos(-0.05F, 0).stand().head(22);
		s.me.at(45).turn(88).head(0).left(-10, 8, 0);
		s.me.at(49).left(-52, 4, 6).bend(4, 10);
		s.me.at(BUMP).left(-88, 2, 22).bend(8, 16).hit();
		s.me.at(56).left(-80, 2, 20).bend(6, 12);
		s.me.at(LENGTH).stand().turn(88);
	}

	private static void lifted(Scene s, boolean near) {
		float ahead = near ? 0.62F : 1.65F, up = near ? 0.45F : 1.15F;
		s.foe.at(0).stand();
		s.foe.at(HELD).pos(near ? 1.05F : 1.35F, 0.05F).bend(8, 0).arms(-50, 24).head(-10);
		s.foe.at(15).pos(ahead, up).flip(-6).bend(-8, 0).right(-110, 14, 26).left(-105, 14, 26).rleg(-18, 8, 40).lleg(12, 10, 25).head(-22);
		s.foe.at(20).rleg(14, 8, 25).lleg(-20, 10, 45).roll(4);
		s.foe.at(STRUCK - 1).rleg(-12, 8, 40).lleg(8, 10, 25).roll(-3);
		// (struck from the right: over to the left and down on the back, clear of both of them)
		s.foe.at(STRUCK).roll(-12).head(20).hit();
		s.foe.at(DOWN).pos(ahead + 0.75F, 0).side(-0.45F).roll(0).flip(-90).lie().hit();
		s.foe.at(DOWN + 4).lie();
	}

	private static void strikes(Scene s, Strike strike, float ahead, float up) {
		// (stood at their right, faced across at them)
		s.mate.at(0).pos(ahead, 0).stand().side(1.55F).turn(-90);
		s.mate.at(10).side(1.6F).bend(8, 0).crouch(16, 0).head(-12);
		switch (strike) {
			case FIST -> {
				s.mate.at(17).side(1.5F).bend(26, 20).arms(20, 14).crouch(52, 0).head(-25);
				s.mate.at(22).pos(ahead, up + 0.55F).side(1.05F).bend(-14, 30).right(-172, 8, 0).left(-60, 20, 0).rleg(-30, 8, 60).lleg(15, 8, 50).head(15);
				s.mate.at(STRUCK).pos(ahead, up + 0.3F).side(0.72F).bend(38, -24).right(-58, 4, 14).left(20, 30, 0).legs(-20, 8, 55).head(20).hit();
				s.mate.at(DOWN).pos(ahead, 0).side(0.72F).bend(48, -18).right(-34, 6, 10).crouch(60, 0).hit();
			}
			case HEEL -> {
				s.mate.at(17).side(1.6F).bend(20, 0).arms(25, 20).crouch(54, 0).head(-25);
				s.mate.at(22).pos(ahead, up + 1.15F).side(1.1F).flip(150).bend(20, 0).arms(-40, 50).legs(-60, 6, 70).head(0);
				s.mate.at(STRUCK).pos(ahead, up + 0.95F).side(0.85F).flip(318).bend(24, 0).arms(-10, 60).rleg(-96, 2, 4).lleg(-10, 8, 80).head(10).hit();
				s.mate.at(DOWN).pos(ahead, 0).side(0.85F).flip(360).bend(36, 0).arms(-30, 36).crouch(56, 0).hit();
			}
			case WEAPON -> {
				s.mate.at(16).side(1.55F).bend(-8, 20).right(-40, 24, 0).left(-40, 6, 40).crouch(34, 0).head(-20);
				s.mate.at(22).pos(ahead, 0.3F).side(1.25F).bend(-20, 10).right(-176, 6, 0).left(-160, 4, 20).rleg(-15, 8, 40).lleg(10, 8, 40).head(-20);
				s.mate.at(STRUCK).pos(ahead, 0.1F).side(1.05F).bend(34, -10).right(-66, 4, 12).left(-66, 4, 30).legs(-20, 10, 40).head(5).hit();
				s.mate.at(DOWN).pos(ahead, 0).side(1.05F).bend(46, -14).right(-30, 6, 16).left(-36, 6, 30).crouch(48, 0).hit();
			}
		}
		s.mate.at(37).bend(30, 0).crouch(40, 0);
		// (up, and across from the first)
		s.mate.at(45).pos(-0.05F, 0).side(1.24F).turn(-92).stand().head(8).arms(0, 8);
		s.mate.at(49).left(-52, 4, 6).bend(4, 10).head(0);
		s.mate.at(BUMP).left(-88, 2, 22).bend(8, 16).hit();
		s.mate.at(56).left(-80, 2, 20).bend(6, 12);
		s.mate.at(LENGTH).stand().turn(-92);
	}
}
