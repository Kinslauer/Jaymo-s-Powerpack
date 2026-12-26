package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.HighSea;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/** Scratch: counts what the spawner puts in the water round a player. */
public final class SeaProbe implements ModInitializer {
	private static final int PHASE = Integer.getInteger("sea.phase", 1200);
	private ServerPlayer player;
	private final List<BlockPos> spots = new ArrayList<>();
	private int ticks, phase;
	private static void say(String s) { System.out.println("[seaprobe] " + s); }

	public void onInitialize() {
		if (!Boolean.getBoolean("sea.probe")) return;
		ServerLifecycleEvents.SERVER_STARTED.register(s -> { try { started(s); } catch (Throwable t) { t.printStackTrace(); s.halt(false); } });
		ServerTickEvents.END_SERVER_TICK.register(s -> { try { tick(s); } catch (Throwable t) { t.printStackTrace(); s.halt(false); } });
	}

	private void started(MinecraftServer server) {
		ServerLevel level = server.overworld();
		Stacked.Ground band = Stacked.overworldBand(level);
		say("level.getSeaLevel=" + level.getSeaLevel() + " minY=" + level.getMinY() + " maxY=" + level.getMaxY() + " stacked=" + (band != null)
			+ (band == null ? "" : " bandSea=" + band.generator().getSeaLevel() + " shift=" + band.shift()) + " highSeaTop=" + HighSea.top()
			+ " Stacked.seaLevel=" + Stacked.seaLevel(level));
		Stacked.Ground g = Stacked.overworldGround(level);
		int sea = 71;
		BlockPos deep = null, coast = null, river = null;
		for (int r = 0; r < 12000 && (deep == null); r += 128) {
			for (int i = 0; i < Math.max(1, r / 64) && deep == null; i++) {
				double a = Math.PI * 2 * i / Math.max(1, r / 64);
				int x = (int)(Math.cos(a) * r), z = (int)(Math.sin(a) * r);
				int h = g.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, g.heights(), g.randomState());
				if (h < sea - 25) deep = new BlockPos(x, sea + g.shift() + 1, z);
			}
		}
		say("deep " + deep);
		if (deep != null) {
			for (int k = 1; k < 400 && coast == null; k++) {
				double t = k * 16.0 / Math.max(1.0, Math.sqrt((double)deep.getX() * deep.getX() + (double)deep.getZ() * deep.getZ()));
				int x = (int)(deep.getX() * (1 - t)), z = (int)(deep.getZ() * (1 - t));
				if (g.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, g.heights(), g.randomState()) >= sea) coast = new BlockPos(x, sea + g.shift() + 1, z);
			}
		}
		say("coast " + coast);
		if (deep != null) spots.add(deep);
		if (coast != null) spots.add(coast);
		if (spots.isEmpty()) { server.halt(false); return; }
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "probe"), false);
		player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.CREATIVE);
		player.setNoGravity(true);
		temps(level);
		say("phase 0: with the fix, at " + spots.get(0));
	}

	private void temps(ServerLevel level) {
		var taiga = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.TAIGA).value();
		StringBuilder b = new StringBuilder("overworldTop=" + Stacked.overworldTop() + " taiga falls as:");
		for (int y : new int[] {71, 120, 180, 220, 300, 400, 700, 1000}) b.append(" y").append(y).append('=').append(taiga.getPrecipitationAt(new BlockPos(0, y, 0), level.getSeaLevel()));
		say(b.toString());
	}

	private void tick(MinecraftServer server) {
		if (player == null) return;
		ServerLevel level = server.overworld();
		BlockPos at = spots.get(phase < 2 ? 0 : Math.min(1, spots.size() - 1));
		player.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
		if (ticks == 0) server.tickRateManager().requestGameToSprint(PHASE);
		ticks++;
		if (ticks % (PHASE / 4) == 0) count(level, at);
		if (ticks >= PHASE) {
			ticks = 0;
			phase++;
			int gone = 0;
			for (Entity e : level.getAllEntities()) if (water(e)) { e.discard(); gone++; }
			say("cleared " + gone);
			if (phase == 1) { System.setProperty("sea.off", "true"); say("phase 1: as the pack has it now, same place"); }
			else if (phase == 2) { System.setProperty("sea.off", "false"); say("phase 2: with the fix, at the coast"); }
						else { player = null; Runtime.getRuntime().halt(0); }
		}
	}

	private static boolean water(Entity e) {
		MobCategory c = e.getType().getCategory();
		return e instanceof Mob && (c == MobCategory.WATER_AMBIENT || c == MobCategory.WATER_CREATURE || c == MobCategory.UNDERGROUND_WATER_CREATURE || c == MobCategory.AXOLOTLS);
	}

	private void count(ServerLevel level, BlockPos at) {
		TreeMap<String, Integer> by = new TreeMap<>();
		int[] near = new int[4];
		long y = 0; int n = 0, open = 0;
		for (Entity e : level.getAllEntities()) {
			if (!water(e)) continue;
			by.merge(e.getType().getCategory() + ":" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
			double d = Math.sqrt(e.distanceToSqr(at.getX(), at.getY(), at.getZ()));
			if (d < 16) near[0]++; if (d < 32) near[1]++; if (d < 48) near[2]++; if (d < 64) near[3]++;
			if (level.canSeeSky(BlockPos.containing(e.getX(), at.getY() + 1, e.getZ())) && e.getY() > 40) { open++; }
			y += (long)e.getY(); n++;
		}
		int columns = 0, wet = 0;
		for (int dx = -48; dx <= 48; dx += 8) for (int dz = -48; dz <= 48; dz += 8) {
			columns++;
			if (level.getFluidState(at.offset(dx, -3, dz)).is(FluidTags.WATER)) wet++;
		}
		say("phase " + phase + " tick " + ticks + " water mobs " + n + " (within 16/32/48/64: " + Arrays.toString(near) + ", in the open sea " + open + ", mean y " + (n == 0 ? 0 : y / n)
			+ "), water columns " + wet + "/" + columns + ", biome " + level.getBiome(at).getRegisteredName() + " " + by + " mspt " + level.getServer().getAverageTickTimeNanos() / 1e6);
	}
}
