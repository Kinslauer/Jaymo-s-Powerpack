package com.jaymospowers.compat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.implant.ImplantKind;
import com.jaymospowers.implant.Implants;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * Ember's Atlas (TysonTheEmber, Ember's Modding License v2.0, downloaded unchanged from Modrinth or CurseForge) is the
 * pack's map (Andy, 2026-12-23: "Build it"). Its minimap keeps the rule ours had (Andy, 2026-12-14: "Yes, eyepiece"):
 * only in creative mode or with the brass eyepiece fitted ({@link ImplantKind#EYEPIECE}). The world map is everyone's.
 * <p>
 * Ember's Atlas decides who gets what from its server rules ({@code config/embersatlas/rules.json}), which can test for a
 * status effect but not a game mode or an implant. So {@link #MAP_SIGHT}, a hidden effect, is kept on whoever should see
 * the minimap, and the rules written here allow the minimap only with it. With Jaymo's Kingdoms the rules also take the
 * minimap, the world map and the markers away while its {@code jaymoskingdoms:unmapped} effect holds (the Cast Out road,
 * Kingdoms' {@code CastOutMap}).
 * <p>
 * The rules are written once per {@link #RULES_VERSION} (a rules file that was already there is kept beside it as
 * {@code rules.json.before-jaymospowers}); after that, edits to the file are left alone until the version goes up.
 */
public final class EmbersAtlasRules {
	/** Ember's Atlas's mod id. */
	public static final String MOD = "embersatlas";
	/** Bump to write the rules again. */
	static final int RULES_VERSION = 1;
	/** The effect is put back this often (ticks) and lasts this long, so it never runs out between. */
	static final int EVERY = 20, LASTS = 60;
	static final String RULES = """
		{
		  "default": { "minimap": "deny" },
		  "overrides": [
		    { "when": { "effect": ["jaymospowers:map_sight"] }, "set": { "minimap": "allow" } }%s
		  ]
		}
		""";
	static final String UNMAPPED = """
		,
		    { "when": { "effect": ["jaymoskingdoms:unmapped"] }, "set": { "minimap": "deny", "world_map": "deny", "waypoints": "deny" } }""";

	public static Holder<MobEffect> MAP_SIGHT;

	private EmbersAtlasRules() {
	}

	/** The effect: does nothing itself, and shows no icon (it's put on with its icon and particles off). */
	static final class MapSight extends MobEffect {
		MapSight() {
			super(MobEffectCategory.BENEFICIAL, 0xC8A96A);
		}
	}

	/** Called from {@code JaymosPowers.onInitialize}. */
	public static void init() {
		MAP_SIGHT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ResourceKey.create(Registries.MOB_EFFECT, JaymosPowers.id("map_sight")),
			new MapSight());
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return;
		}
		writeRules();
		ServerTickEvents.END_SERVER_TICK.register(EmbersAtlasRules::tick);
	}

	/** Whether {@code player} sees Ember's Atlas's minimap: creative mode, or the brass eyepiece. */
	public static boolean sees(ServerPlayer player) {
		return player.isCreative() || Implants.has(player, ImplantKind.EYEPIECE);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (sees(player)) {
				player.addEffect(new MobEffectInstance(MAP_SIGHT, LASTS, 0, true, false, false));
			} else if (player.hasEffect(MAP_SIGHT)) {
				player.removeEffect(MAP_SIGHT);
			}
		}
	}

	private static void writeRules() {
		Path dir = FabricLoader.getInstance().getConfigDir().resolve(MOD);
		Path marker = dir.resolve(".jaymospowers-rules-v" + RULES_VERSION);
		if (Files.exists(marker)) {
			return;
		}
		Path rules = dir.resolve("rules.json");
		try {
			Files.createDirectories(dir);
			if (Files.exists(rules)) {
				Files.move(rules, dir.resolve("rules.json.before-jaymospowers"), StandardCopyOption.REPLACE_EXISTING);
			}
			String text = RULES.formatted(FabricLoader.getInstance().isModLoaded("jaymoskingdoms") ? UNMAPPED : "");
			Files.writeString(rules, text, StandardCharsets.UTF_8);
			Files.writeString(marker, "Jaymo's Powers wrote rules.json (the minimap only in creative or with the brass eyepiece). Delete this file to write it again.\n");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't write Ember's Atlas's rules in {}", dir, e);
		}
	}
}
