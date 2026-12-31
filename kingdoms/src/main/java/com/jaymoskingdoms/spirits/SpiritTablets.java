package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Hermits;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.Research;
import com.jaymoskingdoms.RoadKeepers;
import com.jaymoskingdoms.Rumours;
import com.jaymoskingdoms.Scholars;
import com.jaymoskingdoms.Scout;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.wild.DevilsPalm;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * Jung's ancient tablets (his forum post of 2026-10-26; Andy's tablet picks of 2026-12-17): a second way to a mana spirit,
 * beside the brush with death (which stays as it is, {@link SpiritSickness}).
 * <ul>
 * <li><b>The tablet</b> is old stone cut with runes; each names one of the five ({@link #KIND}). It's found rarely in desert
 * temples and the sunstep tombs and houses ({@link #LOOT}), bought from a wandering scholar ({@link Scholars}), or given to the
 * keeper of the Devil's Hole ({@code wild/DevilsHole}). It can be sold or given like anything else.</li>
 * <li><b>Only the attuned</b> can make anything of it: to anyone else the runes are scratches.</li>
 * <li><b>Reading it</b>: no common townsfolk can. A sage (a court wizard, an elder, a librarian), a hermit wizard, a keeper
 * with a spirit of their own, or a wandering scholar reads it for you ({@link #read}): whose runes they are, and the thin
 * place they send you to, with where the nearest one lies if they know of one ({@link #READ}).</li>
 * <li><b>The night</b>: at that thin place, use the read tablet after dark and keep watch ({@link Vigil}). Live there till
 * dawn and the spirit takes notice: the sickness begins as at death's door (up to five days, sooner with meditating,
 * casting or nearly dying). Die there, or go more than {@link #FLEE} blocks from where you began, and the tablet cracks
 * ({@link #CRACKED}): you need another. Sleeping through it only ends the watch.</li>
 * <li><b>Karma counts</b>: one heavy with blood is answered by the Reaper, as at death's door.</li>
 * <li><b>Already keeping a spirit</b>, nothing changes: your spirit reads the runes for you and says a line about whoever
 * cut them.</li>
 * </ul>
 * Thin places, by spirit (Andy's pick, 2026-12-17: the Devil's Palm and the Elemental Titans' shrines): Grimsby, who
 * carries the wind on his blade, the storm shrine; Varro the siege-mage, all amber bombards, the magma shrine (the Nether's
 * or the ashlands'); Ambrose the mender the tide shrine; Thessaly the frost shrine; the Quiet One the Devil's Palm
 * ({@link #PLACES}).
 */
public final class SpiritTablets {
	/** The thin place each spirit's tablet sends you to, by spirit kind (structure tags). */
	static final TagKey<Structure>[] PLACES = places();
	/** Their names in the lang file, by spirit kind ({@code tablet.jaymoskingdoms.place.<name>}). */
	static final String[] PLACE_NAMES = {"storm", "magma", "tide", "frost", "palm"};
	/** How far from where the watch began counts as fleeing (blocks); how far a reader looks for the place (rings of its spread). */
	static final int FLEE = 32, READ_RINGS = 12;
	/** How near (blocks) to the thin place's start or pieces counts as being there. */
	static final int THERE = 12;
	/** The chance of a tablet in a desert temple's chest, a sunstep tomb's, a sunstep house's. */
	static final float TEMPLE_CHANCE = 0.1F, TOMB_CHANCE = 0.12F, HOUSE_CHANCE = 0.05F;
	/** Ticks away from the game (logged out) that count as having left the watch. */
	static final int AWAY = 100;

	public static Item TABLET, CRACKED;
	/** Which of the five a tablet names (Spirits' kinds). */
	public static DataComponentType<Integer> KIND;
	/** The tablet has been read to you: you know whose it is and where it sends you. */
	public static DataComponentType<Boolean> READ;

	/** A night's watch under way: the spirit, where it began, and when the player was last seen keeping it (game time). */
	record Vigil(int kind, BlockPos at, long seen) {
		static final Codec<Vigil> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("kind").forGetter(Vigil::kind),
			BlockPos.CODEC.fieldOf("at").forGetter(Vigil::at),
			Codec.LONG.fieldOf("seen").forGetter(Vigil::seen)).apply(i, Vigil::new));
	}

	static final AttachmentType<Vigil> VIGIL = AttachmentRegistry.create(JaymosKingdoms.id("tablet_vigil"), builder -> builder.persistent(Vigil.CODEC));

	private SpiritTablets() {
	}

	@SuppressWarnings("unchecked")
	private static TagKey<Structure>[] places() {
		return new TagKey[] {
			TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("titan_shrine/storm")),
			TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("titan_shrine/magma")),
			TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("titan_shrine/tide")),
			TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("titan_shrine/frost")),
			DevilsPalm.TAG};
	}

	static void register() {
		KIND = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("tablet_spirit"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		READ = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("tablet_read"),
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
		ResourceKey<Item> tabletKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("spirit_tablet"));
		TABLET = Registry.register(BuiltInRegistries.ITEM, tabletKey, new Tablet(new Item.Properties().setId(tabletKey).stacksTo(1).rarity(Rarity.UNCOMMON)));
		ResourceKey<Item> crackedKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("cracked_spirit_tablet"));
		CRACKED = Registry.register(BuiltInRegistries.ITEM, crackedKey, new Item(new Item.Properties().setId(crackedKey).stacksTo(16)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(TABLET);
			output.accept(CRACKED);
		});
		// the rare find: desert temples, and the old sunstep people's tombs and houses
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			String id = table.unwrapKey().map(key -> key.identifier().toString()).orElse("");
			float chance = switch (id) {
				case "minecraft:chests/desert_pyramid", "minecraft:archaeology/desert_pyramid" -> TEMPLE_CHANCE;
				case "jaymoskingdoms:chests/old_age/sunstep_tomb" -> TOMB_CHANCE;
				case "jaymoskingdoms:chests/old_age/sunstep_house" -> HOUSE_CHANCE;
				default -> 0.0F;
			};
			if (chance > 0.0F && context.getRandom().nextFloat() < chance) {
				drops.add(make(context.getRandom()));
			}
		});
		// a reader: hold the tablet and use it on them
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !player.getItemInHand(hand).is(TABLET) || !(entity instanceof LivingEntity reader) || !reads(reader)) {
				return InteractionResult.PASS;
			}
			read(level, sp, reader, player.getItemInHand(hand));
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					watch(player);
				}
			}
		});
		// (before the death goes through, so the tablet cracks in the pack rather than after it has spilled)
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && player.hasAttached(VIGIL)) {
				fail(player, "died");
			}
			return true;
		});
	}

	/** A new tablet naming one of the five, by chance. */
	public static ItemStack make(RandomSource random) {
		ItemStack stack = new ItemStack(TABLET);
		stack.set(KIND, random.nextInt(Spirits.QUIET + 1));
		return stack;
	}

	static int kind(ItemStack stack) {
		return Math.clamp(stack.getOrDefault(KIND, 0), 0, Spirits.QUIET);
	}

	/** Who can read the runes: a sage, a hermit wizard, a keeper with a spirit of their own, a wandering scholar. */
	static boolean reads(LivingEntity e) {
		return e.isAlive() && (Research.sage(e) || Hermits.is(e) || FolkSpirits.keeper(e) || e.entityTags().contains(RoadKeepers.TAG) || Scholars.is(e));
	}

	/** {@code reader} reads {@code player}'s tablet: whose it is and where it sends them; only the attuned can be told. */
	static void read(ServerLevel level, ServerPlayer player, LivingEntity reader, ItemStack stack) {
		if (!Mana.attuned(player)) {
			Speech.tell(level, reader, player, Component.translatable("tablet.jaymoskingdoms.read.not_for_you"), Speech.WHITE);
			return;
		}
		int kind = kind(stack);
		stack.set(READ, true);
		Component spirit = Component.translatable("spirit.jaymoskingdoms." + Spirits.of(kind).id() + ".name");
		Component place = Component.translatable("tablet.jaymoskingdoms.place." + PLACE_NAMES[kind]);
		BlockPos at = Scout.nearest(level, PLACES[kind], player.blockPosition(), READ_RINGS);
		Component line = at == null
			? Component.translatable("tablet.jaymoskingdoms.read." + level.getRandom().nextInt(3), spirit, place)
			: Component.translatable("tablet.jaymoskingdoms.read.where", spirit, place, Rumours.words(player.position(), at));
		Speech.tell(level, reader, player, line, Speech.GOLD);
		level.playSound(null, reader.getX(), reader.getY(), reader.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 0.7F);
	}

	/** Whether {@code pos} is at a thin place of this tablet's spirit. */
	static boolean atPlace(ServerLevel level, BlockPos pos, int kind) {
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(PLACES[kind]);
		if (structures.isEmpty()) {
			return false;
		}
		for (var holder : structures.get()) {
			for (int dx = -THERE; dx <= THERE; dx += THERE) {
				for (int dz = -THERE; dz <= THERE; dz += THERE) {
					if (level.structureManager().getStructureAt(pos.offset(dx, 0, dz), holder.value()).isValid()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Using the tablet: the attuned at its place after dark begin the watch; a keeper's spirit reads it; else a word on why not. */
	static InteractionResult use(ServerPlayer player, ItemStack stack) {
		ServerLevel level = (ServerLevel) player.level();
		int kind = kind(stack);
		if (!Mana.attuned(player)) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.scratches").withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		if (player.hasAttached(Spirits.SPIRIT)) {
			// (your spirit reads the runes for you, and has something to say of who cut them)
			SpiritVoice.say(player, "tablet");
			return InteractionResult.SUCCESS;
		}
		if (!stack.getOrDefault(READ, false)) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.unread").withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		if (player.hasAttached(Spirits.SICK) || player.getAttachedOrElse(Spirits.RELEASED, false) || Reaper.has(player)) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.taken").withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		if (player.hasAttached(VIGIL)) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.watching").withStyle(ChatFormatting.DARK_AQUA));
			return InteractionResult.SUCCESS;
		}
		if (!atPlace(level, player.blockPosition(), kind)) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.not_here",
				Component.translatable("tablet.jaymoskingdoms.place." + PLACE_NAMES[kind])).withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		if (!DevilsPalm.night(level)) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.wait_dark").withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		player.setAttached(VIGIL, new Vigil(kind, player.blockPosition(), level.getGameTime()));
		player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.begin").withStyle(ChatFormatting.DARK_AQUA));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.5F);
		return InteractionResult.SUCCESS;
	}

	/** Once a second for a player on watch: gone too long, fled, asleep, or the dawn. */
	static void watch(ServerPlayer player) {
		Vigil vigil = player.getAttached(VIGIL);
		if (vigil == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		if (now - vigil.seen() > AWAY + 20L || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(vigil.at())) > (double) FLEE * FLEE) {
			fail(player, "fled");
			return;
		}
		if (player.isSleeping()) {
			// (sleeping through it isn't keeping watch: the watch ends, the tablet is whole)
			player.removeAttached(VIGIL);
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.slept").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!DevilsPalm.night(level)) {
			dawn(player, vigil);
			return;
		}
		player.setAttached(VIGIL, new Vigil(vigil.kind(), vigil.at(), now));
	}

	/** Lived till dawn at the thin place: the spirit takes notice (or, to one heavy with blood, the Reaper). The tablet is spent. */
	static void dawn(ServerPlayer player, Vigil vigil) {
		player.removeAttached(VIGIL);
		ItemStack tablet = find(player, vigil.kind());
		if (tablet == null) {
			player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.lost").withStyle(ChatFormatting.GRAY));
			return;
		}
		tablet.shrink(1);
		ServerLevel level = (ServerLevel) player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7F, 0.6F);
		if (Karma.answer(player) == Karma.Answer.REAPER) {
			Karma.bindReaper(player);
			Reaper.answer(player);
			return;
		}
		SpiritSickness.begin(player, vigil.kind());
	}

	/** Died at the watch, or left it: the tablet cracks. */
	static void fail(ServerPlayer player, String why) {
		Vigil vigil = player.getAttached(VIGIL);
		player.removeAttached(VIGIL);
		ItemStack tablet = vigil == null ? null : find(player, vigil.kind());
		if (tablet == null) {
			return;
		}
		int slot = player.getInventory().findSlotMatchingItem(tablet);
		tablet.shrink(1);
		ItemStack cracked = new ItemStack(CRACKED);
		if (slot < 0 || !player.getInventory().getItem(slot).isEmpty() || !player.getInventory().add(slot, cracked)) {
			player.getInventory().placeItemBackInInventory(cracked, Prediction.SERVER_ONLY);
		}
		player.sendOverlayMessage(Component.translatable("tablet.jaymoskingdoms.cracked." + why).withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DECORATED_POT_SHATTER, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/** The read tablet of this spirit that {@code player} carries, or null. */
	static @Nullable ItemStack find(Player player, int kind) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(TABLET) && kind(s) == kind && s.getOrDefault(READ, false)) {
				return s;
			}
		}
		return null;
	}

	/** The tablet. */
	static final class Tablet extends Item {
		Tablet(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (level.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			return SpiritTablets.use(sp, player.getItemInHand(hand));
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
			if (!stack.getOrDefault(READ, false)) {
				tooltip.accept(Component.translatable("tablet.jaymoskingdoms.tip.unread").withStyle(ChatFormatting.GRAY));
				return;
			}
			int kind = kind(stack);
			tooltip.accept(Component.translatable("tablet.jaymoskingdoms.tip.read", Component.translatable("spirit.jaymoskingdoms." + Spirits.of(kind).id() + ".name"),
				Component.translatable("tablet.jaymoskingdoms.place." + PLACE_NAMES[kind])).withStyle(ChatFormatting.DARK_AQUA));
		}
	}
}
