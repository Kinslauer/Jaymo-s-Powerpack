package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Talking to one of the {@link Farwatch}: who they are, why they do it, and, once they know you, what's wrong. */
public final class FarwatchTalk {
	/** They'll say what's on their mind from this many meetings. */
	private static final int TRUSTED = 2;
	private static final String ANY = "talk.jaymospowers.farwatch.";
	private static final int HELLOS = 2, BARKS = 2, COLOR = 0xFFEEDCFF;

	private FarwatchTalk() {
	}

	private static String key(Farwatch.Who who, String what) {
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
		if (FarwatchJoining.asks(player, who)) {
			menu(player, npc, who, spoken(player, who));
			return;
		}
		Component way = who == Farwatch.Who.OSKAR ? OskarsWay.first(player) : null;
		menu(player, npc, who, way != null ? way : first(player, who) ? Component.translatable(key(who, "hello." + npc.getRandom().nextInt(HELLOS))) : heir(player.level().getServer(), who));
	}

	/** What whoever came after {@code who} says of it: about the one before them, or, if a player chose them, of being chosen. */
	private static Component heir(MinecraftServer server, Farwatch.Who who) {
		return Component.translatable(FarwatchJoining.chosen(server, who) == null ? key(who, "heir") : ANY + "chosen");
	}

	/** They've spoken for {@code player}. */
	static Component spoken(ServerPlayer player, Farwatch.Who who) {
		return Component.translatable(first(player, who) ? key(who, "spoken") : ANY + "spoken");
	}

	private static void menu(ServerPlayer player, LivingEntity npc, Farwatch.Who who, Component words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		// (whoever took a fallen one's place has said all they have to say)
		if (first(player, who)) {
			options.add(asks(player, npc, who, "who", true));
			options.add(asks(player, npc, who, "why", true));
			options.add(asks(player, npc, who, "world", true));
			options.add(asks(player, npc, who, "choice", true));
			options.add(asks(player, npc, who, "trouble", Farwatch.met(player, who) >= TRUSTED));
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
		// (they'll say where home is to one of their own, or to somebody they've come to know)
		if ((FarwatchJoining.joined(player) || Farwatch.met(player, who) >= TRUSTED) && !FarwatchStation.inside(player)) {
			options.add(ZFighterNpcs.Option.of(ANY + "opt.home", true,
				() -> menu(player, npc, who, Component.translatable(ANY + "home." + FarwatchStation.bearing(player.level().getServer())))));
		}
		if (who == Farwatch.Who.OSKAR) {
			options.addAll(0, OskarsWay.options(player, npc));
		}
		ZFighterNpcs.ask(player, npc, words, options);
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
