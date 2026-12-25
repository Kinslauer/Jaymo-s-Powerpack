package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the Solmeri scouts say to one of the blood they find left for dead (Andy, 2026-12-25; Powers' {@code SolmereScouts} has
 * who comes, when, and the flight home). A story scene ({@link StoryScenes}) for each of the three kinds, since the city-born, the
 * island-born and the blood that stayed are three different things to find in a field: who they are, how they found you, what
 * Solmere is, as you ask, and then whether you come.
 */
public final class SolmeriScouts {
	/** The kinds, as the scenes' files and Powers name them. */
	static final String CITY = "city", ISLES = "isles", STAYED = "stayed";
	private static final String SCENE = "solmeri_scouts_";

	private static @Nullable Method answered;
	private static boolean looked;

	private SolmeriScouts() {
	}

	static void register() {
		StoryScenes.outcome("solmeri_scouts.yes", (player, playing) -> answer(player, true));
		StoryScenes.outcome("solmeri_scouts.no", (player, playing) -> answer(player, false));
	}

	/** Called by Powers (reflection): which kind of the blood {@code player} is. */
	public static String kind(Player player) {
		HeritageVariants.Variant v = HeritageVariants.of(player);
		return v == HeritageVariants.Variant.ISLANDBORN ? ISLES : v == HeritageVariants.Variant.STAYEDBLOOD ? STAYED : CITY;
	}

	/** Called by Powers (reflection): the scout whose eyes are at {@code eyes} speaks to {@code player}; false if it can't be played now. */
	public static boolean talk(ServerPlayer player, Vec3 eyes) {
		return StoryScenes.play(player, SCENE + kind(player), eyes);
	}

	/** Called by Powers (reflection): whether {@code player} is still in a scene. */
	public static boolean talking(ServerPlayer player) {
		return StoryScenes.playing(player);
	}

	/** Powers is told; what the scouts left behind is what comes back. */
	private static List<Component> answer(ServerPlayer player, boolean yes) {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					answered = Class.forName("com.jaymospowers.power.zfighter.solmere.SolmereScouts").getMethod("answered", ServerPlayer.class, boolean.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Powers has no Solmeri scouts to tell ({})", e.toString());
				}
			}
		}
		if (answered == null) {
			return List.of();
		}
		try {
			if (answered.invoke(null, player, yes) instanceof List<?> given) {
				return given.stream().filter(Component.class::isInstance).map(Component.class::cast).toList();
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The Solmeri scouts couldn't be told", e);
		}
		return List.of();
	}
}
