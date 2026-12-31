package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The splinter (docs/Longbone-Wakes-Plan.md, step 5): Wendle's broken bit comes out, the way Longbone will have it. Everybody takes hold of a
 * cable, and hauls (crouched, heels in) while it breathes out, when it gives. Hauled on as it breathes in, it hurts, and slips back. The last
 * of it isn't hauled at all: they let go, and it pushes the bit out itself, on a heartbeat it has early on purpose. Then the sore closes, and
 * the bit hangs in its tower from then on.
 */
public final class LongboneSplinter {
	/** Who's in it: everyone this near the dig's stage. How far from the hole is given up on; how near the cable has hold of it (blocks). */
	private static final double THERE = 72.0, LOST = 70.0, HOLDS = 3.5;
	private static final int GIVEN_UP = 12000;
	/** On its own clock (ticks): they're all in their places; Wendle says how; the first breath. */
	private static final int GATHER = 20, READY = 60, BREATHES = 170;
	/** A breath in, and out; how long after one out they've to ease off, and how long they've to have hauled in the wrong place for it to feel it (ticks). */
	static final int IN = 64, OUTWARD = 52, EASE = 20, FEELS = 8;
	/** How far it comes in a breath if everyone hauls, how much of that the crew do by themselves, how far it slips back, and how far it can be hauled (of all of it). */
	private static final float GIVES = 0.17F, CREW = 0.25F, SLIPS = 0.05F;
	static final float HAULED = 0.85F;
	/** Once they're told to let go: how long they've to have let go for; how long between being told again (ticks). */
	private static final int LET_GO = 60, AGAIN = 100;
	/** After its heartbeat: when the bit's out, when the sore closes, and when it's all been said (ticks). */
	private static final int COMES = 9, CLOSES = 110, OVER = 330;

	/** On the Overworld: the bit's out. */
	public static final AttachmentType<Boolean> OUT = AttachmentRegistry.create(JaymosPowers.id("longbone_splinter_out"), b -> b.persistent(Codec.BOOL));

	private static final Set<UUID> WITH = new LinkedHashSet<>();
	private static @Nullable ServerLevel level;
	private static @Nullable LongboneBit bit;
	private static BlockPos hole = BlockPos.ZERO;
	private static int clock, wrong, quiet, letting, beat, said;
	private static boolean felt;

	private LongboneSplinter() {
	}

	static void init() {
		LongboneBit.init();
	}

	static void stops() {
		WITH.clear();
		if (level != null) {
			if (bit != null) {
				if (out(level.getServer())) {
					bit.out(1.0F);
					bit.cable(false, false);
				} else {
					bit.discard();
					bit = null;
				}
			}
			LongboneCrew.home();
		}
		level = null;
	}

	/** The world's left: nothing of it is kept for the next. */
	static void gone() {
		stops();
		bit = null;
	}

	/** Whether it's going on. */
	public static boolean on() {
		return level != null;
	}

	static boolean out(MinecraftServer server) {
		return Boolean.TRUE.equals(server.overworld().getAttached(OUT));
	}

	static void forget(MinecraftServer server) {
		server.overworld().removeAttached(OUT);
		if (!on() && bit != null) {
			bit.discard();
			bit = null;
		}
	}

	/** Every half second while somebody's {@code near} the dig: once it's out, the bit hangs there. */
	static void keeps(ServerLevel there, boolean near) {
		if (on()) {
			return;
		}
		if (!near || !out(there.getServer())) {
			if (bit != null) {
				bit.discard();
				bit = null;
			}
		} else if ((bit == null || bit.isRemoved()) && there.isLoaded(LongboneDig.DRILL)) {
			shaft(there, LongboneDig.DRILL);
			bit = LongboneBit.put(there, Vec3.atBottomCenterOf(LongboneDig.DRILL), 1.0F);
		}
	}

	/** They set to, with {@code first} and everyone at the dig, or {@code first} {@code alone}. False if they can't now. */
	public static boolean begins(ServerPlayer first, boolean alone) {
		ServerLevel here = first.level();
		if (LongboneDig.busy() || here.dimension() != ShoreWorld.LONGBONE.level() || first.position().distanceTo(LongboneDig.STAGE) > THERE) {
			return false;
		}
		begins(here, here.players().stream()
			.filter(p -> p == first || !alone && p.isAlive() && !p.isSpectator() && p.position().distanceTo(LongboneDig.STAGE) < THERE).toList(), LongboneDig.DRILL);
		return true;
	}

	/** With {@code with}, at the hole {@code at}. */
	static void begins(ServerLevel here, List<ServerPlayer> with, BlockPos at) {
		for (ServerPlayer player : with) {
			WITH.add(player.getUUID());
			player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 45, 0, true, false, false));
		}
		level = here;
		hole = at;
		clock = wrong = quiet = letting = beat = said = 0;
		felt = false;
	}

	/** (game tests) How far out it is, and whether it's breathing out, so to be hauled on. */
	static float far() {
		return bit == null ? 0.0F : bit.out();
	}

	static boolean outward() {
		return on() && clock >= BREATHES && letting == 0 && (clock - BREATHES) % (IN + OUTWARD) >= IN;
	}

	/** Every tick. */
	static void tick() {
		if (level == null) {
			return;
		}
		clock++;
		WITH.removeIf(id -> {
			ServerPlayer player = player(id);
			return player == null || !player.isAlive() || player.isSpectator() || clock > GATHER && player.position().distanceTo(Vec3.atCenterOf(hole)) > LOST;
		});
		if (WITH.isEmpty() || clock > GIVEN_UP) {
			stops();
			return;
		}
		if (clock == GATHER) {
			gathers();
		} else if (clock == READY) {
			says(LongboneCrew.Who.WENDLE, "ready");
		} else if (clock >= BREATHES && bit != null) {
			if (beat > 0) {
				comes();
			} else if (letting > 0) {
				lets();
			} else {
				breathes((clock - BREATHES) % (IN + OUTWARD));
			}
		}
	}

	private static @Nullable ServerPlayer player(UUID id) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
		return player == null || player.level() != level ? null : player;
	}

	private static List<ServerPlayer> players() {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : WITH) {
			ServerPlayer player = player(id);
			if (player != null) {
				out.add(player);
			}
		}
		return out;
	}

	/** A place on the ground so far from the hole. */
	private static Vec3 by(double x, double z) {
		return Vec3.atBottomCenterOf(hole).add(x, 0.0, z);
	}

	/** Where each of the four is, from the hole: Tatter with their hands on the hide, Lathe to call it, and the other two on the cable. */
	static final Map<LongboneCrew.Who, int[]> PLACES = Map.of(LongboneCrew.Who.TATTER, new int[] {-5, 1}, LongboneCrew.Who.LATHE, new int[] {5, 4},
		LongboneCrew.Who.WENDLE, new int[] {-1, 9}, LongboneCrew.Who.KERREC, new int[] {1, 11});

	private static void gathers() {
		if (bit == null || bit.isRemoved()) {
			bit = LongboneBit.put(level, Vec3.atBottomCenterOf(hole), 0.0F);
		}
		if (bit != null) {
			bit.out(0.0F);
			bit.cable(true, false);
		}
		shaft(level, hole);
		Map<LongboneCrew.Who, BlockPos> out = new EnumMap<>(LongboneCrew.Who.class);
		PLACES.forEach((who, off) -> out.put(who, hole.offset(off[0], 0, off[1])));
		LongboneCrew.out(level, out);
		int i = 0;
		for (ServerPlayer player : players()) {
			// (behind them, one to a side, looking up the cable; a long line of them doubles up)
			Vec3 at = by(i % 2 == 0 ? -1.0 : 1.0, 13.0 + i % 8 * 1.5);
			player.stopRiding();
			player.setDeltaMovement(Vec3.ZERO);
			player.teleportTo(level, at.x, at.y, at.z, Set.of(), 180.0F, 0.0F, true);
			player.resetFallDistance();
			i++;
		}
	}

	/** The shaft that ran down the middle of the tower is taken out: the bit's to come up there. */
	private static void shaft(ServerLevel there, BlockPos at) {
		for (int y = -5; y <= 11; y++) {
			BlockState state = there.getBlockState(at.above(y));
			if (state.is(Blocks.DEEPSLATE_TILE_WALL) || state.is(Blocks.IRON_BLOCK)) {
				there.setBlockAndUpdate(at.above(y), Blocks.AIR.defaultBlockState());
			}
		}
	}

	/** Whether {@code player} has hold of the cable. */
	private static boolean holds(ServerPlayer player) {
		Vec3 from = by(0.0, LongboneBit.HELD_FROM.z);
		return Math.hypot(player.getX() - from.x, player.getZ() - Mth.clamp(player.getZ(), from.z, by(0.0, LongboneBit.HELD_TO.z).z)) < HOLDS && Math.abs(player.getY() - from.y) < 3.0;
	}

	private static void breathes(int at) {
		Vec3 sore = by(0.0, 0.0);
		int holding = 0, hauling = 0;
		for (ServerPlayer player : players()) {
			if (holds(player)) {
				holding++;
				hauling += player.isShiftKeyDown() ? 1 : 0;
			}
		}
		if (at == 0) {
			calls("in");
			wrong = 0;
			felt = false;
			sounds(sore, LongboneSounds.BREATH, 3.0F, 1.1F);
		} else if (at == IN) {
			calls("out");
			sounds(sore, LongboneSounds.BREATH, 3.0F, 0.8F);
		}
		boolean outward = at >= IN;
		bit.cable(true, outward);
		if (!outward) {
			wrong += hauling > 0 && at > EASE ? 1 : 0;
			if (wrong >= FEELS && !felt) {
				felt = true;
				bit.out(bit.out() - SLIPS);
				says(LongboneCrew.Who.TATTER, "hurts");
				sounds(sore, LongboneSounds.CREAK, 3.0F, 0.6F);
				shakes(1.6F);
			}
			return;
		}
		float share = holding == 0 ? 0.0F : hauling / (float) holding, was = bit.out(), now = Math.min(HAULED, was + GIVES / OUTWARD * (CREW + (1.0F - CREW) * share));
		bit.out(now);
		if (at % 10 == 0) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), sore.x, sore.y + 0.3, sore.z, 6 + (int) (14 * share), 1.0, 0.2, 1.0, 0.05);
			if (share > 0.0F) {
				sounds(sore, LongboneSounds.CREAK, 1.2F, 1.2F);
				shakes(0.25F);
			}
		}
		if (said == 0 && now > 0.3F) {
			said = 1;
			says(LongboneCrew.Who.WENDLE, "moving");
		} else if (said == 1 && now > 0.55F) {
			said = 2;
			says(LongboneCrew.Who.KERREC, "half");
		}
		if (now >= HAULED) {
			letting = 1;
			bit.cable(true, false);
			says(LongboneCrew.Who.TATTER, "let");
		}
	}

	/** Nobody's to haul now. Once nobody is, it does the rest. */
	private static void lets() {
		letting++;
		quiet = letting > EASE && players().stream().noneMatch(p -> holds(p) && p.isShiftKeyDown()) ? quiet + 1 : 0;
		if (quiet >= LET_GO) {
			beat = 1;
		} else if (letting % AGAIN == 0 && quiet == 0) {
			says(LongboneCrew.Who.TATTER, "again");
		}
	}

	private static void comes() {
		Vec3 sore = by(0.0, 0.0);
		beat++;
		if (beat == 2) {
			sounds(sore, SoundEvents.WARDEN_HEARTBEAT, 6.0F, 0.5F);
			shakes(1.0F);
		} else if (beat == COMES) {
			bit.out(1.0F);
			bit.cable(false, false);
			if (!out(level.getServer())) {
				LongboneBook.marks(level.getServer(), players(), LongboneBook.Deed.HAULED);
			}
			level.getServer().overworld().setAttached(OUT, true);
			sounds(sore, SoundEvents.WARDEN_HEARTBEAT, 6.0F, 0.42F);
			sounds(sore, LongboneSounds.CLICK, 3.0F, 0.7F);
			sounds(sore, LongboneSounds.RUBBLE, 3.0F, 0.7F);
			shakes(3.0F);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState()), sore.x, sore.y + 1.0, sore.z, 90, 1.0, 1.6, 1.0, 0.25);
		} else if (beat == COMES + 45) {
			says(LongboneCrew.Who.LATHE, "early");
		} else if (beat == CLOSES) {
			closes(level, hole);
			sounds(sore, LongboneSounds.BREATH, 5.0F, 0.6F);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), sore.x, sore.y + 0.2, sore.z, 60, 1.6, 0.1, 1.6, 0.05);
			shakes(0.6F);
		} else if (beat == CLOSES + 25) {
			says(LongboneCrew.Who.TATTER, "closes");
		} else if (beat == CLOSES + 90) {
			says(LongboneCrew.Who.WENDLE, "size");
		} else if (beat == CLOSES + 160) {
			says(LongboneCrew.Who.TATTER, "turns");
		} else if (beat == OVER) {
			stops();
		}
	}

	/** The sore heals over: red below, hide on top. Only the hole itself, and what the drill had laid bare round it. */
	static void closes(ServerLevel there, BlockPos at) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				if (Math.abs(x) + Math.abs(z) > 3) {
					continue;
				}
				for (int y = -5; y <= -1; y++) {
					BlockPos pos = at.offset(x, y, z);
					BlockState state = there.getBlockState(pos);
					if (y == -1 && (state.isAir() || state.is(Blocks.NETHER_WART_BLOCK) || state.is(Blocks.NETHERRACK))) {
						there.setBlockAndUpdate(pos, Blocks.PACKED_MUD.defaultBlockState());
					} else if (y < -1 && state.isAir()) {
						there.setBlockAndUpdate(pos, Blocks.NETHER_WART_BLOCK.defaultBlockState());
					}
				}
			}
		}
	}

	static List<String> lines() {
		return List.of("wendle.ready", "lathe.in", "lathe.out", "tatter.hurts", "wendle.moving", "kerrec.half", "tatter.let", "tatter.again", "lathe.early", "tatter.closes", "wendle.size", "tatter.turns");
	}

	private static Component line(LongboneCrew.Who who, String what) {
		return Component.translatable("chat.type.text", Component.literal(who.name), Component.translatable(LongboneTalk.KEY + "splinter." + who.key() + "." + what));
	}

	private static void says(LongboneCrew.Who who, String what) {
		Component line = line(who, what);
		players().forEach(player -> player.sendSystemMessage(line));
	}

	/** Lathe calls the breaths, over and over: not in the chat, which they'd fill. */
	private static void calls(String what) {
		Component line = line(LongboneCrew.Who.LATHE, what);
		players().forEach(player -> player.sendOverlayMessage(line));
	}

	private static void shakes(float strength) {
		players().forEach(player -> Shakes.send(player, strength));
	}

	private static void sounds(Vec3 at, SoundEvent sound, float loud, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, loud, pitch);
	}
}
