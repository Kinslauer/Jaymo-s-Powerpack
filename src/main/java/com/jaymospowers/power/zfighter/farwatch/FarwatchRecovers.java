package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.PastLuggage;
import com.jaymospowers.past.PastVisits;
import com.jaymospowers.past.Snuffer;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The {@link Farwatch} want back what somebody brought out of a past day (Andy's pick, 2026-12-29: "One of them comes to ask for it. Say
 * no and you fight, or lose your standing if you're one of them"; {@link PastLuggage}). Two of their Patrol come down a minute after and ask first (his
 * later pick); say no to them, or say nothing, and it's one of the sixteen who comes, and again each day till they've had an answer.
 * <ul>
 * <li>Give it back, and that's the end of it.</li>
 * <li>Keep it, and if you're one of them you stand a world lower, and your ring of days is shut for {@link #SHUT} ticks.</li>
 * <li>Keep it, and if you're not, they fight you for it. Fall, and they take it off you; win, and it's yours. They're dead, for good.</li>
 * </ul>
 */
public final class FarwatchRecovers {
	// ---- tuning ----
	/** They come this long after, and again after this long; and a ring is shut this long (ticks). */
	private static final int AFTER = 1200, AGAIN = 24000, SHUT = 3 * 24000;
	/** How far round a fallen thief they pick up what's theirs (blocks). */
	private static final double PICKS_UP = 12.0;
	private static final int HAILS = 3, COLOR = 0xFFEEDCFF;
	private static final String ANY = "talk.jaymospowers.farwatch.back.";

	/** On a player: until when their ring of days won't turn (the Overworld's game time). */
	private static final AttachmentType<Long> BARRED = AttachmentRegistry.create(JaymosPowers.id("farwatch_ring_shut"), b -> b.persistent(Codec.LONG).copyOnDeath());

	/** On a player: whether the Patrol have been to ask. */
	private static final AttachmentType<Boolean> PATROL_CAME = AttachmentRegistry.create(JaymosPowers.id("farwatch_patrol_asked"), b -> b.persistent(Codec.BOOL).copyOnDeath());
	/** How long after a no to the Patrol one of the sixteen comes (ticks). */
	private static final int SOONER = 2400;

	/** Who has come to ask each player. */
	private static final Map<UUID, Farwatch.Who> ASKING = new HashMap<>();

	private FarwatchRecovers() {
	}

	static void init() {
		// (so its attachment is known as the first player loads)
	}

	static void forget() {
		ASKING.clear();
	}

	/** Whether {@code player}'s ring of days is shut for something they kept. */
	public static boolean barred(ServerPlayer player) {
		return player.getAttachedOrElse(BARRED, 0L) > player.level().getServer().overworld().getGameTime();
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % 40 != 0) {
			return;
		}
		long time = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
			if (taken == null || time < taken.at() + AFTER || Incursion.falling(server) || PastVisits.in(player)) {
				continue;
			}
			if (!player.hasAttached(PATROL_CAME) && !FarwatchStation.inside(player)) {
				// (two of the Patrol first)
				if (ZFighterPatrol.asks(player)) {
					player.setAttached(PATROL_CAME, true);
					player.setAttached(PastLuggage.TAKEN, new PastLuggage.Taken(taken.what(), taken.day(), time + AGAIN - AFTER));
				}
				continue;
			}
			List<Farwatch.Who> free = Farwatch.free(server).stream().filter(Farwatch.Who::fights).filter(who -> PassTheBread.comes(server, who)).toList();
			if (free.isEmpty()) {
				continue;
			}
			Farwatch.Who who = free.get(player.getRandom().nextInt(free.size()));
			if (FarwatchJoining.visit(player, who, false, Component.translatable(ANY + "hail." + player.getRandom().nextInt(HAILS), taken.what().getHoverName()))) {
				ASKING.put(player.getUUID(), who);
				player.setAttached(PastLuggage.TAKEN, new PastLuggage.Taken(taken.what(), taken.day(), time + AGAIN - AFTER));
			}
		}
	}

	/** Whether {@code who} has come to {@code player} for something. */
	static boolean asks(ServerPlayer player, Farwatch.Who who) {
		return ASKING.get(player.getUUID()) == who && player.hasAttached(PastLuggage.TAKEN);
	}

	/** Whether {@code player} has something of theirs. */
	public static boolean wants(ServerPlayer player) {
		return player.hasAttached(PastLuggage.TAKEN);
	}

	/** What the Patrol call out as they come up to {@code player}. */
	public static Component hail(ServerPlayer player) {
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		return Component.translatable(ANY + "patrol.hail", taken.what().getHoverName());
	}

	/** Talking to the one of the Patrol who's come to ask {@code player} for it. */
	public static void patrol(ServerPlayer player, LivingEntity npc) {
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		boolean has = player.getInventory().countItem(taken.what().getItem()) > 0;
		ZFighterNpcs.ask(player, npc, Component.translatable(ANY + "patrol.asks", taken.what().getHoverName(), PastVisits.when(taken.day())), List.of(
			ZFighterNpcs.Option.of(ANY + "opt.give", has, () -> {
				if (wants(player)) {
					give(player, taken.what());
					ends(player);
					ZFighterKingdoms.say(npc, Component.translatable(ANY + "patrol.given"), 0xFFFFFFFF, 24.0);
				}
			}),
			ZFighterNpcs.Option.of(ANY + "opt.later", true, () -> ZFighterKingdoms.say(npc, Component.translatable(ANY + "patrol.later"), 0xFFFFFFFF, 24.0)),
			ZFighterNpcs.Option.of(ANY + "patrol.opt.keep", true, () -> {
				if (wants(player)) {
					player.setAttached(PastLuggage.TAKEN, new PastLuggage.Taken(taken.what(), taken.day(), player.level().getServer().overworld().getGameTime() + SOONER - AFTER));
					ZFighterKingdoms.say(npc, Component.translatable(ANY + "patrol.kept"), 0xFFFFFFFF, 24.0);
					ZFighterPatrol.sent(npc);
				}
			})));
	}

	static void talk(ServerPlayer player, LivingEntity npc, Farwatch.Who who) {
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		boolean has = player.getInventory().countItem(taken.what().getItem()) > 0;
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of(ANY + "opt.give", has, () -> {
			if (asks(player, who)) {
				give(player, taken.what());
				ends(player);
				FarwatchTalk.menu(player, npc, who, Component.translatable(ANY + "given"));
			}
		}));
		options.add(ZFighterNpcs.Option.of(ANY + "opt.later", true, () -> ZFighterKingdoms.say(npc, Component.translatable(ANY + "later"), COLOR, 24.0)));
		options.add(ZFighterNpcs.Option.of(ANY + (FarwatchJoining.joined(player) ? "opt.keep.joined" : "opt.keep"), true, () -> {
			if (asks(player, who)) {
				keeps(player, npc, who);
			}
		}));
		ZFighterNpcs.ask(player, npc, Component.translatable(ANY + (FarwatchJoining.joined(player) ? "asks.joined" : "asks"), taken.what().getHoverName(), PastVisits.when(taken.day())), options);
	}

	private static void ends(ServerPlayer player) {
		player.removeAttached(PastLuggage.TAKEN);
		player.removeAttached(PATROL_CAME);
		ASKING.remove(player.getUUID());
	}

	/** As many of {@code what} as were taken, or as many as there are left. */
	private static void give(ServerPlayer player, ItemStack what) {
		int left = what.getCount();
		for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(what.getItem())) {
				int some = Math.min(left, stack.getCount());
				stack.shrink(some);
				left -= some;
			}
		}
		player.getInventory().setChanged();
	}

	private static void keeps(ServerPlayer player, LivingEntity npc, Farwatch.Who who) {
		FarwatchJoining.Joined joined = player.getAttached(FarwatchJoining.JOINED);
		if (joined != null) {
			ends(player);
			player.setAttached(FarwatchJoining.JOINED, new FarwatchJoining.Joined(Math.max(0, joined.helped() - 1), joined.called()));
			player.setAttached(BARRED, player.level().getServer().overworld().getGameTime() + SHUT);
			ZFighterKingdoms.say(npc, Component.translatable(ANY + "kept"), COLOR, 24.0);
			return;
		}
		if (npc instanceof PathfinderMob mob) {
			ASKING.remove(player.getUUID());
			ZFighterKingdoms.say(npc, Component.translatable(ANY + "fight"), COLOR, 48.0);
			FarwatchJoining.leaves(who);
			FarwatchHunting.takes(player, mob, who);
			Snuffer.come(player, mob);
		}
	}

	/** {@code player} has been beaten by a Snuffer: what they kept is taken as they're put out. */
	public static void putOut(ServerPlayer player) {
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		if (taken != null) {
			give(player, taken.what());
			ends(player);
		}
	}

	/** The fight's over. {@code fell}: {@code player} did, and what they took is picked up off the ground; else, with {@code dead}, it's theirs to keep. */
	static void over(ServerPlayer player, boolean fell, boolean dead) {
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		if (taken == null || !fell && !dead) {
			return;
		}
		if (fell) {
			int left = taken.what().getCount();
			for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(PICKS_UP), e -> e.getItem().is(taken.what().getItem()))) {
				int some = Math.min(left, item.getItem().getCount());
				ItemStack rest = item.getItem().copy();
				rest.shrink(some);
				left -= some;
				if (rest.isEmpty()) {
					item.discard();
				} else {
					item.setItem(rest);
				}
			}
		}
		ends(player);
	}
}
