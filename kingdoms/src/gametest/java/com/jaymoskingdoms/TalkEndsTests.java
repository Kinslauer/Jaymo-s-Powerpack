package com.jaymoskingdoms;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Talks that end of their own accord ({@link TalkEnds}), and one of the Patrol who knows what job they're on (Powers' {@code PatrolWork}). */
public final class TalkEndsTests {
	private static final String POWERS = "com.jaymospowers.power.zfighter.";
	/** What a patrolman says of his work begins with this. */
	private static final String WORK = "talk.jaymospowers.patrol.work.";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Powers' {@code type.name(args)}, whoever may see it (Powers isn't compiled against here). */
	private static Object powers(final String type, final String name, final Object... args) {
		try {
			for (final Method m : Class.forName(type).getDeclaredMethods()) {
				if (m.getName().equals(name) && fits(m, args)) {
					m.setAccessible(true);
					return m.invoke(null, args);
				}
			}
		} catch (final InvocationTargetException e) {
			throw new IllegalStateException(type + "." + name, e.getCause());
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(type + "." + name, e);
		}
		throw new IllegalStateException("no " + type + "." + name);
	}

	private static boolean fits(final Method m, final Object[] args) {
		final Class<?>[] types = m.getParameterTypes();
		if (types.length != args.length) {
			return false;
		}
		for (int i = 0; i < types.length; i++) {
			if (args[i] != null && !types[i].isPrimitive() && !types[i].isInstance(args[i])) {
				return false;
			}
		}
		return true;
	}

	private static Object option(final String key, final Runnable pick) {
		return powers(POWERS + "ZFighterNpcs$Option", "of", key, true, pick, new Object[0]);
	}

	/** Every goodbye and every parting is a line somebody can say, and is known for one. */
	@GameTest
	public void everyGoodbyeIsALine(final GameTestHelper helper) {
		final Language lang = Language.getInstance();
		for (final String key : TalkEnds.GOODBYES) {
			check(helper, lang.has(key), "no line %s", key);
			check(helper, TalkEnds.goodbye(Component.translatable(key)), "%s is no goodbye", key);
		}
		for (final String key : TalkEnds.PARTINGS) {
			final boolean any = lang.has(key) || lang.has(key + "0") || List.of("soft", "plain", "hard", "proud").stream().anyMatch(t -> lang.has(key + t + ".0"));
			check(helper, any, "no line begins %s", key);
		}
		check(helper, TalkEnds.parting(Component.translatable("talk_thread.jaymoskingdoms.rescue.bye.hard.0")), "\"Off with you\" is no parting");
		check(helper, !TalkEnds.parting(Component.translatable("talk_thread.jaymoskingdoms.rescue.after.glad.plain.0")), "any line at all is a parting");
		helper.succeed();
	}

	/** Every way your character asks after work, and every new way they answer, is written. */
	@GameTest
	public void everyWayOfAskingIsWritten(final GameTestHelper helper) {
		final Language lang = Language.getInstance();
		for (final WhatHere.Place place : List.of(WhatHere.Place.PATROL, WhatHere.Place.THEIRS)) {
			check(helper, lang.has("talkwheel.jaymoskingdoms.jaymoskingdoms_work." + place.key() + ".v.0"), "nothing to ask %s", place);
		}
		for (final String key : List.of("talk.jaymoskingdoms.work.ctx.posted", "talk.jaymoskingdoms.work.mine_words")) {
			for (int orders = 0; orders < 3; orders++) {
				check(helper, lang.has(WorkTalk.counted(key, orders)), "no line for %s orders: %s", orders, key);
			}
		}
		check(helper, lang.has("talk.jaymoskingdoms.work.ctx.guard_watch_day"), "the watch has nothing to say by day");
		helper.succeed();
	}

	/** Their last word ends a talk only while it is the last word; a goodbye of yours ends the whole of it, with no second one. */
	@GameTest(maxTicks = 200)
	public void aGoodbyeEndsTheWholeTalk(final GameTestHelper helper) {
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 2.5));
		final Mob who = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 2));
		Conversations.begin(player, who, true);
		check(helper, Conversations.talking(player, who), "no talk began");
		check(helper, !Conversations.ending(player, who), "it's ending before anything was said");
		Conversations.heard(player, who, Component.translatable("talk_thread.jaymoskingdoms.rescue.bye.plain.0"));
		check(helper, Conversations.ending(player, who), "they've said goodbye, and it goes on");
		Conversations.heard(player, who, Component.translatable("talk_thread.jaymoskingdoms.rescue.after.glad.plain.0"));
		check(helper, !Conversations.ending(player, who), "they said more after it, and it ends all the same");
		Conversations.leaves(player, who);
		check(helper, Conversations.talking(player, who), "your own goodbye was cut off");
		helper.runAfterDelay(Conversations.LEAVING_TICKS + 5, () -> {
			check(helper, !Conversations.talking(player, who), "you've said goodbye, and are still talking");
			player.discard();
			who.discard();
			helper.succeed();
		});
	}

	/** An answer that leads nowhere puts what else can be asked straight back up, with the answer over it; one that leads on stays. */
	@GameTest
	public void anAnswerGoesOnToTheRest(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final Mob who = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 3));
		final int[] menus = new int[1];
		final Runnable[] menu = new Runnable[1];
		final Object asks = option("talk.test.ends.what", () -> powers(POWERS + "ZFighterNpcs", "ask", player, who, Component.literal("That's what."),
			List.of(option("talk.jaymospowers.zfighter.back", () -> menu[0].run()))));
		menu[0] = () -> {
			menus[0]++;
			powers(POWERS + "ZFighterNpcs", "ask", player, who, Component.literal("Hello."), List.of(asks));
		};
		menu[0].run();
		powers(POWERS + "ZFighterNpcs", "pick", player, asks);
		check(helper, menus[0] == 2, "the rest of what can be asked came up %s times", menus[0]);
		final LastWords.Heard heard = LastWords.last(who, player);
		check(helper, heard != null && heard.words().getString().equals("That's what."), "they said %s", heard == null ? "nothing" : heard.words().getString());
		final int[] left = new int[1];
		final Object leads = option("talk.test.ends.offer", () -> powers(POWERS + "ZFighterNpcs", "ask", player, who, Component.literal("Will you?"),
			List.of(option("talk.test.ends.yes", () -> { }), option("talk.jaymospowers.zfighter.back", () -> left[0]++))));
		powers(POWERS + "ZFighterNpcs", "pick", player, leads);
		check(helper, left[0] == 0, "a question of theirs was passed over");
		player.discard();
		who.discard();
		helper.succeed();
	}

	/** A partner speaks of the job the two of you are on, and to anybody else, of whose partner they are. */
	@GameTest
	public void aPartnerKnowsTheJob(final GameTestHelper helper) {
		for (int x = 0; x < 6; x++) {
			for (int z = 0; z < 6; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerPlayer officer = SolmeriTests.visitor(helper, new Vec3(2.5, 1.0, 2.5)), other = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 4.5));
		powers(POWERS + "PatrolLaw", "givePartner", officer);
		final Object made = powers(POWERS + "ZFighterPatrolBeats", "partnerOf", officer);
		check(helper, made instanceof LivingEntity, "nobody was given to them");
		final LivingEntity man = (LivingEntity)made;
		says(helper, officer, man, "quiet");
		says(helper, other, man, "partnered");
		check(helper, PowersCompat.zfighterWith(officer, man) && !PowersCompat.zfighterWith(other, man), "he doesn't know whom he's with");
		final Component opening = PowersCompat.zfighterOpening(officer, man);
		check(helper, opening != null && LastWords.keyed(opening, "patrol.jaymospowers.partner."), "he turns to them with %s", opening);
		check(helper, PowersCompat.zfighterOpening(other, man) == null, "he turns to a stranger as to his partner");
		check(helper, WhatHere.place(helper.getLevel(), man) == WhatHere.Place.PATROL, "he's asked about work in this town");
		powers("com.jaymospowers.past.Cases", "first", officer, officer.blockPosition().offset(0, 0, -90));
		final Component search = says(helper, officer, man, "search");
		check(helper, LastWords.keyed(search, "message.jaymospowers.case.way.0"), "which way isn't in it: %s", search.getString());
		powers("com.jaymospowers.past.Cases", "first", officer, officer.blockPosition().offset(6, 0, 0));
		says(helper, officer, man, "near");
		man.discard();
		officer.discard();
		other.discard();
		helper.succeed();
	}

	private static Component says(final GameTestHelper helper, final ServerPlayer player, final LivingEntity man, final String what) {
		final Component line = (Component)powers(POWERS + "PatrolWork", "line", player, man);
		check(helper, line != null && LastWords.keyed(line, WORK + what + "."), "asked about work he says %s, not his line on %s", line == null ? "nothing" : line.getString(), what);
		for (int i = 0; i < 3; i++) {
			check(helper, Language.getInstance().has(WORK + what + "." + i), "no line %s.%s", what, i);
		}
		return line;
	}
}
