package com.jaymospowers.power.nanite.pickup;

import com.jaymospowers.core.Carry;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.mixin.NaniteItemEntityAccessor;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Whose a thing lying on the ground is (Andy's nanite pick h1: nanites never draw in, or eat, what a person dropped or
 * owns). Someone's: anything a hand threw down, yours included (you put it there); anything that fell from a living person
 * (a weapon knocked out of a guard's hand, a purse), or from a player as they died, which only their own nanites draw in;
 * anything only someone else may pick up; and anything set down to lie there for good (a keepsake, a quest's find, what a
 * grave was left). What a dead mob, a block or a crate drops is anyone's.
 */
public final class Belongings {
	/** The person a thing on the ground fell from (never one a hand threw: the game keeps that itself). */
	public static final AttachmentType<UUID> FELL_FROM = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "fell_from"), builder -> builder.persistent(UUIDUtil.CODEC));
	/** An age that never runs out: a thing set down to stay (ItemEntity.setUnlimitedLifetime). */
	private static final int FOR_GOOD = -32768;
	/** How far round a new thing its person is looked for (blocks): things fall from right where the person stands. */
	private static final double BY = 0.75;

	private Belongings() {
	}

	public static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && item.getAge() == 0 && !item.hasAttached(FELL_FROM)) {
				final LivingEntity from = from(level, item);
				if (from != null) {
					item.setAttached(FELL_FROM, from.getUUID());
				}
			}
		});
	}

	/**
	 * The person {@code item} just fell from: one standing at exactly its spot, as every drop out of a body is put there
	 * (a block's drop never is). A mob's or a dead villager's leavings are nobody's; a dying player's are still theirs.
	 */
	private static LivingEntity from(final Level level, final ItemEntity item) {
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, item.getBoundingBox().inflate(BY, 2.0, BY))) {
			if (near.getX() == item.getX() && near.getZ() == item.getZ() && Carry.person(near) && (near.isAlive() || near instanceof Player)) {
				return near;
			}
		}
		return null;
	}

	/** Two piles of a kind became one: whoever's the one that's gone was, the pile is now. */
	public static void merged(final ItemEntity into, final ItemEntity gone) {
		final UUID fell = gone.getAttached(FELL_FROM);
		if (fell != null && !into.hasAttached(FELL_FROM)) {
			into.setAttached(FELL_FROM, fell);
		}
		final NaniteItemEntityAccessor pile = (NaniteItemEntityAccessor) into;
		if (pile.jaymospowers$thrower() == null) {
			pile.jaymospowers$setThrower(((NaniteItemEntityAccessor) gone).jaymospowers$thrower());
		}
	}

	/** For a creature that fetches for {@code owner}: {@code item} is free to take, or its owner threw it down themselves. */
	public static boolean freeOrThrownBy(final ItemEntity item, final UUID owner) {
		final NaniteItemEntityAccessor access = (NaniteItemEntityAccessor) item;
		final EntityReference<Entity> thrower = access.jaymospowers$thrower();
		return (thrower == null || thrower.getUUID().equals(owner)) && item.getAge() != FOR_GOOD && othersNot(item, owner);
	}

	/** Not kept for someone other than {@code who}, nor fallen from them. */
	private static boolean othersNot(final ItemEntity item, final UUID who) {
		final UUID only = ((NaniteItemEntityAccessor) item).jaymospowers$target(), from = item.getAttached(FELL_FROM);
		return (only == null || only.equals(who)) && (from == null || from.equals(who));
	}

	/** Whether {@code item} is free for {@code player}'s nanites to take: nobody dropped it, and it's nobody else's. */
	public static boolean free(final ItemEntity item, final Player player) {
		final NaniteItemEntityAccessor access = (NaniteItemEntityAccessor) item;
		return access.jaymospowers$thrower() == null && item.getAge() != FOR_GOOD && othersNot(item, player.getUUID());
	}
}
