package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Gadgets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jspecify.annotations.Nullable;

/**
 * The three houses' seals (Andy's RPG ports pick rg-seal, 2026-12-28): a bauble for the charm slot
 * ({@code jaymospowers:baubles/charm}), given by a house that trusts you ({@link GuildRank#ask}), one house's at a time.
 * While it's worn, the Gilded Compass's gets you better prices ({@link #PRICE}), the Ashborne Watch's has your company take
 * less harm ({@link #HARM}), and the Thornward Syndicate's quietens your steps ({@link #STEPS}).
 * <p>A seal goes dull, and does nothing, when its house stops trusting its owner, when they take another house's, or on
 * anyone else; it shines again when that's put right. Who wears a live one is looked at every {@link #LOOK_EVERY} ticks,
 * so nothing asks for the slots as often as a footstep or a blow.
 */
public final class GuildSeals {
	/** The standing a seal is given at, and goes dull below. */
	static final int GIVEN_AT = GuildHouses.TRUSTED;
	/** The Compass's: this share off what traders ask (one coin or item at least). */
	static final float PRICE = 0.08F;
	/** The Watch's: the share of the harm your company still takes, and how near you they must be for it (blocks). */
	static final float HARM = 0.85F;
	static final double NEAR = 32.0;
	/** The Syndicate's: how far your steps still carry, as a share. */
	static final double STEPS = 0.75;
	static final int LOOK_EVERY = 20;
	static final String LIVE = "live", DULL = "dull";

	static final Map<GuildHouses.House, Item> ITEMS = new EnumMap<>(GuildHouses.House.class);
	/** Who wears a live seal, and whose. */
	private static final Map<UUID, GuildHouses.House> WORN = new HashMap<>();

	private GuildSeals() {
	}

	static void register() {
		for (GuildHouses.House house : GuildHouses.House.values()) {
			ITEMS.put(house, Gadgets.item(house.key + "_seal", Rarity.RARE, p -> new Seal(p, house)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> ITEMS.values().forEach(output::accept));
		ServerTickEvents.END_SERVER_TICK.register(GuildSeals::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WORN.clear());
	}

	static ItemStack make(ServerPlayer player, GuildHouses.House house) {
		ItemStack stack = GuildRank.made(new ItemStack(ITEMS.get(house)), player);
		GuildRank.look(stack, live(player, stack, house) ? LIVE : DULL);
		return stack;
	}

	/** {@code stack}, {@code house}'s seal, does its work for {@code player}: made out to them, the last they were given, and still deserved. */
	static boolean live(ServerPlayer player, ItemStack stack, GuildHouses.House house) {
		return GuildRank.owns(player, stack) && GuildRank.of(player).seal().equals(house.key) && GuildHouses.step(player, house) >= GIVEN_AT;
	}

	/** {@code player} has {@code house}'s live seal on them, worn or carried. */
	static boolean has(ServerPlayer player, GuildHouses.House house) {
		Item item = ITEMS.get(house);
		return GuildRank.carries(player, s -> s.is(item) && live(player, s, house))
			|| PowersCompat.baubles(player).stream().anyMatch(s -> s.is(item) && live(player, s, house));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 7) {
			return;
		}
		WORN.clear();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			look(player);
		}
	}

	/** Whether {@code player} wears a live seal now, and whose. */
	static void look(ServerPlayer player) {
		WORN.remove(player.getUUID());
		for (ItemStack stack : PowersCompat.baubles(player)) {
			if (stack.getItem() instanceof Seal seal && live(player, stack, seal.house)) {
				WORN.put(player.getUUID(), seal.house);
				return;
			}
		}
	}

	private static boolean wears(Player player, GuildHouses.House house) {
		return WORN.get(player.getUUID()) == house;
	}

	// ---- what each does ------------------------------------------------------------------------------------------------

	/** The Compass's: {@code villager}'s offers to {@code player} come a little cheaper (from {@code VillagerPriceMixin}). */
	public static void prices(Villager villager, Player player) {
		if (villager.level() instanceof ServerLevel && wears(player, GuildHouses.House.COMPASS)) {
			for (MerchantOffer offer : villager.getOffers()) {
				offer.addToSpecialPriceDiff(-off(offer.getBaseCostA().getCount()));
			}
		}
	}

	static int off(int cost) {
		return Math.max(1, Math.round(cost * PRICE));
	}

	/** The Watch's: a blow on one of the wearer's own, near them, lands softer (from {@code LivingEntityHurtMixin}). */
	public static float taken(LivingEntity target, DamageSource source, float amount) {
		if (amount <= 0.0F || !(target instanceof Villager v) || !(target.level() instanceof ServerLevel level) || !WORN.containsValue(GuildHouses.House.WATCH)
			|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		for (ServerPlayer player : level.players()) {
			if (wears(player, GuildHouses.House.WATCH) && source.getEntity() != player && player.distanceToSqr(v) <= NEAR * NEAR
				&& (TavernMembers.of(v, player) || Followers.takesOrders(v, player))) {
				return amount * HARM;
			}
		}
		return amount;
	}

	/** The Syndicate's: how far {@code player}'s steps carry, as a share. */
	public static double steps(Player player) {
		return wears(player, GuildHouses.House.SYNDICATE) ? STEPS : 1.0;
	}

	static final class Seal extends Item {
		final GuildHouses.House house;

		Seal(Properties properties, GuildHouses.House house) {
			super(properties);
			this.house = house;
		}

		/** (Called for a worn bauble too.) It looks as it is on whoever has it: live, or dull. */
		@Override
		public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
			if (owner.tickCount % LOOK_EVERY == 0 && owner instanceof ServerPlayer player) {
				String now = live(player, stack, this.house) ? LIVE : DULL;
				if (!GuildRank.look(stack).equals(now)) {
					GuildRank.look(stack, now);
				}
			}
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			Component owner = GuildRank.ownerLine(stack);
			if (owner != null) {
				builder.accept(owner);
			}
			builder.accept(Component.translatable("tooltip.jaymoskingdoms." + this.house.key + "_seal").withStyle(ChatFormatting.BLUE));
			if (GuildRank.look(stack).equals(DULL)) {
				builder.accept(Component.translatable("tooltip.jaymoskingdoms.guild_seal.dull").withStyle(ChatFormatting.DARK_GRAY));
			}
		}
	}
}
