package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.Holder;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * Who the drowned were. Andy (2027-01-01): "Our drowned should have various outfits that our sea faring MCA would, as they
 * are the ones who would have drowned." The first time a grown drowned of the present day stands in a world, what it
 * drowned in is written on it: the slops of a {@link Role seaman, a fisher, a whaler, a pirate}, now and then a captain's
 * coat and hat, likelier by the water it's in (fishers in rivers and marshes, whalers in the cold and deep, pirates in
 * warm seas). About one in four ({@link #PLAIN}) has been down too long to tell. Saved and synced, so it keeps its clothes;
 * client/DrownedCrewSkins draws them (kingdoms/tools/gen_drowned_crews.py made them from our sailors' own).
 */
public final class DrownedCrews {
	/** How many are the plain old drowned, nobody's crew. */
	static final float PLAIN = 0.25F;
	/** Skins of each role (gen_drowned_crews.py's COUNT). */
	public static final int COUNT = 12;

	/** What it was, in the order of gen_drowned_crews.py's ROLES, and how likely in open sea, fresh water, cold or deep sea and warm sea. */
	public enum Role {
		SEAMAN(40, 14, 30, 30), FISHER(18, 70, 10, 20), WHALER(14, 0, 42, 4), PIRATE(22, 12, 12, 40), CAPTAIN(6, 2, 6, 6);

		public final String id = this.name().toLowerCase(java.util.Locale.ROOT);
		final int[] weights;

		Role(int sea, int fresh, int cold, int warm) {
			this.weights = new int[] {sea, fresh, cold, warm};
		}
	}

	static final int SEA = 0, FRESH = 1, COLD = 2, WARM = 3;

	/** On a drowned: 0 plain, else {@code 1 + role * COUNT + skin}. Saved, synced to everyone. */
	public static final AttachmentType<Integer> WORE = AttachmentRegistry.create(JaymosKingdoms.id("drowned_crew"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private DrownedCrews() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(DrownedCrews::loaded);
	}

	private static void loaded(Entity entity, ServerLevel level) {
		if (!(entity instanceof Drowned drowned) || drowned.isBaby() || drowned.hasAttached(WORE) || level.dimension() == RisenLooks.FUTURE) {
			return;
		}
		RandomSource random = level.getRandom();
		if (random.nextFloat() < PLAIN) {
			drowned.setAttached(WORE, 0);
		} else {
			dress(drowned, pick(water(level.getBiome(drowned.blockPosition())), random));
		}
	}

	/** Puts {@code drowned} in {@code role}'s clothes, any of them. */
	public static void dress(Drowned drowned, Role role) {
		dress(drowned, role, drowned.level().getRandom().nextInt(COUNT));
	}

	/** Puts {@code drowned} in {@code role}'s clothes number {@code skin}. */
	public static void dress(Drowned drowned, Role role, int skin) {
		drowned.setAttached(WORE, 1 + role.ordinal() * COUNT + Math.floorMod(skin, COUNT));
	}

	/** What {@code wore} was, or null for a plain one. */
	public static @Nullable Role role(@Nullable Integer wore) {
		int at = wore == null ? -1 : (wore - 1) / COUNT;
		return wore == null || wore <= 0 || at >= Role.values().length ? null : Role.values()[at];
	}

	/** Which water it is: fresh, cold or deep, warm, or plain open sea. */
	static int water(Holder<Biome> biome) {
		if (biome.is(ConventionalBiomeTags.IS_RIVER) || biome.is(ConventionalBiomeTags.IS_SWAMP)) {
			return FRESH;
		}
		if (biome.is(ConventionalBiomeTags.IS_AQUATIC_ICY) || biome.is(ConventionalBiomeTags.IS_DEEP_OCEAN)) {
			return COLD;
		}
		if (biome.is(ConventionalBiomeTags.IS_OCEAN) && biome.value().getBaseTemperature() > 0.5F
			|| biome.is(ConventionalBiomeTags.IS_BEACH) && biome.value().getBaseTemperature() >= 0.8F) {
			return WARM;
		}
		return SEA;
	}

	static Role pick(int water, RandomSource random) {
		int all = 0;
		for (Role role : Role.values()) {
			all += role.weights[water];
		}
		int roll = random.nextInt(all);
		for (Role role : Role.values()) {
			roll -= role.weights[water];
			if (roll < 0) {
				return role;
			}
		}
		return Role.SEAMAN;
	}
}
