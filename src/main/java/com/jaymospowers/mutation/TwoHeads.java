package com.jaymospowers.mutation;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;

/**
 * Andy (2026-12-16): the conjoined twin riding a zombie's shoulder was "supposed to look like two headed zombies, can you
 * just make two headed zombies?". A zombie, husk or drowned that would have had a twin has a second head of its own
 * instead (villagers keep their baby twin, {@link ConjoinedTwins}): one mob, no rider, drawn by the client
 * ({@code TwoHeadLayer}) from the zombie's own head texture.
 * <p>
 * Andy's picks: 1 in {@value #CHANCE} grown zombies, husks and drowned that spawn naturally; where it sits (either shoulder,
 * or snug beside the main head), its size (whole, 80%, half) and how it moves (looks about on its own, or follows the main
 * head a beat late) are rolled per zombie and kept in {@link #STYLE}; it has {@link #HEALTH} more health and notices from
 * {@link #SIGHT} further off. Its body keeps the head after death (the corpse's saved look carries the attachment).
 * Zombie twins already riding in older worlds go away when they load, and their carrier gets the second head.
 */
public final class TwoHeads {
	/** One in this many grown zombies, husks and drowned that spawn naturally has a second head. */
	public static final int CHANCE = 50;
	/** Extra health (a share of its base) and extra sight (a share of its follow range). */
	static final double HEALTH = 0.2, SIGHT = 0.25;

	/** Where the head sits: on the left or right shoulder, or snug beside the main head on its left or right. */
	public static final int LEFT_SHOULDER = 0, RIGHT_SHOULDER = 1, BESIDE_LEFT = 2, BESIDE_RIGHT = 3, PLACES = 4;
	/** Its size, as a share of the main head's. */
	public static final float[] SIZES = {1.0F, 0.8F, 0.5F};
	/** How it moves: looking about on its own, or following the main head a beat late. */
	public static final int OWN_LOOK = 0, FOLLOWS = 1, MOVES = 2;

	/**
	 * The second head, stored on the zombie (synced, so every client draws it, and saved, so it lasts and a corpse keeps
	 * it): place + {@link #PLACES} * size + {@link #PLACES} * sizes * move.
	 */
	public static final AttachmentType<Integer> STYLE = AttachmentRegistry.create(JaymosPowers.id("two_heads"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final Identifier HEALTH_ID = JaymosPowers.id("two_heads_health"), SIGHT_ID = JaymosPowers.id("two_heads_sight");

	/** Twin carriers that loaded this tick, turned into two-headed zombies at the end of it (their riders load with them). */
	private static final List<Zombie> OLD_TWINS = new ArrayList<>();

	private TwoHeads() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Zombie zombie && zombie.hasAttached(ConjoinedTwins.CONJOINED_TWIN)) {
				OLD_TWINS.add(zombie);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (OLD_TWINS.isEmpty()) {
				return;
			}
			List<Zombie> loaded = new ArrayList<>(OLD_TWINS);
			OLD_TWINS.clear();
			for (Zombie zombie : loaded) {
				replaceTwin(zombie);
			}
		});
	}

	/** A naturally spawned grown zombie's roll for a second head (in place of a twin). */
	static void roll(Zombie zombie, RandomSource random) {
		if (!zombie.isBaby() && random.nextInt(CHANCE) == 0) {
			give(zombie, random);
		}
	}

	/** A zombie from an older world with a twin on its shoulder: the twin goes, and the zombie grows its second head. */
	private static void replaceTwin(Zombie zombie) {
		if (zombie.isRemoved()) {
			return;
		}
		Entity twin = ConjoinedTwins.getConjoinedTwin(zombie);
		if (twin instanceof Zombie) {
			twin.discard();
		}
		zombie.removeAttached(ConjoinedTwins.CONJOINED_TWIN);
		if (!zombie.isBaby() && !has(zombie)) {
			give(zombie, zombie.getRandom());
		}
	}

	/** Gives {@code zombie} a second head of a rolled style, with its extra health (topped up) and sight. */
	public static void give(Zombie zombie, RandomSource random) {
		int place = random.nextInt(PLACES), size = random.nextInt(SIZES.length), move = random.nextInt(MOVES);
		zombie.setAttached(STYLE, place + PLACES * (size + SIZES.length * move));
		modify(zombie, Attributes.MAX_HEALTH, HEALTH_ID, HEALTH);
		modify(zombie, Attributes.FOLLOW_RANGE, SIGHT_ID, SIGHT);
		zombie.setHealth(zombie.getMaxHealth());
	}

	public static boolean has(Entity entity) {
		return entity.hasAttached(STYLE);
	}

	/** Where {@code style}'s head sits ({@link #LEFT_SHOULDER} and so on). */
	public static int place(int style) {
		return Math.floorMod(style, PLACES);
	}

	/** {@code style}'s head's size, a share of the main head's. */
	public static float size(int style) {
		return SIZES[Math.floorMod(style / PLACES, SIZES.length)];
	}

	/** How {@code style}'s head moves ({@link #OWN_LOOK} or {@link #FOLLOWS}). */
	public static int move(int style) {
		return Math.floorMod(style / (PLACES * SIZES.length), MOVES);
	}

	private static void modify(Zombie zombie, Holder<Attribute> attribute, Identifier id, double amount) {
		AttributeInstance instance = zombie.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}
}
