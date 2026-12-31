package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreSwell;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The run along Longbone's back (docs/Longbone-Wakes-Plan.md, step 3; Andy said yes to how it starts and ends). The four take a cable round
 * the big rib to the south and haul on the bit Wendle broke off, with you by the drill to watch it. It moves an arm's length, it hurts, and
 * Longbone flinches: a tall swell ({@link ShoreSwell#run}) comes south through the ground. Bone doesn't move, so whoever gets to the rib is
 * safe. Whoever it goes under starts again from the camp's edge, by themself or with whoever else it caught.
 * <p>
 * Each runner is judged by the swell that set off behind them, so nobody waits for anybody. It's over when nobody's still running, and it
 * has happened, for the whole world, once one of them has made it.
 */
public final class LongboneRun {
	/** Where they're set down again, just out of the camp, and the ribs along the way: the last is the one to get to. */
	public static final int START_X = 66, START_Z = -158;
	static final int PASSED = -2;
	private static final int LAST = -1;
	/** This near a rib's foot is safe (blocks). */
	public static final double SAFE = 10.0;
	/** Nobody's caught till the top of it is out from under the camp, where the ground gives. */
	static final double OUT_OF_CAMP = LongboneDig.Z + 27.0;
	/** Who's in it: everyone this near the drill. How far off is given up on (blocks). */
	private static final double THERE = 72.0, LOST = 260.0;
	/** How long a runner has before they're let be; how long they're thrown for before they're set back; the least between two swells (ticks). */
	private static final int GIVEN_UP = 1800, THROWN = 24, APART = 160;
	/** The haul, on its own clock (ticks): they're at the rib, and pull, and it moves, and it hurts, and it comes. */
	private static final int GONE_OUT = 20, HAUL = 70, GIVES = 130, FLINCH = 170, LATHE = 190, TATTER = 210, SHOUT = 225, ROLLS = 250;
	private static final TicketType WAY = new TicketType(60L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	/** The four at the rib, from its foot (blocks). */
	static final Map<LongboneCrew.Who, int[]> HOLDING = Map.of(LongboneCrew.Who.WENDLE, new int[] {-6, -5}, LongboneCrew.Who.LATHE, new int[] {3, -7},
		LongboneCrew.Who.TATTER, new int[] {-8, -1}, LongboneCrew.Who.KERREC, new int[] {-2, -8});

	/** On the Overworld: somebody has made it to the rib. */
	public static final AttachmentType<Boolean> RAN = AttachmentRegistry.create(JaymosPowers.id("longbone_ran"), b -> b.persistent(Codec.BOOL));

	/** How it stands with somebody, by the swell behind them. */
	enum Fate {
		RUNS, SAFE, CAUGHT
	}

	private static final class Runner {
		Fate fate = Fate.RUNS;
		/** What's behind them, once it has set off; how long they've been at it, and since they were caught. */
		@Nullable LandPiece swell;
		int ran, caught;
	}

	private static final Map<UUID, Runner> RUNNERS = new LinkedHashMap<>();
	/** Whether it's the first time, and no going back through it. */
	private static boolean fresh;
	private static @Nullable ServerLevel level;
	private static List<BlockPos> feet = List.of();
	private static @Nullable LandPiece last;
	private static int clock, sentAt, over;
	private static boolean told;

	private LongboneRun() {
	}

	static void init() {
		// (what it keeps is registered as this class loads)
	}

	static void stops() {
		RUNNERS.clear();
		level = null;
		last = null;
		feet = List.of();
		LongboneCrew.home();
	}

	/** Whether one's going on. */
	public static boolean on() {
		return level != null;
	}

	static boolean ran(MinecraftServer server) {
		return Boolean.TRUE.equals(server.overworld().getAttached(RAN));
	}

	static void forget(MinecraftServer server) {
		server.overworld().removeAttached(RAN);
	}

	/** They haul on it, for {@code first} and everyone at the dig, or for {@code first} {@code alone}. False if it can't be now. */
	public static boolean begins(ServerPlayer first, boolean alone) {
		ServerLevel here = first.level();
		if (LongboneDig.busy() || here.dimension() != ShoreWorld.LONGBONE.level() || first.position().distanceTo(LongboneDig.STAGE) > THERE) {
			return false;
		}
		for (ServerPlayer player : here.players()) {
			if (player == first || !alone && player.isAlive() && !player.isSpectator() && player.position().distanceTo(LongboneDig.STAGE) < THERE) {
				RUNNERS.put(player.getUUID(), new Runner());
				dark(player);
			}
		}
		level = here;
		fresh = !ran(here.getServer());
		ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, here.getSeed());
		feet = List.of(land.foot(PASSED), land.foot(LAST));
		last = null;
		clock = over = 0;
		told = false;
		return true;
	}

	private static void dark(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 45, 0, true, false, false));
	}

	/** How it stands with somebody at {@code at}, on ground {@code ground} high, with the top of the swell at {@code crest} (z), {@code high} blocks tall. */
	static Fate fate(Vec3 at, double ground, double crest, double high, List<BlockPos> feet) {
		BlockPos goal = feet.getLast();
		if (near(at, goal)) {
			return Fate.SAFE;
		}
		// (over the top of it, or stood on bone as it goes by, and it hasn't had them; they've still to get there)
		boolean over = at.y > ground + high + 2.0 || feet.stream().anyMatch(foot -> near(at, foot));
		return crest > OUT_OF_CAMP && crest > at.z + 1.0 && !over ? Fate.CAUGHT : Fate.RUNS;
	}

	private static boolean near(Vec3 at, BlockPos foot) {
		return Math.hypot(at.x - foot.getX() - 0.5, at.z - foot.getZ() - 0.5) < SAFE;
	}

	/** Every tick. */
	static void tick() {
		if (level == null) {
			return;
		}
		clock++;
		if (clock % 20 == 1) {
			// (all of the way is kept, so the ground at the far end is there to be moved)
			level.getChunkSource().addTicketWithRadius(WAY, new ChunkPos(START_X >> 4, (LongboneDig.Z + feet.getLast().getZ()) / 2 >> 4), 7);
		}
		RUNNERS.keySet().removeIf(id -> {
			ServerPlayer player = player(id);
			return player == null || !player.isAlive() || player.isSpectator() || player.position().distanceTo(LongboneDig.STAGE) > LOST;
		});
		if (clock <= ROLLS) {
			hauls();
			if (RUNNERS.isEmpty()) {
				stops();
			}
			return;
		}
		boolean running = false;
		for (Iterator<Map.Entry<UUID, Runner>> it = RUNNERS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Runner> one = it.next();
			Runner runner = one.getValue();
			if (runner.fate != Fate.SAFE) {
				if (++runner.ran > GIVEN_UP) {
					it.remove();
					continue;
				}
				runs(player(one.getKey()), runner);
				running |= runner.fate != Fate.SAFE;
			}
		}
		if (!running) {
			over++;
			ends();
		}
	}

	private static @Nullable ServerPlayer player(UUID id) {
		ServerPlayer player = level == null ? null : level.getServer().getPlayerList().getPlayer(id);
		return player == null || player.level() != level ? null : player;
	}

	private static void hauls() {
		Vec3 drill = Vec3.atBottomCenterOf(LongboneDig.DRILL);
		switch (clock) {
			case GONE_OUT -> {
				Map<LongboneCrew.Who, BlockPos> out = new LinkedHashMap<>();
				ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed());
				BlockPos foot = feet.getLast();
				HOLDING.forEach((who, off) -> {
					int x = foot.getX() + off[0], z = foot.getZ() + off[1];
					out.put(who, new BlockPos(x, land.ground(x, z) + 1, z));
				});
				LongboneCrew.out(level, out);
			}
			case HAUL -> {
				says(LongboneCrew.Who.WENDLE, "haul");
				sounds(drill, LongboneSounds.CREAK, 2.0F, 0.9F);
			}
			case GIVES -> {
				says(LongboneCrew.Who.WENDLE, "gives");
				sounds(drill, LongboneSounds.CLICK, 2.0F, 0.7F);
				sounds(drill, LongboneSounds.RUBBLE, 2.0F, 0.8F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState()), drill.x, drill.y + 0.4, drill.z, 40, 1.0, 0.4, 1.0, 0.1);
				shakes(1.0F);
			}
			case FLINCH -> {
				sounds(Vec3.atBottomCenterOf(new BlockPos(LongboneDig.EYE_X, LongboneDig.Y + 1, LongboneDig.Z)), LongboneSounds.WAKE, 6.0F, 1.0F);
				shakes(3.0F);
			}
			case LATHE -> says(LongboneCrew.Who.LATHE, "early");
			case TATTER -> says(LongboneCrew.Who.TATTER, "hurts");
			case SHOUT -> says(LongboneCrew.Who.KERREC, "run");
			case ROLLS -> {
				LandPiece swell = sends();
				if (swell == null) {
					// (the ground at the camp's edge isn't what it was: it has flinched, and that's all there is)
					stops();
					return;
				}
				RUNNERS.values().forEach(runner -> runner.swell = swell);
			}
			default -> {
			}
		}
	}

	private static @Nullable LandPiece sends() {
		ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed());
		for (int off : new int[] {0, -2, 2, -5}) {
			BlockPos from = new BlockPos(START_X + off, land.ground(START_X + off, START_Z) + 1, START_Z);
			LandPiece swell = ShoreSwell.run(level, from, feet);
			if (swell != null) {
				last = swell;
				sentAt = clock;
				return swell;
			}
		}
		return null;
	}

	private static void runs(ServerPlayer player, Runner runner) {
		if (runner.fate == Fate.CAUGHT) {
			runner.caught++;
			player.resetFallDistance();
			if (runner.caught == THROWN - 8) {
				dark(player);
			} else if (runner.caught == THROWN) {
				back(player);
				runner.swell = null;
				runner.fate = Fate.RUNS;
			}
			return;
		}
		if (runner.swell == null) {
			// (one that has only just set off will do, or else another, once the last is well away)
			if (last != null && !last.isRemoved() && clock - sentAt < 60) {
				runner.swell = last;
			} else if (clock - sentAt >= APART) {
				runner.swell = sends();
				if (runner.swell == null) {
					runner.ran = GIVEN_UP;
				}
			}
			return;
		}
		boolean gone = runner.swell.isRemoved();
		LandPiece.Ground ground = runner.swell.getAttached(LandPiece.GROUND);
		int top = ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed()).ground(player.getBlockX(), player.getBlockZ()) + 1;
		double crest = gone || ground == null ? Double.NEGATIVE_INFINITY : runner.swell.crest().z;
		runner.fate = fate(player.position(), top, crest, ground == null ? 0.0 : ground.high(), feet);
		if (runner.fate == Fate.CAUGHT) {
			runner.caught = 0;
			Shakes.send(player, 3.0F);
		} else if (runner.fate == Fate.SAFE) {
			level.getServer().overworld().setAttached(RAN, true);
			if (fresh) {
				LongboneBook.marks(level.getServer(), List.of(player), LongboneBook.Deed.RAN);
			}
			player.sendSystemMessage(line(LongboneCrew.Who.KERREC, "safe"));
			level.playSound(null, player.blockPosition(), LongboneSounds.THUMP, SoundSource.AMBIENT, 1.0F, 1.2F);
		} else if (clock % 10 == 0 && crest > player.getZ() - 45.0 && crest < player.getZ() + 20.0) {
			// (felt more the nearer it is)
			Shakes.send(player, (float) (1.4 * (1.0 - Math.abs(player.getZ() - crest) / 50.0)));
		}
	}

	private static void back(ServerPlayer player) {
		ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed());
		int x = START_X - 3 + level.getRandom().nextInt(7);
		player.stopRiding();
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(level, x + 0.5, land.ground(x, START_Z) + 1.0, START_Z + 0.5, java.util.Set.of(), 0.0F, 0.0F, true);
		player.resetFallDistance();
	}

	/** Nobody's still running: what they say of it, when the ground's still, and then they go back once nobody's by them. */
	private static void ends() {
		if (RUNNERS.isEmpty() && !told) {
			stops();
			return;
		}
		if (last != null && !last.isRemoved()) {
			over = 0;
			return;
		}
		told = true;
		switch (over) {
			case 30 -> says(LongboneCrew.Who.WENDLE, "length");
			case 100 -> says(LongboneCrew.Who.TATTER, "flinch");
			case 170 -> says(LongboneCrew.Who.LATHE, "four");
			default -> {
				if (over > 240 && over % 20 == 0 && level.players().stream().noneMatch(p -> p.position().distanceTo(Vec3.atCenterOf(feet.getLast())) < 40.0)) {
					stops();
				}
			}
		}
	}

	/** How far the nearest player is from where the four are holding on; as far as can be if they aren't out there (blocks). */
	static double nearest() {
		double near = Double.MAX_VALUE;
		if (level != null) {
			for (ServerPlayer player : level.players()) {
				near = Math.min(near, player.isSpectator() ? near : Math.hypot(player.getX() - feet.getLast().getX(), player.getZ() - feet.getLast().getZ()));
			}
		}
		return near;
	}

	static List<String> lines() {
		return new ArrayList<>(List.of("wendle.haul", "wendle.gives", "lathe.early", "tatter.hurts", "kerrec.run", "kerrec.safe", "wendle.length", "tatter.flinch", "lathe.four"));
	}

	private static Component line(LongboneCrew.Who who, String what) {
		return Component.translatable("chat.type.text", Component.literal(who.name), Component.translatable(LongboneTalk.KEY + "run." + who.key() + "." + what));
	}

	private static void says(LongboneCrew.Who who, String what) {
		RUNNERS.keySet().forEach(id -> {
			ServerPlayer player = player(id);
			if (player != null) {
				player.sendSystemMessage(line(who, what));
			}
		});
	}

	private static void shakes(float strength) {
		RUNNERS.keySet().forEach(id -> {
			ServerPlayer player = player(id);
			if (player != null) {
				Shakes.send(player, strength);
			}
		});
	}

	private static void sounds(Vec3 at, SoundEvent sound, float loud, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, loud, pitch);
	}
}
