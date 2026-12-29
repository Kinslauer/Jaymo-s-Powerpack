package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The ones who come to test you (Andy's picks, 2026-12-24): about every twenty days a warrior of the {@link Solmeri} comes out of
 * the sky to a player with golden arms, wherever they are at home, to see what those arms are worth.
 * <ul>
 * <li>Taken up on it (in talk, or by striking first), they fight as in any duel ({@link SolmereDuel}). A win counts as one over
 * any Solmeri warrior; a loss sets the arms back a step for a day.</li>
 * <li>Turned away, or left waiting, they go unimpressed, and on Solmere it is talked about for a while ({@link #refused}).</li>
 * <li>It is the same one every time (Andy's picks, 2026-12-26: "The same warrior comes back stronger each time and talks about your last
 * fight"): their name and face, what came of it and how much they have trained for it are kept on the player ({@link Rival}).</li>
 * </ul>
 */
public final class SolmereTesters {
	/** Between two of them (ticks), give or take a quarter; how long being turned away is talked about; how soon one who was missed tries again. */
	static final long EVERY = 20 * 24000L, TALKED_OF = 10 * 24000L, MISSED = 24000L;
	/** How long one looks for you, and how long they wait for an answer (ticks). */
	static final int LOOKS = 1200, WAITS = 2400;
	/** They say it from here, stand about this near, and have been left behind further off than this. */
	static final double SAYS_FROM = 5.0, STANDS = 8.0, LEFT = 64.0;

	/** On a player: when the next one comes (game time), and until when it is said on Solmere that they turned one away. */
	static final AttachmentType<Long> NEXT = AttachmentRegistry.create(JaymosPowers.id("solmere_test_next"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());
	static final AttachmentType<Long> REFUSED = AttachmentRegistry.create(JaymosPowers.id("solmere_test_refused"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/**
	 * The one who tests a player: their name and look, how often the two have fought, how much harder they have become for it
	 * ({@link Solmeri#harden}), and what came of the last visit ("" for a first one, or {@link #WON}, {@link #LOST}, {@link #LEFT_IT},
	 * {@link #FOUL}, {@link #NO}, {@link #AWAY}).
	 */
	record Rival(String name, CompoundTag look, int bouts, float harder, String last) {
		static final Codec<Rival> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Rival::name),
			CompoundTag.CODEC.fieldOf("look").forGetter(Rival::look),
			Codec.INT.optionalFieldOf("bouts", 0).forGetter(Rival::bouts),
			Codec.FLOAT.optionalFieldOf("harder", 0.0F).forGetter(Rival::harder),
			Codec.STRING.optionalFieldOf("last", "").forGetter(Rival::last)).apply(i, Rival::new));

		/** The same one, after a visit that ended in {@code last}. */
		Rival after(String last) {
			boolean fought = last.equals(WON) || last.equals(LOST) || last.equals(LEFT_IT);
			return new Rival(this.name, this.look, this.bouts + (fought ? 1 : 0),
				Math.min(HARDEST, this.harder + (last.equals(WON) ? BEATEN : fought ? BEAT_YOU : 0.0F)), last);
		}
	}

	/** What came of a visit: the player won, lost, or ran from the ground; somebody helped them; they said no, or never answered. */
	static final String WON = "won", LOST = "lost", LEFT_IT = "left", FOUL = "foul", NO = "no", AWAY = "away";
	/** How many steps harder they come back after losing to the player and after beating them, and the most. */
	static final float BEATEN = 1.0F, BEAT_YOU = 0.5F, HARDEST = 10.0F;
	/** From this many fights on the two are old friends about it. */
	static final int OLD = 4;

	/** On a player: the one who comes to test them. */
	static final AttachmentType<Rival> RIVAL = AttachmentRegistry.create(JaymosPowers.id("solmere_test_rival"),
		builder -> builder.persistent(Rival.CODEC).copyOnDeath());

	/** One who has come: {@code said} once they have told the player what for. */
	private static final class Tester {
		final PathfinderMob mob;
		long since;
		boolean said;

		Tester(PathfinderMob mob, long since) {
			this.mob = mob;
			this.since = since;
		}
	}

	private static final Map<UUID, Tester> HERE = new HashMap<>();

	private SolmereTesters() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				second(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HERE.clear());
	}

	/** Whether {@code mob} is one of them. */
	static boolean is(Entity mob) {
		return whose(mob) != null;
	}

	private static @Nullable UUID whose(Entity mob) {
		for (Map.Entry<UUID, Tester> e : HERE.entrySet()) {
			if (e.getValue().mob == mob) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Whether {@code npc} has come to test {@code player}. */
	public static boolean visits(ServerPlayer player, LivingEntity npc) {
		return player.getUUID().equals(whose(npc));
	}

	/** Whether they still talk of {@code player} having turned one away. */
	static boolean refused(ServerPlayer player) {
		return player.level().getGameTime() < player.getAttachedOrElse(REFUSED, 0L);
	}

	// ---- coming and going -------------------------------------------------------------------------------------------------

	private static void second(MinecraftServer server) {
		for (Map.Entry<UUID, Tester> e : new ArrayList<>(HERE.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Tester t = e.getValue();
			if (t.mob.isRemoved() || !t.mob.isAlive()) {
				if (t.mob.isDeadOrDying() && player != null) {
					// (killed out here: whoever comes next never met the player)
					player.removeAttached(RIVAL);
				}
				HERE.remove(e.getKey());
			} else if (!SolmereDuel.dueling(t.mob)) {
				waits(e.getKey(), player, t);
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!SolmereArms.strong(player) || HERE.containsKey(player.getUUID())) {
				continue;
			}
			long now = player.level().getGameTime();
			Long next = player.getAttached(NEXT);
			if (next == null || next - now > EVERY * 2) {
				again(player, now);
			} else if (now >= next && athome(player)) {
				come(player);
			}
		}
	}

	private static void again(ServerPlayer player, long now) {
		player.setAttached(NEXT, now + (long)(EVERY * (0.75 + player.getRandom().nextDouble() * 0.5)));
	}

	/** Whether {@code player} can be come to: in the open by day, at home's world, on their feet and in no fight. */
	private static boolean athome(ServerPlayer player) {
		ServerLevel level = player.level();
		return level.dimension() == Level.OVERWORLD && level.isBrightOutside() && player.isAlive() && !player.isSpectator() && !player.isCreative() && !player.isPassenger()
			&& !player.isSleeping() && !Downed.isDowned(player) && level.canSeeSky(player.blockPosition().above())
			&& (player.getLastHurtByMob() == null || player.tickCount - player.getLastHurtByMobTimestamp() > 200);
	}

	/** One comes to {@code player} now; false if there is nowhere to come to. */
	static boolean come(ServerPlayer player) {
		PathfinderMob mob = HERE.containsKey(player.getUUID()) ? null : SolmereThrone.come(player, Solmeri.WARRIOR);
		if (mob == null) {
			return false;
		}
		long now = player.level().getGameTime();
		HERE.put(player.getUUID(), new Tester(mob, now));
		again(player, now);
		Rival rival = player.getAttached(RIVAL);
		if (rival == null) {
			player.setAttached(RIVAL, new Rival(mob.getName().getString(), Solmeri.look(mob), 0, 0.0F, ""));
		} else {
			Solmeri.seenBefore(mob, rival.name(), rival.look());
			Solmeri.harden(mob, rival.harder());
		}
		return true;
	}

	private static void waits(UUID id, @Nullable ServerPlayer player, Tester t) {
		long now = t.mob.level().getGameTime();
		boolean gone = player == null || !player.isAlive() || player.level() != t.mob.level();
		if (!t.said) {
			if (gone || now - t.since > LOOKS) {
				// (they never got to say it: another day)
				leave(id, t);
				if (player != null) {
					player.setAttached(NEXT, player.level().getGameTime() + MISSED);
				}
			}
		} else if (gone || now - t.since > WAITS || player.distanceTo(t.mob) > LEFT) {
			Solmeri.say(t.mob, Solmeri.line(t.mob, "test.tired", 3));
			if (player != null) {
				after(player, AWAY);
				player.setAttached(REFUSED, player.level().getGameTime() + TALKED_OF);
			}
			leave(id, t);
		}
	}

	private static void leave(UUID id, Tester t) {
		HERE.remove(id);
		SolmereThrone.go(t.mob, t.mob.level().getGameTime());
	}

	/** The duel is over, one way or another: home. */
	static void over(PathfinderMob mob) {
		UUID id = whose(mob);
		if (id != null) {
			leave(id, HERE.get(id));
		}
	}

	/** What {@code mob} does with no one to fight, if it is one of them. */
	static boolean leads(ServerLevel level, PathfinderMob mob) {
		UUID id = whose(mob);
		if (id == null) {
			return false;
		}
		Tester t = HERE.get(id);
		if (!(level.getPlayerByUUID(id) instanceof ServerPlayer player)) {
			return true;
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		double d = mob.distanceTo(player);
		if (d > (t.said ? STANDS : SAYS_FROM)) {
			Brawl.flyTo(mob, player);
		} else if (!t.said) {
			t.said = true;
			t.since = level.getGameTime();
			SolmereArms.show(mob, SolmereArms.OUT);
			Solmeri.say(mob, greets(player, mob));
		} else if (Solmeri.aloft(player)) {
			Solmeri.beside(mob, player);
		} else if (!Brawl.flying(mob)) {
			mob.getNavigation().stop();
		}
		return true;
	}

	// ---- the last time ----------------------------------------------------------------------------------------------------

	/** What came of the visit is remembered; how often the two have fought by now. */
	static int after(ServerPlayer player, String last) {
		Rival rival = player.getAttached(RIVAL);
		if (rival == null) {
			return 0;
		}
		Rival now = rival.after(last);
		player.setAttached(RIVAL, now);
		return now.bouts();
	}

	/** What they say as they come down: of the last time, if there was one. */
	private static Component greets(ServerPlayer player, PathfinderMob mob) {
		Rival rival = player.getAttached(RIVAL);
		return rival == null || rival.last().isEmpty() ? Solmeri.line(mob, "test.come", 4) : Solmeri.line(mob, "test.back." + rival.last(), rival.last().equals(WON) || rival.last().equals(LOST) ? 5 : 3);
	}

	private static Component asks(ServerPlayer player, PathfinderMob mob) {
		Rival rival = player.getAttached(RIVAL);
		int bouts = rival == null ? 0 : rival.bouts();
		return bouts == 0 ? Solmeri.line(mob, "test.asks", 3) : bouts < OLD ? Solmeri.line(mob, "test.asks_again", 3)
			: Component.translatable("talk.jaymospowers.solmeri.test.asks_old." + mob.getRandom().nextInt(3), bouts);
	}

	/** What {@code mob} says as the duel ends: {@code won} by the player or not, their {@code bouts}th. */
	static Component ends(PathfinderMob mob, boolean won, int bouts) {
		return bouts > 1 ? Solmeri.line(mob, won ? "test.won_again" : "test.lost_again", 4) : Solmeri.line(mob, won ? "test.won" : "test.lost", 3);
	}

	// ---- the answer -------------------------------------------------------------------------------------------------------

	/** {@code npc}'s talk screen, if it is one of them; {@code player} may not be the one they came to. */
	static boolean talk(ServerPlayer player, PathfinderMob npc) {
		UUID id = whose(npc);
		if (id == null) {
			return false;
		}
		List<Option> options = new ArrayList<>();
		boolean theirs = id.equals(player.getUUID());
		if (theirs) {
			options.add(Option.of("talk.jaymospowers.solmeri.ask.test_why", true, () -> ZFighterNpcs.ask(player, npc, Solmeri.line(npc, "test.why", 3),
				List.of(Option.of("talk.jaymospowers.zfighter.back", true, () -> talk(player, npc))))));
			options.add(Option.of("talk.jaymospowers.solmeri.ask.test_yes", !SolmereDuel.dueling(npc), () -> accept(player, npc)));
			options.add(Option.of("talk.jaymospowers.solmeri.ask.test_no", !SolmereDuel.dueling(npc), () -> refuse(player, npc)));
		}
		ZFighterNpcs.ask(player, npc, theirs ? asks(player, npc) : Solmeri.line(npc, "test.other", 3), options);
		return true;
	}

	static void accept(ServerPlayer player, PathfinderMob npc) {
		if (player.getUUID().equals(whose(npc)) && SolmereDuel.test(player, npc)) {
			Solmeri.say(npc, Solmeri.line(npc, "test.yes", 3));
		}
	}

	static void refuse(ServerPlayer player, PathfinderMob npc) {
		if (player.getUUID().equals(whose(npc)) && !SolmereDuel.dueling(npc)) {
			Solmeri.say(npc, Solmeri.line(npc, "test.no", 4));
			player.setAttached(REFUSED, player.level().getGameTime() + TALKED_OF);
			after(player, NO);
			over(npc);
		}
	}

	/** {@code player} struck {@code victim}: if it is the one who came to test them, that is a yes. */
	static boolean struck(ServerPlayer player, LivingEntity victim) {
		if (!(victim instanceof PathfinderMob mob) || !player.getUUID().equals(whose(mob))) {
			return false;
		}
		accept(player, mob);
		return true;
	}

	/** (For the tests.) The one who has come to {@code player}. */
	static @Nullable PathfinderMob here(ServerPlayer player) {
		Tester t = HERE.get(player.getUUID());
		return t == null ? null : t.mob;
	}
}
