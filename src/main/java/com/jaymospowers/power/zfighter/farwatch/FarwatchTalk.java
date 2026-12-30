package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.core.Powers;
import com.jaymospowers.past.CaseRoom;
import com.jaymospowers.past.Snuffer;
import com.jaymospowers.power.chrono.ChronoPower;
import com.jaymospowers.power.web.BlackShell;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreCradle;
import com.jaymospowers.power.zfighter.incursion.Footprint;
import com.jaymospowers.power.zfighter.incursion.LastIncursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.incursion.WorldPower;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.WreathKeepers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Talking to one of the {@link Farwatch}: who they are, why they do it, and, once they know you, what's wrong. */
public final class FarwatchTalk {
	/** They'll say what's on their mind from this many meetings. */
	static final int TRUSTED = 2;
	/** Bryony and Cael hand their wreath on to somebody they've met this often, who has helped to stop a world as one of them, or whom the wreath itself wants. */
	static final int HANDS_ON = 4;
	private static final String ANY = "talk.jaymospowers.farwatch.", SHORE = ANY + "shore.";
	private static final int HELLOS = 2, BARKS = 2, COLOR = 0xFFEEDCFF;

	private FarwatchTalk() {
	}

	static String key(Farwatch.Who who, String what) {
		return "talk.jaymospowers.farwatch." + who.key() + "." + what;
	}

	static boolean first(ServerPlayer player, Farwatch.Who who) {
		return Farwatch.roll(player.level().getServer()).holder(who) == 0;
	}

	public static void talk(ServerPlayer player, LivingEntity npc) {
		Farwatch.Who who = Farwatch.who(npc);
		if (who == null) {
			return;
		}
		if (FarwatchRecovers.asks(player, who)) {
			FarwatchRecovers.talk(player, npc, who);
			return;
		}
		if (FarwatchTrial.asks(player, who) || FarwatchTrial.watches(player, who)) {
			FarwatchTrial.talk(player, npc, who);
			return;
		}
		if (FarwatchJoining.asks(player, who)) {
			menu(player, npc, who, spoken(player, who));
			return;
		}
		Component way = who == Farwatch.Who.OSKAR ? OskarsWay.first(player) : null;
		String foot = way == null ? Footprint.warn(player) : null;
		Component greet = way != null ? way
			: foot != null ? Component.translatable(footprintWarnKey(foot))
			: first(player, who) ? Component.translatable(key(who, "hello." + npc.getRandom().nextInt(HELLOS)))
			: heir(player.level().getServer(), who);
		menu(player, npc, who, greet);
	}

	/** What whoever came after {@code who} says of it: about the one before them, or, if a player chose them, of being chosen. */
	private static Component heir(MinecraftServer server, Farwatch.Who who) {
		return Component.translatable(FarwatchJoining.chosen(server, who) == null ? key(who, "heir") : ANY + "chosen");
	}

	/** They've spoken for {@code player}. */
	static Component spoken(ServerPlayer player, Farwatch.Who who) {
		return Component.translatable(FarwatchTrial.passed(player) ? ANY + "trial.spoken" : first(player, who) ? key(who, "spoken") : ANY + "spoken");
	}

	static void menu(ServerPlayer player, LivingEntity npc, Farwatch.Who who, Component words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		// (whoever took a fallen one's place has said all they have to say)
		if (first(player, who)) {
			options.add(asks(player, npc, who, "who", true));
			options.add(asks(player, npc, who, "why", true));
			options.add(asks(player, npc, who, "world", true));
			options.add(asks(player, npc, who, "choice", true));
			options.add(asks(player, npc, who, "trouble", Farwatch.met(player, who) >= TRUSTED));
			if (who.wreath() != null) {
				options.add(ZFighterNpcs.Option.of(ANY + "opt.wreath", true, () -> wreath(player, npc, who, who.wreath())));
			}
		}
		if (FarwatchJoining.asks(player, who)) {
			options.addFirst(ZFighterNpcs.Option.of(ANY + "opt.join", true, () -> {
				if (FarwatchJoining.asks(player, who)) {
					FarwatchJoining.join(player);
					menu(player, npc, who, Component.translatable(first(player, who) ? key(who, "welcome") : ANY + "welcome"));
				}
			}));
		}
		if (FarwatchJoining.joined(player) && !StarIronToken.carried(player)) {
			options.add(ZFighterNpcs.Option.of(ANY + "opt.again", true, () -> {
				if (!StarIronToken.carried(player)) {
					StarIronToken.give(player);
				}
				menu(player, npc, who, Component.translatable(ANY + "again"));
			}));
		}
		if (FarwatchJoining.joined(player)) {
			options.add(ZFighterNpcs.Option.of(ANY + "opt.days", true, () -> menu(player, npc, who, Component.translatable(ANY + "days"))));
			options.add(ZFighterNpcs.Option.of(ANY + "opt.cases", true, () -> CaseRoom.open(player)));
			if (Snuffer.wants(player)) {
				options.add(ZFighterNpcs.Option.of(ANY + "opt.snuffer", true, () -> {
					Snuffer.give(player);
					menu(player, npc, who, Component.translatable(ANY + "snuffer"));
				}));
			}
		}
		// (they'll say where home is to one of their own, or to somebody they've come to know)
		if ((FarwatchJoining.joined(player) || Farwatch.met(player, who) >= TRUSTED) && !FarwatchStation.inside(player)) {
			options.add(ZFighterNpcs.Option.of(ANY + "opt.home", true,
				() -> menu(player, npc, who, Component.translatable(ANY + "home." + FarwatchStation.bearing(player.level().getServer())))));
		}
		options.add(ZFighterNpcs.Option.of(SHORE + "opt.tear", true, () -> tear(player, npc, who)));
		// (with the last one over there's no next for a footprint to bring nearer)
		if (!LastIncursion.over(player.level().getServer())
			&& (Footprint.seen(player.level().getServer()) || WorldPower.has(player) || Powers.has(player, ChronoPower.INSTANCE))) {
			options.add(ZFighterNpcs.Option.of(ANY + "opt.footprint", true, () -> menu(player, npc, who, footprintAnswer(player.level().getServer()))));
		}
		// (what they know of the King in the Reef: to whoever has it on their map, and to anybody once he's out)
		if (ReefWorld.charted(player) || BlackShell.opened(player.level().getServer())) {
			options.add(ZFighterNpcs.Option.of(ANY + "opt.reef", true, () -> menu(player, npc, who, Component.translatable(ANY + "reef." + BlackShell.stands(player.level().getServer())))));
		}
		if (who == Farwatch.Who.OSKAR) {
			options.addAll(0, OskarsWay.options(player, npc));
		}
		if (who == Farwatch.Who.VESNA && first(player, who) && ShoreCradle.seen(player)) {
			// (she wants to know who let go of hers)
			MinecraftServer server = player.level().getServer();
			boolean stopped = ShoreCradle.stayed(server);
			String says = LostWorlds.is(server, ZFighterSpace.WORKS) ? "cradle.dark" : stopped ? "cradle.stopped" : "cradle";
			options.addFirst(ZFighterNpcs.Option.of(key(who, stopped ? "cradle.stopped.opt" : "cradle.opt"), true, () -> menu(player, npc, who, Component.translatable(key(who, says)))));
		}
		options.addAll(0, PassTheBread.options(player, npc, who));
		ZFighterNpcs.ask(player, npc, words, options);
	}

	/** Whether {@code who} would give their wreath to {@code player}. */
	static boolean handsOn(ServerPlayer player, Farwatch.Who who) {
		return who.wreath() != null && first(player, who) && Farwatch.met(player, who) >= HANDS_ON
			&& (FarwatchJoining.rank(player) >= 1 || WreathKeepers.wants(player, who.wreath()));
	}

	/** About the wreath they wear: what it is, that it's gone, or, to somebody they'd trust with it, that it's theirs if they want it. */
	private static void wreath(ServerPlayer player, LivingEntity npc, Farwatch.Who who, SigilWreath wreath) {
		String says = !WreathKeepers.has(player.level().getServer(), wreath) ? "wreath.gone" : !handsOn(player, who) ? "wreath"
			: switch (WreathKeepers.hands(player, wreath)) {
				case BLOOD -> "wreath.blood";
				case FULL -> "wreath.full";
				case OPEN -> "wreath.offer";
			};
		if (!says.equals("wreath.offer")) {
			menu(player, npc, who, Component.translatable(key(who, says)));
			return;
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(key(who, says)), List.of(
			ZFighterNpcs.Option.of(ANY + "opt.wreath.take", true, () -> menu(player, npc, who,
				Component.translatable(key(who, npc.isAlive() && WreathKeepers.hand(npc, player, wreath) ? "wreath.given" : "wreath.gone")))),
			ZFighterNpcs.Option.of(ANY + "opt.wreath.leave", true, () -> menu(player, npc, who, Component.translatable(key(who, "wreath.kept"))))));
	}

	/** About the tear, and the Far Shore on the other side of it: where it is (and it's marked on their glass from then on), or that it's closing, or that it's gone. */
	private static void tear(ServerPlayer player, LivingEntity npc, Farwatch.Who who) {
		MinecraftServer server = player.level().getServer();
		int left = FarShore.daysLeft(server);
		if (FarShore.open()) {
			SpacePlaces.know(player, ShoreWatch.there(player) ? SpacePlaces.SHORE_TEAR : SpacePlaces.TEAR);
		}
		shore(player, npc, who, !FarShore.open() ? Component.translatable(SHORE + "shut")
			: left > 0 ? left == 1 ? Component.translatable(SHORE + "closing.one") : Component.translatable(SHORE + "closing", left)
			: Component.translatable(SHORE + (ShoreWatch.there(player) ? "here" : "tear")));
	}

	private static void shore(ServerPlayer player, LivingEntity npc, Farwatch.Who who, Component words) {
		boolean open = FarShore.open(), closing = FarShore.daysLeft(player.level().getServer()) > 0;
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String what : !open || closing ? new String[] {"why", "there", "left"} : new String[] {"there", "made", "sun", "close"}) {
			options.add(ZFighterNpcs.Option.of(SHORE + "opt." + what, true, () -> shore(player, npc, who, Component.translatable(SHORE + what))));
		}
		options.add(ZFighterNpcs.Option.of(SHORE + "opt.other", true, () -> menu(player, npc, who, Component.translatable(SHORE + "other"))));
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static String footprintWarnKey(String kind) {
		return switch (kind) {
			case "both" -> "talk.jaymospowers.farwatch.footprint.warn.both";
			case "wormhole" -> "talk.jaymospowers.farwatch.footprint.warn.wormhole";
			default -> "talk.jaymospowers.farwatch.footprint.warn.world";
		};
	}

	private static Component footprintAnswer(MinecraftServer server) {
		return Component.translatable(Footprint.atCap(server) ? "talk.jaymospowers.farwatch.footprint.heavy"
			: Footprint.used(server) > 0 ? "talk.jaymospowers.farwatch.footprint.some" : "talk.jaymospowers.farwatch.footprint.quiet");
	}

	private static ZFighterNpcs.Option asks(ServerPlayer player, LivingEntity npc, Farwatch.Who who, String what, boolean open) {
		return ZFighterNpcs.Option.of("talk.jaymospowers.farwatch.opt." + what, open, () -> menu(player, npc, who, Component.translatable(key(who, what))));
	}

	/** They call out as they come up to somebody. */
	static void hail(LivingEntity npc, Farwatch.Who who) {
		boolean first = Farwatch.roll(npc.level().getServer()).holder(who) == 0;
		ZFighterKingdoms.say(npc, first ? Component.translatable(key(who, "hello." + npc.getRandom().nextInt(HELLOS))) : heir(npc.level().getServer(), who), COLOR, 32.0);
	}

	/** They call out in a fight. */
	static void bark(LivingEntity npc, Farwatch.Who who) {
		if (Farwatch.roll(npc.level().getServer()).holder(who) == 0) {
			ZFighterKingdoms.say(npc, Component.translatable(key(who, "bark." + npc.getRandom().nextInt(BARKS))), COLOR, 32.0);
		}
	}
}
