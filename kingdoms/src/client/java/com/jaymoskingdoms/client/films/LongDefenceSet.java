package com.jaymoskingdoms.client.films;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ground The Long Defence is fought on, as the drawn film of it has it (Andy chose that film's staging for the game's:
 * "Staged: the same shots and timing as the drawn films, acted by the game's real models, animations and effects"): the
 * Keep on its hill behind you, the road down from its gate past a line of torches, the shallow ford where the road
 * crosses the stream, and beyond the water the wood, tree for tree, with the sorcerer's ground at its far end. All of it
 * is in the stage's measure: {@code f} blocks ahead of where you stand, {@code s} to the side (the camera's side is
 * {@code s > 0}).
 * <p>
 * It is laid on this screen only, in real blocks ({@link LoreFilmClient#lay} levels the world's own ground first and
 * calls this for each column's height and top, then for the trees, the torches and the Keep), and taken away when the
 * film ends. A column's own number ({@link #roll}) is the same every time, so the place is the same every time.
 */
final class LongDefenceSet {
	/** How far the land reaches behind you, ahead and to either side, and over how many blocks its hills ease out at that edge. */
	static final double BACK = -98.0, FRONT = 124.0, HALF = 70.0, EDGE = 10.0;
	/** The Keep's curtain wall stands this far behind you, on a hill this high; the wall walk is this far over the hill. */
	static final int KEEP = -62, RISE = 9, WALL = 8;
	/** The stream: how far either side of its middle is water, how far along it runs, and how deep a man stands in it. */
	static final double WET = 3.4, STREAM_HALF = 46.0, WADE = 0.5;
	/** The ford: how far either side of the road the stream is shallow over stones (past that it is a block deep). */
	static final double FORD_HALF = 20.0;
	/** A trunk's body (blocks from its middle: nobody walks nearer), one block thick and two; a tree this near the camera's path has a thin trunk, and none stands this near. */
	static final double TRUNK = 0.8, GREAT_TRUNK = 1.55, CAMERA_THIN = 9.0, CAMERA_BARE = 1.7;
	/** The torches up the road ({f, the side of the road it stands on}), and how far off the road's middle. */
	static final double[][] POSTS = {{-52, 1}, {-44, -1}, {-35, 1}, {-26, -1}, {-17, 1}, {-8, -1}};
	static final double POST_OFF = 3.6;

	/** A tree of the wood: where its trunk stands, how tall it is, a spruce or an oak, and the tick it catches fire at (-1: it never does). */
	record Tree(double f, double s, int tall, boolean spruce, int lit) {
	}

	static final Tree[] TREES = trees(
		"78.5,-4.5,14,S,-1;79.5,8.5,14,S,778;80.5,-10.5,12,O,858;92.5,-6.5,11,S,1072;18.5,-13.5,14,S,-1;5.5,-12.5,10,O,-1;-3.5,-14.5,16,S,-1;" +
		"-9.5,15.5,11,S,-1;6.5,16.5,12,S,-1;30.5,0.5,18,S,-1;33.5,-9.5,11,S,-1;35.5,-4.5,19,S,-1;44.5,-11.5,11,S,-1;48.5,-2.5,13,S,-1;" +
		"50.5,-11.5,16,S,1262;58.5,-4.5,13,S,-1;66.5,-15.5,17,S,986;71.5,-11.5,19,S,864;107.5,45.5,8,O,-1;33.5,9.5,12,S,-1;92.5,-55.5,14,S,-1;" +
		"50.5,-29.5,19,S,-1;22.5,-24.5,12,S,-1;119.5,33.5,10,O,-1;-93.5,-53.5,13,S,-1;121.5,38.5,10,O,-1;-93.5,-38.5,18,S,-1;118.5,-9.5,17,S,-1;" +
		"22.5,-49.5,11,O,-1;0.5,-43.5,18,S,-1;58.5,-31.5,15,S,-1;106.5,33.5,14,S,-1;109.5,5.5,15,S,-1;39.5,-26.5,18,S,-1;31.5,35.5,18,S,-1;" +
		"-57.5,-49.5,14,S,-1;-2.5,-34.5,15,S,-1;109.5,40.5,11,S,-1;-93.5,42.5,17,S,-1;-69.5,-40.5,12,O,-1;-63.5,43.5,12,S,-1;88.5,-23.5,11,O,1274;" +
		"89.5,-42.5,11,S,-1;81.5,-43.5,14,S,-1;57.5,-39.5,9,O,-1;114.5,-4.5,14,S,-1;-34.5,43.5,18,S,-1;99.5,-20.5,14,S,1398;-90.5,36.5,12,S,-1;" +
		"33.5,41.5,11,O,-1;-5.5,35.5,12,S,-1;103.5,-19.5,13,S,1466;82.5,44.5,10,O,-1;-17.5,-53.5,15,S,-1;-15.5,-23.5,12,O,-1;-23.5,-16.5,9,O,-1;" +
		"53.5,27.5,17,S,1472;-41.5,-45.5,19,S,-1;-35.5,-37.5,12,S,-1;21.5,37.5,12,O,-1;26.5,-38.5,19,S,-1;81.5,-27.5,10,O,1360;104.5,20.5,16,S,-1;" +
		"-30.5,42.5,12,S,-1;119.5,-50.5,12,S,-1;62.5,40.5,16,S,-1;110.5,-24.5,12,O,-1;109.5,-3.5,10,O,-1;83.5,34.5,19,S,-1;-34.5,-41.5,18,S,-1;" +
		"-89.5,44.5,15,S,-1;-17.5,-38.5,17,S,-1;-13.5,39.5,12,S,-1;66.5,-40.5,18,S,-1;93.5,45.5,18,S,-1;110.5,-30.5,11,O,-1;22.5,21.5,8,O,-1;" +
		"82.5,-37.5,17,S,-1;47.5,-24.5,14,S,-1;-25.5,35.5,19,S,-1;47.5,-59.5,11,S,-1;53.5,34.5,10,O,-1;107.5,-48.5,11,O,-1;28.5,23.5,15,S,-1;" +
		"-30.5,34.5,19,S,-1;48.5,-34.5,14,S,-1;-72.5,-41.5,11,O,-1;-12.5,44.5,14,S,-1;-14.5,-31.5,11,O,-1;52.5,21.5,16,S,1352;118.5,24.5,15,S,-1;" +
		"96.5,26.5,19,S,1454;39.5,-33.5,18,S,-1;42.5,32.5,11,S,-1;117.5,-4.5,10,O,-1;87.5,21.5,12,S,1236;95.5,-28.5,15,S,1476;106.5,-40.5,12,S,-1;" +
		"108.5,-18.5,9,O,-1;89.5,-30.5,18,S,1514;49.5,24.5,14,S,1476;-23.5,-36.5,9,O,-1;50.5,-41.5,13,S,-1;-73.5,-46.5,11,S,-1;73.5,-42.5,12,S,-1;" +
		"117.5,38.5,12,S,-1;119.5,17.5,18,S,-1;18.5,-25.5,10,O,-1;70.5,19.5,8,O,1116;-74.5,46.5,14,S,-1;22.5,-16.5,11,S,-1;51.5,38.5,19,S,-1;" +
		"61.5,-45.5,19,S,-1;18.5,40.5,12,O,-1;40.5,25.5,14,S,-1;-18.5,-19.5,13,S,-1;35.5,33.5,11,O,-1;68.5,-43.5,18,S,-1;17.5,32.5,10,O,-1;" +
		"2.5,-48.5,10,O,-1;98.5,45.5,17,S,-1;91.5,-23.5,14,S,1304;48.5,45.5,15,S,-1;112.5,-39.5,14,S,-1;55.5,29.5,12,S,-1;97.5,8.5,17,S,1234;" +
		"72.5,-54.5,17,S,-1;30.5,-39.5,12,S,-1;81.5,21.5,9,O,1208;30.5,-29.5,14,S,-1;-7.5,42.5,17,S,-1;-9.5,39.5,19,S,-1;115.5,11.5,16,S,-1;" +
		"-81.5,-54.5,10,O,-1;72.5,45.5,15,S,-1;-21.5,21.5,15,S,-1;-29.5,-31.5,17,S,-1;-3.5,-40.5,11,S,-1;105.5,28.5,8,O,-1;-34.5,38.5,17,S,-1;" +
		"75.5,33.5,12,O,-1;42.5,12.5,11,S,-1;104.5,-37.5,13,S,-1;-27.5,-23.5,12,O,-1;69.5,-23.5,10,O,1242;-21.5,-30.5,14,S,-1;-6.5,-28.5,8,O,-1;" +
		"34.5,22.5,19,S,-1;86.5,-18.5,16,S,1110;100.5,-16.5,13,S,1370;-34.5,-32.5,15,S,-1;102.5,46.5,13,S,-1;-18.5,-56.5,18,S,-1;73.5,25.5,10,O,1318;" +
		"102.5,-3.5,13,S,-1;93.5,21.5,16,S,1288;-56.5,-56.5,15,S,-1;-39.5,-50.5,19,S,-1;42.5,-48.5,15,S,-1;-36.5,-48.5,13,S,-1;-33.5,-57.5,9,O,-1;" +
		"109.5,22.5,11,O,-1;-33.5,33.5,12,S,-1;44.5,-55.5,11,O,-1;-21.5,-25.5,18,S,-1;89.5,-58.5,17,S,-1;-40.5,-58.5,18,S,-1;100.5,4.5,12,S,-1;" +
		"118.5,-23.5,18,S,-1;6.5,-47.5,18,S,-1;78.5,-48.5,12,S,-1;-4.5,28.5,19,S,-1;22.5,-45.5,13,S,-1;96.5,16.5,18,S,1262;-70.5,-45.5,14,S,-1;" +
		"80.5,-20.5,17,S,1156;99.5,-43.5,18,S,-1;43.5,39.5,19,S,-1;74.5,29.5,16,S,1452;78.5,30.5,18,S,1468;27.5,41.5,9,O,-1;66.5,-49.5,12,O,-1;" +
		"-16.5,-47.5,15,S,-1;104.5,-59.5,19,S,-1;-5.5,39.5,11,O,-1;49.5,28.5,18,S,-1;20.5,-59.5,11,O,-1;20.5,10.5,9,O,-1;96.5,-24.5,14,S,1436;" +
		"-52.5,44.5,18,S,-1;60.5,-55.5,14,S,-1;57.5,13.5,11,O,1166;92.5,31.5,10,O,-1;62.5,47.5,11,O,-1;64.5,30.5,18,S,1462;-67.5,44.5,16,S,-1;" +
		"44.5,-34.5,12,S,-1;46.5,32.5,14,S,-1;50.5,-57.5,9,O,-1;-50.5,-44.5,13,S,-1;29.5,-44.5,12,S,-1;96.5,13.5,17,S,1250;104.5,-6.5,18,S,1410;" +
		"34.5,46.5,9,O,-1;-61.5,-44.5,17,S,-1;97.5,-59.5,13,S,-1;-20.5,-36.5,12,O,-1;21.5,34.5,17,S,-1;119.5,-45.5,12,O,-1;26.5,-51.5,17,S,-1;" +
		"113.5,-47.5,8,O,-1;97.5,41.5,16,S,-1;2.5,37.5,16,S,-1;-44.5,-51.5,18,S,-1;79.5,34.5,9,O,-1;-61.5,-49.5,14,S,-1;-68.5,40.5,17,S,-1;" +
		"62.5,27.5,15,S,1394;115.5,32.5,12,S,-1;104.5,43.5,8,O,-1;41.5,-6.5,19,S,-1;24.5,25.5,12,S,-1;106.5,-53.5,15,S,-1;96.5,-17.5,11,O,1290;" +
		"27.5,-25.5,12,S,-1;84.5,-54.5,11,S,-1;120.5,21.5,19,S,-1;-95.5,-41.5,10,O,-1;43.5,43.5,19,S,-1;54.5,-36.5,10,O,-1;-7.5,20.5,12,O,-1;" +
		"70.5,31.5,11,O,1508;0.5,-21.5,11,S,-1;92.5,-32.5,15,S,-1;-78.5,-56.5,17,S,-1;-25.5,44.5,12,O,-1;45.5,25.5,16,S,-1;92.5,26.5,10,O,1414;" +
		"48.5,-47.5,8,O,-1;31.5,-50.5,10,O,-1;-16.5,20.5,9,O,-1;46.5,10.5,12,O,-1;-2.5,-46.5,11,S,-1;27.5,-33.5,11,S,-1;46.5,-37.5,11,O,-1;" +
		"93.5,-48.5,10,O,-1;93.5,-38.5,18,S,-1;38.5,39.5,15,S,-1;110.5,-35.5,10,O,-1;61.5,22.5,14,S,1238;18.5,-20.5,12,S,-1;117.5,-55.5,9,O,-1;" +
		"42.5,-37.5,15,S,-1;-5.5,-19.5,11,S,-1;-18.5,-32.5,17,S,-1;83.5,-46.5,18,S,-1;22.5,-36.5,12,O,-1;-54.5,-43.5,8,O,-1;-41.5,-41.5,12,O,-1;" +
		"-8.5,-46.5,11,O,-1;-30.5,-41.5,11,O,-1;107.5,-32.5,8,O,-1;-26.5,31.5,11,S,-1;-11.5,-26.5,15,S,-1;121.5,-25.5,12,S,-1;30.5,-16.5,12,O,-1;" +
		"19.5,-5.5,10,O,-1;76.5,-31.5,12,O,1470;53.5,-55.5,16,S,-1;53.5,-45.5,12,S,-1;2.5,-55.5,8,O,-1;101.5,-24.5,15,S,-1;58.5,35.5,15,S,-1;" +
		"-20.5,30.5,17,S,-1;119.5,-36.5,12,S,-1;-30.5,-59.5,9,O,-1;66.5,38.5,12,S,-1;44.5,35.5,15,S,-1;115.5,-20.5,8,O,-1;111.5,36.5,12,O,-1;" +
		"0.5,28.5,11,S,-1;-79.5,46.5,19,S,-1;2.5,40.5,12,O,-1;-9.5,32.5,13,S,-1;-75.5,-56.5,11,S,-1;86.5,40.5,18,S,-1;47.5,40.5,15,S,-1;" +
		"57.5,46.5,11,S,-1;96.5,-36.5,9,O,-1;90.5,-27.5,13,S,1388;53.5,-51.5,9,O,-1;71.5,35.5,15,S,-1;59.5,-10.5,11,O,1078;104.5,9.5,8,O,1452;" +
		"6.5,-34.5,9,O,-1;30.5,28.5,11,O,-1;-3.5,42.5,10,O,-1;-7.5,-37.5,8,O,-1;72.5,-58.5,15,S,-1;18.5,-56.5,9,O,-1;-7.5,-52.5,13,S,-1;" +
		"73.5,-26.5,11,S,1310;2.5,-29.5,18,S,-1;67.5,-52.5,9,O,-1;88.5,25.5,17,S,1356;40.5,-57.5,19,S,-1;-32.5,-54.5,15,S,-1;-12.5,-38.5,16,S,-1;" +
		"117.5,47.5,8,O,-1;34.5,-45.5,8,O,-1;51.5,14.5,12,S,1266;-9.5,-16.5,19,S,-1;113.5,-27.5,18,S,-1;45.5,47.5,12,O,-1;64.5,-55.5,16,S,-1;" +
		"111.5,-44.5,11,S,-1;-47.5,-47.5,10,O,-1;117.5,-42.5,15,S,-1;-62.5,-54.5,19,S,-1;69.5,42.5,15,S,-1;114.5,-52.5,10,O,-1;49.5,-50.5,18,S,-1;" +
		"25.5,-57.5,13,S,-1;78.5,-40.5,18,S,-1;-36.5,-59.5,13,S,-1;29.5,45.5,12,O,-1;20.5,30.5,18,S,-1;115.5,44.5,13,S,-1;-13.5,29.5,12,S,-1;" +
		"56.5,40.5,15,S,-1;98.5,-31.5,12,O,-1;49.5,-37.5,8,O,-1;-21.5,25.5,12,O,-1;-18.5,43.5,15,S,-1;56.5,-57.5,11,S,-1;-18.5,-44.5,14,S,-1;" +
		"-22.5,-42.5,16,S,-1;100.5,-38.5,11,O,-1;-28.5,-46.5,12,O,-1;61.5,-27.5,15,S,1414;80.5,47.5,12,O,-1;83.5,29.5,14,S,1416;59.5,-35.5,15,S,-1;" +
		"107.5,30.5,12,S,-1;78.5,-37.5,11,O,-1;6.5,-28.5,11,O,-1;-9.5,-32.5,12,S,-1;-93.5,35.5,13,S,-1;91.5,-44.5,18,S,-1;-27.5,-44.5,13,S,-1;" +
		"113.5,40.5,12,O,-1;-93.5,-58.5,12,S,-1;-40.5,46.5,14,S,-1;-66.5,-51.5,11,S,-1;-10.5,-43.5,11,O,-1;-85.5,43.5,16,S,-1;109.5,9.5,17,S,-1;" +
		"-49.5,-40.5,13,S,-1;83.5,40.5,11,O,-1;76.5,-50.5,9,O,-1;79.5,40.5,15,S,-1;89.5,28.5,19,S,1434;5.5,-53.5,15,S,-1;114.5,21.5,8,O,-1;" +
		"113.5,17.5,16,S,-1;-12.5,36.5,17,S,-1;94.5,-20.5,19,S,1328;-38.5,41.5,12,O,-1;120.5,-29.5,19,S,-1;33.5,-35.5,11,S,-1;69.5,25.5,9,O,1332;" +
		"38.5,-48.5,19,S,-1;103.5,15.5,19,S,1416;-10.5,-56.5,15,S,-1;-15.5,24.5,9,O,-1;-77.5,-47.5,19,S,-1;112.5,3.5,11,O,-1;53.5,43.5,15,S,-1;" +
		"101.5,41.5,19,S,-1;31.5,32.5,11,O,-1;97.5,36.5,8,O,-1;-92.5,-44.5,11,S,-1;30.5,13.5,17,S,-1;-11.5,-50.5,11,S,-1;-42.5,-55.5,16,S,-1;" +
		"53.5,-21.5,12,S,1346;120.5,-53.5,11,O,-1;101.5,7.5,10,O,1314;102.5,31.5,11,S,-1;111.5,31.5,18,S,-1;26.5,47.5,13,S,-1;22.5,14.5,14,S,-1;" +
		"116.5,-33.5,11,S,-1;98.5,-46.5,12,O,-1;42.5,20.5,12,S,-1;-20.5,-49.5,8,O,-1;103.5,-29.5,14,S,-1;-2.5,21.5,12,O,-1;105.5,-10.5,9,O,1442;" +
		"6.5,-24.5,19,S,-1;-23.5,-45.5,17,S,-1;-17.5,38.5,12,S,-1;-50.5,-53.5,19,S,-1;74.5,-46.5,16,S,-1;-38.5,-53.5,19,S,-1;-3.5,-23.5,14,S,-1;" +
		"-21.5,-53.5,12,S,-1;20.5,26.5,13,S,-1;96.5,23.5,8,O,1382;35.5,-50.5,11,S,-1;-26.5,-57.5,10,O,-1;62.5,-49.5,17,S,-1;-94.5,-34.5,15,S,-1;" +
		"-33.5,28.5,12,S,-1;-3.5,-52.5,11,O,-1;0.5,-40.5,11,O,-1;86.5,46.5,16,S,-1;-90.5,-36.5,17,S,-1;74.5,-20.5,15,S,1158;-48.5,-56.5,9,O,-1;" +
		"104.5,38.5,17,S,-1;70.5,-32.5,8,O,1538;-4.5,-31.5,14,S,-1;93.5,-42.5,16,S,-1;-87.5,-51.5,18,S,-1;-28.5,-51.5,11,S,-1;-45.5,-58.5,19,S,-1;" +
		"75.5,41.5,14,S,-1;111.5,44.5,14,S,-1;90.5,39.5,8,O,-1;-32.5,-48.5,11,O,-1;-51.5,41.5,12,S,-1;-71.5,43.5,12,S,-1;65.5,47.5,8,O,-1;" +
		"20.5,43.5,10,O,-1;-86.5,-47.5,19,S,-1;79.5,-33.5,15,S,-1;26.5,-47.5,13,S,-1;-21.5,37.5,14,S,-1;67.5,-36.5,13,S,-1;-44.5,-43.5,12,S,-1;" +
		"-27.5,-36.5,8,O,-1;76.5,-26.5,10,O,1302;37.5,-38.5,11,S,-1;-94.5,-48.5,19,S,-1;-46.5,43.5,11,S,-1;86.5,-43.5,8,O,-1;106.5,5.5,19,S,1446;" +
		"112.5,-17.5,18,S,-1;-0.5,-55.5,11,O,-1;67.5,28.5,14,S,1390;116.5,-16.5,9,O,-1;102.5,34.5,14,S,-1;-0.5,37.5,16,S,-1;-28.5,26.5,14,S,-1;" +
		"96.5,-3.5,12,S,-1;-5.5,45.5,9,O,-1;-67.5,47.5,15,S,-1;119.5,-13.5,11,S,-1;37.5,27.5,8,O,-1;-53.5,-47.5,18,S,-1;-87.5,-43.5,19,S,-1;" +
		"-6.5,-58.5,19,S,-1;87.5,-27.5,17,S,1392;-17.5,46.5,8,O,-1;5.5,43.5,17,S,-1;55.5,17.5,16,S,1214;-83.5,-40.5,18,S,-1;-4.5,32.5,11,O,-1;" +
		"62.5,33.5,9,O,-1;");

	private LongDefenceSet() {
	}

	private static Tree[] trees(String all) {
		String[] each = all.split(";");
		Tree[] out = new Tree[each.length];
		for (int i = 0; i < each.length; i++) {
			String[] v = each[i].split(",");
			out[i] = new Tree(Double.parseDouble(v[0]), Double.parseDouble(v[1]), Integer.parseInt(v[2]), v[3].equals("S"), Integer.parseInt(v[4]));
		}
		return out;
	}

	/** The middle of the stream where it crosses {@code s}. */
	static double stream(double s) {
		return 13.0 + 2.2 * Math.sin(s * 0.13) + 1.1 * Math.sin(s * 0.31 + 1.0);
	}

	/** The middle of the road at {@code fw}: it winds a little coming down from the gate, and again through the wood. */
	static double road(double fw) {
		return 1.6 * Math.sin(fw * 0.09) * step(40.0, 20.0, Math.abs(fw - 14.0)) - 2.0 * step(-25.0, -40.0, fw) * Math.sin(fw * 0.16);
	}

	/** Whether {@code (fw, s)} is in the stream. */
	static boolean wet(double fw, double s) {
		return Math.abs(s) < STREAM_HALF && Math.abs(fw - stream(s)) < WET;
	}

	/** From 0 at {@code a} to 1 at {@code b}, eased (either way round). */
	static double step(double a, double b, double x) {
		double t = Mth.clamp((x - a) / (b - a), 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}

	/** Rolling noise, 0 to 1, {@code scale} blocks across. */
	static double noise(double x, double z, double scale, int seed) {
		x /= scale;
		z /= scale;
		double i = Math.floor(x), j = Math.floor(z), u = x - i, v = z - j;
		u = u * u * (3.0 - 2.0 * u);
		v = v * v * (3.0 - 2.0 * v);
		return Mth.lerp(v, Mth.lerp(u, hash(i, j, seed), hash(i + 1.0, j, seed)), Mth.lerp(u, hash(i, j + 1.0, seed), hash(i + 1.0, j + 1.0, seed)));
	}

	private static double hash(double a, double b, int seed) {
		double h = Math.sin(a * 127.1 + b * 311.7 + seed * 74.7) * 43758.5453;
		return h - Math.floor(h);
	}

	/** One column's own number, 0 to 1, the same every time the film is laid. */
	static double roll(double fw, double s) {
		return Math.floorMod((int)Math.round(fw * 7.0) * 73_856_093 ^ (int)Math.round(s * 7.0) * 19_349_663, 10_007) / 10_007.0;
	}

	/**
	 * How far the land stands over the height you stand at, at {@code (fw, s)}, in blocks: the Keep's hill, low hills in
	 * the wood away from the road and behind the sorcerer, none of it at the stream's banks or the land's own edge.
	 */
	static double lie(double fw, double s) {
		double side = Math.abs(s), x = fw - 28.0;
		double hill = RISE * step(-26.0, -50.0, fw) * step(54.0, 26.0, side), deep = step(8.0, 20.0, fw);
		double away = step(14.0 + 9.0 * deep, 34.0 + 6.0 * deep, side);
		double h = hill + away * (noise(fw, s, 17.0, 1) * 6.0 + noise(fw, s, 8.0, 2) * 2.0 - 2.0) * step(-64.0, -40.0, fw)
			+ step(66.0, 90.0, x) * 5.0 * noise(x, s, 14.0, 3);
		double edge = Math.min(Math.min(fw - BACK, FRONT - fw), HALF - side) / EDGE;
		return Math.max(0.0, h * step(3.0, 9.0, Math.abs(fw - stream(s))) * step(0.0, 1.0, edge));
	}

	/** What the ground is topped with at {@code (fw, s)}: the stream's gravel banks, the road's worn earth, the wood's trodden ground and its needles, else turf. */
	static BlockState top(double fw, double s) {
		double n1 = noise(fw - 28.0, s, 5.0, 9), n2 = roll(fw, s), bank = Math.abs(fw - stream(s));
		if (bank < 4.6 && n2 < 0.6 && Math.abs(s) < STREAM_HALF) {
			return (n2 < 0.35 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
		}
		if (Math.abs(s - road(fw)) < 2.6 + (n1 - 0.5) * 1.6 && fw > KEEP + 4) {
			return (n1 + n2 * 0.25 < 0.74 ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT).defaultBlockState();
		}
		if (fw > 14.0 && fw < 92.0 && Math.abs(s) < 13.0 && n1 > 0.55) {
			return (n2 < 0.7 ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState();
		}
		return (Math.abs(s) > 15.0 && n1 > 0.52 ? Blocks.PODZOL : Blocks.GRASS_BLOCK).defaultBlockState();
	}

	/**
	 * What grows on a column topped with {@code top}: 0 nothing, 1 short grass, 2 a fern, 3 tall grass. Thin by the road
	 * and thinner still where the fighting is (it would hide the fighters' feet), none where a hero stands, and nothing
	 * tall between the camera and what it looks at ({@link LongDefenceTake#grownBy}).
	 */
	static int grows(double fw, double s, BlockState top) {
		if (!top.is(Blocks.GRASS_BLOCK) && !top.is(Blocks.PODZOL) || fw * fw + s * s < 12.0) {
			return 0;
		}
		for (double[] hearth : LongDefenceTake.HEARTHS) {
			if (LoreFilmClient.distance(fw, s, hearth[0] + 1.5, hearth[1] + 1.5) < 5.0) {
				return 0;
			}
		}
		double n2 = roll(fw, s);
		boolean near = Math.abs(s) < 12.0;
		if (n2 >= (near ? fw > 14.0 && fw < 92.0 && s > -5.0 && s < 9.0 ? 0.03 : 0.15 : 0.34)) {
			return 0;
		}
		int may = LongDefenceTake.grownBy(fw, s);
		return may == 0 ? 0 : may == 2 && n2 < 0.03 && !near ? 3 : may == 2 && top.is(Blocks.PODZOL) && n2 < 0.2 ? 2 : 1;
	}

	/** The stream's bed under a column of it. */
	static BlockState bed(double fw, double s) {
		double n2 = roll(fw, s);
		return (n2 < 0.7 ? Blocks.GRAVEL : n2 < 0.8 ? Blocks.CLAY : Blocks.COARSE_DIRT).defaultBlockState();
	}

	/** What a wading column is: a low step of stone under the water, so a man stands shin deep in the ford. */
	static BlockState ford(double fw, double s) {
		double n2 = roll(fw + 3.0, s - 5.0);
		return (n2 < 0.4 ? Blocks.COBBLESTONE_SLAB : n2 < 0.65 ? Blocks.MOSSY_COBBLESTONE_SLAB : n2 < 0.85 ? Blocks.ANDESITE_SLAB : Blocks.STONE_SLAB)
			.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true);
	}

	// ---- what stands on it ---------------------------------------------------------------------------------------------------

	/** The world's column under the stage's {@code (fw, s)}. */
	private static BlockPos.MutableBlockPos column(LoreFilmClient.Film f, double fw, double s, BlockPos.MutableBlockPos pos) {
		return pos.set(Mth.floor(f.origin.x + f.fwd.x * fw + f.right.x * s), 0, Mth.floor(f.origin.z + f.fwd.z * fw + f.right.z * s));
	}

	/**
	 * The wood: every tree of {@link #TREES} that has laid ground to stand on, built of logs and leaves where it stands
	 * (a spruce in tiers, an oak in a few round boughs; one tall spruce in two has a trunk two blocks thick), and noted on
	 * the film for whoever must walk round it, hang from it or set it alight: {f, s, where its crown starts over the
	 * ground, where it tops out, how far out it reaches, the tick it catches fire, its trunk's middle (f, s), how thick
	 * that is, its number}. None stands in the camera's way, and one whose boughs would hang in it has them start higher
	 * ({@link LongDefenceTake#camera}).
	 */
	static void wood(LoreFilmClient.Film f) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int n = 0; n < TREES.length; n++) {
			Tree tree = TREES[n];
			column(f, tree.f(), tree.s(), pos);
			int x = pos.getX(), z = pos.getZ();
			double ground = f.laid(x, z);
			double[] camera = LongDefenceTake.camera(tree.f(), tree.s());
			int base = (int)ground, tall = tree.tall(), lift = camera[0] < 6.5 ? (int)Math.ceil(camera[1] + 2.4) : 0;
			if (Double.isNaN(ground) || ground != Math.floor(ground) || wet(tree.f(), tree.s()) || tree.f() * tree.f() + tree.s() * tree.s() < 16.0
				|| f.onSeat && LoreFilmClient.seatClear(tree.f(), tree.s()) < 1.0 || camera[0] < CAMERA_BARE || lift > tall - (tree.spruce() ? 4 : 6)) {
				continue;
			}
			Random rnd = new Random(n * 7_919L + 13L);
			// (the first two are the pair the fifth slings himself from: plain tall spruces, their boughs starting high)
			boolean sling = n < 2, big = tall > 15 && rnd.nextBoolean() && !sling && camera[0] > CAMERA_THIN;
			BlockState log = (tree.spruce() ? Blocks.SPRUCE_LOG : rnd.nextBoolean() ? Blocks.DARK_OAK_LOG : Blocks.OAK_LOG).defaultBlockState();
			int wide = big ? 2 : 1;
			for (int y = 0; y < (tree.spruce() ? tall - 1 : tall); y++) {
				for (int dx = 0; dx < wide; dx++) {
					for (int dz = 0; dz < wide; dz++) {
						LoreFilmClient.put(f, pos.set(x + dx, base + y, z + dz), log);
					}
				}
			}
			int low;
			if (tree.spruce()) {
				BlockState needles = Blocks.SPRUCE_LEAVES.defaultBlockState();
				double r0 = tall > 13 ? 3.0 : 2.4, mid = big ? 0.5 : 0.0;
				low = Math.max(lift, sling ? 5 : 3 + rnd.nextInt(3));
				for (int y = low; y < tall + 2; y++) {
					double up = (y - low) / (double)(tall + 1 - low), r = r0 * (1.0 - up) * ((y - low) % 3 == 0 ? 1.12 : (y - low) % 3 == 1 ? 0.82 : 0.5) + 0.45;
					int reach = (int)Math.ceil(r);
					for (int dx = -reach; dx <= reach + 1; dx++) {
						for (int dz = -reach; dz <= reach + 1; dz++) {
							if (Math.hypot(dx - mid, dz - mid) <= r + 0.25 * rnd.nextDouble() + mid * 0.7 && rnd.nextDouble() < 0.94) {
								leaf(f, pos.set(x + dx, base + y, z + dz), needles);
							}
						}
					}
				}
			} else {
				BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState();
				low = tall - 5;
				for (int bough = 0; bough < 5; bough++) {
					double ax = rnd.nextDouble() * 3.6 - 1.8, az = rnd.nextDouble() * 3.6 - 1.8, r = 1.9 + rnd.nextDouble();
					int ay = (int)(tall - rnd.nextDouble() * 3.4);
					for (int dx = -5; dx <= 5; dx++) {
						for (int dy = -3; dy <= 3; dy++) {
							for (int dz = -5; dz <= 5; dz++) {
								if ((dx - ax) * (dx - ax) + dy * 1.35 * dy * 1.35 + (dz - az) * (dz - az) < r * r && rnd.nextDouble() < 0.93) {
									leaf(f, pos.set(x + dx, base + ay + dy, z + dz), leaves);
								}
							}
						}
					}
				}
			}
			float[] trunk = f.staged(new Vec3(x + wide / 2.0, base, z + wide / 2.0));
			f.trees.add(new double[] {tree.f(), tree.s(), low, tall + (tree.spruce() ? 2.0 : 1.5), tree.spruce() ? 3.0 : 3.6, tree.lit(), trunk[0], trunk[1],
				big ? GREAT_TRUNK : TRUNK, n});
		}
	}

	private static void leaf(LoreFilmClient.Film f, BlockPos pos, BlockState leaves) {
		BlockState there = f.level.getBlockState(pos);
		if (there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty()) {
			LoreFilmClient.put(f, pos, leaves);
		}
	}

	/** The torches up the road from the ford to the gate: a post and a flame on it. */
	static void posts(LoreFilmClient.Film f) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (double[] post : POSTS) {
			double s = road(post[0]) + post[1] * POST_OFF;
			column(f, post[0], s, pos);
			double ground = f.laid(pos.getX(), pos.getZ());
			if (Double.isNaN(ground) || f.onSeat && LoreFilmClient.seatClear(post[0], s) < 1.0) {
				continue;
			}
			int y = Mth.floor(ground);
			LoreFilmClient.put(f, pos.setY(y), Blocks.SPRUCE_FENCE.defaultBlockState());
			LoreFilmClient.put(f, pos.setY(y + 1), Blocks.TORCH.defaultBlockState());
		}
	}

	/**
	 * The Keep, of stone: the curtain wall with its walk and its merlons, the gatehouse and its gate, a tower at either
	 * corner, the side walls running back, and the great tower behind and over all of it, its windows lit. Only where the
	 * stage lies square to the world (it is turned to, where the film isn't set on a kingdom's own seat, which has a castle
	 * already). {@code base}: the height you stand at.
	 */
	static void keep(LoreFilmClient.Film f, int base) {
		Keep k = new Keep(f, base);
		int top = RISE + WALL;
		k.fill(KEEP - 1, KEEP + 1, RISE - 2, top - 2, -22, 22, null);
		k.fill(KEEP - 1, KEEP + 1, top - 1, top - 1, -22, 22, Blocks.SPRUCE_PLANKS.defaultBlockState());
		for (int s = -22; s <= 22; s++) {
			k.put(KEEP + 2, top - 1, s, Blocks.COBBLESTONE.defaultBlockState());
			k.put(KEEP + 2, top, s, k.stone(KEEP + 2, top, s));
			if (Math.floorMod(s, 3) != 0) {
				k.put(KEEP + 2, top + 1, s, Blocks.STONE_BRICKS.defaultBlockState());
			}
			if (Math.floorMod(s, 6) == 0 && Math.abs(s) > 6) {
				k.fill(KEEP + 2, KEEP + 2, RISE - 1, top - 3, s, s, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
			}
		}
		k.fill(KEEP - 26, KEEP - 1, RISE - 2, top, -23, -22, null);
		k.fill(KEEP - 26, KEEP - 1, RISE - 2, top, 22, 23, null);
		k.tower(KEEP - 3, KEEP + 4, -26, -20, RISE + 15);
		k.tower(KEEP - 3, KEEP + 4, 20, 26, RISE + 15);
		k.tower(KEEP - 2, KEEP + 4, -5, 5, RISE + 12);
		// the gate's passage, its doors shut, a carved post either side of it and a lantern over each
		k.fill(KEEP - 2, KEEP + 4, RISE, RISE + 5, -2, 2, Blocks.AIR.defaultBlockState());
		k.fill(KEEP + 1, KEEP + 1, RISE, RISE + 5, -2, 2, Blocks.DARK_OAK_PLANKS.defaultBlockState());
		for (int side = -1; side <= 1; side += 2) {
			k.fill(KEEP + 4, KEEP + 4, RISE, RISE + 5, side * 3, side * 3, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
			k.put(KEEP + 5, RISE + 5, side * 4, Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
			k.put(KEEP + 5, RISE + 4, side * 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
			k.put(KEEP + 4, RISE + 8, side * 3, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
			k.fill(KEEP + 4, KEEP + 4, RISE + 10, RISE + 11, side * 23, side * 23, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
		}
		k.tower(KEEP - 26, KEEP - 12, -8, 8, RISE + 28);
		k.tower(KEEP - 22, KEEP - 16, -4, 4, RISE + 35);
		for (int s = -5; s <= 5; s += 5) {
			k.fill(KEEP - 12, KEEP - 12, RISE + 13, RISE + 15, s, s, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
			k.fill(KEEP - 12, KEEP - 12, RISE + 20, RISE + 22, s, s, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
		}
		// lanterns along the wall walk, behind the merlons
		for (int s : new int[] {-16, -9, 9, 16}) {
			k.put(KEEP + 1, top, s, Blocks.LANTERN.defaultBlockState());
		}
	}

	/** Whether the wall walk is over {@code (fw, s)} (who stands there stands on it: {@link #RISE} and {@link #WALL} over the height you stand at). */
	static boolean walk(double fw, double s) {
		return fw >= KEEP - 1 && fw < KEEP + 2 && Math.abs(s) > 6.0 && Math.abs(s) < 19.5;
	}

	/** Builds in the stage's own whole blocks: {@code f} ahead, {@code y} over the height you stand at, {@code s} aside. */
	private static final class Keep {
		final LoreFilmClient.Film f;
		final int base;
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		Keep(LoreFilmClient.Film f, int base) {
			this.f = f;
			this.base = base;
		}

		void put(int fw, int y, int s, BlockState state) {
			column(this.f, fw + 0.5, s + 0.5, this.pos);
			if (this.f.level.hasChunkAt(this.pos)) {
				LoreFilmClient.put(this.f, this.pos.setY(this.base + y), state);
			}
		}

		/** Mostly stone brick, some of it cracked or mossed over, the odd cobble. */
		BlockState stone(int fw, int y, int s) {
			double r = roll(fw * 3.1 + y * 0.37, s * 2.3 - y * 1.9);
			return (r < 0.7 ? Blocks.STONE_BRICKS : r < 0.82 ? Blocks.CRACKED_STONE_BRICKS : r < 0.92 ? Blocks.MOSSY_STONE_BRICKS : Blocks.COBBLESTONE).defaultBlockState();
		}

		void fill(int f0, int f1, int y0, int y1, int s0, int s1, @Nullable BlockState state) {
			for (int fw = f0; fw <= f1; fw++) {
				for (int y = y0; y <= y1; y++) {
					for (int s = s0; s <= s1; s++) {
						this.put(fw, y, s, state == null ? this.stone(fw, y, s) : state);
					}
				}
			}
		}

		/** A tower's four walls (nothing is seen of its inside), its roof a block proud of them all round, merlons on that, and a pier at each front corner. */
		void tower(int f0, int f1, int s0, int s1, int tall) {
			for (int fw = f0; fw <= f1; fw++) {
				for (int s = s0; s <= s1; s++) {
					boolean wall = fw == f0 || fw == f1 || s == s0 || s == s1;
					for (int y = wall ? RISE - 2 : tall - 1; y < tall; y++) {
						this.put(fw, y, s, this.stone(fw, y, s));
					}
				}
			}
			this.fill(f0 - 1, f1 + 1, tall, tall, s0 - 1, s1 + 1, Blocks.COBBLESTONE.defaultBlockState());
			for (int fw = f0 - 1; fw <= f1 + 1; fw++) {
				for (int s = s0 - 1; s <= s1 + 1; s++) {
					if (fw != f0 - 1 && fw != f1 + 1 && s != s0 - 1 && s != s1 + 1) {
						continue;
					}
					this.put(fw, tall + 1, s, this.stone(fw, tall + 1, s));
					if ((fw - f0 + 1 + s - s0 + 1) % 3 != 2) {
						this.put(fw, tall + 2, s, Blocks.STONE_BRICKS.defaultBlockState());
					}
				}
			}
			for (int fw = f0 - 1; fw <= f1 + 1; fw += f1 - f0 + 2) {
				this.fill(fw, fw, RISE - 1, RISE + (tall - RISE) / 3, s0, s0, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
				this.fill(fw, fw, RISE - 1, RISE + (tall - RISE) / 3, s1, s1, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
			}
		}
	}

	/** Tall grass on {@code pos} and the block over it. */
	static void tallGrass(LoreFilmClient.Film f, BlockPos.MutableBlockPos pos) {
		BlockState low = Blocks.TALL_GRASS.defaultBlockState();
		LoreFilmClient.put(f, pos, low.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
		LoreFilmClient.put(f, pos.move(0, 1, 0), low.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
	}
}
