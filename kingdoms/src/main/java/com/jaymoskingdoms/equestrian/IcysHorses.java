package com.jaymoskingdoms.equestrian;

import icy.betterhorses.net.BhConfig;
import icy.betterhorses.net.BhFeature;
import icy.betterhorses.net.HorseBreed;
import icy.betterhorses.net.HorseTracker;
import icy.betterhorses.net.IHorseData;
import icy.betterhorses.net.ModItems;
import icy.betterhorses.net.entity.BhBreedHorse;
import icy.betterhorses.net.inventory.GearSlot;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.entity.animal.equine.Mule;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Bridge to Icy's Better Horses (Bare Minimum License; shipped untouched in the pack).
 * Icy's supplies the 15 sculpted breed horse models, two-player riding, first-person horse fade, hoof dust,
 * leaf passthrough, and hitched carts; Kingdoms' own Equestrian system owns all horse gameplay (breeds, stats,
 * gaits, stamina, bond, tack, herd orders, whistle, revival, and riding extras). Loaded only when {@link Equestrian#ICY}.
 */
public final class IcysHorses {
	/** Icy features kept on beside Kingdoms' own horse system. */
	private static final Set<BhFeature> KEPT_FEATURES = Set.of(
		BhFeature.MULTI_RIDING,
		BhFeature.TRANSPARENT_HORSES,
		BhFeature.HOOF_DUST,
		BhFeature.LEAF_PASSTHROUGH,
		BhFeature.CART_PICKUP,
		BhFeature.PLOUGH_FOLIAGE,
		BhFeature.PLOUGH_CROPS
	);
	private static boolean configuring;

	private IcysHorses() {
	}

	/** Enforces Icy's config so only the kept extras run and Icy's own horse systems stay off. */
	public static void configure() {
		if (configuring) {
			return;
		}
		configuring = true;
		try {
			Map<BhFeature, Boolean> features = new EnumMap<>(BhFeature.class);
			for (BhFeature feature : BhFeature.values()) {
				features.put(feature, KEPT_FEATURES.contains(feature));
			}
			BhConfig.apply(features, BhConfig.tuningView());
			BhConfig.applyAbilities(false, false, Map.of());
		} finally {
			configuring = false;
		}
	}

	/** Whether {@code e} is one of Icy's 15 breed horses (drawn by Icy's sculpted breed models). */
	public static boolean isIcy(@Nullable Entity e) {
		return e instanceof BhBreedHorse;
	}

	/** Whether {@code horse} currently pulls one of Icy's carts. */
	public static boolean hasCart(@Nullable AbstractHorse horse) {
		return horse != null && data(horse).bh_hasCartGear();
	}

	/** Icy's own coat display name for a breed horse, or null for non-Icy horses. */
	public static @Nullable Component coatName(@Nullable AbstractHorse horse) {
		if (horse instanceof BhBreedHorse breedHorse) {
			return breedHorse.bhCoatSet().displayName(breedHorse.bhCoat());
		}
		return null;
	}

	/**
	 * Hitches Icy's horse cart directly onto any tamed, saddled horse (without needing Icy's upgraded saddle),
	 * and unhitches it on sneak + shears.
	 */
	public static InteractionResult useCart(Player player, Level level, InteractionHand hand, AbstractHorse horse) {
		if (!horse.isTamed() || horse.isBaby()) {
			return InteractionResult.PASS;
		}
		ItemStack stack = player.getItemInHand(hand);
		IHorseData d = data(horse);
		if (stack.is(ModItems.HORSE_CART) && !player.isSecondaryUseActive()) {
			if (!horse.isSaddled() || d.bh_hasCartGear()) {
				return InteractionResult.PASS;
			}
			SimpleContainer gear = d.bh_getGearContainer();
			int slot = GearSlot.STABILIZER.ordinal();
			if (!gear.getItem(slot).isEmpty()) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			gear.setItem(slot, stack.copyWithCount(1));
			stack.consume(1, player);
			horse.playSound(SoundEvents.HORSE_SADDLE.value(), 1.0F, 1.0F);
			return InteractionResult.CONSUME;
		}
		if (stack.is(Items.SHEARS) && player.isSecondaryUseActive() && d.bh_hasCartGear()) {
			if (level instanceof ServerLevel server) {
				SimpleContainer gear = d.bh_getGearContainer();
				int slot = GearSlot.STABILIZER.ordinal();
				ItemStack cartItem = gear.getItem(slot).copy();
				d.bh_dropCartChest();
				d.bh_dropCartPlough();
				gear.setItem(slot, ItemStack.EMPTY);
				if (!cartItem.isEmpty() && !player.getInventory().add(cartItem)) {
					server.addFreshEntity(new ItemEntity(server, horse.getX(), horse.getY(0.5), horse.getZ(), cartItem));
				}
				stack.hurtAndBreak(1, player, hand);
				server.playSound(null, horse.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0F, 1.0F);
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** Icy's breed for each of ours (the war elephant, mammoth, donkey and mule have none). */
	static String icyBreed(Breed breed) {
		return switch (breed) {
			case DESTRIER -> "andalusian";
			case CLAN_CHARGER -> "friesian";
			case COURSER -> "thoroughbred";
			case PALFREY -> "morgan";
			case DRAFT -> "percheron";
			case STEPPE_PONY -> "icelandic";
			case DESERT_HORSE -> "arabian";
			// the nightmare is a black Friesian, the bat horse a wild Mustang: their legend stays ours (MythicMounts)
			case NIGHTMARE -> "friesian";
			case BAT_HORSE -> "mustang";
			default -> "morgan";
		};
	}

	/** A new horse of Icy's breed standing for {@code breed}, or null if Icy's isn't there. */
	static @Nullable AbstractHorse create(ServerLevel level, Breed breed, EntitySpawnReason reason) {
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath("icys-better-horses",
			icyBreed(breed) + "_horse")).orElse(null);
		return type != null && type.create(level, reason) instanceof AbstractHorse horse ? horse : null;
	}

	/** Which of our breeds Icy's breed of {@code horse} corresponds to (for prices, tables and stats). */
	static Breed ours(AbstractHorse horse) {
		HorseBreed b = data(horse).bh_getBreed();
		if (b == null) {
			return horse instanceof Donkey ? Breed.DONKEY : horse instanceof Mule ? Breed.MULE : Breed.PALFREY;
		}
		return switch (b) {
			case THOROUGHBRED, QUARTER -> Breed.COURSER;
			case ARABIAN -> Breed.DESERT_HORSE;
			case FRIESIAN, ANDALUSIAN, MUSTANG -> Breed.DESTRIER;
			case PERCHERON, CLYDESDALE, SHIRE, BELGIAN -> Breed.DRAFT;
			case ICELANDIC, HAFLINGER -> Breed.STEPPE_PONY;
			case DONKEY_SPECIES -> Breed.DONKEY;
			case MULE_SPECIES -> Breed.MULE;
			default -> Breed.PALFREY;
		};
	}

	/** Its stats as Icy's horse stands: speed and jump from its attributes, the rest middling. */
	static Equine read(AbstractHorse horse) {
		float speed = (float)Math.max(0.0, Math.min(1.0, (horse.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) - 0.1125) / 0.225));
		float jump = (float)Math.max(0.0, Math.min(1.0, (horse.getAttributeBaseValue(Attributes.JUMP_STRENGTH) - 0.4) / 0.6));
		return new Equine(ours(horse), 0, speed, 0.5F, jump, 0.5F, 0.5F);
	}

	static IHorseData data(AbstractHorse horse) {
		return (IHorseData)horse;
	}

	/** Whether {@code id} is its owner by Icy's reckoning (vanilla's owner is checked by the caller too). */
	static boolean owner(AbstractHorse horse, UUID id) {
		return id.equals(data(horse).bh_getOwner());
	}

	/**
	 * {@code player}'s life is over: if this horse was theirs by Icy's reckoning it is let go the way Icy's own "disown" does it
	 * (no owner, not tamed, no bond, no home, its own commands forgotten), and Icy's tracker stops keeping it for them.
	 */
	static boolean disown(AbstractHorse horse, UUID player) {
		if (!owner(horse, player)) {
			return false;
		}
		data(horse).bh_disown();
		HorseTracker.disown(horse);
		return true;
	}

	/**
	 * Everything else Icy's keeps for {@code player}, wherever their horses are: horses not loaded now are queued for Icy's
	 * own release when they next load, the dead ones waiting on a revival are forgotten, and so are their active horse and
	 * who they let ride and who let them. Run after the loaded horses were let go ({@link #disown}), so only those away get
	 * queued.
	 */
	static void forgetOwner(UUID player) {
		for (UUID horse : List.copyOf(HorseTracker.findAllStoredHorsesOwnedBy(player))) {
			AbstractHorse loaded = HorseTracker.getLoaded(horse);
			if (loaded != null) {
				disown(loaded, player);
			} else {
				HorseTracker.markPendingDisown(horse);
			}
			HorseTracker.forgetStoredHorse(horse);
		}
		for (UUID horse : List.copyOf(HorseTracker.findDeadHorsesOwnedBy(player))) {
			HorseTracker.forgetDeadHorse(horse);
		}
		HorseTracker.clearActiveHorse(player);
		for (UUID trusted : List.copyOf(HorseTracker.getTrusted(player).keySet())) {
			HorseTracker.untrust(player, trusted);
		}
		for (UUID owner : List.copyOf(HorseTracker.getTrustingOwners(player))) {
			HorseTracker.untrust(owner, player);
		}
	}

	/** Its bond with its owner, 0 to 100 (Icy's). */
	static int bond(AbstractHorse horse) {
		return data(horse).bh_getBond();
	}

	/** Icy's draft class: the horses a coach is hitched to. */
	static boolean draft(AbstractHorse horse) {
		HorseBreed b = data(horse).bh_getBreed();
		return b == HorseBreed.PERCHERON || b == HorseBreed.CLYDESDALE || b == HorseBreed.SHIRE || b == HorseBreed.BELGIAN;
	}

	/**
	 * Keeps an Icy breed horse at scale 1.0 so its sculpted model keeps its natural proportions and saddle/cart fit.
	 */
	static void resetIcyScale(AbstractHorse horse) {
		if (!isIcy(horse)) {
			return;
		}
		AttributeInstance scale = horse.getAttribute(Attributes.SCALE);
		if (scale != null && scale.getBaseValue() != 1.0) {
			scale.setBaseValue(1.0);
			horse.refreshDimensions();
		}
	}
}
