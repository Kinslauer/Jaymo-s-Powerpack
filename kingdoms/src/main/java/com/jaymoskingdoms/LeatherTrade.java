package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Hides and leather at the hands of others (Andy's leather picks b8, b10, l5):
 * <ul>
 * <li><b>"Tan these for me?"</b> ({@link Hails.Act#TAN_HIDES}) to a tanner (the game's leatherworker): they take the hides
 * in your hand (Kitchen's hides, raw, salted and dried hides, rabbit hides) for a small fee, a bit for each leather it'll
 * make, less the better they like you, more if they don't ({@link #feeShare}); a day later, ask again for the leather.
 * A whole hide makes four. One lot with each tanner at a time.</li>
 * <li><b>Buying and selling hides</b> ({@link Hails.Act#BUY_HIDES}, {@link Hails.Act#SELL_HIDES}): the folk of a barbarian
 * camp that thinks well enough of you ({@link Reputation#WELCOME}), whose hunting parties bring hides home, and whoever
 * keeps a town's hunting lodge, sell a hide or a piece of leather for coin and buy yours.</li>
 * </ul>
 * Kitchen's items are found by their ids, so Kingdoms runs without it (leather and rabbit hides only).
 */
public final class LeatherTrade {
	/** How long a lot takes to tan (ticks: a day). */
	static final long TAN_TICKS = 24000L;
	/** The fee for each leather a lot makes (milli: a bit), at the least and most share of it by liking. */
	static final long FEE_EACH = 100L;
	static final float FEE_OFF_PER_HEART = 0.005F, FEE_LEAST = 0.5F, FEE_MOST = 1.5F;
	/** A trader stands this near the hunting lodge they keep (blocks). */
	static final double LODGE_REACH = 3.0;
	/** Lines per answer. */
	static final int LINES = 3;

	/** What a tanner makes of each piece left with them: leather for each. */
	private static final Map<Identifier, Integer> TANS = Map.of(
		kitchen("hide"), 4, kitchen("small_hide"), 1, kitchen("raw_hide"), 1, kitchen("salted_hide"), 1, kitchen("dried_hide"), 1,
		kitchen("wet_tanned_hide"), 1, Identifier.withDefaultNamespace("rabbit_hide"), 1);
	/** What a hunter or a camp pays for each (milli); they sell a hide or a leather for half as much again. */
	private static final Map<Identifier, Long> WORTH = Map.of(
		kitchen("hide"), 300L, kitchen("small_hide"), 80L, kitchen("raw_hide"), 80L, kitchen("rawhide"), 100L, kitchen("salted_hide"), 100L,
		kitchen("dried_hide"), 100L, Identifier.withDefaultNamespace("leather"), 200L, Identifier.withDefaultNamespace("rabbit_hide"), 60L);
	static final long MARKUP_NUM = 3, MARKUP_DEN = 2;

	/** A lot of hides left with a tanner: the leather it makes, the animal it came off ("" if mixed or plain), when it's done. */
	record Lot(int leather, String animal, long ready) {
		static final Codec<Lot> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("leather").forGetter(Lot::leather),
			Codec.STRING.optionalFieldOf("animal", "").forGetter(Lot::animal),
			Codec.LONG.fieldOf("ready").forGetter(Lot::ready)
		).apply(i, Lot::new));
	}

	/** Tanner and player ("tanner/player") → their lot, on the Overworld. */
	static final AttachmentType<Map<String, Lot>> LOTS = AttachmentRegistry.create(JaymosKingdoms.id("tanners_lots"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Lot.CODEC)));

	private LeatherTrade() {
	}

	/** Loads the class, so its saved lots are known before a world is. */
	static void register() {
		java.util.Objects.requireNonNull(LOTS);
	}

	private static Identifier kitchen(String path) {
		return Identifier.fromNamespaceAndPath(KitchenCompat.MOD, path);
	}

	private static Identifier id(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem());
	}

	// ---- the tanner -------------------------------------------------------------------------------------------------

	/** {@code mob} is a grown tanner who could take your hides (or has your leather). */
	static boolean tanOffered(ServerPlayer player, Mob mob) {
		return mob instanceof Villager v && v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && !Captives.bound(v)
			&& v.getVillagerData().profession().is(VillagerProfession.LEATHERWORKER);
	}

	/** The share of the fee {@code tanner} asks of {@code player}: less the better they like them. */
	static float feeShare(Villager tanner, ServerPlayer player) {
		int hearts = McaCompat.isMca(tanner) ? McaCompat.heartsOf(tanner, player) : 0;
		float share = Mth.clamp(1.0F - hearts * FEE_OFF_PER_HEART, FEE_LEAST, FEE_MOST);
		return McaBridge.family(tanner, player) ? share / 2.0F : share;
	}

	/** {@code player} asked {@code mob} to tan their hides, or for their leather. */
	static void tan(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return;
		}
		ServerLevel home = Factions.level(level.getServer());
		Map<String, Lot> lots = home.getAttachedOrElse(LOTS, Map.of());
		String key = v.getUUID() + "/" + player.getUUID();
		Lot lot = lots.get(key);
		if (lot != null) {
			long left = lot.ready() - level.getGameTime();
			if (left > 0) {
				say(level, player, v, "tan.wait");
				return;
			}
			ItemStack leather = new ItemStack(Items.LEATHER, lot.leather());
			Identifier animal = lot.animal().isEmpty() ? null : Identifier.tryParse(lot.animal());
			DataComponentType<Identifier> hideOf = hideOf();
			if (animal != null && hideOf != null) {
				leather.set(hideOf, animal);
			}
			Map<String, Lot> less = new HashMap<>(lots);
			less.remove(key);
			home.setAttached(LOTS, less);
			give(player, leather);
			v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
			say(level, player, v, "tan.done");
			return;
		}
		if (Recollections.rememberer(v) && Recollections.refuses(v, player)) {
			say(level, player, v, "tan.no");
			return;
		}
		InteractionHand hand = null;
		for (InteractionHand h : InteractionHand.values()) {
			if (TANS.containsKey(id(player.getItemInHand(h)))) {
				hand = h;
				break;
			}
		}
		if (hand == null) {
			say(level, player, v, "tan.bring");
			return;
		}
		ItemStack hides = player.getItemInHand(hand);
		int leather = TANS.get(id(hides)) * hides.getCount();
		Faction f = Factions.around(level.getServer(), level, v.blockPosition(), Wells.TOWN);
		long fee = Math.max(FEE_EACH, Math.round(leather * FEE_EACH * feeShare(v, player)));
		if (!Money.charge(player, f, fee)) {
			Speech.tell(level, v, player, Component.translatable("leather.jaymoskingdoms.tan.poor", Money.text(f, fee)), Speech.WHITE);
			return;
		}
		if (f != null) {
			Meals.pay(level.getServer(), f, (int) Math.max(1L, fee / 100L));
		}
		DataComponentType<Identifier> hideOf = hideOf();
		Identifier animal = hideOf == null ? null : hides.get(hideOf);
		if (hides.is(Items.RABBIT_HIDE)) {
			animal = Identifier.withDefaultNamespace("rabbit");
		}
		Map<String, Lot> more = new HashMap<>(lots);
		more.put(key, new Lot(leather, animal == null ? "" : animal.toString(), level.getGameTime() + TAN_TICKS));
		home.setAttached(LOTS, more);
		player.setItemInHand(hand, ItemStack.EMPTY);
		v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 0.9F);
		Speech.tell(level, v, player, Component.translatable("leather.jaymoskingdoms.tan.taken." + level.getRandom().nextInt(LINES), leather,
			Money.text(f, fee)), Speech.WHITE);
	}

	/** Whether {@code tanner} has hides of anyone's in hand just now (so they're seen working them: {@link TannerWork}). */
	static boolean hasLots(ServerLevel level, UUID tanner) {
		String from = tanner + "/";
		for (String key : Factions.level(level.getServer()).getAttachedOrElse(LOTS, Map.of()).keySet()) {
			if (key.startsWith(from)) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable DataComponentType<Identifier> hideOf() {
		@SuppressWarnings("unchecked")
		DataComponentType<Identifier> type = (DataComponentType<Identifier>) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(kitchen("hide_of"));
		return type;
	}

	// ---- buying and selling hides -----------------------------------------------------------------------------------

	/** Where {@code mob} trades hides from: their barbarian camp (if it thinks well enough of {@code player}), or a hunting lodge. */
	static @Nullable Faction hideTrader(ServerPlayer player, Mob mob) {
		if (!mob.isAlive() || mob.isBaby() || Downed.isDowned(mob) || Captives.bound(mob) || mob.getTarget() == player
			|| !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		if (mob instanceof Folk folk && !folk.leader()) {
			Faction camp = Factions.get(level.getServer(), folk.factionId());
			if (camp != null && !camp.fallen() && camp.type() == FactionType.BARBARIAN && Reputation.get(player, camp.id()) >= Reputation.WELCOME) {
				return camp;
			}
			return null;
		}
		if (!(mob instanceof Villager)) {
			return null;
		}
		Faction f = Factions.around(level.getServer(), level, mob.blockPosition(), Wells.TOWN);
		if (f == null) {
			return null;
		}
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0L && b.entry().equals("hunting_lodge")
				&& new AABB(b.min().getX(), b.min().getY(), b.min().getZ(), b.max().getX() + 1, b.max().getY() + 1, b.max().getZ() + 1)
					.inflate(LODGE_REACH).contains(mob.position())) {
				return f;
			}
		}
		return null;
	}

	static boolean tradeOffered(ServerPlayer player, Mob mob) {
		return hideTrader(player, mob) != null;
	}

	/** {@code player} buys a hide (Kitchen's, where it's loaded) or else a piece of leather off {@code mob}. */
	static void buy(ServerLevel level, ServerPlayer player, Mob mob) {
		Faction f = hideTrader(player, mob);
		if (f == null) {
			return;
		}
		Item hide = BuiltInRegistries.ITEM.getOptional(kitchen("hide")).orElse(null);
		boolean whole = hide != null && level.getRandom().nextBoolean();
		Item item = whole ? hide : Items.LEATHER;
		long price = WORTH.get(id(new ItemStack(item))) * MARKUP_NUM / MARKUP_DEN;
		if (!Money.charge(player, f, price)) {
			Speech.tell(level, mob, player, Component.translatable("leather.jaymoskingdoms.buy.poor", Money.text(f, price)), Speech.WHITE);
			return;
		}
		give(player, new ItemStack(item));
		mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.7F, 1.0F);
		Speech.tell(level, mob, player, Component.translatable("leather.jaymoskingdoms.buy.done." + level.getRandom().nextInt(LINES),
			Money.text(f, price)), Speech.WHITE);
	}

	/** {@code player} sells {@code mob} the hides or leather in their hand. */
	static void sell(ServerLevel level, ServerPlayer player, Mob mob) {
		Faction f = hideTrader(player, mob);
		if (f == null) {
			return;
		}
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			Long each = WORTH.get(id(held));
			if (held.isEmpty() || each == null) {
				continue;
			}
			long paid = each * held.getCount();
			player.setItemInHand(hand, ItemStack.EMPTY);
			Money.pay(player, f, paid);
			mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.7F, 0.9F);
			Speech.tell(level, mob, player, Component.translatable("leather.jaymoskingdoms.sell.done." + level.getRandom().nextInt(LINES),
				Money.text(f, paid)), Speech.WHITE);
			return;
		}
		say(level, player, mob, "sell.nothing");
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob speaker, String kind) {
		Speech.tell(level, speaker, player, Component.translatable("leather.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)),
			Speech.WHITE);
	}
}
