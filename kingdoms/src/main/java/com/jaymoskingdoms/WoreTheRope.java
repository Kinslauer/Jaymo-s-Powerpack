package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Those who understand about the camps (Andy's story picks, 2026-12-25).
 * <ul>
 * <li><b>Others who wore the rope.</b> A captive someone freed ({@link #TAG}), and one in {@link #TAKEN_ONE_IN} townsfolk who
 * was taken years back, know one who got away when they see them ({@link #kin}). They say so once, and there's a bed at theirs
 * for the night if they have one ({@link Lodging}); asked again, they always have room.</li>
 * <li><b>Guards who ask which camp.</b> A realm's guard who sees the marks, or has heard, asks where they were held. Tell him
 * and the realm marches on it within the day ({@link CallForHelp#march}), with you or without you. Not while the escape is fresh
 * enough to tell at home ({@link TakenHome#covers}): then it's told, believed and answered there.</li>
 * </ul>
 */
final class WoreTheRope {
	/** On a villager who was once held in a camp's chains. */
	static final String TAG = "jaymoskingdoms.wore_the_rope";
	// ---- tuning ----
	/** One in this many townsfolk was taken, long ago, and came back. */
	static final int TAKEN_ONE_IN = 16;
	/** The hearts it warms them by to meet another. */
	static final int HEARTS = 10;
	/** Lines for each. */
	static final int LINES = 3;
	/** How often a guard near may ask, how near (blocks), and how long before any guard asks again (ticks). */
	static final int ASK_EVERY = 40;
	static final double ASK_NEAR = 4.5;
	static final long ASK_AGAIN = 24000L;

	/** The key in a villager's {@link Recollections.Bearing#talks} for having said it. */
	private static final String SAID = "story/fellow";
	/** Player → when a guard last asked. */
	private static final Map<UUID, Long> ASKED = new HashMap<>();

	private WoreTheRope() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WoreTheRope::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ASKED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ASKED.clear());
	}

	// ---- others who wore it --------------------------------------------------------------------------------------------

	/** {@code who} was once held in a camp: freed by someone, or taken long ago. */
	static boolean wore(LivingEntity who) {
		return who.entityTags().contains(TAG) || who instanceof Villager v && !v.isBaby() && McaCompat.isMca(v)
			&& Math.floorMod(v.getUUID().hashCode(), TAKEN_ONE_IN) == 0;
	}

	/** {@code who} and {@code player} both got out of a camp, and {@code who} can tell. */
	static boolean kin(LivingEntity who, ServerPlayer player) {
		return !player.getAttachedOrElse(RopeMarks.ESCAPED, List.of()).isEmpty() && wore(who) && !Identities.hiddenFrom(player, who);
	}

	/** {@code who} has yet to say so to {@code player}. */
	static boolean hasWord(LivingEntity who, ServerPlayer player) {
		return kin(who, player) && !Recollections.bearingOf(who, player).talks().containsKey(SAID);
	}

	/** {@code who} says so, if they've yet to: and there's a bed at theirs tonight, if they have a home. False if there was nothing to say. */
	static boolean speak(ServerLevel level, ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || !hasWord(who, player)) {
			return false;
		}
		boolean bed = McaCompat.home(v).isPresent();
		Component words = Component.translatable("story.jaymoskingdoms.fellow." + (bed ? "bed." : "word.") + v.getRandom().nextInt(LINES));
		if (Mentions.again(player, words)) {
			return false;
		}
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.sayTo(level, v, player, words, Speech.WHITE);
		PlayerStory.tell(who, player, SAID);
		McaCompat.hearts(v, player, HEARTS);
		if (bed) {
			Lodging.guest(level, player, v);
		}
		Mentions.made(level, v, player, words);
		return true;
	}

	// ---- guards who ask --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % ASK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<Integer> camps = player.getAttachedOrElse(RopeMarks.ESCAPED, List.of());
			ServerLevel level = player.level();
			Long last = ASKED.get(player.getUUID());
			long now = level.getGameTime();
			if (camps.isEmpty() || !player.isAlive() || player.isSpectator() || player.isSprinting() || level != Factions.level(server)
				|| last != null && now - last < ASK_AGAIN && now >= last || Conversations.busy(player) || Menus.asking(player) || Handshakes.awaited(player)) {
				continue;
			}
			// (the last one they got away from: the one the marks are from)
			int camp = camps.getLast();
			if (TakenHome.covers(player, camp)) {
				// (fresh from it: telling it at home, and the raid that can come of it, is TakenHome's)
				continue;
			}
			for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(ASK_NEAR), m -> m instanceof Worker w && w.role() == Folk.GUARD
				&& StoryRemarks.speaks(m, player))) {
				Faction realm = Factions.get(server, ((Worker)m).factionId());
				if (realm != null && (RopeMarks.shows(player) || heard(player, m)) && !Identities.hiddenFrom(player, m)
					&& CallForHelp.mayMarch(server, player, camp, realm) && Mentions.turn(level, m, player)) {
					ASKED.put(player.getUUID(), now);
					ask(level, player, m, camp, realm.id());
					break;
				}
			}
		}
	}

	private static boolean heard(ServerPlayer player, Mob guard) {
		PlayerStory.Step step = PlayerStory.knows(player, guard, PlayerStory.Kind.ESCAPE);
		return step == PlayerStory.Step.THERE || step == PlayerStory.Step.HEARD;
	}

	/** "Which camp?": tell him, and his realm marches on it; or keep it to yourself, and he leaves it for a day. */
	private static void ask(ServerLevel level, ServerPlayer player, Mob guard, int camp, int realm) {
		String k = "story.jaymoskingdoms.guard.";
		Component words = Component.translatable(k + "ask." + guard.getRandom().nextInt(LINES));
		Mentions.made(level, guard, player, words);
		Menus.ask(player, guard, words, List.of(
			Menus.Choice.of(Component.translatable(k + "tell"), p -> {
				Faction f = Factions.get(level.getServer(), realm);
				if (f != null && guard.isAlive()) {
					CallForHelp.march(level, p, camp, f);
					answer(level, guard, p, k + "told.");
				}
			}),
			Menus.Choice.of(Component.translatable(k + "keep"), p -> answer(level, guard, p, k + "kept."))));
	}

	private static void answer(ServerLevel level, Mob guard, @Nullable ServerPlayer player, String key) {
		if (guard.isAlive()) {
			Speech.tell(level, guard, player, Component.translatable(key + guard.getRandom().nextInt(LINES)), Speech.WHITE);
		}
	}
}
