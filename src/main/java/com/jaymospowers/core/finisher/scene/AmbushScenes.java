package com.jaymospowers.core.finisher.scene;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The takedowns a spot makes, as the two bodies act them out (Andy's picks, 2027-01-01): from a perch, a wall, a ceiling, an
 * edge, under a hatch, behind cover, and the weapon wrenched out of a beaten hand. Made by eye with
 * {@code tools/scene_preview.py}, as {@link WebScenes} are. What the spot measures is in the stage: see
 * {@code core/finisher/Ambushes}, which lays each one's.
 */
public final class AmbushScenes {
	private static final Map<String, Scene> ALL = new LinkedHashMap<>();
	/** The tick the weapon changes hands (both ways of wrenching it), and the one a hatch swings open on. */
	public static final int WRENCHED = 10, HATCH_OPENS = 5;
	/** The line has the weapon out of their hand at this tick, and it's in yours at {@link #WRENCHED}. */
	public static final int SNATCHED = 5;
	/** How far under your feet the feet of someone stuck to the wall below you are (blocks). */
	public static final float UNDER = 2.15F;
	/** How far under where you'd hang someone hung from a ceiling is. */
	public static final float HUNG = 0.5F;

	private AmbushScenes() {
	}

	/** The scene of this name (a {@code Finishers.Kind}'s), or null. */
	public static Scene of(String name) {
		return ALL.get(name);
	}

	public static Iterable<Scene> all() {
		return ALL.values();
	}

	private static Scene scene(String name, int length, int kill) {
		Scene s = new Scene(name, length, kill);
		ALL.put(name, s);
		return s;
	}

	static {
		pounce();
		zipKick();
		stick(false);
		stick(true);
		ceiling();
		edge();
		hatch();
		shaft();
		cover();
		wrench();
		wrenchLine();
	}

	/** s1: down onto the shoulders, ridden flat to the floor, and webbed to it from both wrists. */
	private static void pounce() {
		Scene s = scene("D_POUNCE", 44, 25).line(14, 25, 3);
		s.me.at(0).pos(0.7F, 1.85F).bend(20, 0).arms(-150, 30).legs(-70, 12, 70).head(25);
		s.me.at(5).pos(0.95F, 1.15F).bend(30, 0).arms(-60, 35).legs(-85, 14, 85).head(30).hit();
		s.me.at(11).pos(1.55F, -0.25F).bend(40, 0).arms(-45, 30).legs(-95, 20, 130).head(20).hit();
		s.me.at(15).bend(10, 0).right(-75, 4, 12).left(-75, 4, 12).head(35);
		s.me.at(19).bend(22, 0).right(-50, 4, 12).left(-50, 4, 12);
		s.me.at(22).bend(-5, 18).right(-20, 20, 0).left(-60, 4, 10);
		s.me.at(25).bend(48, -15).right(-62, 4, 10).left(-20, 35, 0).head(10).hit();
		s.me.at(31).pos(1.35F, 0.1F).bend(25, 0).arms(-20, 30).legs(-80, 12, 110);
		s.me.at(37).pos(0.6F, 0).crouch(45, 0).bend(22, 0);
		s.me.at(44).pos(0.5F, 0).crouch(20, 0).bend(8, 0).arms(-5, 10).head(5);
		s.foe.at(0).stand();
		s.foe.at(4).head(-35).arms(-40, 15);
		s.foe.at(5).bend(5, 0).hit();
		s.foe.at(8).pos(1.5F, -0.1F).flip(-45).bend(25, 0).arms(-110, 35).legs(-45, 10, 50).head(10);
		s.foe.at(11).pos(1.9F, 0).flip(-90).lie().hit();
		s.foe.at(16).arms(-60, 55).head(12);
		s.foe.at(25).lie().hit();
		s.ends(true, 0);
	}

	/** s2: both lines to them from up there, down the line feet first into the back, and a web over them from a crouch. */
	private static void zipKick() {
		Scene s = scene("A_ZIP_KICK", 46, 21).line(3, 13, 3).line(28, 34, 1);
		s.me.at(0).air(1).back(1).stand().crouch(35, 0).bend(20, 0);
		s.me.at(4).air(1).back(1).bend(28, 0).arms(-95, 5).crouch(55, 0).head(-10);
		s.me.at(8).air(0.78F).back(0.66F).pos(0.1F, 0.35F).flip(-5).bend(15, 0).arms(-120, 5).legs(-60, 6, 80).head(5);
		s.me.at(14).air(0).back(0).pos(0.42F, 0.45F).flip(-76).bend(8, 0).arms(-25, 40).legs(-6, 4, 0).head(25).hit();
		s.me.at(19).pos(0.55F, 0.85F).flip(-215).tuck();
		s.me.at(25).pos(0.75F, 0).flip(-360).bend(34, 0).right(-20, 30, 0).left(-55, 8, 0).crouch(62, 0).head(-15);
		s.me.at(29).bend(24, 10).right(-62, 4, 0).left(0, 25, 0).head(5);
		s.me.at(35).bend(28, 0).right(-50, 4, 0);
		s.me.at(46).bend(20, 0).arms(-15, 12).crouch(38, 0).head(0);
		s.foe.at(0).turn(180).stand();
		s.foe.at(13).stand().head(6);
		s.foe.at(14).hit();
		s.foe.at(17).pos(1.95F, 0.3F).flip(40).bend(-30, 0).arms(-60, 55).legs(25, 8, 35).head(-35);
		s.foe.at(21).pos(2.75F, 0).flip(90).lieFace().hit();
		s.foe.at(25).pos(2.9F, 0).lieFace();
		s.ends(false, 0);
	}

	/**
	 * s3: two long hauls hand over hand, and they're slapped flat against the wall under you and left there. {@code wall}: from
	 * the wall itself, stood out from it; else from the edge over it.
	 */
	private static void stick(boolean wall) {
		Scene s = scene(wall ? "A_STICK_WALL" : "A_STICK", 46, 25).line(3, 23, 3).line(28, 36, 1).holds();
		Scene.Actor me = s.me;
		if (wall) {
			// (stood on the wall, looking down it)
			me.at(0).air(1).stand();
			me.at(4).air(1).pos(0.55F, 0).flip(82).bend(-10, 0).arms(-95, 6).legs(-40, 10, 70).head(-15);
			me.at(9).bend(-30, 20).right(-15, 15, 0).left(-100, 5, 0).legs(-30, 10, 55);
			me.at(13).bend(-8, -15).right(-110, 5, 0).left(-60, 5, 0).legs(-45, 10, 80);
			me.at(18).bend(-35, -20).right(-90, 5, 0).left(-10, 15, 0).legs(-25, 10, 45);
			me.at(25).bend(-15, 0).arms(-35, 12).legs(-40, 10, 70).hit();
			me.at(29).bend(-5, 12).right(-85, 3, 0).left(-10, 15, 0);
			me.at(36).bend(-8, 8).right(-75, 3, 0);
			me.at(46).pos(0, 0).flip(0).stand();
		} else {
			me.at(0).air(1).stand();
			me.at(4).air(1).pos(0.1F, 0).bend(48, 0).arms(-62, 6).crouch(48, 0).head(10);
			me.at(9).pos(-0.1F, 0).bend(-4, 25).right(-20, 18, 0).left(-85, 5, 0).crouch(38, 0).head(20);
			me.at(13).pos(0.05F, 0).bend(40, -15).right(-80, 5, 0).left(-60, 5, 0).crouch(48, 0);
			me.at(18).pos(-0.15F, 0).bend(-8, -25).right(-85, 5, 0).left(-15, 18, 0).crouch(35, 0);
			me.at(25).pos(0.05F, 0).bend(50, 0).arms(-40, 10).crouch(55, 0).head(15).hit();
			me.at(29).bend(52, 12).right(-58, 4, 0).left(5, 25, 0);
			me.at(36).bend(46, 8).right(-50, 4, 0);
			me.at(46).pos(0, 0).stand().crouch(18, 0).bend(8, 0);
		}
		s.foe.at(0).far(1).stand();
		s.foe.at(4).bend(-8, 0).arms(-140, 15).head(-40);
		s.foe.at(9).far(0.65F).air(0.38F).pos(1.25F, 0).flail().flip(-10).head(-30);
		s.foe.at(13).far(0.4F).air(0.5F).pos(1.1F, 0).flip(12).turn(60).right(-100, 40, 0).left(-140, 20, 0).legs(-15, 14, 30);
		s.foe.at(19).far(0.12F).air(0.9F).pos(0.55F, -UNDER * 0.9F).back(-0.45F).flip(-8).turn(150).arms(-60, 80).legs(10, 18, 30);
		s.foe.at(25).far(0).air(1).pos(0, -UNDER).back(-1).flip(0).turn(180).bend(0, 0).right(0, 128, 0).left(0, 112, 0).rleg(0, 24, 0).lleg(0, 17, 12)
			.head(28).hit();
		s.foe.at(46);
		s.ends(true, 0);
	}

	/** s4: down off the ceiling behind them, an arm round the neck, and up again with them to hang there. */
	private static void ceiling() {
		Scene s = scene("A_CEILING", 60, 43).lineUp(24, 40, 1).line(46, 53, 1).holds();
		s.me.at(0).air(1).back(1).flip(180).crouch(50, 0).pos(0, 0).arms(-150, 25).head(-30);
		s.me.at(4).air(0.96F).back(0.9F).legs(-60, 8, 95).arms(-120, 30);
		s.me.at(12).air(0).back(0).pos(0.42F, 0).flip(360).bend(30, 0).arms(-25, 35).crouch(68, 0).head(-15).hit();
		s.me.at(16).pos(0.62F, 0).bend(10, 0).right(-88, 2, 15).left(-80, 4, 10).crouch(30, 0).head(0);
		s.me.at(20).pos(0.72F, 0).bend(-12, 0).right(-92, 0, 42).left(-70, 2, 38).crouch(22, 0).head(12).hit();
		s.me.at(25).pos(0.72F, 0).bend(4, 8).right(-178, 4, 0).left(-82, 0, 45).crouch(48, 0).head(-25);
		s.me.at(31).air(0.4F).pos(0.72F, 0.1F).bend(0, 0).right(-175, 4, 0).legs(-25, 8, 50);
		s.me.at(37).air(0.85F).pos(0.55F, 0.05F).flip(425).right(-170, 4, 0).left(-95, 0, 35).legs(-60, 8, 80);
		s.me.at(43).air(1).pos(0.35F, 0).flip(540).crouch(45, 0).pos(0.35F, 0).right(-120, 8, 0).left(-120, 8, 0).head(-20).hit();
		s.me.at(47).right(-85, 4, 0).left(-150, 25, 0).bend(20, 0);
		s.me.at(54).right(-95, 4, 0).bend(10, 0);
		s.me.at(60).legs(-50, 8, 95).arms(-150, 25);
		s.foe.at(0).turn(180).stand();
		s.foe.at(14).stand();
		s.foe.at(20).bend(-14, 0).arms(-120, 2).legs(-10, 5, 15).head(-25).hit();
		s.foe.at(25).bend(-10, 0).right(-135, 2, 20).left(-125, 2, 20).legs(-18, 6, 30).head(-20);
		s.foe.at(31).air(0.4F).pos(1.25F, -0.1F).bend(-6, 0).legs(-30, 10, 45);
		s.foe.at(37).air(0.85F).pos(1.25F, -HUNG * 0.8F).legs(10, 10, 30).arms(-110, 8);
		s.foe.at(43).air(1).pos(1.3F, -HUNG).bend(6, 0).arms(-8, 8).rleg(-6, 4, 14).lleg(3, 4, 6).head(35).hit();
		s.foe.at(60);
		s.ends(true, 0);
	}

	/** s5: a boot in the back at the edge, and both lines to haul them down the rest of the way. */
	private static void edge() {
		Scene s = scene("A_EDGE", 42, 25).line(13, 25, 3);
		s.me.at(0).stand();
		s.me.at(5).pos(0.2F, 0).bend(-12, 15).right(-40, 25, 0).left(20, 30, 0).rleg(-95, 3, 105).lleg(4, 4, 10);
		s.me.at(8).pos(0.42F, 0).bend(-24, -5).arms(15, 40).rleg(-92, 2, 0).lleg(8, 4, 6).head(20).hit();
		s.me.at(12).pos(0.55F, 0).bend(18, 0).arms(-80, 10).crouch(35, 0).head(10);
		s.me.at(15).pos(0.75F, 0).bend(38, 0).arms(-68, 5).crouch(45, 0).head(15);
		s.me.at(20).bend(20, 0).arms(-85, 5);
		s.me.at(25).bend(56, 0).arms(-25, 14).crouch(58, 0).head(10).hit();
		s.me.at(31).bend(45, 0).arms(-20, 14);
		s.me.at(42).pos(0.45F, 0).stand();
		s.foe.at(0).turn(180).stand();
		s.foe.at(7).stand();
		s.foe.at(8).hit();
		s.foe.at(13).pos(1.45F, 0.25F).far(0.6F).flip(28).bend(-25, 0).arms(-120, 50).legs(20, 10, 40).head(-30);
		s.foe.at(19).pos(1.35F, 0.1F).far(1).drop(0.42F).flip(70).bend(-10, 0).right(-150, 40, 0).left(-90, 60, 0).rleg(25, 12, 60).lleg(-10, 14, 30);
		s.foe.at(25).pos(1.3F, 0).far(1).drop(1).flip(90).lieFace().hit();
		s.foe.at(30).lieFace();
		s.ends(false, 0);
	}

	/** s8: both hands up through the hatch, and they come down it onto their back. */
	private static void hatch() {
		Scene s = scene("A_HATCH", 46, 18).line(26, 32, 1);
		s.me.at(0).stand();
		s.me.at(3).pos(-0.25F, 0).arms(-120, 8).crouch(42, 0).head(-45);
		s.me.at(6).pos(-0.25F, 0.3F).bend(-6, 0).arms(-172, 6).legs(5, 5, 15).head(-50);
		s.me.at(9).pos(-0.3F, 0).bend(5, 0).arms(-150, 8).crouch(25, 0).hit();
		s.me.at(13).pos(-0.35F, 0).bend(20, 0).arms(-95, 8).crouch(45, 0).head(-5);
		s.me.at(18).pos(-0.25F, 0).bend(52, 0).arms(-45, 8).crouch(66, 0).head(5).hit();
		s.me.at(23).bend(44, 0).right(-60, 4, 0).left(-50, 6, 0);
		s.me.at(27).bend(30, 10).right(-62, 3, 0).left(0, 22, 0);
		s.me.at(34).bend(32, 0).right(-50, 3, 0);
		s.me.at(46).pos(-0.2F, 0).stand();
		s.foe.at(0).pos(0, 0).air(1).stand();
		s.foe.at(5).air(1).head(25).arms(-25, 20);
		s.foe.at(8).air(0.82F).pos(0.05F, 0).bend(0, 0).arms(-130, 25).legs(0, 3, 5);
		s.foe.at(13).air(0.22F).pos(0.15F, 0).flip(-20).bend(8, 0).arms(-165, 15).legs(-10, 6, 20).head(-10);
		s.foe.at(18).air(0).pos(0.85F, 0).flip(-90).lie().hit();
		s.foe.at(22).pos(0.95F, 0).lie();
		s.ends(true, 0);
	}

	/** s8 from a ladder: hooked by the ankle, and gone past you down the shaft. */
	private static void shaft() {
		Scene s = scene("A_SHAFT", 44, 22).line(13, 22, 1);
		s.me.at(0).stand();
		s.me.at(4).pos(0.12F, 0).right(-172, 8, 0).left(-120, 6, 0).legs(-30, 8, 50).head(-45);
		s.me.at(7).pos(0.12F, 0.2F).right(-178, 4, 0).head(-50).legs(-10, 8, 25);
		s.me.at(12).pos(0.12F, 0).bend(5, 25).right(-40, 40, 0).left(-125, 6, 0).legs(-35, 8, 55).head(10).hit();
		s.me.at(16).bend(12, 60).right(-50, 20, 0).left(-120, 6, 20).head(30);
		s.me.at(22).bend(20, 60).right(-25, 20, 0).head(35).hit();
		s.me.at(32).bend(12, 50).right(-30, 15, 0);
		s.me.at(44).pos(0, 0).stand();
		s.foe.at(0).pos(-0.1F, 0).air(1).stand();
		s.foe.at(5).air(1).head(25).arms(-25, 20);
		s.foe.at(8).air(0.8F).pos(-0.25F, 0).arms(-150, 15).legs(0, 3, 5);
		s.foe.at(13).air(0).pos(-0.35F, 0).arms(-172, 10).legs(-10, 5, 25).head(-25);
		s.foe.at(22).drop(1).pos(-0.35F, 0).flip(-90).lie().hit();
		s.foe.at(28).lie();
		s.ends(true, 0);
	}

	/** m3: up from behind it, a fist in the collar, backwards over the top, and held down on your side of it. */
	private static void cover() {
		Scene s = scene("A_COVER", 50, 21);
		s.me.at(0).stand().crouch(58, 0).bend(30, 0);
		s.me.at(4).pos(0.15F, 0).bend(18, 0).arms(-88, 6).crouch(20, 0).head(0);
		s.me.at(7).pos(0.2F, 0).bend(22, 0).right(-96, 2, 8).left(-92, 2, 8).crouch(15, 0).hit();
		s.me.at(12).pos(0.0F, 0).bend(-10, 20).right(-140, 4, 8).left(-135, 4, 8).crouch(30, 0).turn(35);
		s.me.at(16).pos(-0.15F, 0).turn(130).bend(10, 15).right(-120, 4, 8).left(-115, 4, 8).crouch(35, 0);
		s.me.at(21).pos(-0.5F, 0).turn(180).bend(55, 0).right(-62, 2, 12).left(-55, 4, 8).crouch(72, 0).head(5).hit();
		s.me.at(26).pos(-0.55F, 0).bend(60, 4).right(-68, 2, 14).left(-62, 4, 8);
		s.me.at(33).bend(57, -4).head(12);
		s.me.at(40).pos(-0.45F, 0).bend(35, 0).arms(-30, 8).crouch(58, 0);
		s.me.at(50).pos(-0.3F, 0).bend(22, 0).arms(-8, 8).crouch(48, 0).head(0);
		s.foe.at(0).far(1).turn(180).stand();
		s.foe.at(6).stand();
		s.foe.at(7).bend(-8, 0).head(-15).hit();
		s.foe.at(11).pos(0.85F, 0.55F).far(0.35F).flip(-50).bend(12, 0).arms(-125, 15).legs(-35, 6, 40).head(10);
		s.foe.at(15).pos(0.1F, 0.95F).far(0).flip(-92).bend(-8, 0).arms(-140, 30).legs(-40, 8, 40).head(-15);
		s.foe.at(21).pos(-1.15F, 0).flip(-90).lie().hit();
		s.foe.at(26).arms(-110, 10).legs(-25, 8, 45);
		s.foe.at(31).right(-90, 20, 0).left(-120, 10, 0).rleg(-5, 8, 10).lleg(-30, 10, 50);
		s.foe.at(36).lie();
		s.ends(true, 180);
	}

	/** m1: both hands on it, a twist, and it's yours; once across the face with it and once down on top. */
	private static void wrench() {
		Scene s = scene("A_WRENCH", 46, 27);
		s.me.at(0).stand();
		s.me.at(4).pos(0.55F, 0).bend(16, 20).right(-72, 2, 10).left(-80, 2, 15).crouch(22, 0);
		s.me.at(7).pos(0.5F, 0).bend(8, -30).right(-95, 4, 5).left(-90, 2, 20).crouch(30, 0);
		s.me.at(WRENCHED).pos(0.15F, 0).bend(-14, 40).right(-60, 25, 0).left(-55, 10, 20).crouch(28, 0).hit();
		s.me.at(15).pos(0.25F, 0).bend(-8, 48).right(-120, 45, 0).left(-50, 10, 0).crouch(20, 0);
		s.me.at(18).pos(0.5F, 0).bend(18, -42).right(-78, 4, 45).left(10, 30, 0).crouch(28, 0).hit();
		s.me.at(23).pos(0.55F, 0.05F).bend(-16, 12).right(-196, 4, 0).left(-60, 10, 0).crouch(8, 0).head(5);
		s.me.at(27).pos(0.75F, 0).bend(55, -10).right(-48, 2, 8).left(10, 30, 0).crouch(50, 0).head(10).hit();
		s.me.at(33).bend(42, 0).right(-35, 6, 0).crouch(42, 0);
		s.me.at(46).pos(0.3F, 0).stand();
		s.foe.at(0).stand().crouch(35, 0).bend(20, 0);
		s.foe.at(4).pos(1.3F, 0).right(-75, 2, 5).left(-45, 12, 0).crouch(28, 0).bend(12, 0);
		s.foe.at(7).bend(8, 30).right(-95, 4, 5);
		s.foe.at(WRENCHED).pos(1.2F, 0).bend(28, -25).right(-100, 6, 15).left(-20, 35, 0).crouch(30, 0).head(-10).hit();
		s.foe.at(16).pos(1.4F, 0).bend(5, 0).arms(-45, 20).crouch(18, 0).head(0);
		s.foe.at(18).hit();
		s.foe.at(21).pos(1.5F, 0).bend(18, 45).arms(-25, 40).crouch(30, 0).head(15);
		s.foe.at(25).pos(1.5F, 0).bend(35, 15).arms(-60, 15).crouch(50, 0);
		s.foe.at(27).pos(1.85F, 0).flip(-90).lie().hit();
		s.foe.at(31).lie();
		s.ends(true, 0);
	}

	/** m1 on a line: snatched out of their hand from where you stand, and them hauled in after it onto the end of it. */
	private static void wrenchLine() {
		Scene s = scene("A_WRENCH_LINE", 48, 29).line(1, 9, 1).line(12, 20, 2);
		s.me.at(0).stand();
		s.me.at(3).bend(8, 15).right(-92, 3, 0).left(-10, 15, 0).crouch(18, 0);
		s.me.at(6).bend(-14, 30).right(-40, 30, 0).crouch(28, 0);
		s.me.at(WRENCHED).bend(-4, 10).right(-155, 12, 0).left(-20, 20, 0).crouch(15, 0).head(-15).hit();
		s.me.at(13).bend(8, -20).right(-120, 40, 0).left(-92, 3, 0).crouch(20, 0).head(0);
		s.me.at(17).bend(-12, 38).right(-135, 48, 0).left(-50, 12, 15).crouch(32, 0);
		s.me.at(21).pos(0.2F, 0).bend(20, -48).right(-80, 4, 48).left(15, 30, 0).crouch(34, 0).hit();
		s.me.at(27).bend(14, -55).right(-60, 2, 60).left(20, 30, 0).crouch(28, 0);
		s.me.at(35).bend(10, -10).right(-20, 15, 0).crouch(18, 0);
		s.me.at(48).pos(0.1F, 0).stand();
		s.foe.at(0).far(1).stand().crouch(35, 0).bend(20, 0);
		s.foe.at(3).right(-80, 4, 0).bend(10, 0).crouch(28, 0);
		s.foe.at(SNATCHED).pos(1.15F, 0).bend(25, -15).right(-105, 4, 0).left(-15, 30, 0).crouch(25, 0).head(-10).hit();
		s.foe.at(12).pos(1.3F, 0).bend(10, 0).arms(-45, 15).crouch(15, 0);
		s.foe.at(16).far(0.55F).pos(1.3F, 0.35F).flip(25).bend(20, 0).arms(-110, 20).legs(20, 8, 35).head(-15);
		s.foe.at(21).far(0).pos(1.25F, 0.25F).flip(10).bend(15, 0).arms(-80, 30).legs(-20, 8, 30).hit();
		s.foe.at(25).pos(1.7F, 0.35F).flip(-50).roll(-20).bend(-15, 30).arms(-120, 50).legs(-30, 12, 30).head(-20);
		s.foe.at(29).pos(2.4F, 0).flip(-90).roll(0).lie().hit();
		s.foe.at(33).pos(2.5F, 0).lie();
		s.ends(true, 0);
	}
}
