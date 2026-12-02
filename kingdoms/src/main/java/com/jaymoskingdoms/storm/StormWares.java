package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What a court wizard sells of the storm (row N2; Stormcaller added these to Wizards' Wizard Merchant): a lightning wand, a
 * lightning staff and lightning runes, with Stormcaller's prices (18 and 40 emeralds' worth, 8 runes for 2), paid in the
 * coin of the land round you (culture coins, {@link Money}). They are offered in the wizard's talk (sneak and use them),
 * next to the staff's recipe they teach a Mage ({@code Classes.writOffer}) or their offer to unmake your skills
 * ({@code Skills.wizard}). Each is offered only when it is there (the wand and staff with Spell Engine, the runes with
 * Runes).
 */
public final class StormWares {
	public static final String WAND = "storm_wand", STAFF = "storm_staff", RUNES = "storm_runes";
	static final long WAND_PRICE = Money.worth(18), STAFF_PRICE = Money.worth(40), RUNES_PRICE = Money.worth(2);
	static final int RUNES_COUNT = 8;

	private StormWares() {
	}

	/** The wares on offer now, in order. */
	public static List<String> kinds() {
		List<String> out = new ArrayList<>();
		for (String kind : new String[] {WAND, STAFF, RUNES}) {
			if (item(kind) != null) {
				out.add(kind);
			}
		}
		return out;
	}

	/** Whether {@code kind} is one of the storm's wares. */
	public static boolean is(String kind) {
		return WAND.equals(kind) || STAFF.equals(kind) || RUNES.equals(kind);
	}

	private static @Nullable Item item(String kind) {
		Identifier id = switch (kind) {
			case WAND -> StormSpells.id("wand_lightning");
			case STAFF -> StormSpells.id("staff_lightning");
			default -> Identifier.fromNamespaceAndPath("runes", "lightning_stone");
		};
		Item item = BuiltInRegistries.ITEM.getValue(id);
		return item == Items.AIR ? null : item;
	}

	private static long price(String kind) {
		return switch (kind) {
			case WAND -> WAND_PRICE;
			case STAFF -> STAFF_PRICE;
			default -> RUNES_PRICE;
		};
	}

	/** The talk option for {@code kind}, with its price in {@code player}'s coin. */
	public static Component line(ServerPlayer player, String kind) {
		return Component.translatable("talk.jaymoskingdoms.wizard." + kind, Money.text(player, price(kind)));
	}

	/** Whether {@code player} can pay for {@code kind}. */
	public static boolean open(ServerPlayer player, String kind) {
		return Money.canPay(player, price(kind));
	}

	/** {@code player} bought {@code kind} of {@code wizard}: paid, handed over, and said. */
	public static void sell(ServerPlayer player, LivingEntity wizard, String kind) {
		Item item = item(kind);
		if (item == null || !(player.level() instanceof ServerLevel level) || !Money.charge(player, price(kind))) {
			return;
		}
		Money.give(player, new ItemStack(item, RUNES.equals(kind) ? RUNES_COUNT : 1));
		Speech.tell(level, wizard, player, Component.translatable("talk.jaymoskingdoms.wizard.storm_sold"), Speech.GOLD);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
	}
}
