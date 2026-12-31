package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Conversations;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mentions;
import com.jaymoskingdoms.Outlaws;
import com.jaymoskingdoms.Recollections;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.monsters.Sightings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-21): "vipers are often around the desert village and kingdoms, they should warn and complain and place bounties
 * for them." The desert's folk mind the snakes the pack's animal mods put round them ({@link #is}; "vipers" to them, whatever
 * the mod calls them):
 * <ul>
 * <li>one near a villager and you is called out ({@link #warn}), and "Seen any about?" points to it ({@link Replies});</li>
 * <li>they grumble about them in small talk ({@link SmallTalk}, topic {@link #TOPIC});</li>
 * <li>a desert town's board gets a bounty on them ({@link TownNotices}), likelier with one about.</li>
 * </ul>
 * With no such mod in the game, none of it happens.
 */
public final class Vipers {
	/** The slay quest's target ({@link Quests#matches}), and the small talk's topic. */
	public static final String TARGET = "*viper", TOPIC = "vipers";
	/** How often the desert's players are looked round for one (ticks), and how long before anyone warns that player again. */
	static final int LOOK_EVERY = 40;
	static final long WARN_GAP = 20L * 90;
	/** A viper this near you is warned of (blocks), by a villager this near you. */
	static final double VIPER_NEAR = 12.0, WARNER_NEAR = 12.0;
	/** How far off one still makes the town's folk talk and post bounties (blocks). */
	public static final double ABOUT = 48.0;
	/** Wordings of the warning. */
	private static final int WARN_LINES = 4;

	private static final Map<UUID, Long> WARNED = new HashMap<>();
	private static @Nullable Boolean any;

	private Vipers() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Vipers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WARNED.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WARNED.remove(handler.player.getUUID()));
	}

	/** An animal mod's biting snake (Kingdoms' own beasts with a snake's name are something else). */
	public static boolean is(Entity e) {
		return is(e.getType());
	}

	private static boolean is(EntityType<?> type) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		String path = id.getPath();
		return !id.getNamespace().equals(JaymosKingdoms.MOD_ID) && !id.getNamespace().equals("minecraft")
			&& (path.contains("snake") || path.contains("viper") || path.contains("cobra") || path.contains("adder"));
	}

	/** Whether the game has any at all. */
	public static boolean any() {
		if (any == null) {
			any = BuiltInRegistries.ENTITY_TYPE.stream().anyMatch(Vipers::is);
		}
		return any;
	}

	/** {@code e} is in the desert, in a game with vipers in it. */
	public static boolean country(Entity e) {
		return any() && e.level().getBiome(e.blockPosition()).is(ConventionalBiomeTags.IS_DESERT);
	}

	/** The nearest viper to {@code e} within {@code range} blocks, or null. */
	public static @Nullable LivingEntity nearest(Entity e, double range) {
		LivingEntity nearest = null;
		double best = range * range;
		for (LivingEntity viper : e.level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(range), v -> v.isAlive() && is(v))) {
			double d = viper.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = viper;
			}
		}
		return nearest;
	}

	/** What folk call one. */
	public static Component name() {
		return Component.translatable("vipers.jaymoskingdoms.name");
	}

	private static void tick(MinecraftServer server) {
		if (!any()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((server.getTickCount() + player.getId()) % LOOK_EVERY != 0 || !player.isAlive() || player.isSpectator()) {
				continue;
			}
			long now = player.level().getGameTime();
			Long last = WARNED.get(player.getUUID());
			if ((last == null || now - last >= WARN_GAP || now < last) && country(player) && warn(player.level(), player)) {
				WARNED.put(player.getUUID(), now);
			}
		}
	}

	/** Someone by {@code player} who can see a viper near them calls it out; whether anyone did. */
	private static boolean warn(ServerLevel level, ServerPlayer player) {
		LivingEntity viper = nearest(player, VIPER_NEAR);
		if (viper == null) {
			return false;
		}
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WARNER_NEAR),
			v -> v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && !Outlaws.is(v) && v.hasLineOfSight(viper) && v.hasLineOfSight(player));
		for (Villager v : folk) {
			// (one thing at a time: Mentions)
			if (Conversations.busy(v) || !Mentions.turn(level, v, player)) {
				continue;
			}
			v.getLookControl().setLookAt(viper, 30.0F, 30.0F);
			Speech.sayTo(level, v, player, Component.translatable("vipers.jaymoskingdoms.warn." + v.getRandom().nextInt(WARN_LINES),
				Recollections.nameTo(player, v), Sightings.direction(player.blockPosition(), viper.blockPosition())), Speech.WHITE);
			Mentions.made(level, v, player);
			return true;
		}
		return false;
	}
}
