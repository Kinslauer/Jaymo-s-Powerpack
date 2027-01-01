package com.jaymoskingdoms;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/** The last day under a falling world, and after: {@link HermitGunner}, what's told to a hermit ({@link SkyLetters}), {@link PatrolLetters} and {@link SkyBelief}. */
public final class SkyLastDayTests {
	private static final String INCURSION = "com.jaymospowers.power.zfighter.incursion.";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void said(final GameTestHelper helper, final String key, final int lines) {
		for (int n = 0; n < lines; n++) {
			check(helper, Language.getInstance().has(key + "." + n), "nobody has written %s.%s", key, n);
		}
	}

	@GameTest
	public void itsAllWritten(final GameTestHelper helper) {
		for (final String part : List.of("hello", "friend", "loads", "last", "in", "after")) {
			said(helper, "talk.jaymoskingdoms.watch.gunner." + part, 2);
		}
		for (int kind = 0; kind < SkyLetters.KINDS; kind++) {
			said(helper, "talk.jaymoskingdoms.watch.hermit.saw." + kind, 2);
			said(helper, "letter.jaymoskingdoms.sky.who." + kind, 2);
		}
		said(helper, "letter.jaymoskingdoms.sky.lost", 2);
		said(helper, "talk.jaymoskingdoms.watch.gazer.believed", 2);
		said(helper, "speech.jaymoskingdoms.patrol_letters.met", 2);
		said(helper, "news.jaymoskingdoms.patrol_letters", 2);
		said(helper, "news.jaymoskingdoms.sky_belief", 2);
		said(helper, "speech.jaymoskingdoms.sky_belief.up", SkyBelief.LINES);
		said(helper, "speech.jaymoskingdoms.sky_belief.gun", 2);
		said(helper, "speech.jaymoskingdoms.sky_crier.home.believed", SkyCriers.LINES);
		said(helper, "speech.jaymoskingdoms.sky_crier.world.believed", SkyCriers.LINES);
		check(helper, Language.getInstance().has("talk.jaymoskingdoms.watch.q.saw"), "there's no way to tell them");
		helper.succeed();
	}

	@GameTest
	public void whatYouSawIsToldOnceAndKept(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(2.0, 1.0, 2.0));
		final PathfinderMob hermit = McaBridge.visitingHermit(level, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 4))), helper.absolutePos(new BlockPos(4, 1, 4)), 16, 2,
			"jaymoskingdoms.test_told", id -> {
			});
		try {
			check(helper, SkyLetters.untold(player, null) == -1, "there's nothing to tell");
			player.setAttached(com.jaymoskingdoms.astronomy.FallPages.KEPT, List.of(new com.jaymoskingdoms.astronomy.FallPages.Page(2, 1, 0L, List.of(), 0, 0L),
				new com.jaymoskingdoms.astronomy.FallPages.Page(3, 3, 0L, List.of(), 0, 0L), new com.jaymoskingdoms.astronomy.FallPages.Page(4, -1, 0L, List.of(), 0, 0L)));
			check(helper, SkyLetters.untold(player, null) == 1, "the dead ones, not %s", SkyLetters.untold(player, null));
			check(helper, SkyLetters.untold(player, new SkyWord.Fall(SkyWord.HOME, 3, 1, 90_000)) == 3, "what's up there now comes first");
			SkyLetters.told(player, hermit);
			check(helper, SkyLetters.untold(player, null) == -1 && player.getAttached(SkyLetters.TOLD) == (1 << 1 | 1 << 3), "told of both, once: %s", player.getAttached(SkyLetters.TOLD));
			check(helper, player.getAttached(SkyLetters.FRIEND).where().equals("oak"), "and the one they told will write");
		} finally {
			McaCompat.vanish(hermit);
			level.getServer().getPlayerList().remove(player);
		}
		helper.succeed();
	}

	@GameTest
	public void aStargazerWhoHasMetAPatrolmanKnowsWhereToWrite(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel(), home = level.getServer().overworld();
		final PatrolLetters.Known was = home.getAttached(PatrolLetters.KNOWN);
		final Villager gazer = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(2, 1, 2)), man = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 2));
		try {
			home.removeAttached(PatrolLetters.KNOWN);
			man.addTag(PatrolLetters.PATROLMAN);
			gazer.addTag(StarFolk.STARGAZER);
			check(helper, !PatrolLetters.known(level.getServer()), "nobody has met one yet");
			check(helper, PatrolLetters.meets(level, man) != null && PatrolLetters.known(level.getServer()) && !home.getAttached(PatrolLetters.KNOWN).late(), "now they have, and the next is written of");
		} finally {
			gazer.discard();
			man.discard();
			if (was == null) {
				home.removeAttached(PatrolLetters.KNOWN);
			} else {
				home.setAttached(PatrolLetters.KNOWN, was);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void thoseWhoStayUpAreLeftOutOfDoors(final GameTestHelper helper) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		SkyBelief.stayUp(v, v.blockPosition());
		check(helper, SkyBelief.up(v), "they should be staying up");
		// (nothing is falling here, so they're let go again)
		helper.succeedWhen(() -> check(helper, !SkyBelief.up(v), "with nothing to look at they should go in"));
	}

	private static Class<?> powers(final String type) throws ReflectiveOperationException {
		return Class.forName(INCURSION + type);
	}

	/** Something falling on the Overworld with the great gun at {@code gun}, while {@code run} runs; then all as it was. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void falling(final MinecraftServer server, final BlockPos gun, final Runnable run) {
		final ServerLevel home = server.overworld();
		try {
			final Field all = powers("Falls").getDeclaredField("ALL");
			all.setAccessible(true);
			final AttachmentType falls = (AttachmentType)all.get(null), guns = (AttachmentType)powers("StarGun").getField("GUNS").get(null);
			final Object hadFalls = home.getAttached(falls), hadGuns = home.getAttached(guns);
			final Object living = powers("Incursion$Kind").getEnumConstants()[0];
			try {
				powers("Incursion").getMethod("begin", MinecraftServer.class, int.class, powers("Incursion$Kind")).invoke(null, server, SkyWord.HOME, living);
				final var made = powers("StarGun$Gun").getDeclaredConstructor(BlockPos.class, int.class, float.class, Optional.class, boolean.class);
				made.setAccessible(true);
				final Method set = powers("StarGun").getDeclaredMethod("set", MinecraftServer.class, int.class, powers("StarGun$Gun"));
				set.setAccessible(true);
				set.invoke(null, server, SkyWord.HOME, made.newInstance(gun, 0, 90.0F, Optional.empty(), false));
				run.run();
			} finally {
				home.setAttached(falls, hadFalls);
				home.setAttached(guns, hadGuns);
			}
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	@GameTest(environment = "jaymoskingdoms-test:absent_reader")
	public void aLetterWaitsForTheAbsentReader(GameTestHelper helper) {
		ServerLevel home = helper.getLevel().getServer().overworld();
		// Construct the reader without registering a connection in the server's player list.
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(java.util.UUID.randomUUID(), "absentReader"), false);
		ServerPlayer reader = new ServerPlayer(home.getServer(), home, cookie.gameProfile(), cookie.clientInformation());
		check(helper, home.getServer().getPlayerList().getPlayer(reader.getUUID()) == null, "the reader must be offline");
		SkyLetters.Friend friend = new SkyLetters.Friend("Tamsin Roe", "sea");
		reader.setAttached(SkyLetters.FRIEND, friend);
		HermitGunner.over(home, new HermitGunner.Stand(java.util.UUID.randomUUID().toString(), friend.name(), reader.getUUID().toString(), 0, true));
		check(helper, reader.hasAttached(SkyLetters.FRIEND), "the reader hasn't come back yet");
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		home.getServer().getPlayerList().placeNewPlayer(connection, reader, cookie);
		try {
			check(helper, !reader.hasAttached(SkyLetters.FRIEND), "the news reached them when they came back");
			reader.setAttached(SkyLetters.FRIEND, friend);
			HermitGunner.deliver(reader);
			check(helper, reader.hasAttached(SkyLetters.FRIEND), "the letter only came once");
		} finally {
			home.getServer().getPlayerList().remove(reader);
		}
		helper.succeed();
	}

	/** A hermit comes to the gun, mends it, loads what they have with whoever's there, and can die of it; and then another writes. */
	@GameTest
	public void aHermitWorksTheGunWithYou(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel(), home = level.getServer().overworld();
		final MinecraftServer server = level.getServer();
		final BlockPos gun = helper.absolutePos(new BlockPos(3, 1, 3));
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(2.0, 1.0, 2.0));
		player.setAttached(SkyLetters.FRIEND, new SkyLetters.Friend("Tamsin Roe", "sea"));
		try {
			falling(server, gun, () -> {
				check(helper, gun.equals(PowersCompat.gunStands(server)), "the gun should be found at %s, not %s", gun, PowersCompat.gunStands(server));
				final PathfinderMob hermit = McaBridge.visitingHermit(level, Vec3.atBottomCenterOf(gun.offset(1, 0, 0)), gun, 16, 1, HermitGunner.TAG,
					id -> home.setAttached(HermitGunner.STAND, new HermitGunner.Stand(id.toString(), "Tamsin Roe", player.getUUID().toString(), HermitGunner.METAL, false)));
				check(helper, hermit != null && HermitGunner.is(hermit) && !StarMuster.mayGo(hermit), "a hermit, who isn't swept up with the rest");
				for (int i = 1; i <= HermitGunner.METAL + 2; i++) {
					HermitGunner.works(level, home.getAttached(HermitGunner.STAND), hermit, gun, i * 400);
				}
				check(helper, home.getAttached(HermitGunner.STAND).metal() == 0, "they should have put in all they had: %s", home.getAttached(HermitGunner.STAND));
				check(helper, !PowersCompat.gunMended(server, 5.0F), "and mended it");
				hermit.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
				if (hermit.isAlive()) {
					hermit.kill(level);
				}
				check(helper, home.getAttached(HermitGunner.STAND).dead(), "it should be known they died");
				HermitGunner.over(level, home.getAttached(HermitGunner.STAND));
				check(helper, !home.hasAttached(HermitGunner.STAND) && !player.hasAttached(SkyLetters.FRIEND), "and nobody writes as them any more");
				hermit.discard();
			});
		} finally {
			home.removeAttached(HermitGunner.STAND);
			server.getPlayerList().remove(player);
		}
		helper.succeed();
	}
}
