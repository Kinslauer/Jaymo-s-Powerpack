package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.Cases;
import com.jaymospowers.power.zfighter.farwatch.FarwatchStation;
import com.jaymospowers.power.zfighter.farwatch.PatrolQuarters;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Recruited into the Farwatch's Patrol: a life story start (Andy, 2026-12-29: "a farwatcher start where you start in the Farwatch as a patroller, and
 * work your way up to Farwatcher"; his picks: "a bunk in the rock below the hall on the first morning", and "a partner flies you down to the
 * Overworld, helps you make an easy arrest near a town, then you're free").
 * <ul>
 * <li>They wake by a bunk under the hall with the sun in the window, a Rookie in uniform with a warrant card and a baton. Anybody who takes the same
 * road soon after wakes at the next bunk, and is flown to the same town.</li>
 * <li>Their partner's in the room, and flies them down when they're ready ({@link #goes}).</li>
 * <li>Down there it's an ordinary case of the board's ({@link Cases#first}), about somebody who's no great trouble. With that closed they're given the
 * pod, and they're on their own ({@link #closed}).</li>
 * </ul>
 * Kingdoms keeps the bunk as where they wake if they die, till they've slept in a bed of their own.
 */
public final class PatrolStart {
	// ---- tuning ----
	/** The film they wake to (ticks): the window, them, and back into their eyes. */
	private static final int WINDOW_TICKS = 80, THEM_TICKS = 60, BACK_TICKS = 25;
	/** Somebody waking within this long of another (ticks) goes to the same town, and wakes this near them (blocks). */
	private static final long TOGETHER = 12000L;
	private static final double ROOM = 9.0;
	/** How far from the town they come down, and how much further out whoever it is hides (blocks). */
	private static final double OUT = 44.0, HIDES = 34.0;
	private static final int BUNKS = 4, LINES = 2;

	/** On one who's started this way, till their first arrest's made: the town, and whether they've been flown down. */
	record First(BlockPos town, boolean down) {
		static final Codec<First> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("town").forGetter(First::town),
			Codec.BOOL.optionalFieldOf("down", false).forGetter(First::down)).apply(i, First::new));
	}

	/** The last town anybody was to be flown to, and when (the Overworld's game time). */
	private record Town(BlockPos at, long when) {
		static final Codec<Town> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("at").forGetter(Town::at),
			Codec.LONG.fieldOf("when").forGetter(Town::when)).apply(i, Town::new));
	}

	static final AttachmentType<First> FIRST = AttachmentRegistry.create(JaymosPowers.id("patrol_first"), b -> b.persistent(First.CODEC).copyOnDeath());
	private static final AttachmentType<Town> TOWN = AttachmentRegistry.create(JaymosPowers.id("patrol_first_town"), b -> b.persistent(Town.CODEC));

	private PatrolStart() {
	}

	static void init() {
		// (so its attachments are known as the world loads)
	}

	/** (From {@link ZFighterStarts}, behind the loading screen) {@code player} wakes in the bunks; {@code town} is the one they'll be flown to. */
	static boolean land(MinecraftServer server, ServerPlayer player, BlockPos town) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE), over = server.overworld();
		if (space == null) {
			return false;
		}
		FarwatchStation.ready(server);
		BlockPos c = FarwatchStation.centre(server);
		int bunk = (int) space.players().stream().filter(other -> other != player && other.position().distanceTo(PatrolQuarters.aisle(c)) < ROOM).count() % BUNKS;
		Vec3 at = PatrolQuarters.bunk(c, bunk);
		player.teleportTo(space, at.x, at.y, at.z, Set.of(), PatrolQuarters.window(c), 0.0F, true);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		long now = over.getGameTime();
		Town last = over.getAttached(TOWN);
		BlockPos to = last != null && now - last.when() < TOGETHER ? last.at() : town;
		over.setAttached(TOWN, new Town(to, now));
		player.setAttached(FIRST, new First(to, false));
		player.setAttached(ZFighterPatrol.MEMBER, new ZFighterPatrol.Member(0, 0L));
		PatrolDress.issue(player, 0);
		ZFighterSagas.give(player, new ItemStack(ZFighterPatrol.LICENSE));
		ZFighterSagas.give(player, new ItemStack(PatrolBaton.ITEM));
		ZFighterOpenings.afterBegin(player, () -> wakes(player, c));
		return true;
	}

	/** They've begun: the sun in the window, then them; and their partner has something to say. */
	private static void wakes(ServerPlayer player, BlockPos c) {
		if (player.isRemoved() || !player.hasAttached(FIRST) || player.level().dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		PatrolLaw.givePartner(player);
		LivingEntity man = ZFighterPatrolBeats.partnerOf(player);
		Vec3 aisle = PatrolQuarters.aisle(c);
		if (man != null) {
			man.teleportTo(aisle.x, aisle.y, aisle.z);
		}
		float yaw = PatrolQuarters.window(c);
		Vec3 out = Vec3.directionFromRotation(0.0F, yaw), you = player.position();
		double eyes = player.getDimensions(Pose.STANDING).eyeHeight();
		Vec3 in = aisle.add(0.0, eyes, 0.0), glass = in.add(out.scale(3.0));
		int film = ZFighterOpenings.play(player, List.of(
			ZFighterOpenings.cut(in.subtract(out.scale(1.5)), glass, glass.add(out.scale(20.0)), WINDOW_TICKS),
			ZFighterOpenings.cut(glass, glass.subtract(out.scale(0.6)), you.add(0.0, eyes - 0.1, 0.0), THEM_TICKS)), BACK_TICKS, yaw, 0.0F);
		ZFighterSagaBeats.later(Math.max(20, film + 5), () -> {
			LivingEntity mate = player.isRemoved() ? null : ZFighterPatrolBeats.partnerOf(player);
			if (mate != null && waiting(player)) {
				ask(player, mate, line("wake"));
			} else if (waiting(player)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.first.desk").withStyle(ChatFormatting.GOLD));
			}
		});
	}

	/** Whether {@code player} hasn't been flown down to their first arrest yet. */
	static boolean waiting(ServerPlayer player) {
		First first = player.getAttached(FIRST);
		return first != null && !first.down();
	}

	private static Component line(String what) {
		return Component.translatable("talk.jaymospowers.patrol.first." + what);
	}

	/** {@code man} asks {@code player} whether they're ready to go. */
	private static void ask(ServerPlayer player, LivingEntity man, Component words) {
		ZFighterNpcs.ask(player, man, words, List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.patrol.first.opt.go", true, () -> goes(player, man)),
			ZFighterNpcs.Option.of("talk.jaymospowers.patrol.first.opt.look", true, () -> ZFighterKingdoms.say(man, line("look"), 0xFFFFFFFF, 24.0))));
	}

	/** {@code player} is flown down to the first one, by their partner or whoever's at the desk. */
	static void goes(ServerPlayer player, @Nullable LivingEntity man) {
		First first = player.getAttached(FIRST);
		if (first == null || first.down() || PatrolRides.riding(player) || player.level().dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		if (man != null) {
			ZFighterKingdoms.say(man, line("goes." + man.getRandom().nextInt(LINES)), 0xFFFFFFFF, 24.0);
		}
		double a = player.getRandom().nextDouble() * Math.PI * 2.0;
		Vec3 town = Vec3.atBottomCenterOf(first.town()), out = new Vec3(Math.cos(a), 0.0, Math.sin(a));
		PatrolRides.down(player, town.add(out.scale(OUT)), () -> {
			player.setAttached(FIRST, new First(first.town(), true));
			// (a little further round, still outside the houses)
			double b = a + Math.toRadians(40.0);
			Cases.first(player, BlockPos.containing(town.add(Math.cos(b) * (OUT + HIDES * 0.5), 0.0, Math.sin(b) * (OUT + HIDES * 0.5))));
			speaks(player, 40, "down.0");
			speaks(player, 130, "down.1");
		});
	}

	/** {@code player} has closed a case: if it's their first, they're given the pod, and that's them on their own. */
	static void closed(ServerPlayer player) {
		First first = player.getAttached(FIRST);
		if (first == null || !first.down()) {
			return;
		}
		player.removeAttached(FIRST);
		com.jaymospowers.power.zfighter.pod.PodEntity.spawn(player.level(), ZFighterPodTrip.roomFor(player.level(), player.blockPosition()), true, ZFighterSpace.MAX_FUEL)
			.setSockets(com.jaymospowers.power.zfighter.pod.PodModules.MOST_SOCKETS);
		speaks(player, 60, "done.0");
		speaks(player, 150, "done.1");
	}

	/** Whether the case {@code player} is on is their first: whoever it is goes easy. */
	public static boolean easy(ServerPlayer player) {
		return player.hasAttached(FIRST);
	}

	private static void speaks(ServerPlayer player, int ticks, String what) {
		ZFighterSagaBeats.later(ticks, () -> {
			LivingEntity man = player.isRemoved() ? null : ZFighterPatrolBeats.partnerOf(player);
			if (man != null) {
				ZFighterKingdoms.say(man, line(what), 0xFFFFFFFF, 32.0);
			}
		});
	}

	/** (An operator's) as if {@code player} had just taken this road, to a town where they are now. */
	public static boolean begin(ServerPlayer player) {
		return land(player.level().getServer(), player, player.level().dimension() == SpaceFlight.DEEP_SPACE ? player.level().getServer().overworld().getRespawnData().pos() : player.blockPosition());
	}
}
