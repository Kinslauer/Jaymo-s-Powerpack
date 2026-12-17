package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Banished from a realm for stolen goods found on you (Andy, 2026-12-16: "If they find something missing on you, you should
 * get increased jailtime or even banishment"; his pick p5: "Banished for good, until you get a pardon (forged papers or a
 * fixer)"). {@link StolenGoods} decides it: a big haul, a stolen masterwork, or the third find there.
 * <ul>
 * <li>Banished, you have {@link #GRACE_TICKS} to get out of the realm's land (counted from when you're let out, if you're in
 * its cells). After that, seen in its land by one of its guards, you're hunted there ({@link Theft#banishedInside}); taken
 * out cold, you wake in its cells ({@link HeldBack}), and have your time to leave again.</li>
 * <li>It lasts until you're pardoned: a forged pardon that holds, shown to the guard who sends you off or to one who finds
 * you back inside ({@link ForgedPapers#pardon}; a spotted one is forgery), or a speakeasy's fixer, who gets it lifted for
 * his price ({@link Fixers}).</li>
 * </ul>
 */
final class Banishments {
	/** How long a banished player has to leave the realm's land (ticks). */
	static final long GRACE_TICKS = 20L * 120;
	/** Checked this often (ticks); a guard this near sees a banished player back in the land (blocks). */
	static final int CHECK = 40;
	static final double SEEN_RANGE = 16.0;
	static final int LINES = 3;

	/** On a player: realm → the game time their time to leave runs out. Saved, kept through death. */
	static final AttachmentType<Map<String, Long>> BANISHED = AttachmentRegistry.create(JaymosKingdoms.id("banished"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** "player|realm" for each banished player seen back in a realm's land and told so (until they leave it). */
	private static final Set<String> TOLD = new HashSet<>();

	private Banishments() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Banishments::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TOLD.clear());
	}

	/** Whether {@code player} is banished from realm {@code realm}. */
	static boolean banished(ServerPlayer player, int realm) {
		return player.getAttachedOrElse(BANISHED, Map.of()).containsKey(Integer.toString(realm));
	}

	/**
	 * {@code player} is banished from {@code f} for good, said by {@code guard} (if there is one, who sees a forged pardon
	 * first): they're told, the crier cries it, and they have {@link #GRACE_TICKS} to leave.
	 */
	static void banish(ServerLevel level, ServerPlayer player, Faction f, @Nullable LivingEntity guard) {
		banish(level, player, f, guard, "stolen_goods", GRACE_TICKS, "message.jaymoskingdoms.stolen.banished");
	}

	/**
	 * As {@link #banish(ServerLevel, ServerPlayer, Faction, LivingEntity)}, for {@code cry} ({@code bust.jaymoskingdoms.crime.<cry>},
	 * cried by the crier), with {@code grace} ticks to leave (0: hunted at once) and {@code told} the line they're told
	 * (the realm's name and the minutes). (Andy's pick b2) Out of the cells before the hearing: for good, with no time to go.
	 */
	static void banish(ServerLevel level, ServerPlayer player, Faction f, @Nullable LivingEntity guard, String cry, long grace, String told) {
		if (Wars.enemy(player, f) || Crowns.rules(level.getServer(), f, player.getUUID())) {
			return;
		}
		if (guard != null) {
			int pardon = ForgedPapers.pardon(level, player, guard, f);
			if (pardon == 1) {
				return;
			}
			if (pardon == 2) {
				Theft.commit(player, level, f, Theft.Crime.FORGERY, null, false, List.of(guard));
			}
			Speech.say(level, guard, Component.translatable("stolen.jaymoskingdoms.verdict.banish." + level.getRandom().nextInt(LINES)), Speech.RED, 24.0);
		}
		Map<String, Long> banished = new HashMap<>(player.getAttachedOrElse(BANISHED, Map.of()));
		banished.put(Integer.toString(f.id()), level.getGameTime() + grace);
		player.setAttached(BANISHED, Map.copyOf(banished));
		player.sendSystemMessage(Component.translatable(told, f.name(), grace / 1200L).withStyle(ChatFormatting.DARK_RED));
		TownCrier.verdict(level, f, player, Component.translatable("bust.jaymoskingdoms.crime." + cry), "exile");
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 0.7F);
	}

	/** {@code player}'s banishment from {@code f} is lifted (a pardon, a fixer): they're told. */
	static void lift(ServerPlayer player, Faction f) {
		Map<String, Long> banished = new HashMap<>(player.getAttachedOrElse(BANISHED, Map.of()));
		if (banished.remove(Integer.toString(f.id())) == null) {
			return;
		}
		player.setAttached(BANISHED, Map.copyOf(banished));
		TOLD.remove(player.getUUID() + "|" + f.id());
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.stolen.unbanished", f.name()).withStyle(ChatFormatting.GOLD));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Map<String, Long> banished = player.getAttached(BANISHED);
			if (banished == null || banished.isEmpty() || player.isCreative() || player.isSpectator()) {
				continue;
			}
			if (Busts.jailed(player)) {
				// (in the cells: their time to leave starts when they're let out)
				Map<String, Long> later = new HashMap<>();
				banished.forEach((k, v) -> later.put(k, Math.max(v, now + GRACE_TICKS)));
				player.setAttached(BANISHED, Map.copyOf(later));
				continue;
			}
			if (player.level() != level || !player.isAlive()) {
				continue;
			}
			Faction here = Theft.lawAt(level, player.blockPosition());
			for (Map.Entry<String, Long> e : banished.entrySet()) {
				String told = player.getUUID() + "|" + e.getKey();
				if (here == null || !Integer.toString(here.id()).equals(e.getKey())) {
					TOLD.remove(told);
					continue;
				}
				if (now < e.getValue() || here.fallen()) {
					continue;
				}
				LivingEntity guard = guardNear(level, player, here);
				if (guard == null) {
					continue;
				}
				if (!TOLD.contains(told)) {
					// (seen back: a forged pardon in the pack is shown first)
					int pardon = ForgedPapers.pardon(level, player, guard, here);
					if (pardon == 1) {
						lift(player, here);
						break;
					}
					if (pardon == 2) {
						Theft.commit(player, level, here, Theft.Crime.FORGERY, null, false, List.of(guard));
					}
					TOLD.add(told);
					Speech.say(level, guard, Component.translatable("stolen.jaymoskingdoms.banished_back." + level.getRandom().nextInt(LINES)), Speech.RED, 24.0);
					player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.stolen.banished_back", here.name()).withStyle(ChatFormatting.RED));
				}
				Theft.banishedInside(player, level, here);
			}
		}
	}

	/** One of {@code f}'s guards (folk or MCA) within {@link #SEEN_RANGE} of {@code player} who can see them, or null. */
	private static @Nullable LivingEntity guardNear(ServerLevel level, ServerPlayer player, Faction f) {
		for (Worker w : Workers.near(level, player.getBoundingBox().inflate(SEEN_RANGE), g -> g.isAlive() && g.factionId() == f.id()
			&& (g instanceof Folk folk ? folk.combatant() && !folk.leader() : g.role() == Folk.GUARD))) {
			if (!Downed.isDowned(w.mob()) && w.mob().hasLineOfSight(player)) {
				return w.mob();
			}
		}
		return null;
	}
}
