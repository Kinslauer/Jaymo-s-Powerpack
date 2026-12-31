package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.power.zfighter.HomeMap;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.incursion.Impact;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.mixin.PangaeaChunkMapAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaEntitiesAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaEntityManagerAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaLevelAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaSectionsAccessor;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.jaymospowers.water.SeaTides;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Puts the joined land in the Overworld's place, and the old land back. What's somebody's is found first ({@link PangaeaLived});
 * then everyone leaves the Overworld for as long as it takes its chunks to be put away; then, in one tick and with everything
 * written down, the disk is looked at in the other place ({@link PangaeaJoined}); then everyone comes back to where they stood.
 * <p>
 * A chunk that something holds loaded through all this can't be changed under it, so it counts as kept.
 */
public final class PangaeaSwitch {
	/** How long the Overworld has to put its chunks away before what's left counts as held (ticks). */
	private static final int PATIENCE = 1200;
	/** And how long at least, so chunks just left are gone too. */
	private static final int LEAST = 40;
	/** What's kept has this much of its own country round it, untouched (chunks). */
	private static final int WIDER = 2;

	/** Where somebody stood when they were taken out of the Overworld: kept with them, so whoever leaves meanwhile is still put back. */
	public static final AttachmentType<Vec3> STOOD = AttachmentRegistry.create(JaymosPowers.id("pangaea_stood"), b -> b.persistent(Vec3.CODEC));

	private static @Nullable PangaeaSwitch going;

	/** From space: how far off home's face everyone hangs (blocks), how long at least before the land turns, and after it, so it's seen (ticks). */
	private static final double OFF = 520.0;
	private static final int FALLING = 280, SEEN = 250, MAP = 600;

	private final boolean back;
	/** Whether it's watched from deep space, as when it comes about in play, or only waited out over the trial land. */
	private final boolean seen;
	/** Ticks since the land turned, from 1; 0 before it has. */
	private int turned;
	private final List<World> worlds;
	/** The first of them to be taken out: the joined land's middle is where they stood. */
	private @Nullable Vec3 first;
	private @Nullable CompletableFuture<LongOpenHashSet> finding;
	private LongOpenHashSet kept = new LongOpenHashSet();
	private int waited;
	private boolean rested;

	private PangaeaSwitch(boolean back, boolean seen, List<World> worlds) {
		this.back = back;
		this.seen = seen;
		this.worlds = worlds;
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			PangaeaSwitch now = going;
			if (now != null && now.tick(server)) {
				going = null;
			}
			if (going == null && server.getTickCount() % 20 == 0) {
				home(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> going = null);
	}

	static boolean busy() {
		return going != null;
	}

	/** Whether {@code player} has been taken out of the Overworld while its land changes: nothing hurts them out there, and they need no air. */
	public static boolean out(ServerPlayer player) {
		return player.hasAttached(STOOD);
	}

	/** The lands join, {@code worlds} with the Overworld; {@code seen}: everyone is thrown out into deep space, and watches. */
	static void join(MinecraftServer server, List<World> worlds, boolean seen) {
		PangaeaSwitch next = new PangaeaSwitch(false, seen, List.copyOf(worlds));
		// (what's lived in is read off the disk, so land somebody has only just left has to be down on it first)
		server.saveEverything(true, true, true);
		next.finding = PangaeaLived.find(server);
		going = next;
	}

	/** The old land comes back. What was built on the joined land stays on the disk, set aside. */
	static void undo(boolean seen) {
		going = new PangaeaSwitch(true, seen, List.of());
	}

	/** Whether it's done. */
	private boolean tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (this.turned > 0) {
			return this.after(server);
		}
		if (!this.rested) {
			// (while its chunks are still there to be put right: the falling world had the sea well up or down the shore)
			this.rested = true;
			SeaTides.rest(server);
		}
		if (this.finding != null) {
			if (!this.finding.isDone()) {
				return false;
			}
			try {
				this.kept = PangaeaKept.widened(this.finding.join(), WIDER);
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.error("The lands can't join: what's lived in couldn't be found", e);
				return true;
			}
			this.finding = null;
			for (long chunk : ((PangaeaChunkMapAccessor) level.getChunkSource().chunkMap).jaymospowers$visible().keySet()) {
				net.minecraft.world.level.chunk.LevelChunk there = level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
				if (there != null && there.getInhabitedTime() >= PangaeaLived.LIVED) {
					this.kept.add(chunk);
				}
			}
		}
		this.takeOut(server, level);
		this.waited++;
		LongOpenHashSet held = this.held(level);
		if (this.waited < (this.seen ? FALLING : LEAST) || !held.isEmpty() && this.waited < PATIENCE) {
			return false;
		}
		if (this.back && !held.isEmpty()) {
			JaymosPowers.LOGGER.error("The old land can't come back while {} chunks of the joined land are held loaded, such as {}", held.size(),
				new ChunkPos(ChunkPos.getX(held.iterator().nextLong()), ChunkPos.getZ(held.iterator().nextLong())));
			return true;
		}
		this.turn(server, level, held);
		this.turned = 1;
		return !this.seen;
	}

	/** The land has turned: a while longer out there to see it, once its map has reached them. */
	private boolean after(MinecraftServer server) {
		this.takeOut(server, server.overworld());
		if (this.turned == 1 && !HomeMap.ready() && this.waited++ < PATIENCE + MAP) {
			return false;
		}
		if (this.turned++ == 1) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (out(player)) {
					Impact.tell(player, this.meet(Impact.JOINS));
					player.level().playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 1.4F, 0.4F);
					film(player);
				}
			}
		}
		return this.turned > SEEN;
	}

	/** Everyone still in the Overworld is taken out of it, and everyone who has been is held where they were put. */
	private void takeOut(MinecraftServer server, ServerLevel level) {
		ServerLevel aside = server.getLevel(this.seen ? SpaceFlight.DEEP_SPACE : Pangaea.TRIAL);
		if (aside == null) {
			// (without it there's nowhere to put them: they stay, and what they're standing on is held, so kept)
			return;
		}
		int n = 0;
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			boolean first = player.level() == level && !out(player);
			if (player.level() == level) {
				if (first) {
					player.setAttached(STOOD, player.position());
				}
				if (this.first == null) {
					this.first = player.position();
				}
				player.stopRiding();
				Vec3 at = this.place(n);
				float[] look = this.look(at);
				player.teleportTo(aside, at.x, at.y, at.z, Set.of(), look[0], look[1], true);
				if (this.seen) {
					Impact.tell(player, this.meet(Impact.BURSTS));
					player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, false, false, false));
					film(player);
				}
			}
			if (out(player) && player.level() == aside) {
				player.setDeltaMovement(Vec3.ZERO);
				player.resetFallDistance();
				player.clearFire();
				Vec3 at = this.place(n);
				if (player.position().distanceToSqr(at) > 9.0) {
					player.teleportTo(aside, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
				}
				n++;
			}
		}
	}

	/** Where the {@code n}th of them hangs: over the trial land, or side by side off home's lit face (the same place all through, though home grows). */
	private Vec3 place(int n) {
		if (!this.seen) {
			return new Vec3(0.5, 200.0, 0.5);
		}
		Vec3 home = SpaceFlight.centre(SpaceFlight.HOME);
		return home.add(new Vec3(0.55, 0.62, 0.56).normalize().scale(SpaceFlight.HOME_RADIUS + OFF)).add((n - 1) * 3.0, 0.0, (n - 1) * -3.0);
	}

	/** Which way to look from {@code at} to see it ({yaw, pitch}). */
	private float[] look(Vec3 at) {
		if (!this.seen) {
			return new float[] {0.0F, 30.0F};
		}
		Vec3 way = SpaceFlight.centre(SpaceFlight.HOME).subtract(at);
		return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z)))};
	}

	/** What everyone out there is told is happening: up to three worlds, never the Nether, which hangs on ours already. */
	private Impact.Meet meet(int stage) {
		int third = Incursion.NONE;
		for (World world : this.worlds) {
			Integer index = PangaeaSource.LOSABLE.get(world);
			third = index != null && third == Incursion.NONE ? index : third;
		}
		return new Impact.Meet(stage, (this.worlds.contains(World.WROTH) && !this.worlds.contains(World.FELL) ? Incursion.Kind.WROTH : Incursion.Kind.LIVING).ordinal(), third, this.back);
	}

	private static void film(ServerPlayer player) {
		UltimateFilm.play(player, UltimateFilm.PUSH_IN, UltimateFilm.MAX_TICKS, SpaceFlight.centre(SpaceFlight.HOME), null, 0.0);
	}

	/** The chunks still loaded that the land would change under. */
	private LongOpenHashSet held(ServerLevel level) {
		PangaeaChunkMapAccessor map = (PangaeaChunkMapAccessor) level.getChunkSource().chunkMap;
		LongOpenHashSet out = new LongOpenHashSet(map.jaymospowers$visible().keySet());
		out.addAll(map.jaymospowers$unloading().keySet());
		PangaeaJoined joined = PangaeaJoined.now();
		out.removeIf(this.back ? chunk -> joined == null || !joined.remade(chunk) : this.kept::contains);
		return out;
	}

	private void turn(MinecraftServer server, ServerLevel level, LongOpenHashSet held) {
		SeaTides.rest(server);
		// all of it down on the disk, and nothing left waiting to be written, before the disk is looked at in another place
		if (!server.saveEverything(true, true, true)) {
			JaymosPowers.LOGGER.error("The lands were left as they are: the world couldn't be saved first");
			return;
		}
		PangaeaJoined last = PangaeaJoined.last();
		PangaeaJoined next;
		if (this.back) {
			next = last.over();
		} else {
			this.kept.addAll(held);
			this.kept.trim();
			BlockPos middle = this.first == null ? level.getRespawnData().pos() : BlockPos.containing(this.first);
			int round = last == null ? 1 : last.round() + 1;
			next = new PangaeaJoined(round, true, level.getSeed() + 6007L * round, middle.getX(), middle.getZ(), this.worlds, new PangaeaKept(this.kept), List.of());
		}
		try {
			PangaeaJoined.set(server, next);
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("The lands were left as they are: it couldn't be written down", e);
			return;
		}
		forget(level, next);
		HomeMap.again(server);
		// (home's ball is wider now, or as it was)
		Incursion.tell(server);
		com.jaymospowers.past.PastDays.joined();
		JaymosPowers.LOGGER.info("The Overworld is {}: {} chunks kept ({} of them because they were held), after {} ticks", this.back ? "the old land again" : "the joined land",
			next.kept().chunks().size(), held.size(), this.waited);
	}

	/** What the level remembers of chunks that lie elsewhere on the disk now. */
	private static void forget(ServerLevel level, PangaeaJoined joined) {
		((PangaeaChunkMapAccessor) level.getChunkSource().chunkMap).jaymospowers$kinds().clear();
		PangaeaSectionsAccessor places = (PangaeaSectionsAccessor) level.getPoiManager();
		for (LongIterator it = places.jaymospowers$sections().keySet().iterator(); it.hasNext();) {
			long section = it.nextLong();
			if (joined.remade(ChunkPos.pack(SectionPos.x(section), SectionPos.z(section)))) {
				it.remove();
			}
		}
		places.jaymospowers$read().removeIf(joined::remade);
		if (((PangaeaEntityManagerAccessor) ((PangaeaLevelAccessor) level).jaymospowers$entities()).jaymospowers$storage() instanceof PangaeaEntitiesAccessor entities) {
			entities.jaymospowers$empty().clear();
		}
	}

	/** Everyone who was taken out is put back where they stood: on top of the ground there, if it isn't ground that was kept. */
	private static void home(MinecraftServer server) {
		ServerLevel level = server.overworld();
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			Vec3 at = player.getAttached(STOOD);
			if (at == null) {
				continue;
			}
			player.removeAttached(STOOD);
			Impact.tell(player, new Impact.Meet(Impact.DONE, 0, Incursion.NONE, false));
			if (player.level().dimension() != Pangaea.TRIAL && player.level().dimension() != SpaceFlight.DEEP_SPACE) {
				continue;
			}
			PangaeaJoined joined = PangaeaJoined.last();
			BlockPos pos = BlockPos.containing(at);
			if (joined != null && joined.remade(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4))) {
				level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
				at = new Vec3(at.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) + 1.0, at.z);
			}
			player.teleportTo(level, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
			player.resetFallDistance();
			player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, false));
		}
	}
}
