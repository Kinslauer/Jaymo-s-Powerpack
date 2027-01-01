package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Rangers;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The four hunter lodges (RPG classes, patch 2, rows W8 and W9; the idea after the Witcher add-on's schools, which is All
 * Rights Reserved: none of its names, lore or numbers are used). Before the guild there were lodges, each with its own way of
 * hunting; the guild is what is left of them, and their halls are ruins now ({@link HunterGraves}). Each lodge's way:
 * <ul>
 * <li><b>Glassmere</b>, the signs: a sign made cuts what is left of the other signs' waits to half ({@link #GLASS_KEEP}).</li>
 * <li><b>Redthorn</b>, quick bleeding cuts: a blow on a foe already under a bad effect opens a bleeding wound
 * ({@link #THORN_BLEED}).</li>
 * <li><b>Ironbarrow</b>, heavy armour that shrugs off harm: harm taken braces the body, and the next harm within
 * {@link #BRACE_TICKS} is a little less ({@link #BRACE_CUT}).</li>
 * <li><b>Greyfell</b>, balanced: for {@link #CHARGE_TICKS} after a sign, blows carry a little magic harm ({@link #CHARGE_HARM}).</li>
 * </ul>
 * A hunter joins a lodge by reading its manual, found in hunters' graves and the lost lodges' halls ({@link Manual}): it sets
 * their lodge for the life ({@link #LODGE}), and a hunter keeps only one. Only a Hunter may.
 * <p>
 * A lodge's way is its <b>gift</b>, and it works only for one of the lodge wearing that lodge's full master set
 * ({@link LodgeArmour}). Its <b>medallion</b> ({@link #MEDALLIONS}), worn at the neck in the amulet slot as a holy symbol is
 * worn, strengthens the gift for one in the master set (W9; Andy's example: "a cast halves your sign waits", here cut to a
 * quarter, {@link #GLASS_KEEP_MEDAL}).
 */
public final class HunterLodges {
	/** A lodge: its id (item ids and the saved lodge), its colour, and whether its armour is light (the tailor's) or forged (the anvil's). */
	public enum Lodge {
		GLASSMERE("glassmere", 0x8FB8E8, true), REDTHORN("redthorn", 0xB0303A, true), IRONBARROW("ironbarrow", 0x8A8A92, false),
		GREYFELL("greyfell", 0x9AA890, false);

		public final String id;
		public final int colour;
		public final boolean light;

		Lodge(String id, int colour, boolean light) {
			this.id = id;
			this.colour = colour;
			this.light = light;
		}

		public static @Nullable Lodge byId(@Nullable String id) {
			for (Lodge l : values()) {
				if (l.id.equals(id)) {
					return l;
				}
			}
			return null;
		}
	}

	/** Glassmere: the share of the other signs' waits left after a sign; with the medallion. */
	static final float GLASS_KEEP = 0.5F, GLASS_KEEP_MEDAL = 0.25F;
	/** Redthorn: the bleed a blow opens (seconds); with the medallion. */
	static final int THORN_BLEED = 3, THORN_BLEED_MEDAL = 5;
	/** Ironbarrow: how long a hurt braces the body (ticks), and how much less the next harm is; with the medallion. */
	static final int BRACE_TICKS = 60;
	static final float BRACE_CUT = 0.15F, BRACE_CUT_MEDAL = 0.25F;
	/** Greyfell: how long blows carry magic after a sign (ticks), and how much harm they add; with the medallion. */
	static final int CHARGE_TICKS = 160;
	static final float CHARGE_HARM = 1.5F, CHARGE_HARM_MEDAL = 2.5F;

	/** The lodge a player keeps (its id), for the life: saved, kept through death, synced to its own player (the manual's tooltip). */
	public static final AttachmentType<String> LODGE = AttachmentRegistry.create(JaymosKingdoms.id("hunter_lodge"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.targetOnly()));

	/** Each lodge's manual and medallion, in {@link Lodge} order. */
	public static final Item[] MANUALS = new Item[Lodge.values().length], MEDALLIONS = new Item[Lodge.values().length];

	/** Until when (game time) an Ironbarrow hunter is braced, and a Greyfell hunter's blows carry magic. */
	private static final Map<UUID, Long> BRACED = new HashMap<>(), CHARGED = new HashMap<>();

	private HunterLodges() {
	}

	/** The manuals and medallions (from {@link JaymosKingdoms}, with the other items). */
	public static void registerItems() {
		for (Lodge l : Lodge.values()) {
			ResourceKey<Item> manual = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(l.id + "_lodge_manual"));
			MANUALS[l.ordinal()] = Registry.register(BuiltInRegistries.ITEM, manual, new Manual(l, new Item.Properties().setId(manual).stacksTo(1)
				.rarity(Rarity.UNCOMMON)));
			ResourceKey<Item> medal = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(l.id + "_medallion"));
			MEDALLIONS[l.ordinal()] = Registry.register(BuiltInRegistries.ITEM, medal, new Medallion(l, new Item.Properties().setId(medal).stacksTo(1)
				.rarity(Rarity.RARE)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			Item after = Items.WRITABLE_BOOK;
			for (Item item : MANUALS) {
				output.insertAfter(after, item);
				after = item;
			}
			for (Item item : MEDALLIONS) {
				output.insertAfter(after, item);
				after = item;
			}
		});
	}

	/** From {@link HunterWays#register}. */
	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(HunterLodges::damaged);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BRACED.remove(handler.player.getUUID());
			CHARGED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BRACED.clear();
			CHARGED.clear();
		});
	}

	/** The lodge {@code player} keeps, or null (both sides). */
	public static @Nullable Lodge of(Player player) {
		return Lodge.byId(player.getAttached(LODGE));
	}

	/** Whether {@code player} has {@code lodge}'s gift now: one of the lodge, in its full master set. */
	static boolean gifted(Player player, Lodge lodge) {
		return of(player) == lodge && LodgeArmour.fullMaster(player, lodge);
	}

	/** Whether {@code player} wears {@code lodge}'s medallion at the neck (asked only of one {@link #gifted}: it strengthens the gift). */
	static boolean medal(Player player, Lodge lodge) {
		Item medallion = MEDALLIONS[lodge.ordinal()];
		for (ItemStack worn : PowersCompat.baubles(player)) {
			if (worn.is(medallion)) {
				return true;
			}
		}
		return false;
	}

	/** {@code player} reads {@code lodge}'s manual: a hunter with no lodge yet takes up its way for the life. */
	static void join(ServerPlayer player, ServerLevel level, Lodge lodge) {
		Lodge kept = of(player);
		if (kept == lodge) {
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.5F, 0.7F);
			return;
		}
		if (!Rangers.hunter(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lodge.not_hunter"));
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.6F, 0.8F);
			return;
		}
		if (kept != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lodge.other"));
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.6F, 0.8F);
			return;
		}
		player.setAttached(LODGE, lodge.id);
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9F, 0.8F);
		level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6F, 0.9F);
		Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.4F, lodge.colour);
		Fx.burst(level, player.getX(), player.getEyeY(), player.getZ(), lodge.colour, 0.8F, 10, 0.3, 0.3, 0.3);
	}

	// ---- the gifts ------------------------------------------------------------------------------------------------------------

	/** {@code player} made sign {@code which} (from {@link HunterSigns#spent}): Glassmere's waits cut, Greyfell's blows charged. */
	static void signed(ServerPlayer player, int which) {
		if (gifted(player, Lodge.GLASSMERE)) {
			HunterSigns.cutWaits(player, which, medal(player, Lodge.GLASSMERE) ? GLASS_KEEP_MEDAL : GLASS_KEEP);
		}
		if (gifted(player, Lodge.GREYFELL)) {
			CHARGED.put(player.getUUID(), player.level().getGameTime() + CHARGE_TICKS);
		}
	}

	/**
	 * What the gifts do to a blow (from {@link HunterWays#dealt}): an Ironbarrow hunter braced takes less (and the brace is
	 * spent, unless the hurt time will turn the blow away); a Greyfell hunter's blow after a sign carries magic.
	 */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		long now = target.level().getGameTime();
		if (target instanceof ServerPlayer hunter && target.hurtTime == 0 && BRACED.getOrDefault(hunter.getUUID(), 0L) > now
			&& gifted(hunter, Lodge.IRONBARROW)) {
			BRACED.remove(hunter.getUUID());
			amount *= 1.0F - (medal(hunter, Lodge.IRONBARROW) ? BRACE_CUT_MEDAL : BRACE_CUT);
		}
		// (a bleed's tick is no blow)
		if (source.getEntity() instanceof ServerPlayer hunter && source.getDirectEntity() == hunter && hunter != target && !CombatArts.bleedTick()
			&& CHARGED.getOrDefault(hunter.getUUID(), 0L) > now && gifted(hunter, Lodge.GREYFELL)) {
			amount += medal(hunter, Lodge.GREYFELL) ? CHARGE_HARM_MEDAL : CHARGE_HARM;
			if (target.level() instanceof ServerLevel level) {
				level.sendParticles(Fx.mote(Lodge.GREYFELL.colour, 0.7F), target.getX(), target.getY(0.6), target.getZ(), 4, 0.2, 0.3, 0.2, 0.01);
			}
		}
		return amount;
	}

	/** Harm landed: an Ironbarrow hunter is braced for the next; a Redthorn hunter's blow on a foe under a bad effect bleeds it. */
	private static void damaged(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (taken <= 0.0F) {
			return;
		}
		if (victim instanceof ServerPlayer hunter && gifted(hunter, Lodge.IRONBARROW)) {
			BRACED.put(hunter.getUUID(), hunter.level().getGameTime() + BRACE_TICKS);
		}
		// (a bleed's own tick never opens another: the wound would never close, and the bleeds' list is being walked)
		if (source.getEntity() instanceof ServerPlayer hunter && source.getDirectEntity() == hunter && hunter != victim && victim.isAlive() && !blocked
			&& !CombatArts.bleedTick() && afflicted(victim) && gifted(hunter, Lodge.REDTHORN) && hunter.level() instanceof ServerLevel level) {
			CombatArts.bleed(level, hunter, victim, medal(hunter, Lodge.REDTHORN) ? THORN_BLEED_MEDAL : THORN_BLEED);
		}
	}

	/** Whether {@code e} is under a bad effect. */
	private static boolean afflicted(LivingEntity e) {
		for (MobEffectInstance effect : e.getActiveEffects()) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				return true;
			}
		}
		return false;
	}

	// ---- the items --------------------------------------------------------------------------------------------------------------

	/** A lodge's manual: read (used), it sets the reader's lodge for the life, if they are a Hunter and keep none yet. */
	public static final class Manual extends Item {
		final Lodge lodge;

		Manual(Lodge lodge, Item.Properties properties) {
			super(properties);
			this.lodge = lodge;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				join(sp, server, this.lodge);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.lodge." + this.lodge.id).withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.lodge_manual").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	/** A lodge's medallion, worn at the neck: with the lodge's master set on, its gift is stronger. */
	public static final class Medallion extends Item {
		final Lodge lodge;

		Medallion(Lodge lodge, Item.Properties properties) {
			super(properties);
			this.lodge = lodge;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.lodge." + this.lodge.id).withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.lodge_medallion").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	/** Every lodge, for loot. */
	static List<Lodge> all() {
		return List.of(Lodge.values());
	}
}
