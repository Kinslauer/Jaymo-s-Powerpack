package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): the Divine-born live "strictly in the aether kingdoms/ villages. if one is on the overworld there
 * needs to be a reason ... thats technically a fallen angel". So none is born on the Overworld ({@code
 * VillagerHeritage.roll}), but now and then one lives among a village's folk there ({@link #CHANCE}: about one village in
 * forty), each for one of his reasons ({@link #WHY}): cast down for a crime they won't name, fallen from a battle in the
 * sky and unable to find the way back, come down for a mortal love now dead, sent down hunting something that fled the
 * Aether, or set below to watch over a place. Their children, and any Divine-born of the Overworld with no reason of their
 * own, are the children of the fallen.
 * <p>
 * The fallen lose their halo; the hunters and the watchers, who were sent, keep it ({@link #haloed}, drawn by the client's
 * VillagerLooks). The one who fell in the fight walks with a limp ({@link #LIMP}) and carries a scar on the face, no two the
 * same (the client's FallenScar). The reason is never said outright: it
 * shows in hints, asked of their blood or chatting ({@code VillagerHeritage.talkKey}), in what they mutter to themselves
 * ({@link OutOfPlace}), and in their neighbours' gossip ({@code VillagerHeritage.neighbours}). Villagers only: a player
 * who became Divine-born has their own story.
 */
public final class Fallen {
	/** Why one of the Divine-born is on the Overworld. Saved, synced to everyone (the halo is drawn by it). */
	public static final AttachmentType<String> WHY = AttachmentRegistry.create(JaymosKingdoms.id("fallen"),
		builder -> builder.persistent(Codec.STRING).syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));

	public static final String CAST_DOWN = "cast_down", FELL = "fell", LOVE = "love", HUNTING = "hunting", WATCHER = "watcher", CHILD = "child";
	/** The reasons one comes down (a child's is only ever inherited). */
	static final List<String> REASONS = List.of(CAST_DOWN, FELL, LOVE, HUNTING, WATCHER);
	/**
	 * The chance one of a village's folk, first in the world, is one of the Divine-born come down instead, with none of
	 * them already living near ({@link #APART}): with ten-odd grown folk to a village, about one village in forty.
	 */
	static final float CHANCE = 1.0F / 400.0F;
	static final double APART = 96.0;
	/** The one who fell in the fight walks this much slower: a limp. */
	static final double LIMP = -0.15;

	private Fallen() {
	}

	/** Makes sure {@link #WHY} is registered at start-up. */
	static void register() {
		java.util.Objects.requireNonNull(WHY);
	}

	/** Why {@code e} is on the Overworld, or null: not one of the Divine-born there. */
	public static @Nullable String why(Entity e) {
		return e.getAttached(WHY);
	}

	/** Whether {@code e} (one of the Divine-born) wears the halo: all but the fallen and their children. */
	public static boolean haloed(Entity e) {
		String why = why(e);
		return why == null || HUNTING.equals(why) || WATCHER.equals(why);
	}

	/**
	 * {@code villager} first in the world with its heritage settled ({@code fresh}: rolled just now, not inherited or a
	 * haven's): now and then one of the Divine-born come down instead. A Divine-born of the Overworld with no reason is a
	 * child of the fallen. And the one who fell limps.
	 */
	static void settle(LivingEntity villager, ServerLevel level, boolean fresh) {
		boolean below = Stacked.in(villager, Level.OVERWORLD) && !SkyFolk.at(level, villager.blockPosition());
		if (!below || !McaCompat.isMca(villager)) {
			return;
		}
		Heritage.Kind kind = VillagerHeritage.of(villager);
		if (fresh && kind != Heritage.Kind.DIVINE && !villager.isBaby() && villager.getRandom().nextFloat() < CHANCE && noneNear(level, villager)) {
			VillagerHeritage.born(villager, Heritage.Kind.DIVINE, null);
			villager.setAttached(WHY, REASONS.get(villager.getRandom().nextInt(REASONS.size())));
			kind = Heritage.Kind.DIVINE;
		}
		if (kind == Heritage.Kind.DIVINE && why(villager) == null) {
			villager.setAttached(WHY, CHILD);
		}
		AttributeInstance speed = villager.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			Identifier id = JaymosKingdoms.id("fallen_limp");
			if (kind == Heritage.Kind.DIVINE && FELL.equals(why(villager))) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(id, LIMP, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				speed.removeModifier(id);
			}
		}
	}

	private static boolean noneNear(ServerLevel level, LivingEntity villager) {
		return level.getEntitiesOfClass(LivingEntity.class, villager.getBoundingBox().inflate(APART),
			e -> e != villager && VillagerHeritage.of(e) == Heritage.Kind.DIVINE).isEmpty();
	}
}
