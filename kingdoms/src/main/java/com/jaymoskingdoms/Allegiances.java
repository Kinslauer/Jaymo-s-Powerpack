package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Who someone serves, for the line under their name in Jade's panel ({@link JadeNpcServe}). Andy (2026-12-18), on the guards
 * who mugged him: "who is this faction?" His pick r5: "Guard of the fief of X", "Archer of X", "X's camp", "Serves no
 * realm", "Fallen realm", shown only once you've seen their colours or been told, like names ({@link Introductions}).
 * <ul>
 * <li>You know a realm's (or a camp's) colours once you've been in its land or camp, or seen one of its guards close
 * ({@link #SEEN_NEAR}, in plain sight: a guard wears his realm's colours), and you keep them ({@link #KNOWN}).</li>
 * <li>Introduced to someone, you know whom they serve: they told you.</li>
 * <li>A guard of no realm wears no one's colours: seen close, or known, he "Serves no realm".</li>
 * </ul>
 */
public final class Allegiances {
	/** The realms and camps whose colours a player knows (faction ids). */
	static final AttachmentType<List<Integer>> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("known_colours"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath());
	/** A guard this near, in plain sight, shows you his colours (blocks); looked for this often (ticks). */
	static final double SEEN_NEAR = 8.0;
	static final int EVERY = 40;

	private Allegiances() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Allegiances::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			ServerLevel level = player.level();
			Faction here = Factions.around(server, level, player.blockPosition(), Villages.VILLAGE_RADIUS);
			if (here != null) {
				// (in their land or camp: their banners, their colours on everyone)
				learn(player, here.id());
			}
			for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SEEN_NEAR),
				m -> m.isAlive() && Downed.isGuard(m) && m instanceof Worker w && w.factionId() >= 0 && player.hasLineOfSight(m))) {
				learn(player, ((Worker) m).factionId());
			}
		}
	}

	/** {@code player} knows faction {@code id}'s colours now. */
	static void learn(ServerPlayer player, int id) {
		List<Integer> known = player.getAttachedOrElse(KNOWN, List.of());
		if (known.contains(id)) {
			return;
		}
		List<Integer> more = new ArrayList<>(known);
		more.add(id);
		player.setAttached(KNOWN, more);
	}

	static boolean knows(ServerPlayer player, int id) {
		return player.getAttachedOrElse(KNOWN, List.of()).contains(id);
	}

	/** The faction {@code e} serves (a realm, a village, a camp), or -1. */
	static int factionOf(LivingEntity e) {
		if (e instanceof Worker w && w.factionId() >= 0) {
			return w.factionId();
		}
		Illagers.Tag tag = Illagers.tag(e);
		return tag != null ? tag.camp() : -1;
	}

	/** What {@code viewer} can tell of whom {@code e} serves, or null: nothing to tell, or nothing they know. */
	static @Nullable Component line(ServerPlayer viewer, LivingEntity e) {
		if (!(viewer.level() instanceof ServerLevel level) || !e.isAlive() || e.isBaby() || !Temperaments.humanoid(e)) {
			return null;
		}
		boolean told = Introductions.knows(viewer, e);
		boolean guard = Downed.isGuard(e);
		boolean archer = guard && archer(e);
		int id = factionOf(e);
		Faction f = id >= 0 ? Factions.get(level.getServer(), id) : null;
		if (f == null) {
			// (a guard of no realm: no colours to see on him)
			return guard && (told || e.distanceTo(viewer) <= SEEN_NEAR) ? Component.translatable("serves.jaymoskingdoms.none") : null;
		}
		if (!told && !knows(viewer, f.id())) {
			return null;
		}
		if (f.fallen()) {
			return Component.translatable("serves.jaymoskingdoms.fallen", f.name());
		}
		if (f.type() == FactionType.BARBARIAN) {
			return Component.translatable("serves.jaymoskingdoms.camp", f.name());
		}
		if (!guard) {
			// (a realm's townsfolk serve it too, but say nothing of it)
			return null;
		}
		String rank = archer ? "archer" : "guard";
		String of = switch (f.type()) {
			case FIEFDOM -> "fief";
			case KINGDOM -> "kingdom";
			default -> "village";
		};
		return Component.translatable("serves.jaymoskingdoms." + rank + "." + of, f.name());
	}

	private static boolean archer(LivingEntity e) {
		if (e instanceof Worker w && w.role() == Folk.ARCHER) {
			return true;
		}
		return e instanceof Villager v
			&& BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath().equals("archer");
	}
}
