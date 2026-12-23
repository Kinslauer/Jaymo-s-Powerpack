package com.jaymoskingdoms.client.films;

import static com.jaymoskingdoms.client.films.LoreFilmClient.*;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.client.MotionPrefs;
import com.jaymoskingdoms.client.films.LoreFilmClient.Actor;
import com.jaymoskingdoms.client.films.LoreFilmClient.Film;
import com.jaymoskingdoms.client.films.LoreFilmClient.Flesh;
import com.jaymoskingdoms.client.films.LoreFilmClient.Mana;
import com.jaymoskingdoms.client.films.LoreFilmClient.Role;
import com.jaymoskingdoms.films.FilmActor;
import com.jaymoskingdoms.films.Moves;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Long Defence in one take. Andy (2026-12-23), of the drawn film of it: "Replace it with the one-take version: hero
 * to hero down the line, clearings spread through the wood, then the chase, about two minutes", and "Staged: the same
 * shots and timing as the drawn films, acted by the game's real models, animations and effects".
 * <p>
 * The camera leaves the Keep's wall, comes down the road to the ford where the line is holding, and goes on up the road
 * through the wood from one of the four to the next, each in a clearing of their own with their own working: Ambrose's
 * day, Thessaly's wall of light, Grimsby's blade, Varro's fire. At the road's far end the sorcerer raises the dead out of
 * the ground under black flame; Varro marks his orc, which turns on them; the line comes up and holds them, and gives
 * way to open a road for the fifth, who has fought alone off to one side. The white comes up over him, he runs the road
 * they opened, slings himself from two trees and comes down on the sorcerer, who fades. The dead drop. The camera goes
 * back the way it came, past the soldiers stamping out the fires, to the four walking home to the Keep, who fade as
 * they go, and the last figure left standing on the road.
 * <p>
 * This is the script: who stands where, and what each does at which tick (20 to the second; the film keeps the timing
 * of Andy's reading of it, which is laid on recordings and never heard in the game). {@link LoreFilmClient} is the
 * stage it is played on, {@link LongDefenceSet} the ground, {@link FilmCamera} the camera's path. Places are in the
 * stage's measure: {@code f} blocks ahead of where you stand, {@code s} to the side, the camera's side being
 * {@code s > 0} from first to last (the 180 degree rule).
 */
final class LongDefenceTake {
	// ---- the beats (ticks) -------------------------------------------------------------------------------------------------

	/** The line holds at the ford; the camera reaches the first of the four. */
	static final int HELD = 306, FIVE = 351;
	/** Ambrose: his arms go up, and his day breaks over the wood. */
	static final int OLD = 402, DAY = 448, BREATH = 474;
	/** Thessaly: her wall of light goes up, and she throws it. */
	static final int WARD = 528, PUSH = 569;
	/** Grimsby's three cuts. */
	static final int CUT1 = 622, CUT2 = 639, CUT3 = 653;
	/** Varro: his axe, then his fire down the road until it ends. */
	static final int BLADE = 706, FIRE_OUT = 725, FIRE_ENDS = 767, THEN = 782;
	/** The sorcerer's summons, its lightning, the black flame, and the first of the dead up; more of them; then each of the line finds one. */
	static final int SUMMON = 826, STRIKE = SUMMON + 22, DARK = 860, RISING = 890, BLACK = 930, MORE = 1028, EACH = 1039;
	/** Varro's orc reaches him ({@link LoreFilmClient#marking}); it turns on the dead; Varro goes in after it. */
	static final int VARRO = 1072, SAW = 1075, FOUGHT = 1173, VARRO_ON = 1194;
	/** The line opens a road; the sorcerer calls up more. */
	static final int OPENS = 1224, NEED = 1269;
	/** The fifth: the white comes up, its first tendril, he is clad; his run, his roll, the two trees take hold, they let him fly, he lands on the sorcerer. */
	static final int DON = 1489, WHIP = 1508, CLAD = 1529, RUN = 1540, ROLL = 1561, HUNG = 1604, SLING = 1639, T_HIT = 1701, T_END = 1707;
	/** After: the three by their fires are gone from them, the four are on the road home, they set off, they fade, and the last figure looks round. */
	static final int OVER = 1806, BEAT = 1885, HOME = 1925, GO = 2065, FADES = 2115, LAST = 2166;

	// ---- the places --------------------------------------------------------------------------------------------------------

	/** Where each of the four stands in the wood: Ambrose, Thessaly, Grimsby, Varro. */
	static final double[][] HEARTHS = {{25.5, -7.0}, {38.5, -16.0}, {52.0, -7.5}, {64.6, -0.4}};
	/** Where the fifth makes his stand, and the sorcerer's ground. */
	static final double[] QUIET = {61.0, -17.0}, SORCERER = {87.5, 0.0};
	/**
	 * The road the line opens for the fifth: from where he stands, {@code AWAY} is along it and {@code FAR} across it
	 * (toward the side away from the camera). It reaches from ROAD_BACK behind him to ROAD_ON ahead and from ROAD_NEAR
	 * (the camera's side) to ROAD_FAR across; whoever is in it at {@link #OPENS} goes over to the far side.
	 */
	static final double[] AWAY = {0.662, 0.749}, FAR = {0.749, -0.662};
	static final double ROAD_BACK = -2.0, ROAD_ON = 24.0, ROAD_NEAR = -6.8, ROAD_FAR = 2.2;

	/**
	 * The line, pair by pair: a hearthlander and one of the host, {where they meet (f, s), how it ends, the tick the
	 * loser falls, whether the hearthlander wins, whether it's a Warrior-born he fights (else an orc)}. The first eight
	 * are at the ford; the rest are small fights off in the wood between the four's clearings (Andy: "the skirmishes
	 * should be spread furhter apart in the forest, not just one after the other").
	 */
	static final double[][] PAIRS = {
		{10.6, 1.1, IMPALE, 295, 1, 0}, {13.6, -1.7, SEVER, 271, 1, 1}, {16.4, 1.9, BEHEAD, 312, 1, 0}, {9.2, -4.2, BEHEAD, 249, 1, 1},
		{12.6, -5.8, SEVER, 412, 0, 0}, {17.3, -4.6, IMPALE, 367, 1, 0}, {15.2, -8.6, BEHEAD, 288, 1, 1}, {8.4, -8.2, SEVER, 343, 1, 0},
		{19.2, -12.8, IMPALE, 375, 1, 0}, {23.6, -14.6, BEHEAD, 422, 0, 1}, {30.6, -13.6, SEVER, 480, 1, 0}, {34.4, -11.8, IMPALE, 492, 1, 0},
		{31.2, -20.4, BEHEAD, 390, 1, 1}, {36.4, -24.0, SEVER, 544, 1, 0}, {43.2, -23.2, IMPALE, 569, 1, 0}, {46.6, -12.2, BEHEAD, 590, 1, 1},
		{48.6, -19.6, SEVER, 653, 0, 0}, {49.2, -14.8, IMPALE, 632, 1, 0}, {55.6, -15.2, BEHEAD, 660, 1, 1}, {59.4, -8.2, SEVER, 674, 1, 0},
		{61.6, -5.8, IMPALE, 694, 1, 0}, {22.0, 6.8, BEHEAD, 357, 1, 1}, {32.6, 3.4, SEVER, 585, 1, 0}, {42.4, -1.6, IMPALE, 618, 1, 0},
		{50.6, 4.2, BEHEAD, 704, 1, 1}, {56.4, -22.4, SEVER, 902, 1, 0}, {66.6, -22.6, IMPALE, 942, 1, 1}, {13.6, -14.4, BEHEAD, 334, 0, 0}};
	/** How many of those are at the ford, and how far either side of where they meet the two of a pair stand. */
	static final int FORD = 8;
	static final double PAIR_HALF = 0.85;
	/** Where a pair's loser falls this long into its finisher (a beheading takes longer). */
	static final int FALLS = 15, HEAD_FALLS = 19;
	/** A hearthlander who falls is answered for: {his pair, the pair whose man cuts his killer down}, this long after. */
	static final int[][] AVENGED = {{27, 6}, {4, 7}, {9, 8}, {16, 17}};
	static final int AVENGED_AFTER = 62;
	/** The men who come up the road and into the fight with the dead once the four have done their work: the reserve, then these pairs' men. */
	static final int[] LATE_PAIRS = {0, 1, 2, 3, 5, 6, 15, 17, 18, 19, 20, 23, 24};
	/** The men who end the film stamping out fires back down the road ({their pair, the fire's f, s}). */
	static final double[][] STRAYS = {{14, 43.4, -2.2}, {22, 37.2, 1.4}, {11, 34.8, -4.4}, {10, 28.4, -3.2}, {21, 24.6, 1.2}};
	static final int RESERVE = 9;

	/** The dead, group by group: {where it comes up (f, s), the tick, what it is, how many}. */
	static final int ORCS = 0, PIGLINS = 1, COVERED = 2;
	static final double[][] GROUPS = {
		{81.0, 0.2, 898, ORCS, 3}, {79.2, -0.6, 912, ORCS, 3}, {77.2, -2.6, 947, ORCS, 3}, {78.4, 0.9, 961, COVERED, 2}, {74.4, -0.9, 978, PIGLINS, 3},
		{75.2, -4.8, 984, PIGLINS, 3}, {72.4, 1.0, 994, PIGLINS, 2}, {80.8, -4.4, 1002, ORCS, 3}, {70.6, -3.2, 1018, ORCS, 3}, {73.2, -7.4, 1026, PIGLINS, 4},
		{77.8, -8.0, 1032, ORCS, 3}, {71.4, -1.4, 1036, COVERED, 2}, {82.6, 1.0, 1039, PIGLINS, 3}, {68.2, -6.2, 1049, ORCS, 3}, {84.2, -3.6, 1051, ORCS, 2},
		{75.6, 0.8, 1222, PIGLINS, 3}, {80.0, -1.8, 1242, PIGLINS, 3}, {75.5, -9.4, 1269, ORCS, 3}, {83.0, 0.4, 1279, ORCS, 2}};
	/** The group Varro's orc takes its two from, once it has turned. */
	static final int ORCS_PREY = 6;
	/** How long one of them takes to come up out of the ground (ticks), and how fast it goes once up (blocks a tick). */
	static final int RISE = 35;
	static final double SHUFFLE = 0.075;

	/** How fast a man of the line walks, jogs and runs with a purpose (blocks a tick). */
	static final double STEP = 0.14, JOG = 0.185, PRESS = 0.195;

	// ---- the fifth's run ---------------------------------------------------------------------------------------------------

	/** Where he is on his run, tick by tick ({tick, f, s}), and how high off the ground ({tick, up}): hung between the two trees, flung, and down on the sorcerer. */
	static final double[][] RUN_KEYS = {{RUN, 61.0, -17.0}, {RUN + 18, 65.0, -12.0}, {RUN + 33, 69.0, -7.2}, {RUN + 47, 73.0, -2.8}, {RUN + 62, 76.2, 0.2},
		{HUNG + 10, 75.6, 0.3}, {SLING - 2, 74.6, 0.0}, {SLING + 6, 76.6, 0.0}, {SLING + 44, 82.1, 0.0}, {T_HIT, 86.15, 0.0}};
	static final double[][] RUN_HIGH = {{HUNG, 0.0}, {HUNG + 16, 1.5}, {SLING - 1, 1.75}, {SLING + 15, 5.6}, {SLING + 30, 5.3}, {T_HIT, 0.15}, {T_HIT + 6, 0.0}};
	/** The two trees he slings himself from ({f, s, how high his cords take hold}); they are the first two of the wood's. */
	static final double[][] SLING_TREES = {{78.5, -4.5, 3.5}, {79.5, 8.5, 3.9}};
	/** The dead in his way: {f, s, what it is, the tick it comes up, the tick it cuts at him, how far it is thrown (f, s) and how high (0: he goes under it)}. */
	static final double[][] IN_HIS_WAY = {{67.6, -10.4, COVERED, 1314, 1557, 0.0, 0.0, 0.0}, {71.5, -5.9, PIGLINS, 1328, 1571, -3.5, -6.5, 3.4},
		{75.3, -1.9, ORCS, 1344, 1587, 2.5, -7.0, 3.0}};
	/** The sorcerer's bolts at him as he comes (ticks into his run). */
	static final int[] BOLTS_AT_HIM = {8, 26, 44};

	// ---- the camera --------------------------------------------------------------------------------------------------------

	/** The camera's keys: {tick, eye (f, s, up), what it looks at (f, s, up), the lens it was framed for}; heights over the ground you stand on. */
	/** The most the last shots are moved in toward the Keep: they are framed past the one left on the road, a few blocks from the eye. */
	static final double OVER_SHOULDER = 1.3;
	/** ...and the first, from the Keep's wall with its stones in the corner of the frame, isn't moved in at all. */
	static final double ON_THE_WALL = 0.0;
	static final double[][] KEYS = {
		{0, -69.50, 13.40, 20.90, -46.00, 4.50, 16.40, 50, ON_THE_WALL}, {48, -64.20, 12.90, 21.10, -36.00, 2.00, 12.00, 50, ON_THE_WALL}, {100, -46.00, 9.80, 15.00, -8.00, -0.50, 1.50, 52},
		{152, -24.00, 8.40, 6.20, 8.00, -1.00, 0.80, 52}, {198, -4.50, 7.40, 2.70, 14.00, -1.00, 1.10, 50}, {235, 4.20, 6.60, 1.90, 13.80, -1.00, 1.15, 48},
		{259, 8.60, 5.70, 1.65, 14.00, -1.20, 1.20, 46}, {287, 9.90, 5.30, 1.60, 13.00, 0.60, 1.10, 45}, {306, 14.30, 6.30, 1.65, 16.80, 1.60, 1.15, 43},
		{324, 15.30, 6.20, 1.75, 17.90, 1.30, 1.20, 43}, {361, 20.40, 2.20, 2.10, 25.80, -7.50, 1.50, 47}, {404, 26.40, -3.00, 1.50, 26.00, -7.10, 1.45, 42},
		{440, 27.10, -3.20, 1.30, 26.10, -7.20, 1.85, 42}, {464, 27.50, -2.40, 1.45, 27.30, -7.40, 1.70, 46}, {486, 31.00, -4.20, 1.80, 36.50, -14.50, 1.40, 47},
		{520, 36.20, -8.60, 1.80, 38.90, -15.90, 1.35, 45}, {536, 39.60, -11.10, 1.60, 39.30, -16.00, 1.35, 43}, {559, 40.00, -11.20, 1.50, 39.80, -16.10, 1.35, 42},
		{577, 41.60, -10.40, 1.80, 43.60, -15.30, 1.30, 45}, {604, 48.20, -5.80, 1.90, 50.60, -10.00, 1.30, 45}, {620, 52.80, -3.30, 1.60, 52.60, -7.60, 1.20, 42},
		{639, 54.10, -3.40, 1.55, 54.00, -7.70, 1.20, 42}, {658, 55.50, -3.50, 1.60, 55.00, -8.10, 1.20, 42}, {677, 59.40, -0.20, 1.80, 60.00, -5.40, 1.30, 45},
		{704, 65.30, 4.50, 1.40, 65.30, -0.30, 1.45, 42}, {719, 65.90, 3.70, 1.15, 65.00, -0.40, 1.60, 42}, {733, 64.60, 5.10, 1.50, 67.60, -0.50, 1.50, 50},
		{759, 63.60, 6.40, 2.80, 71.50, -0.80, 1.30, 54}, {780, 66.50, 6.20, 4.40, 80.00, -0.40, 1.60, 50}, {826, 82.40, 4.80, 2.30, 87.30, -0.10, 1.70, 45},
		{853, 85.60, 4.00, 0.95, 87.30, -0.10, 1.75, 44}, {876, 84.70, 4.60, 1.00, 86.60, -0.40, 1.60, 47}, {892, 80.70, 5.90, 1.20, 83.40, -0.80, 1.20, 48},
		{959, 78.40, 6.30, 1.35, 79.30, -0.60, 1.00, 46}, {992, 75.00, 6.40, 1.50, 75.50, -0.90, 1.05, 45}, {1028, 72.60, 7.60, 2.40, 74.60, -1.80, 0.90, 47},
		{1051, 69.80, 8.00, 3.40, 73.20, -1.60, 0.80, 48}, {1079, 67.90, 5.80, 1.90, 69.00, 0.20, 1.25, 43}, {1098, 67.40, 4.70, 1.55, 68.20, 0.30, 1.35, 41},
		{1120, 68.60, 4.20, 1.35, 68.30, 0.30, 1.20, 41}, {1144, 69.40, 4.70, 1.45, 68.90, 0.30, 1.30, 42}, {1168, 70.40, 5.90, 1.70, 71.60, 0.10, 1.15, 44},
		{1194, 70.20, 6.80, 2.20, 73.60, -0.30, 1.20, 45}, {1234, 76.60, 6.40, 3.20, 86.80, -0.20, 1.80, 37}, {1254, 78.40, 5.50, 2.50, 87.20, -0.20, 1.75, 34},
		{1265, 77.20, 5.60, 2.70, 83.00, -1.20, 1.60, 40}, {1293, 72.90, 3.20, 3.20, 73.40, -4.60, 1.60, 45}, {1317, 67.40, -3.40, 3.20, 65.40, -12.00, 1.40, 46},
		{1351, 61.70, -11.20, 1.70, 61.60, -17.00, 1.25, 42}, {1406, 60.10, -12.20, 1.60, 61.50, -17.00, 1.20, 41}, {1455, 61.10, -12.70, 1.50, 61.60, -17.00, 1.20, 41},
		{1483, 62.50, -13.20, 1.40, 61.30, -17.00, 1.20, 40}, {1505, 63.70, -13.90, 1.15, 61.20, -16.90, 1.15, 41}, {1526, 64.30, -12.70, 1.20, 61.30, -16.80, 1.25, 45},
		{1704, 82.40, 4.20, 1.90, 87.20, 0.00, 1.40, 48}, {1733, 82.20, 4.50, 1.70, 87.30, 0.00, 1.50, 44}, {1769, 82.60, 5.60, 2.60, 85.80, -1.00, 1.50, 47},
		{1806, 81.40, 6.40, 3.40, 83.40, -1.60, 1.30, 48}, {1840, 79.30, 6.40, 3.00, 80.40, -1.90, 1.10, 47}, {1885, 73.40, 6.20, 2.30, 72.00, -2.20, 0.90, 46},
		{1905, 69.40, 6.50, 2.20, 64.60, -1.80, 1.00, 47}, {1925, 61.50, 6.60, 2.40, 53.00, -1.20, 1.60, 47}, {1959, 46.00, 6.60, 2.80, 31.00, 0.20, 1.90, 48},
		{1993, 25.60, 6.50, 3.10, 4.00, 0.40, 4.60, 47}, {2015, 19.00, 6.35, 3.20, -32.00, 0.00, 12.00, 45}, {2041, 18.60, 6.20, 3.10, -40.00, 0.00, 12.50, 43},
		{2089, 12.20, 5.40, 2.40, -22.00, 0.30, 5.60, 42}, {2131, 8.40, 5.00, 2.00, -24.00, 0.60, 5.20, 42}, {2153, 3.60, 5.30, 1.90, -24.00, 1.30, 4.80, 41},
		{2190, -4.20, 5.10, 1.70, -20.00, 1.20, 3.60, 41}, {2232, -5.20, 4.40, 1.15, -32.00, 2.80, 7.60, 47, OVER_SHOULDER},
		{2256, -5.60, 4.00, 0.95, -35.50, 3.50, 10.20, 50, OVER_SHOULDER}, {2347, -5.70, 3.90, 0.85, -36.00, 3.60, 10.90, 50, OVER_SHOULDER}};
	/** On a kingdom's seat the real seat stands where the Keep would: the film opens outside it instead (in place of the first three keys). */
	static final double[][] SEAT_KEYS = {{0, -27.00, 10.50, 9.50, 0.00, 0.00, 1.50, 50}, {48, -26.50, 10.00, 9.00, 3.00, -0.50, 1.20, 50},
		{100, -25.50, 9.20, 7.60, 6.00, -0.80, 1.00, 52}};
	/** The chase: the camera rides with the fifth ({tick, eye and what it looks at as far from him (f, s, up), lens}), eased in and out of the path over CHASE_EASE ticks. */
	static final double[][] CHASE = {{1546, 1.20, 4.60, 0.70, 0.50, 0.20, 1.10, 48}, {1562, -1.40, 4.20, 0.85, 0.90, 0.30, 1.00, 53},
		{1582, -3.00, 3.70, 1.10, 1.50, 0.20, 1.10, 56}, {1611, -3.10, 3.00, 0.95, 1.60, 0.00, 1.20, 50}, {1634, -2.70, 2.90, 0.55, 1.20, 0.00, 1.15, 45},
		{1647, -4.20, 3.30, 1.50, 2.50, 0.00, 0.90, 60}, {1665, -3.90, 3.00, 1.30, 3.20, 0.00, -0.50, 54}, {1694, -3.60, 3.10, 1.70, 1.80, 0.00, 0.70, 52}};
	static final double CHASE_EASE = 16.0, CHASE_SMOOTH = 5.0;
	/** What shakes it: {tick, how hard (radians), how long it rings (seconds)}; scaled by the player's own shake setting. */
	static final double[][] SHAKES = {{308, 0.02, 0.4}, {449, 0.035, 0.5}, {569, 0.04, 0.5}, {653, 0.015, 0.3}, {725, 0.03, 2.2}, {838, 0.02, 2.6}, {862, 0.03, 1.4},
		{1173, 0.012, 0.3}, {1508, 0.045, 0.6}, {1639, 0.045, 0.5}, {1701, 0.10, 1.1}};
	/** The camera is never nearer the ground than this (blocks). */
	static final double EYE_LOW = 0.55;
	static final FilmCamera PATH = FilmCamera.through(KEYS, LENGTH + 1), SEAT_PATH = FilmCamera.through(seatKeys(), LENGTH + 1), RIDE = FilmCamera.riding(CHASE);

	private static double[][] seatKeys() {
		double[][] keys = KEYS.clone();
		System.arraycopy(SEAT_KEYS, 0, keys, 0, SEAT_KEYS.length);
		return keys;
	}

	/** Where the fifth is at {@code t}: {f, s, how high}. */
	static double[] quiet(double t) {
		double[][] k = RUN_KEYS;
		double[] out = {k[0][1], k[0][2], 0.0};
		if (t >= k[k.length - 1][0]) {
			out[0] = k[k.length - 1][1];
			out[1] = k[k.length - 1][2];
		} else {
			for (int i = 0; i + 1 < k.length && t > k[i][0]; i++) {
				double u = Mth.clamp((t - k[i][0]) / (k[i + 1][0] - k[i][0]), 0.0, 1.0);
				out[0] = Mth.lerp(u, k[i][1], k[i + 1][1]);
				out[1] = Mth.lerp(u, k[i][2], k[i + 1][2]);
			}
		}
		double[][] h = RUN_HIGH;
		for (int i = 0; i + 1 < h.length; i++) {
			if (t >= h[i][0] && t < h[i + 1][0]) {
				out[2] = Mth.lerp(LongDefenceSet.step(h[i][0], h[i + 1][0], t), h[i][1], h[i + 1][1]);
			}
		}
		return out;
	}

	/** The camera's shot at {@code t}: {eye f, s, up, target f, s, up, lens}. */
	static double[] shot(boolean seat, double t) {
		double[] main = (seat ? SEAT_PATH : PATH).at(t);
		double first = CHASE[0][0], last = CHASE[CHASE.length - 1][0];
		double riding = LongDefenceSet.step(first - CHASE_EASE, first, t) * LongDefenceSet.step(last + CHASE_EASE, last, t);
		if (riding <= 0.0) {
			return main;
		}
		// (where he is, smoothed: the camera goes with his run, not with every step of it)
		double[] him = new double[3];
		double sum = 0.0;
		for (int i = -12; i <= 12; i++) {
			double w = Math.exp(-0.5 * (i / CHASE_SMOOTH) * (i / CHASE_SMOOTH));
			double[] at = quiet(t + i);
			for (int j = 0; j < 3; j++) {
				him[j] += at[j] * w;
			}
			sum += w;
		}
		double[] ride = RIDE.at(t - first);
		for (int j = 0; j < 6; j++) {
			main[j] = Mth.lerp(riding, main[j], ride[j] + him[j % 3] / sum);
		}
		main[6] = Mth.lerp(riding, main[6], ride[6]);
		main[7] = Mth.lerp(riding, main[7], ride[7]);
		return main;
	}

	/**
	 * The camera this frame, {x, y, z, yaw, pitch}. A key framed for a longer lens than the game shows is taken from
	 * nearer instead ({@link FilmCamera#eye}): a film never changes the field of view.
	 */
	static double[] view(Film f, Minecraft minecraft, float t) {
		double[] shot = shot(f.onSeat, t), eye = FilmCamera.eye(shot, minecraft.options.fov().get());
		Vec3 pos = spot(f, eye[0], eye[1], eye[2]), look = spot(f, shot[3], shot[4], shot[5]);
		pos = new Vec3(pos.x, Math.max(pos.y, f.ground(pos.x, pos.z) + EYE_LOW), pos.z);
		f.eye = pos;
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? f.fwd : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z)), pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		float shaken = MotionPrefs.shake();
		for (double[] shake : SHAKES) {
			double u = (t - shake[0]) / 20.0;
			if (shaken > 0.0F && u >= 0.0 && u < shake[2] * 2.5) {
				double k = shake[1] * Math.exp(-u / shake[2] * 2.3) * Math.min(1.0, 30.0 * u) * shaken;
				yaw += Math.toDegrees(k * 0.5 * Math.sin(47.0 * u));
				pitch += Math.toDegrees(k * 0.6 * Math.sin(53.0 * u + 1.0));
			}
		}
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	/** The stage point {@code (fw, s)}, {@code up} over the height you stood at. */
	static Vec3 spot(Film f, double fw, double s, double up) {
		return new Vec3(f.origin.x + f.fwd.x * fw + f.right.x * s, f.base + up, f.origin.z + f.fwd.z * fw + f.right.z * s);
	}

	/** How near the camera's eye ever comes to {@code (tf, ts)} (blocks), and how high it is when it is nearest: {how near, how high}. */
	static double[] camera(double tf, double ts) {
		double near = Double.MAX_VALUE, high = 0.0;
		for (int t = 0; t <= LENGTH; t += 2) {
			double[] shot = shot(false, t);
			// (the eye may be moved in toward what it looks at: all of that line, as far in as it goes)
			double lf = shot[3] - shot[0], ls = shot[4] - shot[1], length = Math.max(1.0E-6, Math.sqrt(lf * lf + ls * ls));
			double along = Mth.clamp(((tf - shot[0]) * lf + (ts - shot[1]) * ls) / length, 0.0, Math.min(shot[7], length));
			double d = distance(tf, ts, shot[0] + lf / length * along, shot[1] + ls / length * along);
			if (d < near) {
				near = d;
				high = Math.max(shot[2], shot[2] + (shot[5] - shot[2]) * along / length);
			}
		}
		return new double[] {near, high};
	}

	/**
	 * What may grow where the camera goes. Its eye is often lower than a fern, and tall grass between it and a man hides
	 * him: within EYE_BARE of where the eye passes lower than EYE_OVER above the ground nothing grows (0), and along the
	 * first SIGHT_FAR blocks it looks down from there (SIGHT_BARE to either side, and SIGHT_WIDENS more for each block
	 * out) only short grass does (1); anywhere else, anything (2).
	 */
	static final double EYE_BARE = 2.4, EYE_OVER = 2.8, SIGHT_BARE = 1.3, SIGHT_WIDENS = 0.45, SIGHT_FAR = 11.0;
	static final double SIGHT_REACH = SIGHT_FAR + SIGHT_BARE + SIGHT_FAR * SIGHT_WIDENS;
	static final int TRACK_STEP = 3;
	private static double @Nullable [][] track;

	static int grownBy(double fw, double s) {
		double[][] way = track;
		if (way == null) {
			// (the eye as far in toward what it looks at as it is ever moved, and as it is framed: both, and on a seat too)
			List<double[]> found = new ArrayList<>();
			for (int seat = 0; seat < 2; seat++) {
				for (int t = 0; t <= LENGTH; t += TRACK_STEP) {
					double[] shot = shot(seat == 1, t);
					double lf = shot[3] - shot[0], ls = shot[4] - shot[1], length = Math.max(1.0E-6, Math.sqrt(lf * lf + ls * ls));
					for (double in = 0.0; in <= Math.min(shot[7], length); in += FilmCamera.DOLLY_MOST / 2.0) {
						double ef = shot[0] + lf / length * in, es = shot[1] + ls / length * in, high = shot[2] + (shot[5] - shot[2]) * in / length;
						if (Math.max(high, EYE_LOW) - LongDefenceSet.lie(ef, es) < EYE_OVER) {
							found.add(new double[] {ef, es, lf / length, ls / length, Math.min(SIGHT_FAR, length - in)});
						}
					}
				}
			}
			track = way = found.toArray(new double[0][]);
		}
		int may = 2;
		for (double[] eye : way) {
			double df = fw - eye[0], ds = s - eye[1];
			if (Math.abs(df) > SIGHT_REACH || Math.abs(ds) > SIGHT_REACH) {
				continue;
			}
			if (df * df + ds * ds < EYE_BARE * EYE_BARE) {
				return 0;
			}
			double along = df * eye[2] + ds * eye[3];
			if (along > 0.0 && along < eye[4] && Math.abs(df * eye[3] - ds * eye[2]) < SIGHT_BARE + along * SIGHT_WIDENS) {
				may = 1;
			}
		}
		return may;
	}

	// ---- the staging -------------------------------------------------------------------------------------------------------

	final Film f;
	/** The staging's own dice (the same every time it is staged). */
	private final Random dice = new Random(20261223L);
	/** What is to be done at which tick. */
	private final Map<Integer, List<Runnable>> cues = new HashMap<>();
	private int now = -1;
	private final Actor[] men = new Actor[PAIRS.length], foes = new Actor[PAIRS.length];
	private final List<Actor> reserve = new ArrayList<>();
	/** Everyone the sorcerer raises, in the order they come up, and those of them no man of the line has taken on. */
	private final List<Risen> risen = new ArrayList<>();
	private final List<Toss> tosses = new ArrayList<>();
	private final List<Stamper> stampers = new ArrayList<>();
	private final List<double[]> wardHits = new ArrayList<>();
	/** Varro's orc's two, and when it cuts the first of them down (-1 until it has its axe). */
	private final List<Risen> prey = new ArrayList<>();
	private int orcCuts = -1;
	private int dead;

	/** One of the dead: the actor, where it comes up and when, and the man of the line who has taken it on. */
	private static final class Risen {
		final Actor a;
		final double f, s;
		final int born;
		@Nullable Actor man;
		/** Where its fight is (the man's place there), when it sets off for it and when the two of them are at it. */
		double atF, atS;
		int comes, joins;
		/** Which of {@link #GROUPS} it came up with (-1: it has a scene of its own). */
		int group = -1;

		Risen(Actor a, double f, double s, int born) {
			this.a = a;
			this.f = f;
			this.s = s;
			this.born = born;
		}
	}

	/** An actor moved by hand: from {@code (f0, s0)} to {@code (f1, s1)} over {@code ticks} from {@code from}, {@code high} at the top of its arc. */
	private record Toss(Actor a, int from, int ticks, double f0, double s0, double f1, double s1, double high) {
	}

	LongDefenceTake(Film f) {
		this.f = f;
	}

	private void at(int tick, Runnable what) {
		this.cues.computeIfAbsent(Math.max(tick, this.now + 1), k -> new ArrayList<>()).add(what);
	}

	/** {@code a} is its scene's from here: it goes to {@code (fw, s)} at {@code speed} and fights nobody. */
	private static void go(Actor a, double fw, double s, double speed) {
		a.scripted = true;
		a.foe = null;
		a.toF = fw;
		a.toS = s;
		a.speed = speed;
	}

	/** From {@code tick}, {@code a} walks from {@code from} through each of {@code points} at {@code speed}; gives the tick it should be at the last. */
	private int route(Actor a, int tick, double speed, double[] from, double[]... points) {
		double when = tick;
		double[] last = from;
		for (double[] point : points) {
			this.at((int)Math.round(when), () -> go(a, point[0], point[1], speed));
			when += distance(last[0], last[1], point[0], point[1]) / speed;
			last = point;
		}
		return (int)Math.ceil(when);
	}

	/** Out of the film for now: not seen, and well under the ground. */
	private void stow(Actor a) {
		hide(this.f, a);
		a.scripted = true;
		a.sink = a.sinkTo = GONE_UNDER;
		a.snap = true;
	}

	/** Back into it at {@code (fw, s)}, turned {@code turn} from the way the stage faces. */
	private void unstow(Actor a, double fw, double s, float turn) {
		show(this.f, a);
		a.f = a.toF = fw;
		a.s = a.toS = s;
		a.sink = a.sinkTo = 0.0;
		a.yaw = this.f.yaw + turn;
		a.restYaw = a.yaw;
		a.snap = true;
	}

	/** {@code a} goes down at {@code tick}, the way {@code death} has it. */
	private static void fell(Actor a, String death, int tick) {
		a.death = death;
		a.fallAt = tick;
	}

	private void toss(Actor a, int ticks, double f1, double s1, double high) {
		a.scripted = true;
		this.tosses.add(new Toss(a, this.now, ticks, a.f, a.s, f1, s1, high));
	}

	private Vec3 p(double fw, double s, double up) {
		return this.f.at(fw, s, up);
	}

	private double roll(double by) {
		return (this.dice.nextDouble() * 2.0 - 1.0) * by;
	}

	/** Whether {@code (fw, s)} is in the road the line opens for the fifth. */
	static boolean inRoad(double fw, double s) {
		double df = fw - QUIET[0], ds = s - QUIET[1], a = df * AWAY[0] + ds * AWAY[1], q = df * FAR[0] + ds * FAR[1];
		return a > ROAD_BACK && a < ROAD_ON && q > ROAD_NEAR && q < ROAD_FAR;
	}

	/** {@code (fw, s)} moved across to {@code q} beyond the road's far side, if it is in the road. */
	static double[] aside(double fw, double s, double q) {
		if (!inRoad(fw, s)) {
			return new double[] {fw, s};
		}
		double df = fw - QUIET[0], ds = s - QUIET[1], a = df * AWAY[0] + ds * AWAY[1];
		return new double[] {QUIET[0] + AWAY[0] * a + FAR[0] * q, QUIET[1] + AWAY[1] * a + FAR[1] * q};
	}

	/** The cast and everything they will do, set out before the first tick. */
	void stage() {
		Film f = this.f;
		this.line();
		this.heroes();
		this.sorcerer();
		this.raised();
		this.lateFight();
		this.fifth();
		this.after();
		this.imps();
		name(f, "varro", f.varro);
		name(f, "thessaly", f.thessaly);
		name(f, "grimsby", f.grimsby);
		name(f, "ambrose", f.ambrose);
		name(f, "stranger", f.stranger);
		name(f, "sorcerer", f.sorcerer);
		name(f, "marked", f.marked);
		sound(f, SoundEvents.AMBIENT_CAVE.value(), 0.7F, 0.5F);
		sound(f, SoundEvents.RAID_HORN.value(), 1.0F, 0.5F);
	}

	// ---- the line ----------------------------------------------------------------------------------------------------------

	/** When each of the men who come up late is free to (the reserve, then {@link #LATE_PAIRS}' men), and where he is then. */
	private final int[] freeAt = new int[RESERVE + LATE_PAIRS.length];
	private final double[][] freeFrom = new double[RESERVE + LATE_PAIRS.length][];
	private int comers;

	private static double[] onRoad(double fw, double off) {
		return new double[] {fw, LongDefenceSet.road(fw) + off};
	}

	/** The men on the Keep's wall, the reserve coming down its road, and the line: at the ford and off in the wood, each man with one of the host on him. */
	private void line() {
		Film f = this.f;
		if (!f.onSeat) {
			double[][] wall = {{-61.4, 7.4}, {-61.6, 16.8}, {-61.6, -9.0}, {-61.6, -15.0}};
			for (int i = 0; i < wall.length; i++) {
				Actor a = soldier(f, 40 + i, wall[i][0], wall[i][1], 0.0F);
				if (a != null) {
					a.scripted = true;
					gait(f, a, Moves.IDLE, Moves.WALK);
				}
			}
		}
		for (int n = 0; n < RESERVE; n++) {
			double side = n % 2 == 0 ? 1.7 : -1.7, start = f.onSeat ? Math.max(-40.0 + 4.1 * n, -22.0 + 1.5 * n) : -40.0 + 4.1 * n;
			Actor a = soldier(f, 28 + n, start, LongDefenceSet.road(start) + side, 0.0F);
			if (a == null) {
				continue;
			}
			a.scripted = true;
			this.reserve.add(a);
			// down the road, in behind the line at the ford, and on up the road once it has held
			double speed = (4.3 + 0.25 * (n % 3)) / 20.0, ford = 7.0, far = 1.6 + 0.5 * n;
			List<double[]> way = new ArrayList<>();
			for (double fw = start + 8.0; fw < ford - 2.0; fw += 8.0) {
				double u = (fw - start) / (ford - start);
				way.add(onRoad(fw, side * (1.0 - u) - far * u));
			}
			way.add(onRoad(ford, -far));
			int there = this.route(a, 6 + 3 * n, speed, onRoad(start, side), way.toArray(new double[0][]));
			double[] formed = {6.5 - 0.5 * n, -2.6 - 0.8 * n};
			this.at(there, () -> go(a, formed[0], formed[1], STEP));
			int on = Math.max(there + 40, FIVE) + 10 + 6 * n;
			double[] last = onRoad(55.0 - 1.5 * n, side * 0.7);
			this.freeAt[n] = this.route(a, on, speed / 1.15, formed, onRoad(16.0, side * 0.7), onRoad(30.0, side * 0.7), onRoad(44.0, side * 0.7), last);
			this.freeFrom[n] = last;
		}
		for (int n = 0; n < PAIRS.length; n++) {
			double[] pair = PAIRS[n];
			boolean ford = n < FORD;
			double mf = pair[0] - PAIR_HALF, ff = pair[0] + PAIR_HALF, from = ford ? ff + 7.0 + this.dice.nextDouble() * 5.0 : ff + 3.4,
				side = ford ? pair[1] + (n % 2 == 0 ? 1.5 : -1.5) : pair[1];
			Actor man = soldier(f, n, mf, pair[1], 0.0F);
			Actor foe = pair[5] > 0.0 ? warriorBorn(f, n, from, side, 180.0F)
				: orc(f, "orc_" + n % 3, n, Role.HOST, Flesh.ORC, n % 2 == 0 ? Items.IRON_AXE : Items.STONE_AXE, from, side, 0.0, 180.0F);
			if (man == null || foe == null) {
				continue;
			}
			this.men[n] = man;
			this.foes[n] = foe;
			int arrives = (int)Math.round(20.0 * (n <= 2 ? 1.0 + 0.4 * n : ford ? 2.2 + 0.35 * n : 0.6 + this.dice.nextDouble() * 5.0));
			foe.team = 1;
			foe.speed = Math.max(0.04, (distance(from, side, mf, pair[1]) - STAND_OFF) / arrives);
			foe.foe = man;
			man.foe = foe;
			// (he holds his ground until it is on him)
			man.scripted = true;
			man.shieldLasts = this.shieldLasts();
			foe.shieldLasts = this.shieldLasts();
			if (pair[5] == 0.0 && n % 4 == 1) {
				hold(f, foe, EquipmentSlot.OFFHAND, id(Items.SHIELD));
			}
			f.legion.add(foe);
			f.fighters.add(foe);
			this.at(arrives, () -> man.scripted = false);
			int kind = (int)pair[2], falls = (int)pair[3];
			boolean holds = pair[4] > 0.0;
			this.at(falls - (kind == BEHEAD ? HEAD_FALLS : FALLS), () -> this.end(holds ? man : foe, holds ? foe : man, kind, 60));
			if (holds && !ford) {
				// his fight won: a step on, and a look up the road
				this.at(falls + 30, () -> {
					if (man.up() && man.foe == null) {
						go(man, man.f + 1.3, man.s + 0.5, STEP);
						man.restYaw = f.yaw;
					}
				});
			}
		}
		for (int[] avenged : AVENGED) {
			Actor killer = this.foes[avenged[0]], man = this.men[avenged[1]];
			if (killer == null || man == null) {
				continue;
			}
			int falls = (int)PAIRS[avenged[0]][3], kind = avenged[0] % 2 == 0 ? SEVER : IMPALE;
			this.at(falls + 12, () -> {
				man.scripted = false;
				man.foe = killer;
				killer.foe = man;
			});
			this.at(falls + AVENGED_AFTER - FALLS, () -> this.end(man, killer, kind, 80));
		}
		// the first three of the ford, their fights won, go on up the road to where Varro is
		double[][] ends = {{62.4, -2.9}, {60.2, -3.9}, {54.0, 1.8}};
		double[] off = {-1.0, 0.4, 0.9};
		int[] leave = {HELD + 44, HELD + 32, FIVE + 42};
		for (int n = 0; n < 3; n++) {
			Actor man = this.men[n];
			if (man != null) {
				this.freeAt[RESERVE + n] = this.route(man, leave[n], JOG, new double[] {PAIRS[n][0] - PAIR_HALF, PAIRS[n][1]}, onRoad(19.0, off[n]), onRoad(32.0, off[n]),
					onRoad(45.0, off[n]), onRoad(n == 2 ? 51.0 : 53.0, off[n]), ends[n]);
				this.freeFrom[RESERVE + n] = ends[n];
			}
		}
		for (int i = 3; i < LATE_PAIRS.length; i++) {
			double[] pair = PAIRS[LATE_PAIRS[i]];
			this.freeAt[RESERVE + i] = (int)pair[3] + 40;
			this.freeFrom[RESERVE + i] = new double[] {pair[0] - PAIR_HALF, pair[1]};
		}
	}

	/**
	 * How many blows a shield of the line or the host takes before it breaks, from one throw of the dice: one shield in
	 * SHIELD_ONE_IN breaks after SHIELD_LASTS blows or up to SHIELD_SPREAD - 1 more; the others hold for the whole film.
	 */
	private int shieldLasts() {
		int roll = this.dice.nextInt(SHIELD_SPREAD * SHIELD_ONE_IN);
		return roll < SHIELD_SPREAD ? SHIELD_LASTS + roll : Integer.MAX_VALUE;
	}

	/** {@code winner} ends {@code loser} with one of the stage's finishers, once they are within reach of one another (it waits up to {@code tries} ticks for that). */
	private void end(Actor winner, Actor loser, int kind, int tries) {
		if (winner.down || winner.fallAt >= 0 || loser.down || loser.fallAt >= 0) {
			return;
		}
		if (tries > 0 && distance(winner.f, winner.s, loser.f, loser.s) > REACH + 0.5) {
			this.at(this.now + 1, () -> this.end(winner, loser, kind, tries - 1));
			return;
		}
		winner.scripted = loser.scripted = false;
		this.f.finishes.add(begin(this.f, winner, loser, kind, this.now));
	}

	/**
	 * One of the host who comes at a hero: out of the film until its time, then in from {@code ahead} blocks up the road
	 * to stand at {@code (fw, s)} at {@code tick}, facing {@code hero}.
	 */
	private @Nullable Actor comer(boolean warrior, double fw, double s, double ahead, int tick, Actor hero) {
		Film f = this.f;
		int n = this.comers++;
		double from = fw + ahead, side = s + (n % 2 == 0 ? 1.0 : -1.0);
		Actor a = warrior ? warriorBorn(f, 50 + n, from, side, 180.0F)
			: orc(f, "orc_" + n % 3, n, Role.HOST, Flesh.ORC, n % 2 == 0 ? Items.IRON_AXE : Items.STONE_AXE, from, side, 0.0, 180.0F);
		if (a == null) {
			return null;
		}
		a.team = 1;
		f.legion.add(a);
		this.stow(a);
		double speed = 0.19;
		this.at(Math.max(1, tick - (int)Math.ceil(distance(from, side, fw, s) / speed)), () -> {
			this.unstow(a, from, side, 180.0F);
			go(a, fw, s, speed);
		});
		this.at(tick, () -> a.facing = hero);
		return a;
	}

	// ---- the four ----------------------------------------------------------------------------------------------------------

	/** A hero's bolt, thrown at nothing that falls to it: the cast, then light from the hand to where it lands. */
	private void spell(Actor mage, String move, int hue, int tick, double tf, double ts, double tup) {
		Film f = this.f;
		this.at(tick - 6, () -> act(f, mage, move));
		this.at(tick, () -> {
			Vec3 from = mage.e.position().add(0.0, 1.45, 0.0).add(f.fwd.scale(0.8)), to = this.p(tf, ts, tup), way = to.subtract(from);
			sound(f, from, SoundEvents.EVOKER_CAST_SPELL, 1.2F, 0.5F);
			sigil(f, from, way.normalize(), BOLT_SIGIL, hue, 10);
			shape(f, FX_BEAM, from, way, BOLT_BEAM, hue, 6);
			shape(f, FX_BLAST, to, Vec3.ZERO, BOLT_BLAST, hue, 10);
			for (int i = 1; i <= 6; i++) {
				particle(f, Fx.mote(hue, 1.0F), from.add(way.scale(i / 6.0)), 0.0, 0.0, 0.0);
			}
			for (int i = 0; i < 8; i++) {
				particle(f, Fx.spark(hue, 1.0F), to, spread(f, 0.12), f.rnd.nextDouble() * 0.12, spread(f, 0.12));
			}
		});
	}

	/** A working's light over the treetops, as the wall sees it before the camera has come down to the wood. */
	private void glow(int tick, double[] hearth, int hue) {
		Film f = this.f;
		this.at(tick, () -> {
			Vec3 high = this.p(hearth[0], hearth[1], 11.0 + f.rnd.nextDouble() * 2.0);
			shape(f, FX_BLAST, high, Vec3.ZERO, 3.0F, hue, 12);
			for (int i = 0; i < 14; i++) {
				particle(f, Fx.mote(hue, 2.0F), high.add(spread(f, 1.6), spread(f, 1.0), spread(f, 1.6)), 0.0, 0.02, 0.0);
			}
			flash(f, 0.04F);
		});
	}

	/** A bright cut through the air: the sweep of a blade from {@code from}, {@code reach} long. */
	private void arc(Vec3 from, Vec3 reach) {
		Film f = this.f;
		shape(f, FX_STROKE, from, reach, 0.5F, PALE, 6);
		particle(f, ParticleTypes.SWEEP_ATTACK, from.add(reach.scale(0.5)), 0.0, 0.0, 0.0);
		sound(f, from, SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.8F);
	}

	private void heroes() {
		Film f = this.f;
		double[] a0 = HEARTHS[0], t0 = HEARTHS[1], g0 = HEARTHS[2], v0 = HEARTHS[3];
		f.ambrose = mage(f, "ambrose", FilmActor.WIDE, a0, Items.BLAZE_ROD, null);
		f.thessaly = mage(f, "thessaly", FilmActor.SLIM, t0, null, null);
		// (Grimsby is a Sylvan elf, the others hearthlanders: long ears, and slighter than a man as the Sylvan are)
		f.grimsby = cast(f, new FilmTape.Cast(0, "grimsby", FilmActor.WIDE, FilmActor.ELF, false, Role.MAGE.ordinal(), Flesh.MAN.ordinal(), false, id(Items.IRON_SWORD), "",
			new float[] {(float)g0[0], (float)g0[1], 0.0F, 0.0F, (float)SYLVAN_SCALE}));
		f.varro = mage(f, "varro", FilmActor.WIDE, v0, Items.NETHERITE_AXE, null);
		Actor ambrose = f.ambrose, thessaly = f.thessaly, grimsby = f.grimsby, varro = f.varro;
		if (ambrose == null || thessaly == null || grimsby == null || varro == null) {
			return;
		}
		grimsby.restYaw = f.yaw;
		// what each of them wears is the game's own (the first of each that this game has; FilmGear draws it on them)
		Actor[] heroes = {thessaly, varro, ambrose, grimsby};
		for (int i = 0; i < heroes.length; i++) {
			heroes[i].scripted = true;
			for (int j = 0; j < GEAR_SLOTS.length; j++) {
				if (!HERO_GEAR[i][j].isEmpty()) {
					hold(f, heroes[i], GEAR_SLOTS[j], HERO_GEAR[i][j]);
				}
			}
		}
		aura(f, varro, VARRO_SHINE, false);
		aura(f, grimsby, GRIMSBY_SHINE, true);
		gait(f, varro, Moves.GUARD, Moves.WALK);
		gait(f, grimsby, Moves.GUARD, Moves.RUN);
		this.ambrose(ambrose, a0);
		this.thessaly(thessaly, t0);
		this.grimsby(grimsby, g0);
		this.varro(varro, v0);
		this.glow(126, t0, VIOLET);
		this.glow(138, g0, PALE);
		// their work done, the three throw what they have up the road at the dead (and stop to look when the fight turns)
		for (int t = SUMMON - 4; t < NEED + 54; t += 31) {
			if (t < EACH - 8 || t >= NEED) {
				this.spell(ambrose, "cast_right", GOLD, t, a0[0] + 8.0 + this.dice.nextDouble() * 3.0, a0[1] - 1.0 - this.dice.nextDouble() * 3.0, 1.1);
			}
			if (t + 20 < SAW + 4 || t >= NEED) {
				this.spell(thessaly, "cast_left", VIOLET, t + 10, t0[0] + 8.0 + this.dice.nextDouble() * 3.0, t0[1] - 1.0 - this.dice.nextDouble() * 3.0, 1.1);
				this.spell(grimsby, "cast_left", PALE, t + 20, g0[0] + 8.0 + this.dice.nextDouble() * 3.0, g0[1] - 1.0 - this.dice.nextDouble() * 3.0, 1.1);
			}
		}
		this.at(EACH, () -> act(f, ambrose, "look_round"));
		this.at(SAW + 12, () -> {
			act(f, thessaly, "look_round");
			act(f, grimsby, "look_round");
		});
		this.at(NEED, () -> {
			rest(f, ambrose);
			rest(f, thessaly);
			rest(f, grimsby);
		});
	}

	/** Ambrose: bolts of gold from his rod, and when they are all about him his arms go up and it is day. Those nearest are thrown back dead. */
	private void ambrose(Actor a, double[] h) {
		Film f = this.f;
		int[] bolts = {90, 152, 233, 300, 361};
		double[][] lands = {{3.6, -3.2}, {4.6, -0.2}, {3.6, -1.2}, {4.6, -2.7}, {3.2, -0.7}};
		for (int i = 0; i < bolts.length; i++) {
			this.spell(a, "cast_right", GOLD, bolts[i], h[0] + lands[i][0], h[1] + lands[i][1], 1.25);
			if (bolts[i] < 200) {
				this.glow(bolts[i], h, GOLD);
			}
		}
		double[][] stands = {{3.0, -0.8}, {3.8, 0.4}, {2.6, -2.6}, {4.8, 0.0}};
		int[] arrive = {359, 390, 396, 410};
		for (int n = 0; n < stands.length; n++) {
			Actor foe = this.comer(n == 1, h[0] + stands[n][0], h[1] + stands[n][1], 9.0, arrive[n], a);
			if (foe == null) {
				continue;
			}
			int k = n;
			// (a cut at the air as it comes up to him)
			this.at(arrive[n] + 6, () -> act(f, foe, SWINGS[k % SWINGS.length]));
			this.at(DAY + 2 + (int)Math.round(1.2 * n), () -> {
				act(f, foe, "stagger");
				foe.facing = null;
				this.toss(foe, 14, foe.f + 1.6, foe.s + (foe.s - h[1]) * 0.3, 0.0);
			});
			this.at(DAY + 15 + (int)Math.round(2.4 * n), () -> fell(foe, k % 2 == 0 ? "death_back" : "death_drop", this.now));
		}
		this.at(OLD + 10, () -> {
			act(f, a, "cast_high");
			sound(f, a.e.position(), SoundEvents.BEACON_ACTIVATE, 0.8F, 0.6F);
		});
		// the ring of it grows on the ground about him
		for (int i = 0; i < 3; i++) {
			int ring = i;
			this.at(DAY - 22 + 8 * i, () -> sigil(f, this.p(h[0], h[1], 0.08), Vec3.ZERO, 1.6F + 1.5F * ring, GOLD, 30 - 8 * ring));
		}
		this.at(DAY, () -> {
			flash(f, 0.6F);
			Vec3 over = a.e.position().add(0.0, 2.4, 0.0);
			shape(f, FX_BLAST, over, Vec3.ZERO, 6.0F, GOLD, 16);
			shape(f, FX_RING, this.p(h[0], h[1], 0.2), Vec3.ZERO, 7.0F, GOLD, 14);
			sound(f, over, SoundEvents.BEACON_POWER_SELECT, 0.9F, 1.0F);
			sound(f, over, SoundEvents.FIRECHARGE_USE, 0.5F, 0.8F);
			for (int i = 0; i < 40; i++) {
				double turn = i * Math.PI / 20.0;
				particle(f, i % 2 == 0 ? Fx.LIGHT : Fx.GLOW, over.add(Math.cos(turn) * 0.6, spread(f, 0.3), Math.sin(turn) * 0.6), Math.cos(turn) * 0.4,
					0.02 + f.rnd.nextDouble() * 0.1, Math.sin(turn) * 0.4);
			}
		});
		this.at(BREATH + 18, () -> rest(f, a));
	}

	/** Thessaly: bolts of violet from her open hand; then a wall of light they beat on and cannot pass, and she throws it at them. */
	private void thessaly(Actor a, double[] h) {
		Film f = this.f;
		int[] bolts = {72, 168, 255, 351};
		double[][] lands = {{3.2, -0.3}, {4.2, 0.7}, {3.2, -1.3}, {3.7, 0.7}};
		for (int i = 0; i < bolts.length; i++) {
			this.spell(a, "cast_left", VIOLET, bolts[i], h[0] + lands[i][0], h[1] + lands[i][1], 1.25);
			if (bolts[i] < 200) {
				this.glow(bolts[i], h, VIOLET);
			}
		}
		double[][] stands = {{2.9, -1.6}, {3.0, -0.4}, {2.8, 0.8}, {4.4, -0.4}};
		int[] arrive = {528, 524, 532, 545};
		double[] beats = {-1.4, -0.3, 0.8};
		double wall = h[0] + WALL_AHEAD;
		for (int n = 0; n < stands.length; n++) {
			Actor foe = this.comer(n % 2 == 1, h[0] + stands[n][0], h[1] + stands[n][1], 8.0, arrive[n], a);
			if (foe == null) {
				continue;
			}
			int k = n;
			if (n < beats.length) {
				// it beats on the wall, and the wall rings
				int blow = 0;
				for (double hit = WARD + 9 + 4.6 * n; hit < PUSH - 7; hit += 12.4 + 1.4 * n, blow++) {
					int cut = blow;
					this.at((int)Math.round(hit) - 6, () -> act(f, foe, SWINGS[(k + cut) % SWINGS.length]));
					this.at((int)Math.round(hit), () -> this.wardHits.add(new double[] {wall + 0.05, h[1] + beats[k], 1.2 + 0.35 * cut}));
				}
			}
			this.at(PUSH, () -> {
				foe.facing = null;
				this.toss(foe, 14, foe.f + 4.2 - 0.4 * k, h[1] + (foe.s - h[1]) * 1.4, 1.5);
			});
			this.at(PUSH + 2, () -> fell(foe, "death_back", this.now));
		}
		this.at(WARD - 5, () -> {
			act(f, a, "cast_ward");
			sound(f, a.e.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 1.0F);
			sigil(f, this.p(wall, h[1], 1.5), f.fwd, 2.2F, VIOLET, PUSH - WARD + 5);
		});
		this.at(PUSH - 4, () -> act(f, a, "cast_push"));
		this.at(PUSH, () -> {
			flash(f, 0.3F);
			shape(f, FX_WAVE, this.p(wall, h[1], 1.2), f.fwd.scale(WARD_ROLL), 3.4F, VIOLET, 14);
			sound(f, a.e.position(), SoundEvents.EVOKER_CAST_SPELL, 0.7F, 1.0F);
			sound(f, a.e.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6F, 1.0F);
		});
		this.at(PUSH + 12, () -> rest(f, a));
	}

	/** How far in front of her Thessaly's wall stands, and how wide and high it is drawn (blocks). */
	static final double WALL_AHEAD = 1.9, WALL_HALF = 1.9, WALL_HIGH = 2.6;

	/** Grimsby: bolts of white, and then three of them in three moves: a cut, a bolt, a cut, and the last on the backswing. */
	private void grimsby(Actor a, double[] h) {
		Film f = this.f;
		int[] bolts = {104, 188, 306};
		double[][] lands = {{3.6, -0.7}, {3.6, 0.3}, {2.6, -1.7}};
		for (int i = 0; i < bolts.length; i++) {
			this.spell(a, "cast_left", PALE, bolts[i], h[0] + lands[i][0], h[1] + lands[i][1], 1.25);
			if (bolts[i] < 200) {
				this.glow(bolts[i], h, PALE);
			}
		}
		double[][] stands = {{1.7, 0.5}, {5.4, 1.2}, {3.5, -0.9}, {2.0, -2.1}};
		int[] arrive = {608, 627, 640, 614};
		Actor[] foes = new Actor[stands.length];
		for (int n = 0; n < stands.length; n++) {
			foes[n] = this.comer(n == 2, h[0] + stands[n][0], h[1] + stands[n][1], 7.0, arrive[n], a);
		}
		if (foes[0] == null || foes[1] == null || foes[2] == null || foes[3] == null) {
			return;
		}
		this.at(CUT1 - 6, () -> {
			a.facing = foes[0];
			act(f, a, "swing_across");
		});
		this.at(CUT1, () -> {
			this.cutDown(a, foes[0], "death_front");
			this.arc(a.e.position().add(0.0, 1.2, 0.0).add(f.right.scale(-0.9)), f.right.scale(1.8).add(f.fwd.scale(0.9)));
		});
		this.spell(a, "cast_left", PALE, CUT2, h[0] + stands[1][0] - 0.1, h[1] + stands[1][1] - 0.1, 1.2);
		this.at(CUT2 - 5, () -> a.facing = foes[1]);
		this.at(CUT2 + 4, () -> fell(foes[1], "death_back", this.now));
		this.at(CUT2 + 2, () -> {
			a.facing = foes[2];
			go(a, h[0] + 2.3, h[1] - 0.5, 0.235);
		});
		this.at(CUT3 - 6, () -> act(f, a, "swing_down"));
		this.at(CUT3, () -> {
			this.cutDown(a, foes[2], "death_drop");
			sparks(f, foes[2].e.position().add(0.0, 1.3, 0.0), CLASH_SPARKS);
			this.arc(a.e.position().add(0.0, 2.0, 0.0).add(f.fwd.scale(0.4)), new Vec3(0.0, -1.7, 0.0).add(f.fwd.scale(0.8)));
		});
		this.at(CUT3 + 6, () -> {
			a.facing = foes[3];
			act(f, a, "swing_back");
		});
		this.at(CUT3 + 12, () -> this.cutDown(a, foes[3], "death_back"));
		this.at(CUT3 + 30, () -> {
			a.facing = null;
			a.restYaw = f.yaw;
		});
	}

	/** {@code by}'s blade through {@code foe}: blood, and down the way {@code death} has it. */
	private void cutDown(Actor by, Actor foe, String death) {
		Film f = this.f;
		Vec3 chest = foe.e.position().add(0.0, 1.1 * foe.scale, 0.0), way = foe.e.position().subtract(by.e.position());
		way = way.lengthSqr() < 1.0E-6 ? f.fwd : way.normalize();
		hurt(f, foe);
		blood(f, chest, way, 12, foe.flesh.dark);
		foe.bleedUntil = this.now + 8;
		foe.bleedUp = 1.1 * foe.scale;
		sound(f, chest, SoundEvents.PLAYER_ATTACK_STRONG, 0.7F, 0.8F);
		fell(foe, death, this.now);
	}

	/** What Varro's fire has caught: the actor, and until when it burns on its feet. */
	private final List<Object[]> alight = new ArrayList<>();
	/** Flames by their numbers on the tape: his fires on the ground, the ones on what he burned, and the ones the soldiers stamp out. */
	static final int GROUND_FIRES = 2000, BURNED = 2500, STAMPED = 3000;
	static final int FIRES = 30;

	/** Varro: his axe through the first of them, and then fire from both hands down the length of the road. What stood in it burns. */
	private void varro(Actor a, double[] h) {
		Film f = this.f;
		double[][] stands = {{66.8, 0.3}, {68.6, -1.6}, {69.4, 0.9}, {71.0, -0.2}, {71.6, 1.3}, {72.8, -2.6}, {74.4, 0.9}, {75.6, -1.1}, {76.8, 1.2}, {70.0, -3.4}, {73.4, -4.4},
			{78.0, 0.4}};
		for (int n = 0; n < stands.length; n++) {
			double[] at = stands[n];
			Actor foe = this.comer(n >= 9, at[0], at[1], 8.0, n >= 9 ? 700 : 690 + (int)Math.round(1.6 * n), a);
			if (foe == null) {
				continue;
			}
			int k = n;
			if (n == 0) {
				this.at(BLADE, () -> {
					act(f, foe, "stagger");
					sparks(f, foe.e.position().add(0.0, 1.3, 0.0), CLASH_SPARKS);
					sound(f, foe.e.position(), SoundEvents.ANVIL_LAND, 1.7F, 0.3F);
				});
				this.at(BLADE + 7, () -> this.cutDown(a, foe, "death_back"));
				continue;
			}
			// the fire reaches it: it stops, and burns where it stands (one in three runs, and doesn't get far)
			int caught = FIRE_OUT + 3 + (int)Math.round((at[0] - 65.0) * 1.54), dies = n % 3 == 1 ? caught + 32 : caught + 11 + 4 * (n % 3);
			this.at(caught, () -> {
				foe.facing = null;
				act(f, foe, "stagger");
				hurt(f, foe);
				this.alight.add(new Object[] {foe, dies + 40});
				if (k % 3 == 1) {
					go(foe, foe.f + 3.4, foe.s + this.roll(0.8), 0.12);
					gait(f, foe, Moves.GUARD, Moves.FLEE);
				}
			});
			this.at(dies, () -> {
				fell(foe, k % 3 == 1 ? "death_front" : k % 2 == 0 ? "death_back" : "death_drop", this.now);
				flame(f, BURNED + k, new float[] {(float)foe.f, (float)foe.s, 0.0F}, k * 50.0F);
				flameSize(f, BURNED + k, 0.9F);
			});
			int burns = 70 + this.dice.nextInt(50);
			this.at(dies + burns - 6, () -> flameSize(f, BURNED + k, 0.35F));
			this.at(dies + burns, () -> quench(f, BURNED + k));
			// (burned away to nothing)
			this.at(caught + 100, () -> {
				foe.sinkRate = 0.0125;
				foe.sinkTo = 0.75;
			});
			this.at(caught + 162, () -> this.stow(foe));
		}
		this.at(BLADE - 6, () -> act(f, a, "swing_across"));
		this.at(BLADE + 1, () -> act(f, a, "swing_down"));
		this.at(FIRE_OUT - 9, () -> {
			act(f, a, "cast_both");
			sound(f, a.e.position(), SoundEvents.FIRECHARGE_USE, 0.6F, 1.0F);
		});
		this.at(FIRE_OUT, () -> {
			flash(f, 0.25F);
			sound(f, a.e.position(), SoundEvents.BLAZE_SHOOT, 0.6F, 1.0F);
		});
		this.at(FIRE_ENDS, () -> rest(f, a));
		// what it leaves burning on the ground (none of it on the road the fifth will want)
		for (int n = 0; n < FIRES; n++) {
			double[] at = aside(71.5 + this.dice.nextDouble() * 12.0, -6.5 + this.dice.nextDouble() * 7.5, ROAD_FAR + 0.5 + this.dice.nextDouble() * 1.4);
			float size = 0.7F + this.dice.nextFloat() * 0.6F;
			int id = GROUND_FIRES + n, lit = FIRE_OUT + 6 + (int)Math.round((at[0] - 66.0) * 1.54),
				out = n % 2 == 1 ? BEAT + 20 + this.dice.nextInt(120) : OVER - this.dice.nextInt(280);
			this.at(lit, () -> {
				flame(f, id, new float[] {(float)at[0], (float)at[1], 0.0F}, id * 37.0F);
				flameSize(f, id, size * 0.4F);
			});
			this.at(lit + 6, () -> flameSize(f, id, size));
			this.at(out - 8, () -> flameSize(f, id, size * 0.4F));
			this.at(out, () -> quench(f, id));
		}
		// then to where his orc will find him
		this.at(THEN + 28, () -> {
			go(a, VARRO_AT[0], VARRO_AT[1], 0.05);
			a.restYaw = f.yaw;
		});
		this.at(MARK_RISE + 28, () -> rest(f, a));
		this.at(VARRO_ON, () -> {
			a.facing = null;
			gait(f, a, Moves.GUARD, Moves.WALK);
			go(a, 71.2, -2.4, distance(a.f, a.s, 71.2, -2.4) / 28.0);
		});
		this.at(VARRO_ON + 36, () -> go(a, 75.8, -7.0, distance(a.f, a.s, 75.8, -7.0) / 45.0));
		// the orc he will mark, out of the film until its moment
		f.marked = orc(f, "orc_0", 0, Role.MARKED, Flesh.ORC, Items.IRON_AXE, MARKED_AT[0], MARKED_AT[1], 0.0, 180.0F);
		Actor orc = f.marked;
		if (orc != null) {
			orc.team = 1;
			orc.speed = MARKED_RUN;
			this.stow(orc);
			this.at(ORC_CHARGE - 29, () -> this.unstow(orc, MARKED_AT[0], MARKED_AT[1], 180.0F));
		}
	}

	// ---- the sorcerer and his dead ------------------------------------------------------------------------------------------

	/** The lightning his summons brings down ({tick, f, s}): the first beside him, the rest into the wood. */
	static final double[][] LIGHTNING = {{STRIKE, 90.5, -3.5}, {856, 80.5, -10.5}, {862, 71.5, -11.5}, {864, 71.5, -11.5}, {986, 66.5, -15.5}, {1072, 92.5, -6.5}};
	/** How fast one of his bolts of mana flies (blocks a tick), and how the dead go down when he is gone. */
	static final double MANA_SPEED = 1.3;
	static final String[] DROPS = {"death_drop", "death_front", "death_back"};

	/** The sorcerer on his ground at the road's far end: his summons, the more he calls for when he needs them, his bolts at the fifth, and his end. */
	private void sorcerer() {
		Film f = this.f;
		f.sorcerer = cast(f, new FilmTape.Cast(0, "sorcerer", FilmActor.WIDE, 0, false, Role.SORCERER.ordinal(), Flesh.MAN.ordinal(), false, "", "",
			new float[] {(float)SORCERER[0], (float)SORCERER[1], 0.0F, 180.0F, 1.0F}));
		Actor a = f.sorcerer;
		if (a == null) {
			return;
		}
		a.restYaw = f.yaw + 180.0F;
		a.scripted = true;
		fantasy(f, a, GRUE_PLATE, 0, 4);
		Vec3 ground = this.p(SORCERER[0], SORCERER[1], 0.08);
		this.at(SUMMON - 3, () -> {
			act(f, a, "summon");
			// his circle on the ground under him, dark, turning until the black flame has the field
			sigil(f, ground, Vec3.ZERO, 3.2F, SUMMON_SIGIL, BLACK + 10 - SUMMON);
			sound(f, ground, SoundEvents.EVOKER_PREPARE_SUMMON, 0.6F, 1.0F);
		});
		this.at(STRIKE, () -> sound(f, ground, SoundEvents.WITHER_SPAWN, 0.6F, 0.45F));
		this.at(DARK, () -> sound(f, this.p(SORCERER[0] - 3.0, 0.0, 0.5), SoundEvents.SOUL_ESCAPE.value(), 0.5F, 1.0F));
		this.at(BLACK + 10, () -> rest(f, a));
		this.at(MORE, () -> {
			act(f, a, "cast_raise");
			sound(f, ground, SoundEvents.EVOKER_PREPARE_SUMMON, 0.7F, 0.7F);
		});
		this.at(EACH + 30, () -> rest(f, a));
		this.at(NEED - 18, () -> {
			act(f, a, "summon");
			sigil(f, ground, Vec3.ZERO, 3.2F, SUMMON_SIGIL, 68);
			sound(f, ground, SoundEvents.EVOKER_PREPARE_SUMMON, 0.6F, 0.8F);
		});
		this.at(NEED + 50, () -> rest(f, a));
		for (double[] strike : LIGHTNING) {
			this.at((int)strike[0], () -> lightning(f, strike[1], strike[2]));
		}
		// the fifth is coming: three bolts of mana, and none of them finds him
		for (int at : BOLTS_AT_HIM) {
			this.at(RUN + at - 4, () -> act(f, a, "cast_push"));
			this.at(RUN + at, () -> {
				Vec3 from = a.e.position().add(0.0, 1.5, 0.0).subtract(f.fwd.scale(0.7));
				int ticks = Math.max(4, (int)Math.round(from.distanceTo(this.p(quiet(this.now + 12)[0], quiet(this.now + 12)[1], 0.9)) / MANA_SPEED));
				double[] him = quiet(this.now + ticks);
				Vec3 to = this.p(him[0] - 0.4, him[1] + (at % 3 == 0 ? 1.5 : -1.4), 0.7);
				f.mana.add(new Mana(from, to.subtract(from).scale(1.0 / ticks), ticks, false));
				sound(f, from, SoundEvents.EVOKER_CAST_SPELL, 0.8F, 0.7F);
			});
		}
		// his end: a ward thrown up too late, the blade through it and him, and he fades
		this.at(T_HIT - 18, () -> {
			act(f, a, "cast_ward");
			sigil(f, a.e.position().add(0.0, 1.3, 0.0).subtract(f.fwd.scale(0.9)), f.fwd.scale(-1.0), 1.6F, SUMMON_SIGIL, 17);
		});
		this.at(T_HIT, () -> {
			f.lungeAt = this.now;
			act(f, a, "impaled");
			hurt(f, a);
			flash(f, 0.5F);
			Vec3 chest = a.e.position().add(0.0, 1.2, 0.0);
			shape(f, FX_BLAST, chest, Vec3.ZERO, 2.4F, WHITE, 12);
			sound(f, chest, SoundEvents.PLAYER_ATTACK_CRIT, 0.7F, 1.0F);
			sound(f, chest, SoundEvents.TRIDENT_HIT, 0.8F, 1.0F);
			for (int i = 0; i < 16; i++) {
				particle(f, i % 2 == 0 ? Fx.HEX : Fx.VOID, chest, spread(f, 0.25), f.rnd.nextDouble() * 0.2, spread(f, 0.25));
			}
			// the white goes through him: out over the ground in a ring, and thrown on past him the way the blade came
			shape(f, FX_RING, a.e.position().add(0.0, 0.15, 0.0), Vec3.ZERO, HIT_RING, WHITE, 18);
			for (int i = 0; i < HIT_SPARKS; i++) {
				double on = f.rnd.nextDouble() * 0.6 - 0.2, out = spread(f, 0.3);
				particle(f, Fx.spark(WHITE, 1.0F + f.rnd.nextFloat()), chest, f.fwd.x * on + f.right.x * out, f.rnd.nextDouble() * 0.35, f.fwd.z * on + f.right.z * out);
			}
		});
		this.at(T_HIT + 15, () -> {
			act(f, a, "death_back");
			sound(f, a.e.position(), SoundEvents.SOUL_ESCAPE.value(), 0.5F, 1.0F);
		});
		// and what is left of him goes up in it
		for (int t = T_HIT + 10; t < T_HIT + 42; t++) {
			int since = t - T_HIT;
			this.at(t, () -> {
				for (int i = 0; i < HIT_MOTES; i++) {
					particle(f, i == 0 && since % 2 == 0 ? Fx.VOID : Fx.mote(WHITE, 1.0F + f.rnd.nextFloat() * 1.2F),
						a.e.position().add(spread(f, 0.6), 0.2 + f.rnd.nextDouble() * (since < 15 ? 1.7 : 0.9), spread(f, 0.6)), spread(f, 0.02),
						0.04 + f.rnd.nextDouble() * 0.09, spread(f, 0.02));
				}
			});
		}
		this.at(T_HIT + 42, () -> {
			sound(f, a.e.position(), SoundEvents.ILLUSIONER_MIRROR_MOVE, 0.6F, 0.8F);
			a.fled = true;
			this.stow(a);
		});
		// and with him gone, what he raised goes down where it stands: nearest him first
		this.at(T_HIT + 1, () -> {
			for (Risen r : this.risen) {
				Actor dead = r.a;
				String how = DROPS[this.dice.nextInt(DROPS.length)];
				this.at(T_HIT + 7 + (int)Math.round(Math.abs(dead.f - SORCERER[0]) * 1.2 + this.dice.nextDouble() * 10.0), () -> {
					if (!dead.down && dead.fallAt < 0) {
						fell(dead, how, this.now);
					}
				});
			}
		});
	}

	/** The sorcerer's end: how wide the white's ring runs over the ground (blocks), the sparks thrown as it goes through him, and the motes a tick that rise off him after. */
	static final float HIT_RING = 9.0F;
	static final int HIT_SPARKS = 40, HIT_MOTES = 6;

	/** One of the dead: under the ground at {@code (fw, s)} until {@code born}, then {@link #RISE} ticks coming up out of it. Nobody's until a scene takes it. */
	private @Nullable Risen rise(int kind, double fw, double s, int born) {
		Film f = this.f;
		int n = this.dead++;
		// (LoreFilmClient#dead: the even ones are dead orcs, the odd ones zombified piglins)
		Actor a = dead(f, kind == PIGLINS ? 2 * n + 1 : 2 * n, fw, s, 180.0F + (float)Math.toDegrees(this.roll(0.6)));
		if (a == null) {
			return null;
		}
		if (kind == COVERED) {
			fantasy(f, a, RISEN_PLATE, 0, 4);
		}
		a.team = 1;
		a.scripted = true;
		a.speed = SHUFFLE;
		a.sinkRate = HIDDEN / RISE;
		f.legion.add(a);
		f.fighters.add(a);
		Risen r = new Risen(a, fw, s, born);
		this.risen.add(r);
		this.at(born, () -> {
			a.sinkTo = 0.0;
			Vec3 at = this.p(a.f, a.s, 0.05);
			sigil(f, at, Vec3.ZERO, 1.1F, SUMMON_SIGIL, RISE + 10);
			sound(f, at, SoundEvents.SOUL_ESCAPE.value(), 0.6F + f.rnd.nextFloat() * 0.3F, 0.8F);
			sound(f, at, SoundEvents.ROOTED_DIRT_BREAK, 0.6F, 0.7F);
		});
		return r;
	}

	/** The dead he raises in the open ground before him, group by group. */
	private void raised() {
		for (int g = 0; g < GROUPS.length; g++) {
			double[] group = GROUPS[g];
			int tick = (int)group[2];
			for (int j = 0; j < (int)group[4]; j++) {
				double turn = 2.3 * j + g;
				Risen r = this.rise((int)group[3], group[0] + Math.cos(turn) * (0.75 + 0.3 * j), group[1] + Math.sin(turn) * (0.7 + 0.35 * j), tick);
				tick += 3 + this.dice.nextInt(7);
				if (r == null) {
					continue;
				}
				r.group = g;
				if (g == ORCS_PREY && this.prey.size() < 2) {
					this.prey.add(r);
				}
			}
		}
	}

	/** How many of {@link #GROUPS} are up when the line comes to them, and how far in front of his man one of the dead stands to fight him. */
	static final int FIRST_UP = 15;
	static final double FACED = 1.55;
	/** How long those in the fifth's road take to get out of it (ticks), and how far beyond its far side each goes ({nearest, and this much more for each of four}). */
	static final int GIVES = 54;
	static final double[] CLEAR = {3.0, 1.9};
	/** The men who come up to the dead, by their number: the reserve, then {@link #LATE_PAIRS}' men. */
	private final Actor[] late = new Actor[RESERVE + LATE_PAIRS.length];

	/** {@code man} and {@code foe} are at it, and nobody else's. */
	private void spar(Actor man, Actor foe) {
		if (!man.up() || !foe.up()) {
			return;
		}
		man.scripted = foe.scripted = false;
		man.facing = foe.facing = null;
		man.foe = foe;
		foe.foe = man;
		man.engagedAt = foe.engagedAt = -1;
	}

	/**
	 * The line meets the dead. Each man who comes up the road takes a place in the ground before the sorcerer and one of
	 * the dead comes to him there; they are at it until the end. Those of the dead nobody has drift back toward the
	 * line. When the fifth needs his road ({@link #OPENS}) everyone in it, fighting or not, goes over to its far side.
	 */
	private void lateFight() {
		Film f = this.f;
		for (int n = 0; n < this.late.length; n++) {
			Actor man = n < RESERVE ? (n < this.reserve.size() ? this.reserve.get(n) : null) : this.men[LATE_PAIRS[n - RESERVE]];
			double[] from = this.freeFrom[n];
			if (man == null || from == null) {
				continue;
			}
			this.late[n] = man;
			int leaves = Math.max(this.freeAt[n], (int)Math.round(812 + 4.4 * n));
			double[] spot = {66.6 + 3.1 * (n % 5) + 1.2 * ((n / 5) % 2) + this.roll(0.5), -3.4 - 2.7 * (n / 5) + this.roll(0.4)};
			int arrives = leaves + (int)Math.ceil(distance(from[0], from[1], spot[0], spot[1]) / PRESS);
			// (too late to be in the road when it's wanted: straight to the far side of it)
			double[] stands = arrives > OPENS - 20 ? aside(spot[0], spot[1], CLEAR[0] + CLEAR[1] * (n % 4)) : spot;
			this.at(leaves, () -> {
				if (man.up()) {
					go(man, stands[0], stands[1], PRESS);
					man.restYaw = f.yaw;
				}
			});
			Risen best = null;
			double nearest = Double.MAX_VALUE;
			for (Risen r : this.risen) {
				double d = distance(r.f, r.s, spot[0], spot[1]);
				if (r.group >= 0 && r.group < FIRST_UP && r.man == null && !this.prey.contains(r) && d < nearest) {
					nearest = d;
					best = r;
				}
			}
			if (best == null) {
				continue;
			}
			Risen r = best;
			r.man = man;
			r.atF = stands[0];
			r.atS = stands[1];
			r.comes = Math.max(arrives - 30, r.born + 38);
			r.joins = Math.max(arrives, r.comes + (int)Math.ceil(distance(r.f, r.s, stands[0] + FACED, stands[1]) / SHUFFLE));
			this.at(r.comes, () -> go(r.a, r.atF + FACED, r.atS, SHUFFLE));
			this.at(r.joins, () -> {
				if (this.now < OPENS || this.now >= OPENS + GIVES + 2) {
					this.spar(man, r.a);
				}
			});
		}
		int loose = 0;
		for (Risen r : this.risen) {
			if (r.group < 0 || r.man != null || this.prey.contains(r)) {
				continue;
			}
			// nobody's: it drifts back toward the line, out of the road when that is wanted, and on
			int n = loose++, starts = r.born + 40, gives = Math.max(OPENS, starts);
			double[] to = {Math.max(70.5, r.f - 0.55 * Math.max(0, OPENS - starts) / 20.0), Math.min(r.s * 0.9 - 0.5, -2.6)},
				clear = aside(to[0], to[1], CLEAR[0] + CLEAR[1] * (n % 4));
			Actor a = r.a;
			if (starts < OPENS) {
				this.at(starts, () -> go(a, to[0], to[1], Math.max(0.004, distance(a.f, a.s, to[0], to[1]) / (OPENS - starts))));
			}
			this.at(gives, () -> go(a, clear[0], clear[1], Math.max(0.004, distance(a.f, a.s, clear[0], clear[1]) / (GIVES + 2.0))));
			this.at(gives + GIVES + 2, () -> {
				go(a, clear[0] - 1.0, clear[1] - 0.4, 1.08 / 280.0);
				a.restYaw = f.yaw + 180.0F;
			});
		}
		this.at(OPENS, () -> {
			int n = 0;
			for (Risen r : this.risen) {
				Actor man = r.man;
				if (man == null || r.group < 0 || !inRoad(r.atF, r.atS)) {
					continue;
				}
				double[] clear = aside(r.atF, r.atS, CLEAR[0] + CLEAR[1] * (n++ % 4));
				r.atF = clear[0];
				r.atS = clear[1];
				if (man.up()) {
					go(man, clear[0], clear[1], Math.max(0.02, distance(man.f, man.s, clear[0], clear[1]) / GIVES));
				}
				if (r.a.up() && this.now >= r.comes) {
					go(r.a, clear[0] + FACED, clear[1], Math.max(0.02, distance(r.a.f, r.a.s, clear[0] + FACED, clear[1]) / GIVES));
				}
			}
		});
		this.at(OPENS + GIVES + 2, () -> {
			for (Risen r : this.risen) {
				if (r.man != null && r.group >= 0 && this.now >= r.joins) {
					this.spar(r.man, r.a);
				}
			}
		});
	}

	/** Varro's orc, armed again and his: in among the dead, and two of them cut down. */
	private void hunt(Actor orc) {
		Film f = this.f;
		int t = this.now, cuts = Math.max(FOUGHT, t + 10);
		this.orcCuts = cuts;
		orc.facing = null;
		go(orc, 71.6, -0.2, Math.max(0.05, distance(orc.f, orc.s, 71.6, -0.2) / Math.max(1, cuts - 8 - t)));
		for (int n = 0; n < this.prey.size(); n++) {
			Actor prey = this.prey.get(n).a;
			double pf = 72.8 + 1.3 * n, ps = -0.2 + 0.9 * n;
			go(prey, pf, ps, Math.max(0.02, distance(prey.f, prey.s, pf, ps) / Math.max(1, cuts - 6 - t)));
			prey.facing = orc;
		}
		if (this.prey.size() < 2) {
			return;
		}
		Actor first = this.prey.get(0).a, second = this.prey.get(1).a;
		this.at(cuts - 6, () -> {
			orc.facing = first;
			act(f, orc, "swing_across");
		});
		this.at(cuts, () -> {
			this.cutDown(orc, first, "death_back");
			go(orc, 72.7, 0.3, 0.1);
			orc.facing = second;
		});
		this.at(cuts + 15, () -> act(f, orc, "swing_down"));
		this.at(cuts + 22, () -> {
			this.cutDown(orc, second, "death_drop");
			orc.facing = null;
		});
		this.at(cuts + 48, () -> {
			go(orc, 77.5, -5.4, Math.max(0.05, distance(orc.f, orc.s, 77.5, -5.4) / 44.0));
			orc.restYaw = f.yaw;
		});
	}

	// ---- the fifth ----------------------------------------------------------------------------------------------------------

	/** Which of his cloak's cords does what: two for the trees he slings from, two for the sorcerer, and one that whips. */
	static final int CORD_TREES = 0, CORD_END = 2, CORD_WHIP = 4;
	/** The dead that come up round where he stands ({ahead of him, aside, what it is, the tick}), and the five further off that turn toward him. */
	static final double[][] ROUND_HIM = {{1.7, 0.3, ORCS, 1182}, {2.6, -1.2, PIGLINS, 1194}, {3.4, 1.2, ORCS, 1202}, {4.6, -2.4, PIGLINS, 1218}, {5.4, -3.4, ORCS, 1269}};
	static final double[][] NEAR_HIM = {{64.4, -21.6, ORCS}, {68.6, -18.6, PIGLINS}, {59.2, -23.6, ORCS}, {70.4, -15.4, ORCS}, {63.0, -24.4, COVERED}};
	/** His first fight ends, he comes to his stand, and his exchanges with the dead there (the first of them dies, then the second). */
	static final int FIRST_DOWN = 677, TO_STAND = 1283, TRADES = 1329, ONE_DOWN = 1405, TWO_DOWN = 1468;

	/**
	 * The fifth. Off to one side all night in his rags, a blade in his hand like any man of the line. The dead come up
	 * round him; he holds them, and then the white comes up over him: his suit, the plate it weaves over itself
	 * ({@link FantasyArmourLayer}), and a cloak that is cords while he works and whole when he rests. Its first cord
	 * throws the one that was on him. He runs the road the line opened, goes under one of the dead and has the next two
	 * thrown out of his way, hangs himself between two trees, is flung, and comes down on the sorcerer. He is never named.
	 */
	private void fifth() {
		Film f = this.f;
		double[] q = QUIET;
		f.stranger = cast(f, new FilmTape.Cast(0, QUIET_RAGS, FilmActor.WIDE, 0, false, Role.STRANGER.ordinal(), Flesh.MAN.ordinal(), false, "", "",
			new float[] {60.0F, -16.6F, 0.0F, 0.0F, 1.0F}));
		Actor a = f.stranger;
		if (a == null) {
			return;
		}
		hold(f, a, EquipmentSlot.MAINHAND, QUIET_BLADE);
		gait(f, a, Moves.GUARD, Moves.RUN);
		a.restYaw = f.yaw;
		f.fighters.add(a);
		// one of the host on him from the first
		Actor first = orc(f, "orc_1", 1, Role.HOST, Flesh.ORC, Items.STONE_AXE, 61.7, -16.6, 0.0, 180.0F);
		if (first != null) {
			first.team = 1;
			first.foe = a;
			a.foe = first;
			f.legion.add(first);
			f.fighters.add(first);
			this.at(FIRST_DOWN - 12, () -> {
				a.scripted = first.scripted = true;
				a.facing = first;
				first.facing = a;
			});
			this.at(FIRST_DOWN - 6, () -> act(f, a, "swing_across"));
			this.at(FIRST_DOWN, () -> this.cutDown(a, first, "death_back"));
		}
		this.at(FIRST_DOWN + 1, () -> {
			a.scripted = true;
			a.foe = null;
			a.facing = null;
		});
		this.at(TO_STAND, () -> {
			go(a, q[0], q[1], Math.max(0.01, distance(a.f, a.s, q[0], q[1]) / 40.0));
			a.restYaw = f.yaw;
		});
		Risen[] round = new Risen[ROUND_HIM.length];
		for (int i = 0; i < round.length; i++) {
			round[i] = this.rise((int)ROUND_HIM[i][2], q[0] + ROUND_HIM[i][0], q[1] + ROUND_HIM[i][1], (int)ROUND_HIM[i][3]);
			if (round[i] != null) {
				Actor dead = round[i].a;
				this.at(round[i].born + 36, () -> dead.facing = a);
			}
		}
		if (round[0] != null && round[1] != null && round[2] != null) {
			this.stand(a, round[0].a, round[1].a, round[2].a);
		}
		// two of the line hold out near him, each with one of the dead on him
		for (int n = 0; n < 2; n++) {
			Actor man = this.men[25 + n];
			Risen r = man == null ? null : this.rise(n == 0 ? PIGLINS : ORCS, PAIRS[25 + n][0] + 2.05, PAIRS[25 + n][1] + 0.5, 1162 + 20 * n);
			if (r == null) {
				continue;
			}
			this.at(r.born - 1, () -> {
				// (wherever his own fight left him)
				r.a.f = r.a.toF = man.f + 1.6;
				r.a.s = r.a.toS = man.s;
				r.a.snap = true;
			});
			this.at(r.born + 38, () -> this.spar(man, r.a));
		}
		for (int n = 0; n < NEAR_HIM.length; n++) {
			double[] at = NEAR_HIM[n];
			Risen r = this.rise((int)at[2], at[0], at[1], 1239 + 14 * n);
			if (r != null) {
				this.at(r.born + 40, () -> go(r.a, at[0] - 1.5, at[1] + 0.8, 1.7 / 240.0));
			}
		}
		this.run(a);
	}

	/** His stand: the dead come at him one at a time; he turns two of them, and the white comes up as the third closes. */
	private void stand(Actor a, Actor one, Actor two, Actor three) {
		Film f = this.f;
		double[] q = QUIET;
		int k = 0;
		for (double t = TRADES; t < TWO_DOWN - 1; t += 19.0 + 2.4 * (k % 3), k++) {
			int tick = (int)Math.round(t), kind = k % 3;
			Actor foe = tick < ONE_DOWN - 1 ? one : two;
			if (kind == 1) {
				// it cuts at him, and his blade turns it
				this.at(tick - 6, () -> act(f, foe, "swing_across"));
				this.at(tick - 3, () -> {
					a.facing = foe;
					act(f, a, "block");
				});
				this.at(tick, () -> {
					Vec3 between = a.e.position().lerp(foe.e.position(), 0.5).add(0.0, 1.3, 0.0);
					sparks(f, between, PARRY_SPARKS);
					sound(f, between, SoundEvents.ANVIL_LAND, 1.8F, 0.15F);
				});
			} else {
				this.at(tick - 6, () -> {
					a.facing = foe;
					act(f, a, kind == 0 ? "swing_across" : "swing_back");
				});
				this.at(tick, () -> {
					if (foe.down) {
						return;
					}
					Vec3 chest = foe.e.position().add(0.0, 1.1 * foe.scale, 0.0);
					act(f, foe, "stagger");
					hurt(f, foe);
					blood(f, chest, foe.e.position().subtract(a.e.position()).normalize(), 6, true);
					sound(f, chest, SoundEvents.PLAYER_ATTACK_STRONG, 0.8F, 0.7F);
				});
			}
		}
		this.at(ONE_DOWN - 6, () -> {
			a.facing = one;
			act(f, a, "swing_down");
		});
		this.at(ONE_DOWN, () -> {
			this.cutDown(a, one, "death_back");
			a.facing = two;
			go(two, q[0] + 1.5, q[1] - 0.3, Math.max(0.02, distance(two.f, two.s, q[0] + 1.5, q[1] - 0.3) / 15.0));
		});
		this.at(TWO_DOWN - 6, () -> act(f, a, "swing_across"));
		this.at(TWO_DOWN, () -> {
			this.cutDown(a, two, "death_front");
			a.facing = three;
			go(three, q[0] + 1.6, q[1] + 0.3, Math.max(0.02, distance(three.f, three.s, q[0] + 1.6, q[1] + 0.3) / 15.0));
		});
		// the white
		this.at(DON, () -> {
			sound(f, a.e.position(), SoundEvents.HONEY_BLOCK_SLIDE, 0.7F, 0.8F);
			sound(f, a.e.position(), SoundEvents.BEACON_AMBIENT, 1.6F, 0.6F);
		});
		this.at(DON + 3, () -> {
			a.facing = null;
			act(f, a, "kneel_bow");
		});
		this.at(DON + 10, () -> {
			dress(f, a, QUIET_HALF, false);
			sound(f, a.e.position(), SoundEvents.WOOL_PLACE, 0.8F, 0.7F);
		});
		this.at(WHIP - 5, () -> {
			// all of it: the suit, the plate it weaves on over itself, and the cloak, in its cords while there is work for them
			dress(f, a, QUIET_SUIT, true);
			cloak(f, a, true);
			fantasy(f, a, QUIET_PLATE, 0, 4);
			sound(f, a.e.position(), SoundEvents.WOOL_PLACE, 1.1F, 0.8F);
			sound(f, a.e.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 0.7F);
		});
		this.at(WHIP - 4, () -> tether(f, a, CORD_WHIP, three.e.position().add(0.0, 1.15 * three.scale, 0.0)));
		this.at(WHIP, () -> {
			// its first cord has the one that was coming for him, and throws it
			Vec3 feet = a.e.position(), chest = three.e.position().add(0.0, 1.15 * three.scale, 0.0);
			three.facing = null;
			act(f, three, "impaled");
			hurt(f, three);
			this.toss(three, 10, q[0] + 5.6, q[1] - 1.0, 1.6);
			shape(f, FX_RING, feet.add(0.0, 0.1, 0.0), Vec3.ZERO, 2.6F, WHITE, 10);
			flash(f, 0.12F);
			sound(f, chest, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 1.0F);
			sound(f, chest, SoundEvents.SLIME_SQUISH, 0.7F, 0.6F);
			for (int i = 0; i < 10; i++) {
				particle(f, Fx.mote(WHITE, 1.6F), chest, spread(f, 0.2), 0.05 + f.rnd.nextDouble() * 0.15, spread(f, 0.2));
			}
		});
		this.at(WHIP + 3, () -> {
			tether(f, a, CORD_WHIP, null);
			act(f, a, "cast_draw");
		});
		this.at(WHIP + 8, () -> fell(three, "death_back", this.now));
	}

	/** His run, from the white settling on him to the sorcerer: what he does on the way. Where he is each tick is {@link #quiet}. */
	private void run(Actor a) {
		Film f = this.f;
		this.at(CLAD, () -> {
			a.facing = null;
			rest(f, a);
			gait(f, a, Moves.GUARD, Moves.SPRINT);
		});
		for (int n = 0; n < IN_HIS_WAY.length; n++) {
			double[] way = IN_HIS_WAY[n];
			Risen r = this.rise((int)way[2], way[0], way[1], (int)way[3]);
			if (r == null) {
				continue;
			}
			Actor dead = r.a;
			int cut = (int)way[4], k = n;
			this.at(r.born + 36, () -> dead.facing = a);
			this.at(cut - 5, () -> act(f, dead, k % 2 == 0 ? "swing_across" : "swing_down"));
			if (way[7] <= 0.0) {
				// (he goes under this one's cut, and on)
				continue;
			}
			// a cord has it by the chest as it cuts, and throws it clear of him
			this.at(cut + 3, () -> {
				tether(f, a, CORD_WHIP, dead.e.position().add(0.0, 1.1 * dead.scale, 0.0));
				sound(f, dead.e.position(), SoundEvents.FISHING_BOBBER_THROW, 0.7F, 0.6F);
			});
			this.at(cut + 7, () -> {
				dead.facing = null;
				act(f, dead, "impaled");
				hurt(f, dead);
				this.toss(dead, 22, dead.f + way[5], dead.s + way[6], way[7]);
				sound(f, dead.e.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 0.9F);
			});
			this.at(cut + 14, () -> tether(f, a, CORD_WHIP, null));
			this.at(cut + 25, () -> fell(dead, "death_back", this.now));
		}
		this.at(ROLL, () -> {
			// under it: the cloak is whole and close on him for the roll, and in its cords again as he comes up
			gather(f, a);
			act(f, a, "dodge_roll");
			sound(f, a.e.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.5F);
		});
		this.at(ROLL + 12, () -> cloak(f, a, true));
		for (int i = 0; i < SLING_TREES.length; i++) {
			double[] tree = SLING_TREES[i];
			int cord = CORD_TREES + i;
			this.at(HUNG - 6 + i, () -> {
				Vec3 hold = this.p(tree[0], tree[1], tree[2]);
				tether(f, a, cord, hold);
				sound(f, a.e.position(), SoundEvents.FISHING_BOBBER_THROW, 0.7F, 0.7F);
			});
			this.at(SLING + 8, () -> tether(f, a, cord, null));
		}
		this.at(HUNG - 2, () -> gait(f, a, Moves.HANG, Moves.HANG));
		this.at(SLING, () -> {
			act(f, a, "sling");
			sound(f, a.e.position(), SoundEvents.CROSSBOW_SHOOT, 0.6F, 1.0F);
		});
		this.at(SLING + 8, () -> {
			act(f, a, "glide");
			sound(f, a.e.position(), SoundEvents.ELYTRA_FLYING, 1.4F, 0.35F);
		});
		for (int i = 0; i < 2; i++) {
			int cord = CORD_END + i;
			this.at(T_HIT - 6, () -> tether(f, a, cord, this.p(SORCERER[0], SORCERER[1], 1.35)));
			this.at(T_HIT + 10, () -> tether(f, a, cord, null));
		}
		this.at(T_HIT - 8, () -> act(f, a, "lunge"));
		this.at(T_HIT + 16, () -> cloak(f, a, false));
		this.at(T_HIT + 18, () -> rest(f, a));
		this.at(T_HIT + 20, () -> gait(f, a, Moves.IDLE, Moves.WALK));
		// his work done, he walks on past where the sorcerer stood, and is not seen again until the road home
		this.at(T_HIT + 44, () -> {
			go(a, 91.5, -1.5, Math.max(0.01, distance(a.f, a.s, 91.5, -1.5) / 56.0));
			a.restYaw = Float.NaN;
		});
		this.at(BEAT - 10, () -> this.stow(a));
	}

	/** Where his run has him this tick, and the way he faces along it (ahead, once the trees have him). */
	private void runs(Actor a, int t) {
		double[] at = quiet(t), next = quiet(t + 1);
		a.f = a.toF = at[0];
		a.s = a.toS = at[1];
		a.sink = a.sinkTo = -at[2];
		double df = next[0] - at[0], ds = next[1] - at[1];
		a.restYaw = t >= HUNG - 2 || df * df + ds * ds < 1.0E-4 ? this.f.yaw : this.f.yawOf(df, ds);
	}

	// ---- after --------------------------------------------------------------------------------------------------------------

	/**
	 * Andy, of the drawn film: "the soldiers should stomp on the fires instead of everyone doing the same animation". Each
	 * man has his own way of it ({what his legs do, what his arms do}), and something else he does every third time.
	 */
	static final String[][] WAYS = {{"stamp", "wide"}, {"hop", "up"}, {"trample", "pump"}, {"scuff", "low"}, {"stamp_high", "face"}, {"grind", "low"}, {"stamp", "pump"},
		{"scuff", "wide"}, {"hop", "wide"}, {"trample", "face"}, {"stamp_high", "up"}, {"grind", "wide"}};
	static final String[][] OTHER_WAYS = {{"grind", "low"}, {"stamp", "wide"}, {"stamp_high", "pump"}, {"stamp", "low"}, {"trample", "face"}, {"stamp_high", "wide"},
		{"scuff", "pump"}, {"hop", "up"}, {"trample", "pump"}, {"grind", "face"}, {"stamp", "up"}, {"scuff", "low"}};
	/** Each way of stamping: how long it takes (ticks), then each time a boot comes down in it: {the tick, how hard, 2 if it kicks dirt over the fire}. */
	static final Map<String, double[][]> STAMPS = Map.of("stamp", new double[][] {{17}, {7, 1.0, 0}}, "stamp_high", new double[][] {{25}, {11, 1.35, 0}},
		"trample", new double[][] {{12}, {3, 0.55, 0}, {9, 0.55, 0}}, "hop", new double[][] {{23}, {11, 1.5, 0}},
		"grind", new double[][] {{26}, {4, 0.5, 0}, {10, 0.3, 1}, {17, 0.3, 1}}, "scuff", new double[][] {{16}, {7, 0.7, 2}});
	/** The side of his fire each man stands on (the way he faces it, radians round from straight ahead). */
	static final double[] FACE = {-0.5, Math.PI + 0.45, 0.75, Math.PI - 0.7, -1.35, 0.2, Math.PI, -Math.PI / 2.0 + 0.5, Math.PI / 2.0 + 0.35, -0.15, Math.PI + 0.95, 0.5};
	/** A fire's four flames: where each is from its middle ({along the way he faces, to his side}) and how big. */
	static final double[][] FLAME_AT = {{0.02, 0.05}, {0.18, 0.34}, {-0.02, -0.30}, {0.42, -0.12}};
	static final float[] FLAME_SIZES = {0.82F, 0.6F, 0.55F, 0.5F};
	/** How far from his fire he stands, how fast he goes to it (blocks a tick), and when the camera comes by each part of the road on its way back ({f, tick}). */
	static final double STAMP_OFF = 0.74, STAMP_WALK = 0.17;
	static final double[][] CAMERA_BY = {{86.0, 1769}, {83.4, 1806}, {80.4, 1840}, {72.0, 1885}, {64.6, 1905}, {53.0, 1925}, {31.0, 1959}, {22.0, 1973}};
	/** The last of them are still at it at this tick. */
	static final int STAMPED_OUT = 2055;
	private static final BlockParticleOption DIRT = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COARSE_DIRT.defaultBlockState());

	/** One of the men who stamp the fires out: his fire, the way he faces it, its four flames, and when each is to be out. */
	private static final class Stamper {
		final Actor a;
		final int n;
		final double[] fire, d;
		final double[][] flames = new double[FLAME_AT.length][];
		final int[] out = new int[FLAME_AT.length];
		final boolean[] gone = new boolean[FLAME_AT.length];
		int until;

		Stamper(Actor a, int n, double[] fire, double turn) {
			this.a = a;
			this.n = n;
			this.fire = fire;
			this.d = new double[] {Math.cos(turn), Math.sin(turn)};
			for (int i = 0; i < this.flames.length; i++) {
				this.flames[i] = new double[] {fire[0] + this.d[0] * FLAME_AT[i][0] - this.d[1] * FLAME_AT[i][1], fire[1] + this.d[1] * FLAME_AT[i][0] + this.d[0] * FLAME_AT[i][1]};
			}
		}
	}

	/** The tick the camera, going back down the road, comes by {@code fw}. */
	private static int passes(double fw) {
		double[][] by = CAMERA_BY;
		for (int i = 0; i + 1 < by.length; i++) {
			if (fw >= by[i + 1][0]) {
				return (int)Math.round(Mth.lerp(Mth.clamp((by[i][0] - fw) / (by[i][0] - by[i + 1][0]), 0.0, 1.0), by[i][1], by[i + 1][1]));
			}
		}
		return (int)by[by.length - 1][1];
	}

	/**
	 * It is over. The men of the line go to the fires that are left and stamp them out, the camera passing each as it goes
	 * back down the road; the four are on the road home below the ford, walking to the Keep, and fade as they go; and one
	 * figure is left standing on the road behind them, who looks round.
	 */
	private void after() {
		Film f = this.f;
		for (int n = 0; n < this.late.length + STRAYS.length; n++) {
			boolean stray = n >= this.late.length;
			Actor man = stray ? this.men[(int)STRAYS[n - this.late.length][0]] : this.late[n];
			if (man == null) {
				continue;
			}
			double[] fire = stray ? new double[] {STRAYS[n - this.late.length][1], STRAYS[n - this.late.length][2]}
				: n % 4 != 0 ? new double[] {83.6 - 1.7 * n, (n % 2 == 1 ? -2.6 : -4.6) - 0.8 * (n % 3)} : new double[] {77.0 - 1.4 * n, 1.2 + 0.4 * (n % 3)};
			Stamper st = new Stamper(man, n, fire, FACE[n % FACE.length] + this.roll(0.2));
			// (a fire in the fifth's road isn't lit until he has gone by)
			int lit = inRoad(fire[0], fire[1]) ? HUNG + 8 + this.dice.nextInt(21) : FIRE_OUT + 40 + this.dice.nextInt(181);
			for (int i = 0; i < st.flames.length; i++) {
				int id = STAMPED + n * st.flames.length + i;
				double[] at = st.flames[i];
				float size = FLAME_SIZES[i];
				this.at(lit + 2 * i, () -> {
					flame(f, id, new float[] {(float)at[0], (float)at[1], 0.0F}, id * 37.0F);
					flameSize(f, id, size * 0.4F);
				});
				this.at(lit + 2 * i + 6, () -> flameSize(f, id, size));
			}
			this.at(T_END + 16 + 2 * n, () -> this.stamps(st));
		}
		Actor[] four = {f.ambrose, f.thessaly, f.grimsby, f.varro};
		double[][] stands = {{4.8, 1.3}, {3.0, -0.6}, {6.0, -1.5}, {3.8, 2.9}};
		int[] hues = {GOLD, VIOLET, WHITE, FIRE};
		for (int n = 0; n < four.length; n++) {
			Actor a = four[n];
			if (a == null) {
				continue;
			}
			double[] at = stands[n], to = {at[0] - 11.0, at[1] * 0.8 + LongDefenceSet.road(at[0] - 11.0)};
			int hue = hues[n], fades = FADES + (int)Math.round(3.4 * n);
			// (gone from where they fought before the camera comes back by it)
			this.at(a == f.varro ? HOME - 1 : OVER, () -> this.stow(a));
			this.at(HOME, () -> {
				a.facing = null;
				a.foe = null;
				rest(f, a);
				gait(f, a, Moves.IDLE, Moves.WALK);
				this.unstow(a, at[0], at[1], 180.0F);
			});
			this.at(GO, () -> go(a, to[0], to[1], distance(at[0], at[1], to[0], to[1]) / 180.0));
			for (int t = fades; t <= fades + 16; t++) {
				this.at(t, () -> {
					for (int i = 0; i < 8; i++) {
						particle(f, Fx.mote(hue, 1.2F), a.e.position().add(spread(f, 0.35), f.rnd.nextDouble() * 1.9, spread(f, 0.35)), f.fwd.x * -0.02 + spread(f, 0.02),
							0.02 + f.rnd.nextDouble() * 0.05, f.fwd.z * -0.02 + spread(f, 0.02));
					}
				});
			}
			this.at(fades + 15, () -> {
				shape(f, FX_BLAST, a.e.position().add(0.0, 1.1, 0.0), Vec3.ZERO, 1.2F, hue, 10);
				sound(f, a.e.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.5F + 0.1F * (hue & 3), 0.8F);
				this.stow(a);
			});
		}
		// the last figure on the road
		Actor last = f.stranger;
		if (last != null) {
			this.at(HOME, () -> {
				rest(f, last);
				gait(f, last, Moves.IDLE, Moves.WALK);
				this.unstow(last, -9.5, 2.2, 180.0F);
			});
			this.at(LAST, () -> act(f, last, "look_round"));
		}
	}

	/** {@code st}'s man goes to his fire, and sets about it once he is there. */
	private void stamps(Stamper st) {
		Film f = this.f;
		Actor a = st.a;
		if (!a.up()) {
			// (nobody for this one: it burns itself out)
			this.at(passes(st.fire[0]) + 40, () -> this.out(st));
			return;
		}
		double tf = st.fire[0] - st.d[0] * STAMP_OFF, ts = st.fire[1] - st.d[1] * STAMP_OFF;
		int arrives = this.now + (int)Math.ceil(distance(a.f, a.s, tf, ts) / STAMP_WALK), by = Math.max(arrives + 32, passes(st.fire[0]));
		go(a, tf, ts, STAMP_WALK);
		a.facing = null;
		a.restYaw = f.yawOf(st.d[0], st.d[1]);
		gait(f, a, Moves.IDLE, Moves.RUN);
		// the camera sees the last of his fire go out under his boot
		st.out[0] = by + 30 + this.dice.nextInt(17);
		st.out[1] = by + 4 + this.dice.nextInt(13);
		st.out[2] = by - 16 + this.dice.nextInt(13);
		st.out[3] = by - 26;
		st.until = Math.max(st.n % 3 == 0 ? STAMPED_OUT : by + 60, by + 52);
		this.at(arrives + 3 + this.dice.nextInt(7), () -> this.stamp(st, 0));
	}

	/** His {@code k}th go at it: one of his ways of stamping (a trample two or three times over), and then the next; spent, when it's out. */
	private void stamp(Stamper st, int k) {
		Film f = this.f;
		Actor a = st.a;
		int t = this.now;
		if (t >= st.until) {
			this.out(st);
			gait(f, a, st.n % 3 == 0 ? "spent_knees" : st.n % 3 == 1 ? "spent_brow" : Moves.IDLE, Moves.WALK);
			return;
		}
		String[] way = k % 3 != 2 ? WAYS[st.n % WAYS.length] : OTHER_WAYS[st.n % OTHER_WAYS.length];
		String move = way[0] + "_" + way[1];
		double[][] clip = STAMPS.get(way[0]);
		boolean trample = way[0].equals("trample");
		int length = (int)clip[0][0], times = trample ? 2 + this.dice.nextInt(2) : 1;
		for (int again = 0; again < times; again++) {
			int from = t + again * length;
			if (again == 0) {
				act(f, a, move);
			} else {
				this.at(from, () -> act(f, a, move));
			}
			for (int i = 1; i < clip.length; i++) {
				double[] blow = clip[i];
				this.at(from + (int)blow[0], () -> this.underfoot(st, blow[1], (int)blow[2]));
			}
		}
		this.at(t + times * length + (trample ? 1 + this.dice.nextInt(6) : this.dice.nextInt(5)), () -> this.stamp(st, k + 1));
	}

	/** A boot comes down on a flame: sparks from under it, dirt if he kicked some, and smoke when that puts it out. */
	private void underfoot(Stamper st, double hard, int how) {
		Film f = this.f;
		int t = this.now, due = -1, next = -1;
		for (int i = 0; i < st.out.length; i++) {
			if (st.gone[i]) {
				continue;
			}
			if (due < 0 && st.out[i] <= t + 1) {
				due = i;
			}
			if (next < 0 || st.out[i] < st.out[next]) {
				next = i;
			}
		}
		// (on the flame whose time has come; else short of the one that goes next)
		double[] flame = due >= 0 ? st.flames[due] : next >= 0 ? new double[] {(st.fire[0] + st.flames[next][0]) * 0.5, (st.fire[1] + st.flames[next][1]) * 0.5} : st.fire;
		Vec3 at = this.p(flame[0], flame[1], 0.08);
		sound(f, at, SoundEvents.GRASS_BREAK, 0.7F, (float)Math.min(1.0, 0.38 + 0.3 * hard));
		if (hard > 1.2) {
			sound(f, at, SoundEvents.PLAYER_SMALL_FALL, 0.8F, 0.5F);
		}
		if (next >= 0) {
			for (int i = 0; i < 3 + (int)Math.round(3.0 * hard); i++) {
				particle(f, ParticleTypes.SMALL_FLAME, at, spread(f, 0.07 * hard), 0.03 + f.rnd.nextDouble() * 0.06 * hard, spread(f, 0.07 * hard));
			}
		}
		for (int i = 0; i < 3; i++) {
			particle(f, DIRT, at, spread(f, 0.12 * hard), 0.1 + f.rnd.nextDouble() * 0.1 * hard, spread(f, 0.12 * hard));
		}
		if (how == 2) {
			// a boot's worth of dirt kicked over it
			Vec3 from = this.p(flame[0] - st.d[0] * 0.45, flame[1] - st.d[1] * 0.45, 0.1), way = f.way(st.d[0], st.d[1], 0.0);
			for (int i = 0; i < 10; i++) {
				double far = 0.1 + f.rnd.nextDouble() * 0.14;
				particle(f, DIRT, from, way.x * far + spread(f, 0.05), 0.12 + f.rnd.nextDouble() * 0.12, way.z * far + spread(f, 0.05));
			}
		}
		if (due >= 0) {
			st.gone[due] = true;
			quench(f, STAMPED + st.n * st.flames.length + due);
			sound(f, at, SoundEvents.FIRE_EXTINGUISH, 1.5F, 0.3F);
			for (int i = 0; i < 5; i++) {
				particle(f, i % 2 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, at.add(spread(f, 0.2), 0.1, spread(f, 0.2)), 0.01, 0.03 + f.rnd.nextDouble() * 0.04, 0.0);
			}
		}
	}

	/** What's left of {@code st}'s fire is out. */
	private void out(Stamper st) {
		for (int i = 0; i < st.gone.length; i++) {
			if (!st.gone[i]) {
				st.gone[i] = true;
				quench(this.f, STAMPED + st.n * st.flames.length + i);
			}
		}
	}

	/** The sorcerer's imps: through their rifts once the dead are coming up, and over the far end of the field until he is gone. */
	private void imps() {
		Film f = this.f;
		for (int i = 0; i < IMP_RINGS.length; i++) {
			double[] ring = IMP_RINGS[i];
			Actor imp = cast(f, new FilmTape.Cast(2, IMP_SKINS[i % IMP_SKINS.length], 0, 0, false, Role.IMP.ordinal(), Flesh.ORC.ordinal(), false, "", "",
				new float[] {(float)(ring[0] + ring[2] * Math.cos(ring[3])), (float)(ring[1] + ring[2] * Math.sin(ring[3])), (float)-HIDDEN, 180.0F, 1.0F}));
			if (imp == null) {
				continue;
			}
			imp.gate = new double[] {imp.f, imp.s, IMP_HIGH + i * IMP_STEP};
			imp.riseAt = RISING + GATE_FIRST + i * GATE_EVERY + GATE_OPENS;
			imp.team = 1;
			imp.scripted = true;
			imp.ring = ring[3];
			imp.speed = IMP_SPEED;
			imp.sinkRate = IMP_CLIMB;
			f.imps.add(imp);
		}
	}

	// ---- tick by tick -------------------------------------------------------------------------------------------------------

	/** What the script has for tick {@code t}: its cues, and whatever is in the middle of happening. */
	void beats(int t) {
		Film f = this.f;
		this.now = t;
		List<Runnable> due = this.cues.remove(t);
		if (due != null) {
			for (int i = 0; i < due.size(); i++) {
				due.get(i).run();
			}
		}
		Actor orc = f.marked, quiet = f.stranger;
		if (orc != null && this.orcCuts < 0 && orc.hunter) {
			this.hunt(orc);
		}
		if (quiet != null && t >= RUN && t <= T_HIT + 6) {
			this.runs(quiet, t);
		}
		for (Iterator<Toss> it = this.tosses.iterator(); it.hasNext(); ) {
			Toss toss = it.next();
			double u = Math.min(1.0, (t - toss.from()) / (double)toss.ticks());
			Actor a = toss.a();
			a.f = a.toF = Mth.lerp(u, toss.f0(), toss.f1());
			a.s = a.toS = Mth.lerp(u, toss.s0(), toss.s1());
			a.sink = a.sinkTo = -toss.high() * 4.0 * u * (1.0 - u);
			if (u >= 1.0) {
				it.remove();
			}
		}
		this.workings(t, quiet);
	}

	/** Where Varro's fire comes from ({f, s, up}), how far down the road it reaches, and how many ticks it takes to cover a block of it. */
	static final double[] FIRE_FROM = {65.5, -0.35, 1.5};
	static final double FIRE_REACH = 14.5, FIRE_PACE = 1.54;

	/** The workings that last: Thessaly's wall and its throw, Varro's fire and what it has caught, the ground breaking over the dead, the white climbing the fifth. */
	private void workings(int t, @Nullable Actor quiet) {
		Film f = this.f;
		double[] ward = HEARTHS[1];
		double wall = ward[0] + WALL_AHEAD;
		if (t >= WARD && t < PUSH) {
			for (int i = 0; i < 5; i++) {
				particle(f, Fx.mote(VIOLET, 1.2F), this.p(wall, ward[1] + spread(f, WALL_HALF), f.rnd.nextDouble() * WALL_HIGH), 0.0, 0.01, 0.0);
			}
			if (t % 4 == 0) {
				particle(f, Fx.rune(VIOLET, 1.4F), this.p(wall, ward[1] + spread(f, WALL_HALF * 0.8), 0.4 + f.rnd.nextDouble() * (WALL_HIGH - 0.8)), 0.0, 0.0, 0.0);
			}
		}
		for (double[] hit : this.wardHits) {
			Vec3 at = this.p(hit[0], hit[1], hit[2]);
			shape(f, FX_BLAST, at, Vec3.ZERO, 0.7F, VIOLET, 8);
			sound(f, at, SoundEvents.AMETHYST_BLOCK_HIT, 0.8F + f.rnd.nextFloat() * 0.3F, 0.9F);
			for (int i = 0; i < 8; i++) {
				particle(f, Fx.spark(VIOLET, 1.0F), at, f.fwd.x * 0.08 + spread(f, 0.1), f.rnd.nextDouble() * 0.12, f.fwd.z * 0.08 + spread(f, 0.1));
			}
		}
		this.wardHits.clear();
		if (t >= PUSH && t < PUSH + 14) {
			double rolled = wall + WARD_ROLL * (t - PUSH) / 14.0;
			for (int i = 0; i < 10; i++) {
				particle(f, i % 3 == 0 ? Fx.spark(VIOLET, 1.2F) : Fx.mote(VIOLET, 1.4F), this.p(rolled, ward[1] + spread(f, WALL_HALF), f.rnd.nextDouble() * WALL_HIGH),
					f.fwd.x * 0.2, 0.0, f.fwd.z * 0.2);
			}
		}
		if (t >= FIRE_OUT && t < FIRE_ENDS) {
			double front = Math.min(FIRE_REACH, (t - FIRE_OUT + 3) / FIRE_PACE);
			for (int i = 0; i < 14; i++) {
				double along = f.rnd.nextDouble() * front, wide = 0.25 + along * 0.11, speed = 0.25 + f.rnd.nextDouble() * 0.2;
				Vec3 at = this.p(FIRE_FROM[0] + along, FIRE_FROM[1] + spread(f, wide), Math.max(0.15, FIRE_FROM[2] - along * 0.06 + spread(f, wide * 0.6)));
				particle(f, i % 7 == 0 ? ParticleTypes.LAVA : i % 5 == 0 ? ParticleTypes.SMOKE : i % 3 == 0 ? Fx.mote(i % 2 == 0 ? FIRE : GOLD, 1.3F + f.rnd.nextFloat()) : ParticleTypes.FLAME,
					at, f.fwd.x * speed, 0.01 + f.rnd.nextDouble() * 0.04, f.fwd.z * speed);
			}
			if ((t - FIRE_OUT) % 6 == 0) {
				shape(f, FX_WAVE, this.p(FIRE_FROM[0], FIRE_FROM[1], FIRE_FROM[2] - 0.2), f.fwd.scale(front + 1.0), 1.6F, FIRE, 8);
			}
			if ((t - FIRE_OUT) % 10 == 0) {
				sound(f, this.p(FIRE_FROM[0] + front * 0.5, FIRE_FROM[1], 1.0), SoundEvents.FIRE_AMBIENT, 0.8F, 1.0F);
				sound(f, this.p(FIRE_FROM[0], FIRE_FROM[1], 1.0), SoundEvents.BLAZE_BURN, 0.7F, 0.8F);
			}
		}
		for (Iterator<Object[]> it = this.alight.iterator(); it.hasNext(); ) {
			Object[] lit = it.next();
			Actor a = (Actor)lit[0];
			if (t >= (Integer)lit[1] || a.e.isInvisible()) {
				it.remove();
				continue;
			}
			double high = a.down ? 0.5 : 1.9 * a.scale;
			for (int i = 0; i < 2; i++) {
				particle(f, ParticleTypes.FLAME, a.e.position().add(spread(f, 0.35), f.rnd.nextDouble() * high, spread(f, 0.35)), 0.0, 0.03 + f.rnd.nextDouble() * 0.03, 0.0);
			}
			if (t % 2 == 0) {
				particle(f, ParticleTypes.SMOKE, a.e.position().add(spread(f, 0.3), high, spread(f, 0.3)), 0.0, 0.05, 0.0);
			}
		}
		for (Risen r : this.risen) {
			int up = t - r.born;
			if (up >= 0 && up < RISE && up % 2 == 0) {
				// the ground breaks over it, and the black flame comes up with it
				particle(f, DIRT, this.p(r.a.f + spread(f, 0.4), r.a.s + spread(f, 0.4), 0.05), spread(f, 0.08), 0.12 + f.rnd.nextDouble() * 0.1, spread(f, 0.08));
				shadowFlame(f, r.a.f + spread(f, 0.5), r.a.s + spread(f, 0.5), 0.18);
			}
		}
		if (quiet != null && t >= DON && t < CLAD) {
			// the white comes up over him, feet first
			Vec3 feet = quiet.e.position();
			double high = 2.0 * Math.min(1.0, (t - DON + 2) / (double)(WHIP - DON));
			for (int i = 0; i < 6; i++) {
				double turn = t * 0.7 + i * Math.PI / 3.0;
				particle(f, i == 0 ? Fx.LIGHT : Fx.mote(WHITE, 0.8F), feet.add(Math.cos(turn) * 0.45, f.rnd.nextDouble() * high, Math.sin(turn) * 0.45), 0.0, 0.03, 0.0);
			}
		}
	}

	// ---- what every game draws for itself -----------------------------------------------------------------------------------

	/**
	 * The black flame on the ground: {f, s, from, until, how wide}, the same every time. It comes down the field from the
	 * sorcerer as he summons (none of it in the road the fifth will want), rings him on the side away from the camera,
	 * and reaches as far as the fifth, off in the trees. It goes out when he does, from his end.
	 */
	static final double[][] BLACK_FLAME = blackFlame();

	private static double[][] blackFlame() {
		Random rnd = new Random(8_675_309L);
		List<double[]> all = new ArrayList<>();
		for (int n = 0; n < 64; n++) {
			double q = n / 63.0, fw = SORCERER[0] - 1.0 - 24.0 * q + (rnd.nextDouble() * 3.0 - 1.5), s = 1.0 - rnd.nextDouble() * (4.0 + 7.0 * Math.min(1.0, q * 2.0));
			s = Math.min(s, fw < 73.5 ? -3.6 : fw > 78.5 ? -2.4 : -1.2);
			double[] at = aside(fw, s, ROAD_FAR + 0.6 + 0.5 * (n % 4));
			all.add(new double[] {at[0], at[1], DARK + 4 + 116.0 * q + (rnd.nextDouble() * 12.0 - 6.0), T_HIT + 3 + Math.abs(at[0] - SORCERER[0]) * 1.1, 1.1 + rnd.nextDouble() * 1.3});
		}
		for (int n = 0; n < 9; n++) {
			double turn = Math.PI + 0.15 + 0.36 * n;
			all.add(new double[] {SORCERER[0] + Math.cos(turn) * 2.1, SORCERER[1] + Math.sin(turn) * 1.9, SUMMON + 10 + 0.6 * n, T_HIT, 1.7});
		}
		for (int n = 0; n < 16; n++) {
			double turn = 2.4 * n;
			all.add(new double[] {65.6 + Math.cos(turn) * (1.6 + 0.28 * n), -21.5 + Math.sin(turn) * (1.2 + 0.17 * n), DARK + 120 + 7.0 * n, T_HIT + 26 + 0.4 * n, 1.1 + rnd.nextDouble() * 0.9});
		}
		return all.toArray(new double[0][]);
	}

	/**
	 * The most of each that is begun in a tick (half that in low-end mode): black flame, sparks and smoke off the fires on
	 * the ground, and off the burning trees. Nothing further than SEEN from the camera is drawn at all, and what is
	 * further than NEAR at half the rate.
	 */
	static final int BLACK_MOST = 36, FLAME_MOST = 10, TREE_MOST = 8;
	static final double SEEN = 56.0, NEAR = 26.0;
	/** A tree takes this long to catch all over (ticks), a ring of its crown every CATCH_STEP; one column in CATCH_ONE_IN of it gets a fire (twice that in low-end mode). */
	static final int CATCH = 40, CATCH_STEP = 4, CATCH_ONE_IN = 3;

	/**
	 * The part of the film that isn't on its tape, because every game can work it out for itself from the tick alone, a
	 * staging and a replay alike: the wood catching fire tree by tree (real fire on real leaves, on this screen only, so it
	 * lights the wood as fire does), the black flame, and the sparks and smoke of whatever is burning near the camera.
	 */
	static void ambient(Film f, int t) {
		f.untaped = true;
		try {
			boolean low = lowEnd();
			float[] eye = f.eye == null ? null : f.staged(f.eye);
			int thin = low ? 2 : 1;
			// the wood
			int smokes = 0;
			for (double[] tree : f.trees) {
				int lit = (int)tree[5], into = t - lit;
				if (lit < 0 || into < 0) {
					continue;
				}
				if (into < CATCH && into % CATCH_STEP == 0) {
					catches(f, tree, into / CATCH_STEP, CATCH_ONE_IN * thin);
				}
				double far = eye == null ? 0.0 : distance(tree[0], tree[1], eye[0], eye[1]);
				if (into == 0 && far < HEARD) {
					sound(f, f.at(tree[0], tree[1], tree[3] - 2.0), SoundEvents.FIRECHARGE_USE, 0.6F, 0.7F);
				}
				if (far < SEEN && smokes < TREE_MOST / thin && (t + (int)tree[9]) % (far < NEAR ? 4 : 8) == 0) {
					smokes++;
					Vec3 crown = f.at(tree[0] + spread(f, tree[4] * 0.7), tree[1] + spread(f, tree[4] * 0.7), tree[2] + f.rnd.nextDouble() * (tree[3] - tree[2]));
					particle(f, f.rnd.nextInt(3) == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, crown, spread(f, 0.02), 0.02 + f.rnd.nextDouble() * 0.04, spread(f, 0.02));
					particle(f, ParticleTypes.LARGE_SMOKE, f.at(tree[0] + spread(f, tree[4] * 0.6), tree[1] + spread(f, tree[4] * 0.6), tree[3] + f.rnd.nextDouble()), 0.0, 0.07, 0.0);
					if (far < HEARD && f.rnd.nextInt(12) == 0) {
						sound(f, crown, SoundEvents.FIRE_AMBIENT, 0.8F + f.rnd.nextFloat() * 0.4F, 0.8F);
					}
				}
			}
			// the black flame (from a different one each tick, so the cap starves none of them)
			int flames = 0, many = BLACK_FLAME.length;
			for (int i = 0; i < many && flames < BLACK_MOST / thin; i++) {
				int n = (i + t * 7) % many;
				double[] patch = BLACK_FLAME[n];
				if (t < patch[2] || t >= patch[3]) {
					continue;
				}
				double far = eye == null ? 0.0 : distance(patch[0], patch[1], eye[0], eye[1]);
				if (far > SEEN || (t + n) % (far < NEAR ? 2 : 4) != 0) {
					continue;
				}
				// (it comes up over half a second, and gutters out over the last of it)
				double grown = Math.min(1.0, Math.min((t - patch[2]) / 12.0, (patch[3] - t) / 16.0)), reach = patch[4] * 0.5 * grown;
				for (int k = 0; k < (patch[4] > 1.8 ? 2 : 1); k++, flames++) {
					shadowFlame(f, patch[0] + spread(f, reach), patch[1] + spread(f, reach), 0.06 + 0.08 * grown);
				}
			}
			// the fires on the ground
			int sparks = 0;
			if (eye != null && t % 3 == 0) {
				for (Display.BlockDisplay flame : f.flames.values()) {
					if (sparks >= FLAME_MOST / thin) {
						break;
					}
					Vec3 at = flame.position();
					if (flame.getBlockState().is(Blocks.FIRE) && at.distanceToSqr(f.eye) < NEAR * NEAR && f.rnd.nextInt(3) == 0) {
						sparks++;
						particle(f, f.rnd.nextInt(4) == 0 ? ParticleTypes.SMOKE : ParticleTypes.SMALL_FLAME, at.add(spread(f, 0.3), 0.3 + f.rnd.nextDouble() * 0.6, spread(f, 0.3)), 0.0,
							0.02 + f.rnd.nextDouble() * 0.03, 0.0);
						if (f.rnd.nextInt(30) == 0) {
							sound(f, at, SoundEvents.FIRE_AMBIENT, 0.9F + f.rnd.nextFloat() * 0.4F, 0.6F);
						}
					}
				}
			}
		} finally {
			f.untaped = false;
		}
	}

	/** Ring {@code ring} of {@code tree}'s crown catches: fire on top of its leaves there, and on their sides where they hang over air. */
	private static void catches(Film f, double[] tree, int ring, int oneIn) {
		Vec3 foot = f.at(tree[0], tree[1], 0.0);
		int x = Mth.floor(foot.x), z = Mth.floor(foot.z), base = Mth.floor(foot.y), reach = (int)Math.ceil(tree[4]) + 1, n = (int)tree[9];
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if ((int)(Math.sqrt(dx * dx + dz * dz) * 2.2) != ring || Math.floorMod(n * 31 + dx * 7 + dz * 13, oneIn) != 0) {
					continue;
				}
				for (int y = base + (int)tree[3] + 2; y >= base + (int)tree[2]; y--) {
					if (f.level.getBlockState(pos.set(x + dx, y, z + dz)).isAir() && f.level.getBlockState(pos.set(x + dx, y - 1, z + dz)).is(BlockTags.LEAVES)) {
						put(f, pos.set(x + dx, y, z + dz), BaseFireBlock.getState(f.level, pos));
						break;
					}
				}
			}
		}
	}
}
