package com.jaymospowers.power.zfighter.farshore.town;

import com.jaymospowers.power.zfighter.farshore.town.ShoreFolk.People;
import com.jaymospowers.power.zfighter.farshore.town.ShoreFolk.Who;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/** The survivors' three tongues: what gets across, and how it's learned. */
public final class ShoreTongueTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theMoreYouKnowTheMoreGetsAcross(final GameTestHelper helper) {
		final Component said = Component.translatable(ShoreTongue.KEY + "orr.world");
		final String plain = ShoreTongue.text(said);
		check(helper, plain.startsWith("Orr?"), "what they say isn't there to be read: %s", plain);
		int last = -1;
		for (final double share : new double[] {0.0, 0.3, 0.6, 0.9, 1.0}) {
			final String heard = share >= 1.0 ? plain : ShoreTongue.garble(said, People.ORR, share).getString();
			int same = 0;
			final String[] a = plain.split(" "), b = heard.split(" ");
			check(helper, a.length == b.length, "%s words became %s", a.length, b.length);
			for (int i = 0; i < a.length; i++) {
				same += a[i].equals(b[i]) ? 1 : 0;
			}
			check(helper, same >= last, "at %s only %s words get across, and %s before", share, same, last);
			check(helper, share > 0.0 || same * 3 < a.length, "%s of %s words get across to somebody who knows none", same, a.length);
			last = same;
		}
		check(helper, ShoreTongue.garble(said, People.ORR, 0.0).getString().equals(ShoreTongue.garble(said, People.ORR, 0.0).getString()), "the same words should come out the same");
		check(helper, !ShoreTongue.foreign("bread", People.ORR).equals(ShoreTongue.foreign("bread", People.SARN)), "each people has its own word for bread");
		helper.succeed();
	}

	@GameTest
	public void pricesAndWorldsComeThrough(final GameTestHelper helper) {
		final Component said = Component.translatable(ShoreTongue.KEY + "smith.mend", Component.literal("Oak Hoe"), Component.literal("12 emeralds"));
		final String heard = ShoreTongue.garble(said, People.ORR, 0.0).getString();
		check(helper, heard.contains("Oak Hoe") && heard.contains("12 emeralds") && !heard.contains("%s"), "what's asked for is lost: %s", heard);
		helper.succeed();
	}

	@GameTest
	public void theyLearnToo(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		check(helper, ShoreTongue.knows(server, Who.SMITH, "orr") >= 1.0 && ShoreTongue.knows(server, Who.BETWEEN, "sarn") >= 1.0, "their own tongue, and all of them for the one between");
		final double was = ShoreTongue.knows(server, Who.NINE, "veth");
		check(helper, was < 1.0, "nobody starts with another's");
		ShoreTongue.teach(server, Who.NINE, "veth", 100);
		check(helper, ShoreTongue.knows(server, Who.NINE, "veth") > was, "but they pick it up");
		ShoreTongue.teach(server, Who.NINE, "veth", 10000);
		check(helper, ShoreTongue.knows(server, Who.NINE, "veth") == 1.0, "all of it, in the end");
		server.overworld().removeAttached(ShoreTongue.THEY_KNOW);
		helper.succeed();
	}

	@GameTest
	public void everythingTheySayIsWritten(final GameTestHelper helper) {
		final java.util.Set<String> keys = ShoreTongue.words().keySet();
		for (int i = 0; i < ShoreChatter.SCENES; i++) {
			for (final String part : new String[] {".says", ".wrong", ".right"}) {
				check(helper, keys.contains(ShoreTongue.KEY + "chat." + i + part), "scene %s has no %s", i, part);
			}
		}
		for (final String carry : ShoreFolkTalk.CARRY.keySet()) {
			check(helper, keys.contains(ShoreTongue.KEY + "carry." + carry + ".ask") && keys.contains(ShoreTongue.KEY + "carry." + carry + ".reply"), "nothing to say for %s", carry);
			check(helper, ShoreFolkTalk.CARRY.get(carry).people.key().equals(carry.substring(carry.indexOf('.') + 1)), "%s goes to the wrong people", carry);
		}
		for (final Who who : Who.values()) {
			if (who.camps()) {
				for (final String part : new String[] {who.does, "here", "mind"}) {
					check(helper, keys.contains(ShoreTongue.KEY + "camp." + who.home.key + "." + part), "%s has nothing to say (%s)", who, part);
				}
			}
			check(helper, who.spot() != null, "%s has nowhere to stand", who);
		}
		helper.succeed();
	}
}
