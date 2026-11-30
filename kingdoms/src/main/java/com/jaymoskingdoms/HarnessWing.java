package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The harness as the second tab of Jaymo's Powers' worn panel ({@code WornWing}, handed over by
 * {@link PowersCompat#shareHarnessWing}), and which of its places a player hides from view: a hidden piece is worn all the
 * same, it just isn't drawn, for anyone.
 */
public final class HarnessWing {
	/** The panel's places, two a row, head to foot. */
	static final Harness.Slot[] ORDER = {Harness.Slot.HOOD, Harness.Slot.CREST, Harness.Slot.NECK, Harness.Slot.SHOULDERS, Harness.Slot.OVER,
		Harness.Slot.ARMS, Harness.Slot.MAIL, Harness.Slot.HANDS, Harness.Slot.PADDING, Harness.Slot.WAIST, Harness.Slot.HOSE, Harness.Slot.THIGHS,
		Harness.Slot.SHINS};

	/** On a player: bit {@code 1 << slot.ordinal()} set for each place they hide. */
	public static final AttachmentType<Integer> HIDDEN = AttachmentRegistry.create(JaymosKingdoms.id("harness_hidden"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	static final Function<Player, List<Slot>> SLOTS = player -> {
		List<Slot> slots = HarnessMenu.places(player);
		List<Slot> out = new ArrayList<>();
		for (Harness.Slot place : ORDER) {
			out.add(slots.get(place.ordinal()));
		}
		return out;
	};
	static final IntFunction<Component> NAME = i -> Component.translatable("harness.jaymoskingdoms.slot." + ORDER[i].key());
	static final BiPredicate<Player, Integer> IS_HIDDEN = (player, i) -> (player.getAttachedOrElse(HIDDEN, 0) & 1 << ORDER[i].ordinal()) != 0;
	static final BiConsumer<ServerPlayer, Integer> TOGGLE = (player, i) -> {
		int mask = player.getAttachedOrElse(HIDDEN, 0) ^ 1 << ORDER[i].ordinal();
		if (mask == 0) {
			player.removeAttached(HIDDEN);
		} else {
			player.setAttached(HIDDEN, mask);
		}
	};
	static final Supplier<Component> TITLE = () -> Component.translatable("container.jaymoskingdoms.harness");
	static final Supplier<ItemStack> ICON = () -> HeraldryArmour.stack("plate_cuirass");

	private HarnessWing() {
	}

	/** What of {@code wearer}'s harness is drawn. */
	public static List<ItemStack> seen(LivingEntity wearer) {
		List<ItemStack> worn = Harness.worn(wearer);
		Integer hidden = wearer.getAttached(HIDDEN);
		int mask = hidden == null ? 0 : hidden;
		if (wearer instanceof Player player && HandPlace.unseen(player)) {
			// (a gauntlet in hand or webbed fists cover what is on the hands)
			mask |= 1 << Harness.Slot.HANDS.ordinal();
		}
		if (mask == 0) {
			return worn;
		}
		List<ItemStack> out = new ArrayList<>(worn);
		for (int i = 0; i < out.size(); i++) {
			if ((mask & 1 << i) != 0) {
				out.set(i, ItemStack.EMPTY);
			}
		}
		return out;
	}
}
