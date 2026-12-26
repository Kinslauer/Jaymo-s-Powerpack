package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Talking to one of the {@link Farwatch}: who they are, why they do it, and, once they know you, what's wrong. */
public final class FarwatchTalk {
	/** They'll say what's on their mind from this many meetings. */
	private static final int TRUSTED = 2;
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
		menu(player, npc, who, first(player, who) ? Component.translatable(key(who, "hello." + npc.getRandom().nextInt(HELLOS))) : Component.translatable(key(who, "heir")));
	}

	private static void menu(ServerPlayer player, LivingEntity npc, Farwatch.Who who, Component words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		// (whoever took a fallen one's place has said all they have to say)
		if (first(player, who)) {
			options.add(asks(player, npc, who, "who", true));
			options.add(asks(player, npc, who, "why", true));
			options.add(asks(player, npc, who, "world", true));
			options.add(asks(player, npc, who, "trouble", Farwatch.met(player, who) >= TRUSTED));
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static ZFighterNpcs.Option asks(ServerPlayer player, LivingEntity npc, Farwatch.Who who, String what, boolean open) {
		return ZFighterNpcs.Option.of("talk.jaymospowers.farwatch.opt." + what, open, () -> menu(player, npc, who, Component.translatable(key(who, what))));
	}

	/** They call out as they come up to somebody. */
	static void hail(LivingEntity npc, Farwatch.Who who) {
		boolean first = Farwatch.roll(npc.level().getServer()).holder(who) == 0;
		ZFighterKingdoms.say(npc, Component.translatable(first ? key(who, "hello." + npc.getRandom().nextInt(HELLOS)) : key(who, "heir")), COLOR, 32.0);
	}

	/** They call out in a fight. */
	static void bark(LivingEntity npc, Farwatch.Who who) {
		if (Farwatch.roll(npc.level().getServer()).holder(who) == 0) {
			ZFighterKingdoms.say(npc, Component.translatable(key(who, "bark." + npc.getRandom().nextInt(BARKS))), COLOR, 32.0);
		}
	}
}
