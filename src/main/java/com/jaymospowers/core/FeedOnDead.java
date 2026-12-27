package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.blood.BleedOut;
import com.jaymospowers.core.blood.BloodBurn;
import com.jaymospowers.core.blood.BloodParticles;
import com.jaymospowers.core.blood.BloodTrail;
import com.jaymospowers.core.blood.CorpseArteries;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tending;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.zfighter.wroth.WrothBlood;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-27): "i need to have the ability to drink from corpses, as their wounds will bleed, or they can cut a limb
 * off and eat that. everyone outside of the wroth and vampires look down on this vehemently, and will think you are a
 * monster or possessed".
 * <ul>
 * <li><b>Drinking.</b> Sneaking, the interact key held on a body lying dead with a wound open ({@link #WOUND}): a gulp a
 * second, out of the blood that body still holds ({@link BleedOut#CORPSE_LEFT}) and then out of the pool beside it. That's
 * the same finite blood a vampire laps and a blood sorcerer draws, so a body drunk dry has none left for them.</li>
 * <li><b>Wounds.</b> A body bleeds from what was open on it as it died, as it did before. One that died whole is opened by a
 * blade, claw or point used on it, or by a part cut off it ({@link #opened}), and only once.</li>
 * <li><b>Eating.</b> Sneaking, the interact key on a severed head or limb, lying there or in your hand: a bite a press.</li>
 * <li><b>Who it's good for.</b> The Wroth-born and vampires (Jaymo's Kingdoms' {@link #OWN}) take it as food and drink. It turns
 * anyone else's stomach, less each time ({@link WrothBlood#offTheDead}).</li>
 * </ul>
 * Who sees it, and what they make of it, is Jaymo's Kingdoms' ({@link #SEEN}). A player's body can be drunk from like any
 * other: nothing it holds is touched, and its limbs still can't be cut off it (Kitchen's rule).
 */
public final class FeedOnDead {
	// ===== the knobs ================================================================================================
	/** The blood in a gulp (stain size: a man holds 3), and the ticks from one gulp or bite to the next. */
	static final float GULP = 0.5F;
	static final int EVERY = 20;
	/** How far from the body its pool can be drunk from (blocks). */
	static final double POOL = 1.6;
	/** Thirst quenched by one unit of blood (a gulp is half of one; a player's whole thirst is 20). */
	static final float WATER = 6.0F;
	/** Food in a bite, and how well it lasts, for one who can live on it and for anyone else. */
	static final int FOOD = 3, FOOD_OTHERS = 2;
	static final float LASTS = 0.6F, LASTS_OTHERS = 0.1F;
	/** The blood in a bite, for a vampire. */
	static final float BITE_BLOOD = 0.25F;
	/** The key counts as still held if it was heard from this lately (ticks: it says so every 4). */
	static final int HELD = 20;
	/** A body rotted this far (Kitchen's stages, 0 to 4: gone dark, or bare to the bone) has no blood left to run. */
	static final int TOO_DARK = 3, TOO_BARE = 1;
	// ================================================================================================================

	/**
	 * On one of Kitchen's dead, synced so the prompt knows: true, a wound is open on it and there may be blood to drink; false,
	 * it's been emptied; absent, it's whole. Saved with the body.
	 */
	public static final AttachmentType<Boolean> WOUND = AttachmentRegistry.create(JaymosPowers.id("corpse_wound_open"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/**
	 * Those besides the Wroth-born whose food this is (Jaymo's Kingdoms adds its vampires, by name): given the player and how much
	 * blood they've just taken, true if it was theirs to take and they've been fed by it. Asked with 0, only whether they're one.
	 */
	public static final List<BiPredicate<ServerPlayer, Float>> OWN = new CopyOnWriteArrayList<>();
	/**
	 * Told of every gulp and bite (Jaymo's Kingdoms, by name): the player, the body or part it came from, "drink" or "eat", the
	 * {@link EntityType} the body was (or null), and whether that was one of the people ({@link Dismember#DISMEMBERABLE}) or a beast.
	 */
	public static final List<Consumer<Object[]>> SEEN = new CopyOnWriteArrayList<>();

	/** Who's feeding: on what (entity id), when they last had some, and when they were last heard from (game time). */
	private static final class Feed {
		final int on;
		long had, heard;

		Feed(int on, long now) {
			this.on = on;
			this.had = now;
			this.heard = now;
		}
	}

	private static final Map<UUID, Feed> FEEDS = new HashMap<>();

	private FeedOnDead() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> FEEDS.clear());
	}

	// ---- the key (InteractShare) ---------------------------------------------------------------------------------------

	/** What the interact key would do here for {@code player}, sneaking, to {@code target}; null if none of this. Both sides. */
	static @Nullable String label(Player player, Entity target) {
		if (!player.isShiftKeyDown()) {
			return null;
		}
		SeveredPart held = partInHand(player);
		if (held != null) {
			// (a limb just cut off is in your hand: it's that you eat, whatever's in front of you)
			return (target instanceof SeveredPart || KitchenCompat.bodyType(target) != null) && eatable(held) ? EAT : null;
		}
		if (target instanceof SeveredPart part) {
			return part.edible() && eatable(part) ? EAT : null;
		}
		return drinkable(player, target) ? DRINK : null;
	}

	/** As {@link #label}, with a block in front of them: the limb in their hand, if they've one. */
	static @Nullable String heldLabel(Player player) {
		SeveredPart held = player.isShiftKeyDown() ? partInHand(player) : null;
		return held != null && eatable(held) ? EAT : null;
	}

	private static final String EAT = "interact.jaymospowers.eat_flesh", DRINK = "interact.jaymospowers.drink_wounds";

	/** The key came down on {@code target}: true if it was for this. */
	static boolean press(ServerPlayer player, Entity target) {
		String label = label(player, target);
		if (label == null) {
			return false;
		}
		if (DRINK.equals(label)) {
			drink(player, target);
			return true;
		}
		SeveredPart held = partInHand(player);
		eat(player, held != null ? held : (SeveredPart) target);
		return true;
	}

	/** The key came down with a limb in hand and a block in front. */
	static boolean pressHeld(ServerPlayer player) {
		if (heldLabel(player) == null) {
			return false;
		}
		eat(player, partInHand(player));
		return true;
	}

	/** The key is still down on {@code target}: what its press began goes on. */
	static boolean hold(ServerPlayer player, Entity target) {
		Feed feed = FEEDS.get(player.getUUID());
		if (feed == null) {
			return false;
		}
		SeveredPart held = partInHand(player);
		Entity on = held != null ? held : target;
		long now = player.level().getGameTime();
		if (feed.on != on.getId() || now < feed.heard || now - feed.heard > HELD) {
			FEEDS.remove(player.getUUID());
			return false;
		}
		feed.heard = now;
		if (on instanceof SeveredPart part) {
			return eat(player, part);
		}
		return drinkable(player, on) && drink(player, on);
	}

	// ---- drinking ------------------------------------------------------------------------------------------------------

	/** Whether {@code player} could drink from {@code corpse}: dead, lying loose, with a wound open and not rotted. Both sides. */
	static boolean drinkable(Player player, Entity corpse) {
		return Boolean.TRUE.equals(corpse.getAttached(WOUND)) && KitchenCompat.liesStill(corpse) && !corpse.isOnFire()
			&& !dried(corpse) && !Carry.isCarrying(player) && !Downed.isDowned(player);
	}

	/** A gulp from {@code corpse}'s wounds, if it's time for one. True while they're at it. */
	static boolean drink(ServerPlayer player, Entity corpse) {
		if (!able(player)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (busy(player, corpse, now)) {
			Tending.drinkAtGround(player);
			return true;
		}
		boolean own = own(player, 0.0F);
		if (!own && KitchenCompat.water(player) >= KitchenCompat.FULL_WATER) {
			return stop(player, "full");
		}
		EntityType<?> type = KitchenCompat.bodyType(corpse);
		float drawn = KitchenCompat.bledOnHook(corpse) ? 0.0F : draw(level, corpse, type, GULP);
		if (drawn <= 0.0F) {
			corpse.setAttached(WOUND, false);
			return stop(player, "dry");
		}
		had(player, corpse, now);
		Tending.drinkAtGround(player);
		if (!own || !own(player, drawn)) {
			WrothBlood.offTheDead(player, Math.max(1, Math.round(WATER * drawn)));
		}
		if (type != null) {
			level.sendParticles(BloodParticles.fleck(BladeBlood.color(corpse, type), 0.8F), corpse.getX(), corpse.getY() + 0.3, corpse.getZ(),
				5, 0.15, 0.08, 0.15, 0.03);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7F, 0.6F);
		seen(player, corpse, "drink", type);
		return true;
	}

	/** Takes up to {@code most} out of {@code corpse}, then out of the pool beside it; how much there was. */
	private static float draw(ServerLevel level, Entity corpse, @Nullable EntityType<?> type, float most) {
		Float left = corpse.getAttached(BleedOut.CORPSE_LEFT);
		float took = left == null ? 0.0F : Mth.clamp(left, 0.0F, most);
		if (took > 0.0F) {
			if (left - took <= 0.01F) {
				corpse.removeAttached(BleedOut.CORPSE_LEFT);
			} else {
				corpse.setAttached(BleedOut.CORPSE_LEFT, left - took);
			}
			if (type != null) {
				// (it goes pale, and its stumps spurt the weaker)
				CorpseArteries.drunk(corpse, took / BleedOut.full(type.getWidth(), type.getHeight()));
			}
		}
		if (most - took > 0.01F) {
			took += BloodTrail.draw(level, corpse.position(), POOL, most - took, most - took, null);
		}
		return took;
	}

	/**
	 * {@code corpse}, that may have died without a wound, has been cut into: it has all its blood to lose. Once only: not one that has
	 * bled already, on the ground or on a hook, nor one with no blood, burned or rotted.
	 */
	public static void opened(Entity corpse) {
		EntityType<?> type = KitchenCompat.bodyType(corpse);
		if (type == null || corpse.hasAttached(WOUND) || corpse.hasAttached(BleedOut.CORPSE_LEFT) || !BladeBlood.bleeds(corpse, type)
			|| BloodBurn.burning(corpse) || dried(corpse) || KitchenCompat.bledOnHook(corpse)) {
			return;
		}
		corpse.setAttached(BleedOut.CORPSE_LEFT, BleedOut.full(type.getWidth(), type.getHeight()));
		corpse.setAttached(WOUND, true);
	}

	/** Whether {@code corpse} has rotted too far to bleed. */
	private static boolean dried(Entity corpse) {
		return KitchenCompat.rotted(corpse, TOO_DARK, TOO_BARE);
	}

	// ---- eating --------------------------------------------------------------------------------------------------------

	/** The severed part dangling from {@code player}'s hand, or null. Both sides. */
	static @Nullable SeveredPart partInHand(Player player) {
		Carry.Carrying hold = player.getAttached(Carry.CARRYING);
		return hold != null && player.level().getEntity(hold.target()) instanceof SeveredPart part && !part.isRemoved() ? part : null;
	}

	/** Whether there's meat on {@code part} (not a skull, nor a limb rotted to the bone). Both sides. */
	private static boolean eatable(SeveredPart part) {
		return part.flesh() && !part.bareBone();
	}

	/** A bite out of {@code part}, if it's time for one. True while they're at it. */
	static boolean eat(ServerPlayer player, SeveredPart part) {
		if (!able(player) || !eatable(part)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (busy(player, part, now)) {
			return true;
		}
		boolean own = own(player, 0.0F);
		if (!own && !player.canEat(false)) {
			return stop(player, "fed");
		}
		EntityType<?> type = part.bodyType();
		had(player, part, now);
		if (own) {
			own(player, BITE_BLOOD);
		} else {
			boolean born = WrothBlood.offTheDead(player, 0);
			player.getFoodData().eat(born ? FOOD : FOOD_OTHERS, born ? LASTS : LASTS_OTHERS);
		}
		// (told before the bite: the last one leaves nothing to look at)
		seen(player, part, "eat", type);
		part.bite(level, player);
		return true;
	}

	// ---- the rest ------------------------------------------------------------------------------------------------------

	private static boolean able(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !Downed.isDowned(player);
	}

	/** Between one mouthful and the next. */
	private static boolean busy(ServerPlayer player, Entity on, long now) {
		Feed feed = FEEDS.get(player.getUUID());
		if (feed == null || now < feed.had || now - feed.had >= EVERY) {
			return false;
		}
		// (a press on something else waits its turn too, and goes on with that)
		if (feed.on != on.getId()) {
			Feed next = new Feed(on.getId(), now);
			next.had = feed.had;
			FEEDS.put(player.getUUID(), next);
		} else {
			feed.heard = now;
		}
		return true;
	}

	private static void had(ServerPlayer player, Entity on, long now) {
		FEEDS.put(player.getUUID(), new Feed(on.getId(), now));
	}

	private static boolean stop(ServerPlayer player, String why) {
		FEEDS.remove(player.getUUID());
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.feed_on_dead." + why).withStyle(ChatFormatting.GRAY));
		return false;
	}

	private static boolean own(ServerPlayer player, float blood) {
		for (BiPredicate<ServerPlayer, Float> one : OWN) {
			try {
				if (one.test(player, blood)) {
					return true;
				}
			} catch (RuntimeException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't tell whether {} lives on blood", player.getName().getString(), e);
			}
		}
		return false;
	}

	private static void seen(ServerPlayer player, Entity from, String how, @Nullable EntityType<?> type) {
		for (Consumer<Object[]> one : SEEN) {
			try {
				one.accept(new Object[] {player, from, how, type, type != null && type.builtInRegistryHolder().is(Dismember.DISMEMBERABLE)});
			} catch (RuntimeException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Nobody could be told what {} is feeding on", player.getName().getString(), e);
			}
		}
	}
}
