package com.jaymospowers.power.nanite;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The mod's own kinds of damage, each with its own death message ("Steve was eaten by Alex's nanites"). They're data
 * (data/jaymosnanites/damage_type), with tags for how they act (no knockback, past shields, a projectile...).
 */
public final class NanoDamage {
	private NanoDamage() {
	}

	/** A Naniteball's or a nanite arrow's nanites eating at a creature (and a nanite creeper's goo). */
	public static final ResourceKey<DamageType> NANITES = key("nanites");
	/** A Nanite Swarm picking at someone (see mob.NaniteSwarm). */
	public static final ResourceKey<DamageType> NANITE_SWARM = key("nanite_swarm");
	/** A swarm shot's stings (see server.SwarmShotServer). */
	public static final ResourceKey<DamageType> SWARM_STING = key("swarm_sting");
	/** The grapple arm's hand squeezing a hostile mob (see server.YankServer). */
	public static final ResourceKey<DamageType> GRAPPLE_SQUEEZE = key("grapple_squeeze");
	/** A Moss Trap's bite (see nest.MossTrapBlock). */
	public static final ResourceKey<DamageType> MOSS_TRAP = key("moss_trap");
	/** The Unbound's spear: through armour and shields. */
	public static final ResourceKey<DamageType> UNBINDING = key("unbinding");
	/**
	 * Each kind once more, for when someone's to blame: its death message names them ("eaten by Alex's nanites"). (The
	 * game gives a death message the one who did it only if its kind is made for that, the way it has "blew up" and
	 * "was blown up by" as two kinds.)
	 */
	private static final java.util.Map<ResourceKey<DamageType>, ResourceKey<DamageType>> BY = java.util.Map.of(
		NANITES, key("nanites_by"),
		SWARM_STING, key("swarm_sting_by"),
		GRAPPLE_SQUEEZE, key("grapple_squeeze_by"));

	private static ResourceKey<DamageType> key(final String name) {
		return ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
	}

	/** Damage of this kind, done by {@code direct} (what touched them, if anything) for {@code causing} (who's to blame, if anyone). */
	public static DamageSource of(final Level level, final ResourceKey<DamageType> type, final @Nullable Entity direct, final @Nullable Entity causing) {
		final ResourceKey<DamageType> kind = causing != null ? BY.getOrDefault(type, type) : type;
		return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(kind), direct, causing);
	}

	/** Is this damage of that kind (either way: with someone to blame or not)? */
	public static boolean is(final DamageSource source, final ResourceKey<DamageType> type) {
		return source.is(type) || BY.containsKey(type) && source.is(BY.get(type));
	}
}
