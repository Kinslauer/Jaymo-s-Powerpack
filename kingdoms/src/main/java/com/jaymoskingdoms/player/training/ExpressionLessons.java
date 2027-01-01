package com.jaymoskingdoms.player.training;

import com.jaymoskingdoms.Bards;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Recollections;
import com.jaymoskingdoms.Remedies;
import com.jaymoskingdoms.Speech;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Where expressions are learned (Andy's pick E2: "books from merchants; bards teach dances, drunks the belch and fart,
 * children the chicken"). Powers keeps what you know ({@code Expressions}); this is who teaches it.
 * <ul>
 * <li><b>Teachers</b>, on the hail wheel's Show me ({@link Hails.Act#SHOW_ME}): a bard with his lute teaches the dance,
 * a drinker in a tavern the belch and then the fart, a child the chicken.</li>
 * <li><b>Books of manners</b>, one expression each: a librarian, a cartographer or a money changer has {@link #STOCKED} of
 * them on their trades, which by who they are. Read one (use it) to learn its expression; it's used up.</li>
 * </ul>
 * The bow everyone knows.
 */
public final class ExpressionLessons {
	/** The expressions taught by someone rather than read (and so never in a book). */
	static final Set<String> TAUGHT = Set.of("dance", "belch", "fart", "chicken", "bow");
	/** Every expression, as Powers names them (its {@code Expressions.NAMES}). */
	static final List<String> ALL = List.of("growl", "threaten", "knuckles", "throat", "roar", "kiss", "wink", "pose", "follow_me", "beckon",
		"dance", "flex", "chicken", "belch", "fart", "bow", "curtsy", "salute", "kneel", "pray");
	/** The merchants who stock books, how many each, and what one costs (emeralds, a coin each by the realm's money). */
	static final Set<String> SELLERS = Set.of("librarian", "cartographer", "changer");
	static final int STOCKED = 3, PRICE = 4, USES = 3, XP = 2;
	static final float PRICE_MULTIPLIER = 0.05F;
	static final String KEY = "expression";
	static final int LINES = 3;

	public static Item BOOK;

	private ExpressionLessons() {
	}

	/** A book teaching one expression: used, it's learned and gone. */
	static final class Book extends Item {
		Book(Properties properties) {
			super(properties);
		}

		@Override
		public Component getName(ItemStack stack) {
			String name = expressionOf(stack);
			return name == null ? super.getName(stack)
				: Component.translatable("item.jaymoskingdoms.book_of_manners.of", Component.translatable("screen.jaymospowers.expressions." + name));
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack held = player.getItemInHand(hand);
			String name = expressionOf(held);
			if (name == null) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp) {
				level.playSound(null, sp.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
				if (PowersCompat.learnExpression(sp, name) && !sp.hasInfiniteMaterials()) {
					held.shrink(1);
				}
			}
			return InteractionResult.SUCCESS;
		}
	}

	public static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("book_of_manners"));
		BOOK = Registry.register(BuiltInRegistries.ITEM, key, new Book(new Item.Properties().setId(key).stacksTo(1)));
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && !world.isClientSide() && entity instanceof Villager v && v.isAlive() && !v.isBaby()
				&& v.getTradingPlayer() == null && PowersCompat.hasExpressions()) {
				stock(v);
			}
			return InteractionResult.PASS;
		});
	}

	/** The expression {@code stack} teaches, or null. */
	static @Nullable String expressionOf(ItemStack stack) {
		if (!stack.is(BOOK)) {
			return null;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String name = data == null ? "" : data.copyTag().getStringOr(KEY, "");
		return ALL.contains(name) ? name : null;
	}

	/** A book of manners teaching {@code name}. */
	static ItemStack book(String name) {
		ItemStack stack = new ItemStack(BOOK);
		CompoundTag tag = new CompoundTag();
		tag.putString(KEY, name);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** Puts {@code v}'s books on their trades, once, if they sell them. */
	private static void stock(Villager v) {
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		if (!SELLERS.contains(job)) {
			return;
		}
		MerchantOffers offers = v.getOffers();
		for (MerchantOffer offer : offers) {
			if (offer.getResult().is(BOOK)) {
				return;
			}
		}
		List<String> books = new ArrayList<>(ALL);
		books.removeAll(TAUGHT);
		java.util.Collections.shuffle(books, new Random(v.getUUID().getLeastSignificantBits()));
		for (String name : books.subList(0, STOCKED)) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, PRICE), book(name), USES, XP, PRICE_MULTIPLIER));
		}
	}

	// ---- teachers ---------------------------------------------------------------------------------------------------------

	/** What {@code who} would teach {@code player} now: dance, chicken, belch then fart; null for one who teaches nothing. */
	private static @Nullable String lesson(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || !PowersCompat.hasExpressions()) {
			return null;
		}
		if (v.isBaby()) {
			return "chicken";
		}
		if (Bards.holdsLute(v)) {
			return "dance";
		}
		if (Remedies.inTavern(player.level(), v)) {
			return PowersCompat.knowsExpression(player, "belch") ? "fart" : "belch";
		}
		return null;
	}

	/** Show me is offered: to someone who teaches something you don't know yet. */
	public static boolean offered(ServerPlayer player, LivingEntity who) {
		String lesson = lesson(player, who);
		return lesson != null && !PowersCompat.knowsExpression(player, lesson);
	}

	/** The hail wheel's Show me: they show you how, and you have it. */
	public static void teach(ServerLevel level, ServerPlayer player, Villager v) {
		String lesson = lesson(player, v);
		if (lesson == null) {
			return;
		}
		int n = level.getRandom().nextInt(LINES);
		if (Recollections.rememberer(v) && Recollections.refuses(v, player) || McaCompat.isMca(v) && McaCompat.heartsOf(v, player) < 0) {
			Speech.sayTo(level, v, player, Component.translatable("lessons.jaymoskingdoms.refuse." + n), Speech.YELLOW);
			return;
		}
		if (PowersCompat.knowsExpression(player, lesson)) {
			Speech.sayTo(level, v, player, Component.translatable("lessons.jaymoskingdoms.known." + n), Speech.WHITE);
			return;
		}
		Speech.sayTo(level, v, player, Component.translatable("lessons.jaymoskingdoms.teach." + lesson + "." + n), Speech.WHITE);
		v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		PowersCompat.learnExpression(player, lesson);
	}
}
