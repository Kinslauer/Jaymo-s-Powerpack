package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Pass the Bread (Andy's comic story picks, 2026-12-28). Vesna's world was broken with everyone on it, and one of those she
 * eats with did it. Andy picked who, and why: "Ondric did it SPECIFICALLY so Karrow didnt have to. it scarred them both."
 * <p>
 * Once she trusts a player she tells them, and asks them to be at the table when she says it. They can say they'll be there,
 * ask her to wait till the next fall is over, or go and warn Ondric. It's played out at the station's round table ({@code
 * story_scenes/bread_table.json}, {@code bread_warned.json} in Kingdoms). After it the Farwatch is split for a while: two
 * sides who won't stand next to each other at a fall, and only one of them comes when a player calls. Vesna goes away, for as
 * long as it went badly. Only while both of them are the ones Andy wrote: whoever comes after either knows nothing of it.
 */
final class PassTheBread {
	// ---- tuning ----
	private static final long DAY = 24000L;
	/** How long the two sides keep apart, and how much of that is left if she waited till a fall was over (days). */
	private static final int SPLIT = 20, SPLIT_WAITED = 8;
	/** How long Vesna's gone: you stood up with her, you didn't, you told him (days). */
	private static final int GONE_STOOD = 6, GONE_SAT = 20, GONE_WARNED = 60;
	/** Warned, it's this long before she knows (ticks): by the morning. */
	private static final long KNOWS_AFTER = 10000L;
	/** The scene begins with a player this near the table (blocks), and is tried again this long after it couldn't be (ticks). */
	private static final double AT_TABLE = 9.5;
	private static final int AGAIN = 200;

	/** Those who stand by Ondric, and those who stand by Vesna. The rest won't choose. */
	private static final Set<Farwatch.Who> HIS = EnumSet.of(Farwatch.Who.ONDRIC, Farwatch.Who.KARROW, Farwatch.Who.IDRIS, Farwatch.Who.TARROW, Farwatch.Who.HALLA),
		HERS = EnumSet.of(Farwatch.Who.VESNA, Farwatch.Who.PELL, Farwatch.Who.LOWEN, Farwatch.Who.TOBIN, Farwatch.Who.SISSEL);

	/**
	 * How it can stand: {@code none}; {@code wait} (she'll wait till a fall is over); {@code will} (she'll say it when a player
	 * is at the table); {@code warning} (Ondric's been told); then how it went: {@code stood}, {@code sat}, {@code warned}.
	 */
	static final List<String> HOWS = List.of("none", "wait", "will", "warning", "stood", "sat", "warned");

	/** How it stands, since when, whether she waited, and whether a fall has begun since she said she would. */
	record Bread(String how, long since, boolean waited, boolean fell) {
		static final Bread NONE = new Bread("none", 0L, false, false);
		static final Codec<Bread> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("how", "none").forGetter(Bread::how),
			Codec.LONG.optionalFieldOf("since", 0L).forGetter(Bread::since),
			Codec.BOOL.optionalFieldOf("waited", false).forGetter(Bread::waited),
			Codec.BOOL.optionalFieldOf("fell", false).forGetter(Bread::fell)).apply(i, Bread::new));

		boolean said() {
			return this.how.equals("stood") || this.how.equals("sat") || this.how.equals("warned");
		}
	}

	static final AttachmentType<Bread> BREAD = AttachmentRegistry.create(JaymosPowers.id("farwatch_bread"), b -> b.persistent(Bread.CODEC));

	/** When it may next be tried (the server's ticks). */
	private static int next;

	private PassTheBread() {
	}

	private static Bread of(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(BREAD, Bread.NONE);
	}

	/** It stands {@code how} from now on. */
	static void put(MinecraftServer server, String how) {
		Bread was = of(server);
		server.overworld().setAttached(BREAD, new Bread(how, server.overworld().getGameTime(), how.equals("wait") || was.waited() && !how.equals("none"), false));
		next = 0;
	}

	/** Whether both of them are still the ones it's about, and alive. */
	private static boolean theirs(MinecraftServer server) {
		Farwatch.Roll roll = Farwatch.roll(server);
		return roll.holder(Farwatch.Who.VESNA) == 0 && roll.holder(Farwatch.Who.ONDRIC) == 0 && !roll.gone(Farwatch.Who.VESNA) && !roll.gone(Farwatch.Who.ONDRIC);
	}

	// ---------------------------------------------------------------- what comes of it

	/** Whether the Farwatch is split just now. */
	private static boolean split(MinecraftServer server) {
		Bread bread = of(server);
		return bread.said() && server.overworld().getGameTime() - bread.since() < (bread.waited() ? SPLIT_WAITED : SPLIT) * DAY;
	}

	/** Whether {@code who} has gone off because of it: Vesna, for a while. */
	static boolean away(MinecraftServer server, Farwatch.Who who) {
		Bread bread = of(server);
		if (who != Farwatch.Who.VESNA || !bread.said() || Farwatch.roll(server).holder(who) > 0) {
			return false;
		}
		int days = switch (bread.how()) {
			case "stood" -> GONE_STOOD;
			case "sat" -> GONE_SAT;
			default -> GONE_WARNED;
		};
		return server.overworld().getGameTime() - bread.since() < days * DAY;
	}

	/** Whether {@code who} would stand at a fall with all of {@code there}. */
	static boolean together(MinecraftServer server, Farwatch.Who who, Collection<String> there) {
		Set<Farwatch.Who> others = HIS.contains(who) ? HERS : HERS.contains(who) ? HIS : Set.of();
		return others.isEmpty() || !split(server) || there.stream().noneMatch(key -> others.contains(Farwatch.Who.byKey(key)));
	}

	/** Whether {@code who} comes when a player calls: while they're split, those on the side the player took, and those who took none. */
	static boolean comes(MinecraftServer server, Farwatch.Who who) {
		return !split(server) || !(of(server).how().equals("stood") ? HIS : HERS).contains(who);
	}

	// ---------------------------------------------------------------- talk

	/** What {@code who} can be asked about it. */
	static List<ZFighterNpcs.Option> options(ServerPlayer player, LivingEntity npc, Farwatch.Who who) {
		MinecraftServer server = player.level().getServer();
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (!theirs(server)) {
			return options;
		}
		Bread bread = of(server);
		if (who == Farwatch.Who.VESNA && bread.how().equals("none") && Farwatch.met(player, who) >= FarwatchTalk.TRUSTED) {
			options.add(ZFighterNpcs.Option.of(FarwatchTalk.key(who, "bread.opt"), true, () -> tells(player, npc)));
		}
		if (who == Farwatch.Who.ONDRIC && (bread.how().equals("wait") || bread.how().equals("will"))) {
			options.add(ZFighterNpcs.Option.of(FarwatchTalk.key(who, "bread.opt"), true, () -> {
				put(server, "warning");
				FarwatchTalk.menu(player, npc, who, Component.translatable(FarwatchTalk.key(who, "bread")));
			}));
		}
		if (bread.said() && (who == Farwatch.Who.VESNA || who == Farwatch.Who.ONDRIC || who == Farwatch.Who.KARROW && FarwatchTalk.first(player, who))) {
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.farwatch.opt.bread_after", true,
				() -> FarwatchTalk.menu(player, npc, who, Component.translatable(FarwatchTalk.key(who, "after." + bread.how())))));
		}
		return options;
	}

	private static void tells(ServerPlayer player, LivingEntity npc) {
		MinecraftServer server = player.level().getServer();
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String what : new String[] {"will", "wait"}) {
			options.add(ZFighterNpcs.Option.of(FarwatchTalk.key(Farwatch.Who.VESNA, "bread." + what + ".opt"), true, () -> {
				if (of(server).how().equals("none")) {
					put(server, what);
				}
				FarwatchTalk.menu(player, npc, Farwatch.Who.VESNA, Component.translatable(FarwatchTalk.key(Farwatch.Who.VESNA, "bread." + what)));
			}));
		}
		options.add(ZFighterNpcs.Option.of(FarwatchTalk.key(Farwatch.Who.VESNA, "bread.not_yet.opt"), true,
			() -> FarwatchTalk.menu(player, npc, Farwatch.Who.VESNA, Component.translatable(FarwatchTalk.key(Farwatch.Who.VESNA, "bread.not_yet")))));
		ZFighterNpcs.ask(player, npc, Component.translatable(FarwatchTalk.key(Farwatch.Who.VESNA, "bread")), options);
	}

	// ---------------------------------------------------------------- at the table

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 20 != 0) {
			return;
		}
		Bread bread = of(server);
		if (bread.how().equals("wait")) {
			if (Incursion.falling(server) != bread.fell()) {
				if (bread.fell()) {
					// (it's over, and she's kept her word)
					put(server, "will");
				} else {
					server.overworld().setAttached(BREAD, new Bread("wait", bread.since(), true, true));
				}
			}
			return;
		}
		boolean warned = bread.how().equals("warning");
		if (!warned && !bread.how().equals("will") || now < next || Incursion.falling(server) || !theirs(server)
			|| warned && server.overworld().getGameTime() - bread.since() < KNOWS_AFTER) {
			return;
		}
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return;
		}
		BlockPos centre = FarwatchStation.centre(server);
		Vec3 table = new Vec3(centre.getX() + 0.5, centre.getY() + FarwatchStation.FLOOR + 1.0, centre.getZ() + 0.5);
		List<ServerPlayer> at = new ArrayList<>();
		for (ServerPlayer p : space.players()) {
			if (FarwatchStation.inside(p) && p.onGround() && p.position().distanceTo(table) < AT_TABLE && at.size() < 2) {
				at.add(p);
			}
		}
		if (!at.isEmpty()) {
			next = now + AGAIN;
			play(server, space, table, at, warned);
		}
	}

	private static void play(MinecraftServer server, ServerLevel space, Vec3 table, List<ServerPlayer> at, boolean warned) {
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		for (Farwatch.Who who : new Farwatch.Who[] {Farwatch.Who.VESNA, Farwatch.Who.ONDRIC, Farwatch.Who.KARROW, Farwatch.Who.SERRAT}) {
			if (Farwatch.roll(server).holder(who) > 0) {
				// (somebody new has their place: they weren't there for it)
				continue;
			}
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			if (mob == null) {
				// (out looking: they've come in for supper)
				mob = Farwatch.come(space, who, table.add(6.0, 0.0, who.ordinal() * 0.1), 0.0F);
				if (mob != null) {
					FarwatchStation.home(who);
				}
			}
			if (mob != null && mob.level() == space && mob.isAlive()) {
				cast.put(who.key(), mob);
			}
		}
		if (!cast.containsKey(Farwatch.Who.VESNA.key()) || !cast.containsKey(Farwatch.Who.ONDRIC.key())) {
			return;
		}
		BiConsumer<String, Boolean> ended = (result, finished) -> {
			String how = of(server).how();
			if (finished && (how.equals("will") || how.equals("warning"))) {
				put(server, HOWS.contains(result) ? result : "sat");
				PathfinderMob vesna = Farwatch.ABOUT.remove(Farwatch.Who.VESNA);
				if (vesna != null) {
					vesna.discard();
				}
			}
		};
		KingdomsCompat.call("StoryScenes", "playFor", new Class<?>[] {List.class, String.class, Vec3.class, float.class, Map.class, BiConsumer.class}, false,
			at, warned ? "bread_warned" : "bread_table", table, 0.0F, cast, ended);
	}
}
