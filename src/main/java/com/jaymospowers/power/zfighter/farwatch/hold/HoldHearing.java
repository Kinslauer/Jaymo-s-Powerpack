package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.past.Cases;
import com.jaymospowers.power.zfighter.PatrolLaw;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The hearing room (Andy's pick, 2026-12-30: "if the Patrol beats you after you've wrecked a past day you wake in the hearing room and answer for it"). You come to
 * on the one place there is to stand, and the reader says what you're there for.
 * <ul>
 * <li>Own up, and it's a small fine, if you have it.</li>
 * <li>Argue it, and they may let it go: the likelier the more cases you've closed for them, and the less the more often you've stood there. If they don't, there's a
 * warrant on you.</li>
 * <li>Say nothing, and you're {@link #NIGHT} in a cell.</li>
 * </ul>
 * Then you're sent back to where you left for the day from, or see yourself out. Go before they've done with you and that's a warrant too.
 */
public final class HoldHearing {
	/** Where you come to. */
	static final HoldPlan.Spot STAND = new HoldPlan.Spot(0.5, HoldPlan.HEARING_FLOOR + 1.5, HoldPlan.HEARING_Z + 0.5, 180.0F);
	private static final long OWN = KingdomsMoney.worth(8);
	/** How long you're in a cell, how long it waits for a reader before it lets you go, and how often it looks (ticks). */
	private static final int NIGHT = 20 * 60, WAITS = 20 * 15, LOOKS = 10;
	private static final double LET_OFF = 0.45, EACH_CASE = 0.06, EACH_TIME = 0.12, MOST = 0.9, LEAST = 0.1, CELL = 7.0;
	private static final int COLOR = 0xFFE8E0D0;
	private static final String KEY = "talk.jaymospowers.hold.hearing.", OPT = KEY + "opt.", SAYS = "hold.jaymospowers.hearing.";

	/**
	 * What somebody's there for: where they're to be sent back to, how much of the day they wrecked, since when (the hold's game time), whether it's been put to them, and
	 * till when they're in a cell (0: they aren't).
	 */
	record Summons(ResourceKey<Level> level, Vec3 at, float yaw, int wrecked, long since, boolean asked, long cell) {
		static final Codec<Summons> CODEC = RecordCodecBuilder.create(i -> i.group(
			Level.RESOURCE_KEY_CODEC.fieldOf("level").forGetter(Summons::level),
			Vec3.CODEC.fieldOf("at").forGetter(Summons::at),
			Codec.FLOAT.fieldOf("yaw").forGetter(Summons::yaw),
			Codec.INT.fieldOf("wrecked").forGetter(Summons::wrecked),
			Codec.LONG.fieldOf("since").forGetter(Summons::since),
			Codec.BOOL.optionalFieldOf("asked", false).forGetter(Summons::asked),
			Codec.LONG.optionalFieldOf("cell", 0L).forGetter(Summons::cell)).apply(i, Summons::new));
	}

	/** (Not kept through death: that's answer enough.) */
	static final AttachmentType<Summons> SUMMONS = AttachmentRegistry.create(JaymosPowers.id("farwatch_summons"), b -> b.persistent(Summons.CODEC));

	private HoldHearing() {
	}

	/** Whether there's anyone to hear it: not while a world's falling. */
	public static boolean sits(MinecraftServer server) {
		return server.getLevel(FarwatchHold.LEVEL) != null && !Incursion.falling(server);
	}

	/** They're coming for somebody: the room's made ready. */
	public static void ready(MinecraftServer server) {
		FarwatchHold.ready(server, STAND);
	}

	/** {@code player}, just put out of a day they wrecked {@code wrecked} blocks of, comes to in the hearing room. */
	public static void calls(ServerPlayer player, int wrecked) {
		ServerLevel hold = player.level().getServer().getLevel(FarwatchHold.LEVEL);
		if (hold == null) {
			return;
		}
		Summons summons = new Summons(player.level().dimension(), player.position(), player.getYRot(), wrecked, hold.getGameTime(), false, 0L);
		if (FarwatchHold.put(player, STAND)) {
			player.setAttached(SUMMONS, summons);
			HoldFile.heard(player);
			hold.playSound(null, player.blockPosition(), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.5F);
		}
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server, int now) {
		if (now % LOOKS != 0) {
			return;
		}
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			Summons is = player.getAttached(SUMMONS);
			if (is == null || !player.isAlive()) {
				continue;
			}
			if (!FarwatchHold.inside(player)) {
				// (gone before they'd done with them)
				player.removeAttached(SUMMONS);
				runs(player);
				continue;
			}
			long time = player.level().getGameTime();
			if (is.cell > 0L) {
				inCell(player, is, time);
				continue;
			}
			LivingEntity reader = HoldCrowd.at(HoldPosts.READER);
			if (!is.asked && reader != null && reader.distanceTo(player) < 8.0F && time - is.since > 30L) {
				player.setAttached(SUMMONS, new Summons(is.level, is.at, is.yaw, is.wrecked, is.since, true, 0L));
				asks(player, reader);
			} else if (reader == null && time - is.since > WAITS) {
				// (nobody to hear it)
				home(player);
			}
		}
	}

	private static void runs(ServerPlayer player) {
		PatrolLaw.writes(player);
		player.sendOverlayMessage(Component.translatable(SAYS + "ran").withStyle(ChatFormatting.RED));
	}

	private static HoldPlan.Spot cell() {
		return HoldPlan.cell(HoldPlan.cells() - 1);
	}

	private static void inCell(ServerPlayer player, Summons is, long time) {
		if (time >= is.cell) {
			player.removeAttached(SUMMONS);
			FarwatchHold.put(player, HoldWays.Place.CELLS.spot());
			player.level().playSound(null, player.blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.8F);
			player.sendOverlayMessage(Component.translatable(SAYS + "out").withStyle(ChatFormatting.GOLD));
		} else if (player.position().distanceTo(FarwatchHold.at(cell())) > CELL) {
			player.removeAttached(SUMMONS);
			runs(player);
		} else {
			player.sendOverlayMessage(Component.translatable(SAYS + "cell", (is.cell - time) / 20L).withStyle(ChatFormatting.GRAY));
		}
	}

	// ---------------------------------------------------------------- what's said

	/** Whoever's called talks to the reader. False if there's nothing to hear. */
	static boolean talk(ServerPlayer player, LivingEntity reader) {
		if (!player.hasAttached(SUMMONS)) {
			return false;
		}
		asks(player, reader);
		return true;
	}

	private static void asks(ServerPlayer player, LivingEntity reader) {
		Summons is = player.getAttached(SUMMONS);
		if (is == null || is.cell > 0L) {
			return;
		}
		ZFighterNpcs.ask(player, reader, Component.translatable(KEY + (HoldFile.of(player).heard() > 1 ? "again" : "read"), is.wrecked), List.of(
			ZFighterNpcs.Option.of(OPT + "own", true, () -> owns(player, reader)),
			ZFighterNpcs.Option.of(OPT + "argue", true, () -> argues(player, reader)),
			ZFighterNpcs.Option.of(OPT + "nothing", true, () -> nothing(player))));
	}

	private static void owns(ServerPlayer player, LivingEntity reader) {
		if (!player.hasAttached(SUMMONS)) {
			return;
		}
		boolean paid = KingdomsMoney.canPay(player, OWN) && KingdomsMoney.charge(player, OWN);
		done(player, reader, Component.translatable(KEY + (paid ? "fined" : "poor"), KingdomsMoney.text(player, OWN)));
	}

	/** How likely it is that {@code cases} closed and {@code times} stood here get somebody let off. */
	static double letOff(int cases, int times) {
		return Math.clamp(LET_OFF + EACH_CASE * cases - EACH_TIME * Math.max(0, times - 1), LEAST, MOST);
	}

	private static void argues(ServerPlayer player, LivingEntity reader) {
		if (!player.hasAttached(SUMMONS)) {
			return;
		}
		boolean off = player.getRandom().nextDouble() < letOff(Cases.closed(player), HoldFile.of(player).heard());
		LivingEntity chair = HoldCrowd.at(HoldPosts.CHAIR);
		if (chair != null) {
			ZFighterKingdoms.say(chair, Component.translatable(KEY + (off ? "chair.off." : "chair.on.") + player.getRandom().nextInt(2)), COLOR, 32.0);
		}
		if (!off) {
			PatrolLaw.writes(player);
		}
		done(player, reader, Component.translatable(KEY + (off ? "off" : "warrant")));
	}

	private static void nothing(ServerPlayer player) {
		Summons is = player.getAttached(SUMMONS);
		if (is != null && FarwatchHold.put(player, cell())) {
			player.setAttached(SUMMONS, new Summons(is.level, is.at, is.yaw, is.wrecked, is.since, true, player.level().getGameTime() + NIGHT));
			player.level().playSound(null, player.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
		}
	}

	/** It's settled, one way or another: they may go. */
	private static void done(ServerPlayer player, LivingEntity reader, Component words) {
		Summons is = player.getAttached(SUMMONS);
		player.removeAttached(SUMMONS);
		ZFighterNpcs.ask(player, reader, words, List.of(ZFighterNpcs.Option.of(OPT + "home", true, () -> back(player, is))));
	}

	private static void home(ServerPlayer player) {
		Summons is = player.getAttached(SUMMONS);
		player.removeAttached(SUMMONS);
		back(player, is);
	}

	private static void back(ServerPlayer player, Summons is) {
		ServerLevel to = is == null ? null : player.level().getServer().getLevel(is.level);
		if (to != null && FarwatchHold.inside(player)) {
			player.resetFallDistance();
			player.teleportTo(to, is.at.x, is.at.y, is.at.z, Set.of(), is.yaw, 0.0F, true);
		}
	}
}
