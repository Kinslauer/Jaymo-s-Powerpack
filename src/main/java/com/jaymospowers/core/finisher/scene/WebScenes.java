package com.jaymospowers.core.finisher.scene;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The web slinger's bare-handed finishers, as the two bodies act them out (Andy's picks, 2027-01-01). Made by eye with
 * {@code tools/scene_preview.py}, which draws every one as a strip.
 */
public final class WebScenes {
	private static final Map<String, Scene> ALL = new LinkedHashMap<>();

	private WebScenes() {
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

	/** The foe caught by a web and dragged upright: the first beats of most of them. */
	private static Scene.Actor caught(Scene s, float t) {
		return s.foe.at(0).stand().at(t).bend(18.0F, 0.0F).arms(-35.0F, 22.0F).head(25.0F);
	}

	static {
		doubleKick();
		overTheTop();
		flyingKnee();
		legCatch();
		slide();
		flashKick();
		vault();
		wallFlip();
		whirl();
		swingKick();
		uppercut();
		airCatch();
		shoulders();
		heel();
	}

	/** w3: both lines hauled in, a leap, and both feet into the chest. */
	private static void doubleKick() {
		Scene s = scene("W_DOUBLE_KICK", 40, 23).line(2, 13, 3);
		s.me.at(0).stand();
		s.me.at(3).arms(-92, 6).bend(8, 0).crouch(18, 0);
		s.me.at(8).pos(-0.25F, 0).arms(25, 22).bend(-14, 0).crouch(38, 0).head(-10);
		s.me.at(12).pos(0.05F, 0.75F).flip(-45).bend(25, 0).arms(20, 30).legs(-95, 4, 105).head(15);
		s.me.at(16).pos(0.35F, 0.42F).flip(-82).bend(6, 0).arms(-10, 45).legs(-4, 4, 0).head(25).hit();
		s.me.at(20).pos(0.05F, 1.0F).flip(-190).tuck();
		s.me.at(27).pos(-0.15F, 0).flip(-360).bend(30, 0).arms(20, 30).head(-15).crouch(45, 0);
		s.me.at(33).pos(-0.1F, 0).crouch(30, 0).bend(18, 0).arms(10, 15);
		s.me.at(40).pos(0, 0).stand();
		caught(s, 5);
		s.foe.at(10).pos(1.5F, 0).flip(12).bend(25, 0).arms(-70, 15).legs(-14, 5, 20);
		s.foe.at(16).pos(1.42F, 0.05F).flip(18).bend(20, 0).arms(-80, 20).hit();
		s.foe.at(19).pos(2.1F, 0.35F).flip(-35).bend(45, 0).arms(-95, 15).legs(-60, 6, 15).head(40);
		s.foe.at(23).pos(3.0F, 0).flip(-90).lie().hit();
		s.foe.at(27).pos(3.15F, 0);
		s.foe.lie();
		s.ends(true, 0);
	}

	/** w5: the collar caught, a run up the chest, over the top, and brought down backwards behind it. */
	private static void overTheTop() {
		Scene s = scene("W_OVER_THE_TOP", 46, 29);
		s.me.at(0).stand();
		s.me.at(4).pos(0.45F, 0).bend(10, 0).arms(-88, 2).crouch(20, 0);
		s.me.at(8).pos(0.45F, 0.5F).flip(-18).bend(10, 0).arms(-70, 4).rleg(-75, 4, 40).lleg(10, 4, 20);
		s.me.at(12).pos(0.6F, 1.15F).flip(-25).bend(20, 0).arms(-50, 6).rleg(-10, 4, 20).lleg(-85, 4, 70);
		s.me.at(17).pos(1.35F, 1.95F).flip(150).bend(15, 0).arms(-160, 10).legs(-30, 10, 40).head(-20);
		s.me.at(23).pos(2.45F, 0.1F).flip(360).turn(180).bend(20, 0).arms(-85, 6).crouch(30, 0).head(0);
		s.me.at(29).pos(3.05F, 0).bend(48, 0).arms(-62, 6).crouch(55, 0).head(10).hit();
		s.me.at(35).pos(3.05F, 0).bend(40, 0).arms(-60, 6).crouch(52, 0);
		s.me.at(46).pos(3.0F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(5).bend(8, 0).arms(-60, 20).head(10);
		s.foe.at(12).flip(-6).bend(-8, 0).arms(-75, 25).legs(-8, 8, 12);
		s.foe.at(17).flip(10).bend(28, 0).arms(-30, 35).legs(-15, 8, 25).head(35);
		s.foe.at(23).pos(1.35F, 0).flip(-22).bend(-18, 0).arms(-120, 25).legs(-10, 8, 20).head(-35);
		s.foe.at(29).pos(1.6F, 0).flip(-90).lie().hit();
		s.foe.at(32).lie();
		s.ends(true, 0);
	}

	/** w14: hauled onto a flying knee, and an elbow dropped on them. */
	private static void flyingKnee() {
		Scene s = scene("W_FLYING_KNEE", 46, 30).line(2, 11, 1);
		s.me.at(0).stand();
		s.me.at(3).right(-92, 4, 0).left(-20, 15, 0).bend(5, -15).crouch(15, 0);
		s.me.at(7).right(35, 20, 0).left(-40, 15, 0).bend(-5, 25).crouch(32, 0);
		s.me.at(12).pos(0.55F, 0.42F).flip(-14).bend(-6, 0).right(30, 20, 0).left(10, 25, 0).rleg(-105, 2, 115).lleg(18, 4, 30).hit();
		s.me.at(17).pos(0.6F, 0).flip(0).bend(12, 0).arms(-25, 18).crouch(28, 0);
		s.me.at(20).pos(0.85F, 0).bend(25, 0).arms(15, 25).crouch(48, 0);
		s.me.at(25).pos(1.5F, 1.1F).flip(35).bend(-15, 0).right(-185, 8, 0).left(-60, 25, 0).legs(25, 8, 60).head(20);
		s.me.at(30).pos(1.7F, -0.44F).flip(82).bend(-4, 0).right(-52, 2, 20).left(-30, 62, 0).legs(6, 12, 15).head(-15).hit();
		s.me.at(34).pos(1.7F, -0.44F);
		s.me.at(39).pos(1.0F, 0).flip(0).bend(35, 0).arms(-35, 12).crouch(58, 0).head(10);
		s.me.at(46).pos(0.7F, 0).stand();
		caught(s, 4);
		s.foe.at(8).pos(1.35F, 0).flip(10).bend(30, 0).right(-90, 8, 0).left(-50, 20, 0).legs(-12, 5, 18);
		s.foe.at(12).pos(1.12F, 0).flip(8).bend(38, 0).arms(-60, 25).head(20).hit();
		s.foe.at(16).pos(1.4F, 0.15F).flip(-35).bend(-10, 0).arms(-130, 30).legs(-30, 8, 30).head(-40);
		s.foe.at(21).pos(1.95F, 0).flip(-90).lie().hit();
		s.foe.at(28).lie();
		s.foe.at(30).bend(24, 0).legs(-28, 10, 25).head(25).hit();
		s.foe.at(35).lie();
		s.ends(true, 0);
	}

	/** w12: their kick caught, and the leg hauled over the shoulder with the rest of them after it. */
	private static void legCatch() {
		Scene s = scene("W_LEG_CATCH", 42, 23);
		s.me.at(0).stand();
		s.me.at(4).pos(0.1F, 0).bend(8, -10).right(-60, 12, 20).left(-75, 2, 25).crouch(18, 0);
		s.me.at(8).pos(0.25F, 0).bend(6, 0).arms(-80, 0).crouch(24, 0);
		s.me.at(13).pos(0.45F, 0).turn(165).bend(-10, 0).arms(-165, 2).crouch(30, 0);
		s.me.at(18).turn(180).bend(40, 0).arms(-130, 2).crouch(34, 0);
		s.me.at(23).bend(62, 0).arms(-55, 4).crouch(40, 0).head(-20).hit();
		s.me.at(28).bend(25, 0).arms(-30, 14).crouch(25, 0).head(5);
		s.me.at(32).bend(6, 0).right(-82, 4, 0).left(0, 15, 0).crouch(12, 0);
		s.me.at(42).pos(0.2F, 0).turn(360).stand();
		s.line(30, 37, 1);
		s.foe.at(0).stand();
		s.foe.at(4).bend(-12, 12).rleg(-85, 0, 10).lleg(6, 6, 10).right(20, 30, 0).left(-50, 25, 0);
		s.foe.at(8).bend(-18, 5).rleg(-92, 0, 0).lleg(10, 6, 15).arms(-40, 50).head(-10);
		s.foe.at(12).pos(1.25F, 0.55F).flip(-65).bend(-10, 0).rleg(-20, 2, 0).lleg(5, 12, 30).arms(-120, 35);
		s.foe.at(17).pos(0.35F, 1.05F).flip(10).bend(-25, 0).arms(-160, 30).legs(15, 8, 20).head(-25);
		s.foe.at(23).pos(-1.05F, 0).flip(90).lieFace().hit();
		s.foe.at(27).pos(-1.15F, 0).lieFace();
		s.ends(false, 180);
	}

	/** w11: down and through their legs, up behind, and a cartwheel's heel onto them as they come down. */
	private static void slide() {
		Scene s = scene("W_SLIDE", 48, 29);
		s.me.at(0).stand();
		s.me.at(3).pos(-0.1F, 0).bend(20, 0).arms(15, 20).crouch(35, 0);
		s.me.at(7).pos(0.5F, -0.45F).flip(-55).bend(25, 0).right(40, 35, 0).left(-40, 30, 0).rleg(-10, 6, 0).lleg(-40, 6, 70).head(20);
		s.me.at(12).pos(1.9F, -0.5F).flip(-60).rleg(-12, 25, 0).lleg(-45, 15, 70);
		s.me.at(17).pos(2.7F, 0).flip(0).turn(-90).bend(25, 0).arms(-30, 50).crouch(45, 0).head(0);
		s.me.at(21).pos(2.75F, 0.2F).roll(-95).bend(0, 0).arms(-178, 20).legs(0, 30, 5);
		s.me.at(25).pos(2.45F, 0.45F).roll(-195).arms(-178, 15).legs(0, 42, 0);
		s.me.at(29).pos(1.95F, 0.1F).roll(-285).right(-150, 20, 0).left(-90, 50, 0).legs(-10, 35, 0).hit();
		s.me.at(35).pos(2.45F, 0).roll(-360).bend(25, 0).arms(-20, 35).crouch(45, 0);
		s.me.at(48).pos(2.5F, 0).turn(-180).stand();
		s.foe.at(0).stand();
		s.foe.at(6).bend(20, 0).arms(-45, 20).head(30);
		s.foe.at(9).bend(25, 0).arms(-60, 30).hit();
		s.foe.at(14).pos(1.25F, 0.15F).flip(70).bend(-5, 0).arms(-120, 30).legs(20, 10, 30).head(-20);
		s.foe.at(20).pos(1.2F, 0.25F).flip(84).bend(-12, 0).arms(-140, 35).legs(25, 12, 40);
		s.foe.at(26).pos(1.2F, -0.1F).flip(88).bend(-10, 0);
		s.foe.at(29).pos(1.2F, 0).flip(90).lieFace().hit();
		s.foe.at(33).lieFace();
		s.ends(false, 180);
	}

	/** w13: straight over backwards, a foot coming up under the chin on the way. */
	private static void flashKick() {
		Scene s = scene("W_FLASH_KICK", 38, 24);
		s.me.at(0).stand();
		s.me.at(5).pos(0.05F, 0).bend(30, 0).arms(35, 15).crouch(52, 0).head(-20);
		s.me.at(9).pos(0.0F, 0.45F).flip(-42).bend(-15, 0).arms(-170, 12).rleg(-28, 2, 25).lleg(10, 4, 30).head(-20);
		s.me.at(12).pos(0.12F, 0.62F).flip(-100).bend(-10, 0).arms(-175, 15).rleg(-34, 2, 0).lleg(15, 4, 25).hit();
		s.me.at(17).pos(-0.1F, 0.85F).flip(-225).bend(5, 0).arms(-150, 20).legs(-20, 6, 35);
		s.me.at(22).pos(-0.35F, 0).flip(-360).bend(32, 0).arms(-25, 25).crouch(50, 0).head(-15);
		s.me.at(28).pos(-0.3F, 0).bend(20, 0).crouch(35, 0);
		s.me.at(38).pos(0, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(6).pos(1.2F, 0).bend(14, 0).arms(-60, 12).head(5);
		s.foe.at(11).pos(1.2F, 0).bend(16, 0).hit();
		s.foe.at(14).pos(1.5F, 0.55F).flip(-60).bend(-28, 0).arms(-110, 40).legs(-15, 8, 25).head(-50);
		s.foe.at(19).pos(2.1F, 0.75F).flip(-180).bend(-15, 0).arms(-150, 35).legs(-25, 10, 40);
		s.foe.at(24).pos(2.6F, 0).flip(-270).lieFace().hit();
		s.foe.at(28).pos(2.65F, 0).lieFace();
		s.ends(false, 180);
	}

	/** w1: up onto their shoulders, legs locked round the neck, and over backwards with them. */
	private static void vault() {
		Scene s = scene("W_VAULT", 50, 30);
		s.me.at(0).stand();
		s.me.at(4).pos(0.3F, 0).bend(25, 0).arms(20, 15).crouch(42, 0);
		s.me.at(9).pos(0.65F, 0.95F).bend(25, 0).arms(-110, 10).legs(-95, 28, 70).head(10);
		s.me.at(13).pos(0.98F, 0.78F).flip(-5).bend(12, 0).arms(-60, 12).legs(-92, 14, 85).head(25);
		s.me.at(17).pos(0.98F, 0.78F).flip(-10).bend(-15, 0).right(-150, 15, 0).left(-60, 20, 0).legs(-92, 10, 90);
		s.me.at(21).pos(0.72F, 0.5F).flip(-75).bend(-22, 0).arms(-165, 12).legs(-88, 9, 92).head(-25);
		s.me.at(25).pos(0.3F, 0.34F).flip(-165).bend(-12, 0).arms(-176, 8).legs(-72, 8, 80).head(-20);
		s.me.at(30).pos(0.1F, 0.1F).flip(-250).bend(10, 0).arms(-165, 12).legs(-75, 8, 60).head(0).hit();
		s.me.at(36).pos(0.35F, 0).flip(-360).turn(0).bend(25, 0).arms(-20, 25).crouch(50, 0);
		s.me.at(41).pos(0.35F, 0).turn(180).bend(18, 0).right(-70, 4, 0).left(0, 20, 0).crouch(35, 0);
		s.me.at(50).pos(0.3F, 0).turn(360).stand();
		s.line(38, 45, 1);
		s.foe.at(0).stand();
		s.foe.at(8).bend(-6, 0).arms(-50, 20).head(-20);
		s.foe.at(13).bend(10, 0).arms(-135, 18).legs(-12, 6, 20).head(25);
		s.foe.at(17).flip(4).bend(16, 0).arms(-150, 15).legs(-16, 6, 28);
		s.foe.at(21).pos(1.15F, 0.35F).flip(55).bend(22, 0).arms(-150, 20).legs(0, 8, 25);
		s.foe.at(25).pos(0.1F, 0.95F).flip(165).bend(10, 0).arms(-120, 35).legs(8, 9, 30);
		s.foe.at(30).pos(-0.95F, 0).flip(270).lie().hit();
		s.foe.at(34).pos(-1.0F, 0).lie();
		s.ends(true, 0);
	}

	/** w6: turned, three steps up the wall, and back off it over their head to land on them. */
	private static void wallFlip() {
		Scene s = scene("W_WALL_FLIP", 50, 31);
		s.me.at(0).stand();
		s.me.at(4).turn(-170).back(0.35F).bend(18, 0).arms(-30, 10).rleg(-45, 3, 40).lleg(25, 3, 40);
		s.me.at(8).turn(-180).back(1).pos(0.62F, 0.25F).flip(-20).bend(12, 0).right(-60, 8, 0).left(40, 8, 0).rleg(20, 3, 30).lleg(-90, 3, 70);
		s.me.at(12).back(1).pos(0.8F, 0.95F).flip(-52).bend(14, 0).right(40, 8, 0).left(-70, 8, 0).rleg(-85, 3, 70).lleg(-5, 3, 20);
		s.me.at(16).back(1).pos(0.98F, 1.55F).flip(-72).bend(18, 0).arms(-40, 20).legs(-62, 5, 85);
		s.me.at(21).back(0.45F).pos(0.9F, 2.1F).flip(-170).bend(-12, 0).arms(-120, 35).legs(-15, 6, 25).head(-20);
		s.me.at(27).back(0).pos(1.25F, 1.45F).flip(-325).turn(-180).tuck();
		s.me.at(31).pos(1.65F, 0.12F).flip(-360).turn(-180).bend(38, 0).right(-50, 8, 0).left(25, 35, 0).crouch(68, 0.18F).head(15).hit();
		s.me.at(37).bend(35, 0).crouch(62, 0.18F);
		s.me.at(43).pos(0.95F, 0).bend(15, 0).arms(-10, 15).crouch(30, 0).head(0);
		s.me.at(50).pos(0.8F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(8).bend(12, 0).arms(-70, 10).rleg(-15, 4, 15).lleg(12, 4, 10);
		s.foe.at(16).pos(1.25F, 0).bend(6, 0).arms(-50, 15).head(-15).legs(0, 5, 8);
		s.foe.at(25).pos(1.3F, 0).bend(-10, 0).arms(-120, 18).legs(-8, 6, 15).head(-40);
		s.foe.at(27).hit();
		s.foe.at(31).pos(1.7F, 0).flip(-90).lie().hit();
		s.foe.at(36).lie();
		s.ends(true, 0);
	}

	/** w4: webbed on both lines and swung right round, twice, through whoever's near, then let go. */
	private static void whirl() {
		Scene s = scene("W_WHIRL", 52, 41).line(2, 35, 3);
		s.me.at(0).stand();
		s.me.at(3).arms(-90, 5).bend(6, 0).crouch(15, 0);
		s.me.at(8).pos(-0.1F, 0).turn(-25).arms(-60, 8).bend(-10, -15).crouch(32, 0);
		s.me.at(14).turn(90).arms(-86, 5).bend(-16, 0).crouch(28, 0);
		s.me.at(20).turn(270);
		s.me.at(26).turn(480);
		s.me.at(31).turn(630);
		s.me.at(35).turn(725).bend(-5, 10).arms(-95, 8).crouch(25, 0);
		s.me.at(38).turn(735).bend(30, 20).right(-60, 10, 20).left(-50, 20, 0).crouch(35, 0);
		s.me.at(44).turn(720).bend(15, 0).arms(-25, 15).crouch(25, 0);
		s.me.at(52).pos(0, 0).stand();
		caught(s, 5);
		s.foe.at(8).pos(1.5F, 0).orbit(-10).flip(15).bend(20, 0).arms(-80, 15);
		s.foe.at(14).pos(2.2F, 0.3F).orbit(90).flip(68).bend(-10, 0).arms(-165, 18).legs(12, 10, 20).head(-20);
		s.foe.at(20).pos(2.35F, 0.45F).orbit(270).flip(78).legs(18, 14, 30);
		s.foe.at(26).pos(2.35F, 0.45F).orbit(480).legs(10, 10, 15);
		s.foe.at(31).pos(2.35F, 0.55F).orbit(630);
		s.foe.at(35).pos(2.4F, 0.6F).orbit(720).flip(70);
		s.foe.at(41).pos(2.9F, 0).far(1).flip(90).orbit(720).lieFace().hit();
		s.foe.at(45).lieFace();
		s.ends(false, 180);
	}

	/** w9: a line to whatever's overhead, back and up, and down through them feet first. */
	private static void swingKick() {
		Scene s = scene("W_SWING_KICK", 46, 26).lineUp(2, 20, 1);
		s.me.at(0).stand();
		s.me.at(3).right(-165, 4, 0).left(-10, 12, 0).bend(-6, 0).crouch(20, 0).head(-30);
		s.me.at(8).pos(-1.3F, 0.75F).flip(28).right(-172, 2, 0).left(-172, 2, 0).bend(5, 0).legs(25, 6, 60).head(10);
		s.me.at(11).pos(-1.45F, 0.95F).flip(32).legs(5, 6, 70);
		s.me.at(15).pos(-0.5F, 0.3F).flip(-25).arms(-172, 3).legs(-70, 5, 80).head(10);
		s.me.at(18).pos(0.42F, 0.42F).flip(-70).right(-165, 3, 0).left(-120, 20, 0).legs(-10, 4, 0).head(20).hit();
		s.me.at(23).pos(1.15F, 1.25F).flip(-170).tuck().arms(-120, 15);
		s.me.at(30).pos(1.35F, 0).flip(-360).bend(32, 0).arms(-10, 30).crouch(52, 0).head(-15);
		s.me.at(36).bend(18, 0).crouch(32, 0);
		s.me.at(46).pos(1.1F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(8).bend(-5, 0).arms(-30, 12).head(-25);
		s.foe.at(16).pos(1.35F, 0).flip(-5).bend(-6, 0).arms(-95, 15).legs(-10, 5, 12).head(0);
		s.foe.at(18).pos(1.4F, 0).hit();
		s.foe.at(21).pos(2.0F, 0.5F).far(0.35F).flip(-40).bend(48, 0).arms(-100, 12).legs(-65, 6, 15).head(40);
		s.foe.at(26).pos(2.7F, 0).far(1).flip(-90).lie().hit();
		s.foe.at(30).lie();
		s.ends(true, 0);
	}

	/** w2: an uppercut that leaves the ground, up after them, and kicked away out of the air. */
	private static void uppercut() {
		Scene s = scene("W_UPPERCUT", 48, 30);
		s.me.at(0).stand();
		s.me.at(5).pos(0.35F, 0).bend(28, 32).right(30, 12, 0).left(-70, 12, 10).crouch(45, 0).head(-10);
		s.me.at(9).pos(0.65F, 0.25F).flip(-6).bend(-12, -28).right(-172, 2, 0).left(20, 25, 0).rleg(-50, 4, 70).lleg(8, 4, 10).head(-25).hit();
		s.me.at(15).pos(0.75F, 1.9F).bend(-5, -10).right(-178, 4, 0).left(0, 25, 0).legs(-35, 5, 60);
		s.me.at(19).pos(0.7F, 2.15F).flip(-35).bend(30, 0).arms(10, 30).legs(-100, 4, 110).head(10);
		s.me.at(22).pos(0.75F, 2.0F).flip(-80).bend(5, 0).arms(0, 45).legs(-5, 4, 0).head(20).hit();
		s.me.at(27).pos(0.45F, 1.7F).flip(-215).tuck();
		s.me.at(34).pos(0.25F, 0).flip(-360).bend(32, 0).right(-50, 5, 0).left(20, 35, 0).crouch(55, 0).head(-10);
		s.me.at(39).bend(20, 0).crouch(38, 0);
		s.me.at(48).pos(0.1F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(7).pos(1.15F, 0).bend(10, 0).arms(-50, 15).head(5);
		s.foe.at(9).pos(1.15F, 0).bend(5, 0).hit();
		s.foe.at(15).pos(1.5F, 2.1F).flip(-38).bend(-25, 0).arms(-60, 55).legs(-15, 10, 35).head(-50);
		s.foe.at(21).pos(1.85F, 2.2F).flip(-28).bend(5, 0).arms(-90, 40).head(-10);
		s.foe.at(22).pos(1.9F, 2.15F).hit();
		s.foe.at(25).pos(2.5F, 1.7F).far(0.4F).flip(-50).bend(45, 0).arms(-105, 15).legs(-60, 6, 15).head(35);
		s.foe.at(30).pos(3.0F, 0).far(1).flip(-90).lie().hit();
		s.foe.at(34).lie();
		s.ends(true, 0);
	}

	/** w8: caught out of the air, spun round, and kicked down into the floor. */
	private static void airCatch() {
		Scene s = scene("W_AIR_CATCH", 44, 27).line(1, 5, 1);
		s.me.at(0).air(1).stand();
		s.me.at(3).air(1).right(-95, 4, 0).left(-20, 30, 0).legs(-25, 6, 50).bend(5, -10);
		s.me.at(7).air(1).pos(0.15F, 0.25F).flip(-10).arms(-92, 2).legs(-20, 10, 45).bend(0, 0);
		s.me.at(12).air(1).pos(0.15F, 0.35F).turn(180).legs(10, 12, 40);
		s.me.at(17).air(1).pos(0.1F, 0.45F).turn(375).arms(-95, 4);
		s.me.at(20).air(1).pos(0.1F, 0.75F).turn(360).flip(25).bend(25, 0).arms(10, 35).rleg(-110, 3, 100).lleg(15, 4, 50).head(15);
		s.me.at(23).air(1).pos(0.3F, 0.6F).flip(-5).bend(20, 0).arms(-10, 50).rleg(-45, 2, 0).lleg(20, 5, 80).head(35).hit();
		s.me.at(28).air(0.55F).pos(0.15F, 0.3F).flip(0).bend(10, 0).arms(-60, 50).legs(-35, 8, 60);
		s.me.at(34).air(0).pos(0.1F, 0).bend(35, 0).right(-50, 6, 0).left(25, 35, 0).crouch(58, 0).head(-10);
		s.me.at(44).pos(0, 0).stand();
		s.foe.at(0).pos(1.3F, 0).air(1).stand().flail();
		s.foe.at(4).pos(1.2F, 0.1F).flip(-15);
		s.foe.at(7).pos(0.95F, 0.25F).flip(-20).bend(10, 0).arms(-50, 30).legs(-20, 8, 30);
		s.foe.at(12).pos(1.0F, 0.35F).orbit(180).flip(-45).legs(-25, 12, 20);
		s.foe.at(17).pos(1.0F, 0.35F).orbit(360).flip(-50);
		s.foe.at(20).pos(1.0F, 0.05F).flip(-72).bend(5, 0).arms(-70, 40);
		s.foe.at(23).pos(1.0F, -0.15F).flip(-80).bend(15, 0).hit();
		s.foe.at(27).pos(1.15F, 0).air(0).flip(-90).lie().hit();
		s.foe.at(31).lie();
		s.ends(true, 0);
	}

	/** w10: up off their shoulders, high, over, and straight back down on them foot first. */
	private static void shoulders() {
		Scene s = scene("W_SHOULDERS", 48, 30);
		s.me.at(0).stand();
		s.me.at(3).pos(0.15F, 0).bend(25, 0).arms(20, 15).crouch(42, 0);
		s.me.at(7).pos(0.75F, 1.1F).bend(25, 0).arms(-70, 25).legs(-85, 5, 95).head(20);
		s.me.at(10).pos(1.2F, 1.38F).bend(30, 0).arms(30, 30).crouch(55, 1.45F);
		s.me.at(13).pos(1.15F, 1.6F).flip(-10).bend(-8, 0).arms(-165, 12).legs(5, 4, 10).head(-10);
		s.me.at(18).pos(0.9F, 3.3F).flip(-170).tuck();
		s.me.at(22).pos(0.55F, 3.5F).flip(-340).bend(10, 0).arms(-100, 50).legs(-60, 8, 90).head(25);
		s.me.at(26).pos(0.65F, 2.1F).flip(-385).bend(20, 0).right(20, 35, 0).left(10, 40, 0).rleg(-20, 2, 0).lleg(-80, 4, 115).head(30);
		s.me.at(30).pos(0.95F, 0.28F).flip(-388).rleg(-18, 2, 0).hit();
		s.me.at(35).pos(0.55F, 0).flip(-360).bend(35, 0).right(-55, 5, 0).left(25, 35, 0).crouch(58, 0).head(-10);
		s.me.at(48).pos(0.3F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(8).bend(5, 0).arms(-60, 15).head(-20);
		s.foe.at(10).bend(22, 0).arms(-25, 25).legs(-22, 5, 44).pos(1.3F, -0.05F).head(35).hit();
		s.foe.at(15).pos(1.25F, 0).bend(28, 0).legs(-10, 5, 20).arms(-15, 20);
		s.foe.at(23).pos(1.3F, 0).bend(-5, 0).arms(-70, 20).legs(0, 5, 8).head(-45);
		s.foe.at(27).pos(1.35F, 0).bend(-8, 0).arms(-110, 20).hit();
		s.foe.at(30).pos(1.7F, 0).flip(-90).lie().hit();
		s.foe.at(35).lie();
		s.ends(true, 0);
	}

	/** w7: a high leap, over forwards, and the heel brought down on the crown of the head. */
	private static void heel() {
		Scene s = scene("W_HEEL", 46, 28);
		s.me.at(0).stand();
		s.me.at(5).pos(-0.15F, 0).bend(35, 0).arms(40, 15).crouch(58, 0).head(-25);
		s.me.at(11).pos(-0.05F, 2.3F).bend(-5, 0).arms(-165, 15).legs(5, 4, 15).head(-10);
		s.me.at(16).pos(0.1F, 2.9F).flip(160).tuck();
		s.me.at(20).pos(0.3F, 2.1F).flip(335).bend(15, 0).arms(-20, 45).rleg(-150, 2, 15).lleg(-10, 4, 30).head(20);
		s.me.at(24).pos(0.5F, 0.95F).flip(365).bend(28, 0).arms(15, 45).rleg(-62, 2, 0).lleg(5, 4, 45).head(25).hit();
		s.me.at(29).pos(-0.2F, 0).flip(360).bend(35, 0).right(20, 35, 0).left(-50, 6, 0).crouch(55, 0).head(0);
		s.me.at(35).bend(20, 0).crouch(35, 0);
		s.me.at(46).pos(0, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(10).bend(-6, 0).arms(-45, 12).head(-40);
		s.foe.at(21).pos(1.3F, 0).bend(-8, 0).arms(-110, 20).legs(-5, 6, 10);
		s.foe.at(24).pos(1.3F, 0).bend(6, 0).head(10).hit();
		s.foe.at(26).pos(1.38F, -0.25F).flip(25).bend(45, 0).arms(-20, 30).legs(-40, 6, 85).head(45);
		s.foe.at(28).pos(1.45F, 0).flip(90).lieFace().hit();
		s.foe.at(32).lieFace();
		s.ends(false, 180);
	}
}
