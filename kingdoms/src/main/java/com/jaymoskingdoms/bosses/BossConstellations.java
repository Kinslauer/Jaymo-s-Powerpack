package com.jaymoskingdoms.bosses;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.empire.ThroneColossus;
import com.jaymoskingdoms.stars.AstralSeraph;
import com.jaymoskingdoms.stars.NebulaLeviathan;
import com.jaymoskingdoms.stars.SunHerald;
import com.jaymoskingdoms.stars.VoidSovereign;
import com.jaymoskingdoms.titans.FrostTitan;
import com.jaymoskingdoms.titans.MagmaTitan;
import com.jaymoskingdoms.titans.StormTitan;
import com.jaymoskingdoms.titans.TideTitan;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * Each staged boss has a constellation of its own, one of the 88 real ones the night sky already draws
 * ({@code assets/jaymoskingdoms/astronomy/constellations.json}). Killing the boss (dealing it a fair share of the damage, as
 * for its loot, or the last blow) lights that constellation for the player for good: the client draws it every night in
 * the boss's colour, whether or not they have found its stars yet, and the player keeps a small bonus from it while it is
 * lit. The bonus is a plain attribute modifier (a little luck, or a heart more of health), put back on joining and on
 * respawning like the world tier's luck; it never touches being downed. The list of what is lit lives on the player (saved,
 * kept through death) and is synced to them alone.
 * <ul>
 * <li>Storm Titan: Aquila, Zeus's eagle that carried his thunderbolts; +0.5 luck.</li>
 * <li>Frost Titan: Corona Borealis, the northern crown; +2 health.</li>
 * <li>Tide Titan: Cetus, the sea monster; +0.5 luck.</li>
 * <li>Magma Titan: Scorpius, with red Antares at its heart; +2 health.</li>
 * <li>The Ender Dragon: Draco, the dragon; +2 health (lit by {@code empire.Empire} as it falls, for everyone near).</li>
 * <li>Throne Colossus: Hercules, the strong one; +1 armour toughness.</li>
 * <li>Astral Seraph: Cygnus, the swan with its wings spread; +0.5 reach.</li>
 * <li>Nebula Leviathan: Hydra, the longest of them, a serpent; +1 breath under water.</li>
 * <li>Sun Herald: Leo, the sun's own sign in high summer; +2 health.</li>
 * <li>Void Sovereign: Perseus, who cut off the Gorgon's head; +1 attack damage.</li>
 * </ul>
 * (The Celestial Ascent bosses' bonuses are the source's own, from its {@code Constellations}, on our real stars.)
 */
public final class BossConstellations {
	/** What a boss lights: its constellation's id in {@code constellations.json}, the colour it is drawn in, and the bonus. */
	public record Lit(String constellation, int color, Holder<Attribute> attribute, double amount) {
	}

	/** Each boss's constellation, by the boss's entity type id. */
	public static final Map<String, Lit> BY_BOSS = Map.ofEntries(
		Map.entry("jaymoskingdoms:storm_titan", new Lit("aql", StormTitan.COLOR, Attributes.LUCK, 0.5)),
		Map.entry("jaymoskingdoms:frost_titan", new Lit("crb", FrostTitan.COLOR, Attributes.MAX_HEALTH, 2.0)),
		Map.entry("jaymoskingdoms:tide_titan", new Lit("cet", TideTitan.COLOR, Attributes.LUCK, 0.5)),
		Map.entry("jaymoskingdoms:magma_titan", new Lit("sco", MagmaTitan.COLOR, Attributes.MAX_HEALTH, 2.0)),
		Map.entry("minecraft:ender_dragon", new Lit("dra", 0xC77DFF, Attributes.MAX_HEALTH, 2.0)),
		Map.entry("jaymoskingdoms:throne_colossus", new Lit("her", ThroneColossus.COLOR, Attributes.ARMOR_TOUGHNESS, 1.0)),
		Map.entry("jaymoskingdoms:astral_seraph", new Lit("cyg", AstralSeraph.COLOR, Attributes.ENTITY_INTERACTION_RANGE, 0.5)),
		Map.entry("jaymoskingdoms:nebula_leviathan", new Lit("hya", NebulaLeviathan.COLOR, Attributes.OXYGEN_BONUS, 1.0)),
		Map.entry("jaymoskingdoms:sun_herald", new Lit("leo", SunHerald.COLOR, Attributes.MAX_HEALTH, 2.0)),
		Map.entry("jaymoskingdoms:void_sovereign", new Lit("per", VoidSovereign.COLOR, Attributes.ATTACK_DAMAGE, 1.0)));

	/** The entity type ids of the bosses a player has killed, whose constellations are lit for them. */
	public static final AttachmentType<List<String>> LIT = AttachmentRegistry.create(JaymosKingdoms.id("boss_constellations"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	private BossConstellations() {
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> apply(handler.player));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> apply(newPlayer));
	}

	/** The constellation {@code bossType} (an entity type id) lights, or null if it has none. */
	public static @Nullable Lit of(String bossType) {
		return BY_BOSS.get(bossType);
	}

	/** Lights {@code boss}'s constellation for each of {@code players} who hasn't lit it yet. */
	static void lit(ServerLevel level, StagedBoss boss, Collection<ServerPlayer> players) {
		lit(level, BuiltInRegistries.ENTITY_TYPE.getKey(boss.getType()).toString(), players);
	}

	/** Lights the constellation of the boss whose entity type id is {@code type} for each of {@code players} who hasn't yet. */
	public static void lit(ServerLevel level, String type, Collection<ServerPlayer> players) {
		if (of(type) == null) {
			return;
		}
		for (ServerPlayer player : players) {
			List<String> had = player.getAttachedOrElse(LIT, List.of());
			if (had.contains(type)) {
				continue;
			}
			List<String> next = new ArrayList<>(had);
			next.add(type);
			player.setAttached(LIT, List.copyOf(next));
			apply(player);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS,
				1.0F, 1.6F);
		}
	}

	/** Whether {@code player} has lit the constellation of the boss whose entity type id is {@code type} (killed it). */
	public static boolean has(ServerPlayer player, String type) {
		return player.getAttachedOrElse(LIT, List.<String>of()).contains(type);
	}

	/** The modifier id of the bonus from {@code bossType}'s constellation. */
	private static Identifier modifierId(String bossType) {
		return JaymosKingdoms.id("constellation_" + Identifier.parse(bossType).getPath());
	}

	/** Puts the bonuses of {@code player}'s lit constellations on them (modifiers that aren't saved). */
	static void apply(ServerPlayer player) {
		for (String type : player.getAttachedOrElse(LIT, List.<String>of())) {
			Lit lit = of(type);
			AttributeInstance instance = lit == null ? null : player.getAttribute(lit.attribute());
			if (instance != null) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(modifierId(type), lit.amount(), AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}
}
