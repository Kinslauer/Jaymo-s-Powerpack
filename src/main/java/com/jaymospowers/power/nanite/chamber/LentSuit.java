package com.jaymospowers.power.nanite.chamber;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Containers;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/**
 * A swarm lent to a friend (Andy's nanite suit pick f9: "pod suit stays on the friend until you call it back"): the pod pours a
 * helmet and chest of gunmetal plate on them. Sealed: they never run out of air in it (water, thin air, the void of space all
 * drown you in this pack). It catches their falls: no fall hurts them. It stays on them, and can't be taken off, until the swarm's
 * owner calls it back ({@link NanitePod#recall}); whatever they wore there goes back on them then. If they fall for good wearing
 * it, the swarm goes home to its chamber.
 */
public final class LentSuit {
	private LentSuit() {
	}

	/** Who lent the suit, and what the wearer had on their head and chest before it. Kept with them. */
	public record Lent(UUID owner, ItemStack head, ItemStack chest) {
		public static final Codec<Lent> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Lent::owner),
			ItemStack.OPTIONAL_CODEC.optionalFieldOf("head", ItemStack.EMPTY).forGetter(Lent::head),
			ItemStack.OPTIONAL_CODEC.optionalFieldOf("chest", ItemStack.EMPTY).forGetter(Lent::chest)
		).apply(i, Lent::new));
	}

	public static final AttachmentType<Lent> LENT = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "lent_suit"),
		builder -> builder.persistent(Lent.CODEC));

	/** How often (ticks) a lent piece checks it's still lent. */
	static final int CHECK = 20;

	static void init() {
		// it catches their falls, and they don't drown in it
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!wearing(entity)) {
				return true;
			}
			if (source.is(DamageTypeTags.IS_FALL)) {
				if (entity.level() instanceof ServerLevel level) {
					level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), NanoSounds.BOUNCE, SoundSource.PLAYERS, 0.6F, 1.1F);
				}
				return false;
			}
			return !source.is(DamageTypes.DROWN);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			final Lent lent = entity.getAttached(LENT);
			if (lent == null || !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			// whatever they wore before falls with them, and the swarm goes home
			strip(entity);
			if (entity.level().getServer() != null) {
				final NaniteChamber.Home home = NaniteChamber.home(level.getServer(), lent.owner());
				if (home != null && home.where() == NaniteChamber.LENT) {
					NaniteChamber.rest(level.getServer(), lent.owner(), home);
				}
			}
		});
	}

	/** Whether {@code entity} wears a lent suit now. */
	public static boolean wearing(final Entity entity) {
		return entity.hasAttached(LENT);
	}

	/** The pod pours the helmet and chest on {@code friend}, lent by {@code owner}. */
	public static boolean lend(final LivingEntity friend, final UUID owner) {
		if (wearing(friend) || !(friend.level() instanceof ServerLevel level)) {
			return false;
		}
		friend.setAttached(LENT, new Lent(owner, friend.getItemBySlot(EquipmentSlot.HEAD).copy(), friend.getItemBySlot(EquipmentSlot.CHEST).copy()));
		friend.setItemSlot(EquipmentSlot.HEAD, piece(level, Chambers.LENT_HELMET));
		friend.setItemSlot(EquipmentSlot.CHEST, piece(level, Chambers.LENT_CHEST));
		if (friend instanceof Mob mob) {
			mob.setDropChance(EquipmentSlot.HEAD, 0.0F);
			mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
		}
		friend.setAirSupply(friend.getMaxAirSupply());
		friend.resetFallDistance();
		if (friend instanceof ServerPlayer player) {
			player.sendOverlayMessage(Txt.t("lent.on", "A nanite helmet and chest pour over you, sealed"));
		}
		NaniteBody.event("[nanotech] {}'s swarm lent to {}", owner, friend.getScoreboardName());
		return true;
	}

	/** The lent suit off {@code friend}: whatever they wore there before goes back on (or drops, if they've died). */
	public static void strip(final LivingEntity friend) {
		final Lent lent = friend.getAttached(LENT);
		friend.removeAttached(LENT);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
			if (friend.getItemBySlot(slot).getItem() instanceof Piece) {
				friend.setItemSlot(slot, ItemStack.EMPTY);
			}
			final ItemStack before = lent == null ? ItemStack.EMPTY : slot == EquipmentSlot.HEAD ? lent.head() : lent.chest();
			if (before.isEmpty()) {
				continue;
			}
			if (friend.isAlive() && friend.getItemBySlot(slot).isEmpty()) {
				friend.setItemSlot(slot, before.copy());
			} else {
				Containers.dropItemStack(friend.level(), friend.getX(), friend.getY(), friend.getZ(), before.copy());
			}
		}
		if (friend instanceof ServerPlayer player && player.isAlive()) {
			player.sendOverlayMessage(Txt.t("lent.off", "The nanite suit pours off you and flies home"));
		}
	}

	/** A lent piece: bound on (it can't be taken off) and gone with the wearer (it never drops). */
	private static ItemStack piece(final ServerLevel level, final Item item) {
		final ItemStack stack = new ItemStack(item);
		final var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		enchantments.get(Enchantments.BINDING_CURSE).ifPresent(e -> stack.enchant(e, 1));
		enchantments.get(Enchantments.VANISHING_CURSE).ifPresent(e -> stack.enchant(e, 1));
		stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
		return stack;
	}

	/**
	 * The lent helmet or chest. Worn, the helmet keeps its wearer's air full; every second each checks it's still lent (its owner
	 * may have called it back while the wearer was away), and is gone if not, or if it isn't being worn.
	 */
	public static final class Piece extends Item {
		private final EquipmentSlot slot;

		public Piece(final Properties properties, final EquipmentSlot slot) {
			super(properties);
			this.slot = slot;
		}

		@Override
		public void inventoryTick(final ItemStack stack, final ServerLevel level, final Entity entity, final @Nullable EquipmentSlot slot) {
			if (slot != this.slot) {
				stack.setCount(0);
				return;
			}
			if (this.slot == EquipmentSlot.HEAD && entity instanceof LivingEntity living && living.getAirSupply() < living.getMaxAirSupply()) {
				living.setAirSupply(living.getMaxAirSupply());
			}
			if ((level.getGameTime() + entity.getId()) % CHECK != 0 || !(entity instanceof LivingEntity living)) {
				return;
			}
			if (!stillLent(level.getServer(), living)) {
				strip(living);
			}
		}
	}

	/** Whether {@code friend}'s suit is still lent to them (its owner hasn't called it back). */
	static boolean stillLent(final MinecraftServer server, final LivingEntity friend) {
		final Lent lent = friend.getAttached(LENT);
		if (lent == null) {
			return false;
		}
		final NaniteChamber.Home home = NaniteChamber.home(server, lent.owner());
		return home != null && home.where() == NaniteChamber.LENT && home.friend().filter(friend.getUUID()::equals).isPresent();
	}
}
