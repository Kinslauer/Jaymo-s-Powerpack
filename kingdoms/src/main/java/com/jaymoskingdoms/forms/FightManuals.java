package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Post;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.money.Money;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootTable;
import com.mojang.serialization.Codec;

/**
 * Fight manuals and reading (Andy's Kingdom Come pick w1, as written: "manuals found as loot or sold by scribes teach a combo
 * or forms practice once read; reading itself learnt from a scribe").
 * <ul>
 * <li>Two manuals: the <b>fencing manual</b> teaches one named combo you don't know yet (Jaymo's Powers' {@code Combos}),
 * the <b>book of forms</b> gives a weapon form's practice (a starter form if you know none, else the one you know least, as
 * a veteran's drill does). Read by holding use for {@link #READ_TICKS}; the book is used up once it has taught you
 * something, and kept if there was nothing left in it for you.</li>
 * <li>Reading has to be learnt: no one starts lettered ({@link #LETTERED}). A <b>scribe</b> (a grown librarian) teaches
 * letters for {@link #LETTERS_PRICE} on the hail wheel ({@link Hails.Act#LEARN_LETTERS}), and sells either manual for
 * {@link #MANUAL_PRICE} ({@link Hails.Act#BUY_MANUAL}).</li>
 * <li>Found as loot ({@link #CHESTS}): the weaponsmith's and the library's chests most, the forts and the dungeons now and
 * then.</li>
 * </ul>
 */
public final class FightManuals {
	// ---- tuning ----
	/** How long a manual takes to read (ticks). */
	static final int READ_TICKS = 60;
	/** The scribe's prices (emeralds' worth): a lesson in letters, a manual. */
	static final int LETTERS_PRICE = 6, MANUAL_PRICE = 8;
	/** Lines for each of the scribe's answers. */
	static final int LINES = 3;

	/** On a player: whether they can read. Saved, kept through death, synced to them (their client won't open a book they can't read). */
	public static final AttachmentType<Boolean> LETTERED = AttachmentRegistry.create(JaymosKingdoms.id("lettered"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** A chest's chance of a manual, by loot table id. */
	static final Map<String, Float> CHESTS = Map.ofEntries(
		Map.entry("minecraft:chests/village/village_weaponsmith", 0.25F),
		Map.entry("minecraft:chests/village/village_armorer", 0.08F),
		Map.entry("minecraft:chests/stronghold_library", 0.40F),
		Map.entry("minecraft:chests/stronghold_corridor", 0.06F),
		Map.entry("minecraft:chests/pillager_outpost", 0.12F),
		Map.entry("minecraft:chests/woodland_mansion", 0.15F),
		Map.entry("minecraft:chests/simple_dungeon", 0.08F),
		Map.entry("minecraft:chests/abandoned_mineshaft", 0.04F),
		Map.entry("minecraft:chests/bastion_other", 0.08F),
		Map.entry("minecraft:chests/ancient_city", 0.06F),
		Map.entry("jaymoskingdoms:chests/catacomb_vault", 0.15F));

	public static Item FENCING_MANUAL, FORMS_MANUAL;

	/** What a manual teaches. */
	enum Kind {
		FENCING, FORMS
	}

	private FightManuals() {
	}

	public static void register() {
		FENCING_MANUAL = item("fencing_manual", Kind.FENCING);
		FORMS_MANUAL = item("forms_manual", Kind.FORMS);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.accept(FENCING_MANUAL);
			output.accept(FORMS_MANUAL);
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			Float chance = key == null ? null : CHESTS.get(key.identifier().toString());
			if (chance != null && context.getRandom().nextFloat() < chance) {
				drops.add(new ItemStack(context.getRandom().nextBoolean() ? FENCING_MANUAL : FORMS_MANUAL));
			}
		});
	}

	private static Item item(String name, Kind kind) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Manual(new Item.Properties().setId(key).stacksTo(1), kind));
	}

	/** Whether {@code player} can read. */
	public static boolean lettered(Player player) {
		return Boolean.TRUE.equals(player.getAttached(LETTERED));
	}

	/** A fight manual: held use reads it, if you can read. */
	static final class Manual extends Item {
		final Kind kind;

		Manual(Properties properties, Kind kind) {
			super(properties);
			this.kind = kind;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!lettered(player)) {
				if (player instanceof ServerPlayer sp) {
					sp.sendOverlayMessage(Component.translatable("manual.jaymoskingdoms.cant_read"));
				}
				return InteractionResult.FAIL;
			}
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return READ_TICKS;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.TOOT_HORN;
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
			if (!(user instanceof ServerPlayer player) || !(level instanceof ServerLevel server)) {
				return stack;
			}
			if (read(server, player, this.kind)) {
				server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
				stack.consume(1, player);
			} else {
				player.sendOverlayMessage(Component.translatable("manual.jaymoskingdoms.nothing_new"));
			}
			return stack;
		}
	}

	/** {@code player} has read a manual of {@code kind}: what it teaches them, told in their Tidings. False if it taught nothing. */
	static boolean read(ServerLevel level, ServerPlayer player, Kind kind) {
		if (kind == Kind.FENCING) {
			String combo = PowersCompat.teachCombo(player);
			if (combo == null) {
				return false;
			}
			Post.aside(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.manual.combo", Component.translatable(combo)));
			return true;
		}
		List<String> known = Forms.known(player);
		if (known.isEmpty()) {
			for (String id : Forms.STARTER_FORMS) {
				if (!Forms.knows(player, id) && Forms.teach(player, id)) {
					Post.aside(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.manual.form", GuardDrills.formName(id)));
					return true;
				}
			}
			return false;
		}
		String pick = known.get(0);
		for (String id : known) {
			if (Forms.rank(player, id) < Forms.rank(player, pick)) {
				pick = id;
			}
		}
		Forms.practice(player, pick, GuardDrills.PRACTICE);
		Post.aside(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.manual.practice", GuardDrills.formName(pick)));
		return true;
	}

	// ---- the scribe ------------------------------------------------------------------------------------------------------

	/** Whether {@code who} is a scribe: a grown librarian, up and free. */
	static boolean scribe(LivingEntity who) {
		return who instanceof Villager v && v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && v.getTarget() == null
			&& v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN);
	}

	/** The hail wheel's acts on a scribe: learn letters (if you can't read yet), buy a manual. */
	public static long offered(ServerPlayer player, LivingEntity who) {
		if (!scribe(who)) {
			return 0L;
		}
		return (lettered(player) ? 0L : Hails.Act.LEARN_LETTERS.hiBit()) | Hails.Act.BUY_MANUAL.hiBit();
	}

	/** {@code act} on {@code mob}, if it's the scribe's: true if handled. */
	public static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		if (act != Hails.Act.LEARN_LETTERS && act != Hails.Act.BUY_MANUAL) {
			return false;
		}
		if (!scribe(mob)) {
			return true;
		}
		if (act == Hails.Act.LEARN_LETTERS) {
			if (lettered(player)) {
				return true;
			}
			if (!Money.charge(player, Money.worth(LETTERS_PRICE))) {
				say(level, mob, player, "broke", Money.text(player, Money.worth(LETTERS_PRICE)));
				return true;
			}
			player.setAttached(LETTERED, true);
			say(level, mob, player, "letters", Money.text(player, Money.worth(LETTERS_PRICE)));
			Post.aside(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.manual.lettered", mob.getDisplayName()));
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.9F);
			return true;
		}
		if (!Money.charge(player, Money.worth(MANUAL_PRICE))) {
			say(level, mob, player, "broke", Money.text(player, Money.worth(MANUAL_PRICE)));
			return true;
		}
		ItemStack manual = new ItemStack(level.getRandom().nextBoolean() ? FENCING_MANUAL : FORMS_MANUAL);
		if (!player.getInventory().add(manual)) {
			player.drop(manual, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		say(level, mob, player, lettered(player) ? "sold" : "sold_unlettered", Money.text(player, Money.worth(MANUAL_PRICE)));
		return true;
	}

	private static void say(ServerLevel level, Mob scribe, ServerPlayer player, String what, Component price) {
		Speech.sayPlainly(level, scribe, player, Component.translatable("manual.jaymoskingdoms.scribe." + what + "." + level.getRandom().nextInt(LINES),
			player.getDisplayName(), price), Speech.GOLD);
	}
}
