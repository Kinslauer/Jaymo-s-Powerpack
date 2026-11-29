package com.jaymospowers.costume;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/**
 * (0.11.66) Costumes, stage 1: design one at the Costume Table ({@link CostumeTableBlock}, the designer screen), sew it
 * (wool, leather, string and the dyes it uses), and put it on by using the costume item. A worn costume lives on the
 * player ({@link #WORN}: synced to everyone; (0.19.49) dying leaves it on the body, {@link CorpseCostume}), over the body in every pose, with the armour under it
 * still protecting but not drawn. Take it off at a table or with {@code /costume off}.
 * <p>
 * Later stages read the worn design: {@link #masked} is the hook for a secret identity ({@link SecretIdentity}, 0.11.70).
 * <p>
 * (0.12.3) The mask button (Andy: "costume mask button. all costumes should have a button"): the mask key (' by
 * default) or the designer's Mask button takes the costume's head piece off and puts it back ({@link #toggleMask}),
 * the rest of the costume staying on. With it off ({@link #UNMASKED}, synced to everyone) the head piece isn't drawn,
 * the face shows and a face-hiding mask hides nobody. A costume put on starts with its mask on.
 */
public final class Costume {
	/** On a player: the costume they wear (synced to everyone, kept through death). */
	public static final AttachmentType<CostumeDesign> WORN = AttachmentRegistry.create(JaymosPowers.id("worn_costume"),
		builder -> builder.persistent(CostumeDesign.CODEC).copyOnDeath().syncWith(CostumeDesign.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** (0.12.3) On a player: their costume's head piece is off (synced to everyone: they see the face). Cleared with the costume. */
	public static final AttachmentType<Boolean> UNMASKED = AttachmentRegistry.create(JaymosPowers.id("costume_unmasked"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/**
	 * (0.19.49) On a dead player's corpse (Jaymo's Kitchen's): the costume they died in, still on the body (synced to
	 * everyone, saved with the corpse) until someone pulls it off ({@link CorpseCostume}).
	 */
	public static final AttachmentType<CostumeDesign> CORPSE_WORN = AttachmentRegistry.create(JaymosPowers.id("corpse_costume"),
		builder -> builder.persistent(CostumeDesign.CODEC).syncWith(CostumeDesign.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** (0.19.49) On a corpse: its costume's head piece was off when they died (the face shows). */
	public static final AttachmentType<Boolean> CORPSE_UNMASKED = AttachmentRegistry.create(JaymosPowers.id("corpse_costume_unmasked"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/**
	 * On a player: the pattern pieces they have learned from Costume Patterns ({@link CostumePatterns}), as piece keys
	 * ({@code mask:domino}). Synced to them alone (the designer reads it), kept through death.
	 */
	public static final AttachmentType<java.util.List<String>> LEARNED = AttachmentRegistry.create(JaymosPowers.id("costume_learned"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()),
			AttachmentSyncPredicate.targetOnly()));
	/**
	 * On a player: when their symbiote began taking their costume's shape (game time; synced to everyone, for the costume
	 * forming over the goo). Andy (2026-11-29): "if you encounter it wearing a suit, it will first materialize as itself,
	 * then form bit by bit into your costume. commenting over time, the whole process taking about a minute." Gone once it
	 * has ({@link CostumeDesign#organic}), or the costume or the symbiote is.
	 */
	public static final AttachmentType<Long> ADOPTING = AttachmentRegistry.create(JaymosPowers.id("costume_adopting"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** How long a symbiote takes to become the costume worn when it bonded (ticks), and when it comments on it. */
	public static final int ADOPT_TICKS = 1200;
	/** On an armour stand: the costume it is dressed in (synced to everyone, so the client draws it; {@link CostumeStand}). */
	public static final AttachmentType<CostumeDesign> STAND = AttachmentRegistry.create(JaymosPowers.id("stand_costume"),
		builder -> builder.persistent(CostumeDesign.CODEC).syncWith(CostumeDesign.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** (0.12.3) The mask key can't flip the mask again sooner than this (ticks). */
	static final int MASK_COOLDOWN = 10;
	/** The sound of the mask coming off and going on: pitches. */
	static final float MASK_OFF_PITCH = 1.3F, MASK_ON_PITCH = 1.1F;
	/** (server) When each player last flipped their mask (game time). */
	private static final Map<UUID, Long> LAST_MASK = new ConcurrentHashMap<>();

	/** On a costume item: its design. */
	public static DataComponentType<CostumeDesign> DESIGN;
	public static Block TABLE;
	/** The Wardrobe: your looks, costumes and carried weapons in one screen ({@link WardrobeBlock}). */
	public static Block WARDROBE;
	public static Item COSTUME;

	private Costume() {
	}

	public static void init() {
		MaskMotion.register();
		DESIGN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("costume_design"),
			DataComponentType.<CostumeDesign>builder().persistent(CostumeDesign.CODEC).networkSynchronized(CostumeDesign.STREAM_CODEC).build());
		ResourceKey<Block> tableKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("costume_table"));
		TABLE = Registry.register(BuiltInRegistries.BLOCK, tableKey, new CostumeTableBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(2.5F).sound(SoundType.WOOD).setId(tableKey)));
		item("costume_table", p -> new BlockItem(TABLE, p.useBlockDescriptionPrefix()));
		ResourceKey<Block> wardrobeKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("wardrobe"));
		WARDROBE = Registry.register(BuiltInRegistries.BLOCK, wardrobeKey, new WardrobeBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.PODZOL).strength(2.5F).sound(SoundType.WOOD).noOcclusion().setId(wardrobeKey)));
		item("wardrobe", p -> new BlockItem(WARDROBE, p.useBlockDescriptionPrefix()));
		COSTUME = item("costume", p -> new CostumeItem(p.stacksTo(1).component(DESIGN, CostumeDesign.DEFAULT)));
		CostumeNet.init();
		CostumePatterns.init();
		CostumePlating.init();
		CostumeStand.init();
		CostumeTailoring.init();
		CostumeWear.init();
		SecretIdentity.init();
		CorpseCostume.init();
		HoodedCloak.init();
		NightCloak.init();
		Rally.init();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(TABLE);
			output.accept(WARDROBE);
			output.accept(CostumeItem.of(CostumeDesign.DEFAULT));
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(Commands.literal("costume")
			.then(Commands.literal("off").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!takeOff(player)) {
					c.getSource().sendFailure(Component.translatable("message.jaymospowers.costume.none"));
					return 0;
				}
				return 1;
			}))
			// (0.12.3) the mask key's, as a command
			.then(Commands.literal("mask").executes(c -> {
				toggleMask(c.getSource().getPlayerOrException());
				return 1;
			}))));
	}

	private static Item item(String id, Function<Item.Properties, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
	}

	/** The costume this player wears, or null (on either side). */
	public static @Nullable CostumeDesign worn(Player player) {
		return player.getAttached(WORN);
	}

	/**
	 * A symbiote's host wears no cloth: the symbiote has taken the costume's shape as its suit (Andy: "any symbiote user
	 * with a costume has the symbiote take that shape for its suit instead, so it can be called on and off at will like
	 * the default suit does"). The design stays in {@link #WORN}; it shows only while the suit is called ({@link #shown}).
	 * Either side.
	 */
	public static boolean symbioteShape(Player player) {
		return worn(player) != null && shapes(player);
	}

	/**
	 * Whether this player's symbiote takes their costume's shape: a bonded black or white one. (Andy, 2026-11-29) The red
	 * one forms no small suit, so a red host's costume stays cloth, worn and torn like anyone's. Either side.
	 */
	private static boolean shapes(Player player) {
		return com.jaymospowers.power.web.WebSymbiote.isBonded(player)
			&& com.jaymospowers.power.web.WebSymbioteStrains.of(player) != com.jaymospowers.power.web.WebSymbioteStrain.RED;
	}

	/**
	 * (Andy, 2026-11-29: "It should adopt the style if you equip it after acquiring the symbiote") A costume put on by a
	 * host whose black or white symbiote is already theirs: the symbiote takes it into itself there and then. It is its own
	 * suit from now on ({@link CostumeDesign#organic}): no cloth to tear, its rips close up while worn
	 * ({@link CostumeWear}), and it stays its own after the suit is withdrawn. Server.
	 */
	static void adopt(ServerPlayer player) {
		CostumeDesign worn = worn(player);
		player.removeAttached(ADOPTING);
		if (worn != null && !worn.organic() && shapes(player)) {
			player.setAttached(WORN, worn.withOrganic(true));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.symbiote_claims"));
		}
	}

	/**
	 * A symbiote that bonded with a host already in a costume: it covers them as itself first (its debut, the first
	 * encounter always being it engulfing you), and then, from {@code start} (game time), becomes the costume bit by bit
	 * over {@link #ADOPT_TICKS}. The red one never does (it wears no small suit). From WebSymbiote.bond. Server.
	 */
	public static void beginAdopting(ServerPlayer player, long start) {
		CostumeDesign worn = worn(player);
		if (worn == null || worn.organic() || !shapes(player)) {
			player.removeAttached(ADOPTING);
			return;
		}
		player.setAttached(ADOPTING, start);
	}

	/**
	 * How far this player's symbiote is through becoming their costume, 0-1 (0 until it begins), or -1 if it isn't (the
	 * costume is already its own, or there's none, or no such symbiote). Either side.
	 */
	public static float adoption(Player player) {
		Long start = player.getAttached(ADOPTING);
		if (start == null || !symbioteShape(player)) {
			return -1.0F;
		}
		return net.minecraft.util.Mth.clamp((player.level().getGameTime() - start) / (float)ADOPT_TICKS, 0.0F, 1.0F);
	}

	/** Every second: the symbiote's progress into its host's costume, its comments on the way, and the end of it. Server. */
	static void adoptTick(ServerPlayer player) {
		CostumeDesign worn = worn(player);
		Long start = player.getAttached(ADOPTING);
		if (worn == null || worn.organic() || !shapes(player)) {
			if (start != null) {
				player.removeAttached(ADOPTING);
			}
			return;
		}
		long now = player.level().getGameTime();
		if (start == null) {
			// a host in a costume their symbiote hasn't taken (bonded in it before this, or its suit was away): it begins
			// as soon as its suit is on them
			if (com.jaymospowers.power.web.WebSymbiote.suitShown(player)) {
				player.setAttached(ADOPTING, now);
			}
			return;
		}
		long age = now - start;
		if (age < 0) {
			return;
		}
		if (age >= ADOPT_TICKS) {
			player.removeAttached(ADOPTING);
			player.setAttached(WORN, worn.withOrganic(true));
			com.jaymospowers.power.web.WebSymbiote.whisper(player, "adopt_done");
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.9F, 0.6F);
			return;
		}
		// a line as it starts, a third of the way and two thirds (this runs once a second: each window is a second wide)
		for (int i = 0; i < 3; i++) {
			long at = (long)ADOPT_TICKS * i / 3;
			if (age >= at && age < at + ADOPT_CHECK_TICKS) {
				com.jaymospowers.power.web.WebSymbiote.whisper(player, "adopt_" + (i + 1));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.6F, 0.5F + i * 0.1F);
			}
		}
	}

	/** How often {@link #adoptTick} runs (ticks). */
	static final int ADOPT_CHECK_TICKS = 20;

	/**
	 * The costume showing on this player now, or null (either side): the one they wear, unless a symbiote wears its
	 * shape ({@link #symbioteShape}) and its suit is withdrawn, or swollen into the big body.
	 */
	public static @Nullable CostumeDesign shown(Player player) {
		CostumeDesign worn = worn(player);
		if (worn == null || !shapes(player)) {
			return worn;
		}
		Long adopting = player.getAttached(ADOPTING);
		if (adopting != null && player.level().getGameTime() < adopting) {
			// it hasn't begun to take the costume's shape: the suit is itself
			return null;
		}
		return com.jaymospowers.power.web.WebSymbiote.suitShown(player) && !com.jaymospowers.power.web.WebSymbiote.bulked(player) ? worn : null;
	}

	/** Whether this player's face is hidden by their costume (for a later secret identity). */
	public static boolean masked(Player player) {
		// (0.11.82) a Rig Helm hides the face too
		return faceHidden(player) || com.jaymospowers.rig.Rig.helmIdentity(player) != null || BanditMask.wears(player);
	}

	/** (0.12.3) Whether this player's costume's head piece is off just now (either side). */
	public static boolean unmasked(Player player) {
		return Boolean.TRUE.equals(player.getAttached(UNMASKED));
	}

	/** (0.12.3) Whether the costume itself hides the face: a face-hiding mask that is on (either side). */
	public static boolean faceHidden(Player player) {
		// (a symbiote's shape hides nobody while its suit is withdrawn)
		CostumeDesign worn = shown(player);
		return worn != null && worn.mask().hidesFace && !unmasked(player);
	}

	/**
	 * (0.14.3) Whether this player has a hood up: the worn costume's head piece is a hood ({@link CostumeDesign.Mask#isHood})
	 * and on, with the face not hidden (either side).
	 */
	public static boolean hooded(Player player) {
		CostumeDesign worn = shown(player);
		return worn != null && worn.mask().isHood() && !unmasked(player) && !faceHidden(player);
	}

	/**
	 * (0.12.3) The mask key (server): the worn costume's head piece comes off, or goes back on. A costume without one,
	 * or none at all, with a Rig Helm on: the Helm's faceplate flips instead.
	 */
	public static void toggleMask(ServerPlayer player) {
		if (player.isSpectator()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST_MASK.get(player.getUUID());
		if (last != null && now - last >= 0 && now - last < MASK_COOLDOWN) {
			return;
		}
		LAST_MASK.put(player.getUUID(), now);
		CostumeDesign worn = worn(player);
		if (worn == null || worn.mask() == CostumeDesign.Mask.NONE) {
			if (worn == null && HoodedCloak.wears(player)) {
				// (0.21.41) a hood joined to a cloak: down onto the back, or back up
				MaskMotion.begin(player, () -> HoodedCloak.toggle(player));
				return;
			}
			if (com.jaymospowers.rig.Rig.wears(player, com.jaymospowers.rig.Rig.Piece.HELM)) {
				MaskMotion.begin(player, () -> com.jaymospowers.rig.RigHelm.toggleFace(player));
				return;
			}
			if (com.jaymospowers.power.web.WebSymbiote.suitShown(player)) {
				// (0.13.23) the symbiote's suit: its mask comes off (or flows back over the face)
				MaskMotion.begin(player, () -> com.jaymospowers.power.web.WebSymbiote.toggleMask(player));
				return;
			}
			if (schoolMask(player, false)) {
				// (Andy, 2026-11-12) a Weapon Forms school's mask (Jaymo's Kingdoms): off into the pack, or on from it
				MaskMotion.begin(player, () -> schoolMask(player, true));
				return;
			}
			player.sendOverlayMessage(Component.translatable(worn == null ? "message.jaymospowers.costume.none" : "message.jaymospowers.costume.no_mask"));
			return;
		}
		if (!unmasked(player) && symbioteShape(player) && com.jaymospowers.power.web.WebSymbiote.suitShown(player)
			&& com.jaymospowers.power.web.WebSymbiote.fightsMask(player)) {
			// (Andy, 2026-11-25) a symbiote in a host without the Web fights them for the mask, every time
			return;
		}
		MaskMotion.begin(player, () -> flipMask(player));
	}

	/** The worn costume's head piece comes off if it's on (a won fight with a symbiote's suit that wears its shape). */
	public static void maskOff(ServerPlayer player) {
		if (!unmasked(player)) {
			flipMask(player);
		}
	}

	/** The worn costume's head piece, off or back on (the hands are at the face). */
	private static void flipMask(ServerPlayer player) {
		CostumeDesign worn = worn(player);
		if (worn == null || worn.mask() == CostumeDesign.Mask.NONE) {
			return;
		}
		boolean off = !unmasked(player);
		if (off) {
			player.setAttached(UNMASKED, true);
		} else {
			player.removeAttached(UNMASKED);
		}
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.7F,
			off ? MASK_OFF_PITCH : MASK_ON_PITCH);
		Component piece = Component.translatable("costume.jaymospowers.mask." + worn.mask().getSerializedName());
		player.sendOverlayMessage(Component.translatable(off ? "message.jaymospowers.costume.mask_off" : "message.jaymospowers.costume.mask_on", piece));
		// the face is out (or hidden again): who you're seen as follows
		SecretIdentity.update(player);
	}

	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle schoolMaskable, schoolToggle;
	private static boolean schoolLooked;

	/** Jaymo's Kingdoms' school masks ({@code Schools.maskable} / {@code toggleMask}, by reflection): whether there's one, or flip it. */
	private static boolean schoolMask(ServerPlayer player, boolean flip) {
		if (!schoolLooked) {
			schoolLooked = true;
			try {
				Class<?> schools = Class.forName("com.jaymoskingdoms.forms.Schools");
				java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(boolean.class, ServerPlayer.class);
				schoolMaskable = java.lang.invoke.MethodHandles.publicLookup().findStatic(schools, "maskable", type);
				schoolToggle = java.lang.invoke.MethodHandles.publicLookup().findStatic(schools, "toggleMask", type);
			} catch (ReflectiveOperationException | LinkageError e) {
				schoolMaskable = schoolToggle = null;
			}
		}
		java.lang.invoke.MethodHandle h = flip ? schoolToggle : schoolMaskable;
		if (h == null) {
			return false;
		}
		try {
			boolean moved = (boolean)h.invokeExact(player);
			if (moved && flip) {
				player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.7F,
					MASK_OFF_PITCH);
				SecretIdentity.update(player);
			}
			return moved;
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * (0.19.49) Someone else takes {@code player}'s face covering off (a guard over a downed player, Andy: "the guards will
	 * unmask you before deciding what to do"): the costume's mask or hood comes off (the rest stays on), a Rig Helm's
	 * faceplate goes up, or a bandit mask or bandana is pulled off and dropped at their feet. True if anything came off.
	 */
	public static boolean unmaskBy(ServerPlayer player) {
		CostumeDesign worn = worn(player);
		boolean took = false;
		if (worn != null && worn.mask() != CostumeDesign.Mask.NONE && !unmasked(player)) {
			player.setAttached(UNMASKED, true);
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8F,
				MASK_OFF_PITCH);
			took = true;
		}
		if (com.jaymospowers.rig.Rig.helmIdentity(player) != null) {
			// (faceplate down: up it goes)
			com.jaymospowers.rig.RigHelm.toggleFace(player);
			took = true;
		}
		if (BanditMask.wears(player)) {
			ItemStack mask = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
			player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
			player.drop(mask, false, Prediction.SERVER_ONLY);
			took = true;
		}
		if (took) {
			SecretIdentity.update(player);
		}
		return took;
	}

	/** Puts this design on (server): whatever was worn before goes back to the inventory, or drops. */
	public static void wear(ServerPlayer player, CostumeDesign design) {
		CostumeDesign old = worn(player);
		player.setAttached(WORN, design.sanitized());
		// (0.12.3) a costume goes on with its mask on
		player.removeAttached(UNMASKED);
		if (old != null) {
			player.getInventory().placeItemBackInInventory(CostumeItem.of(old), Prediction.SERVER_ONLY);
		}
		SecretIdentity.update(player);
		rustle(player);
		com.jaymospowers.power.web.WebSuitUp.costume(player);
		if (com.jaymospowers.power.web.WebSymbiote.armored(player)) {
			// (Andy, 2026-11-29) a red symbiote's tendrils are out: it tears the costume straight off again
			com.jaymospowers.power.web.WebSymbiote.redShreds(player);
			if (worn(player) == null) {
				return;
			}
		}
		if (symbioteShape(player)) {
			// the symbiote has it now, put on after it bonded: it takes it into itself (adopt), and wears it when called
			adopt(player);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.6F, 0.7F);
			player.sendOverlayMessage(Component.translatable(com.jaymospowers.power.web.WebSymbiote.suitShown(player)
				? "message.jaymospowers.costume.symbiote_shape" : "message.jaymospowers.costume.symbiote_shape_call"));
		}
	}

	/** Takes the worn costume off (server) and gives it back; false if none was worn. */
	/** Takes the worn costume off and hands back its item (for the caller to drop), or null if none. */
	public static @Nullable ItemStack strip(ServerPlayer player) {
		CostumeDesign old = worn(player);
		if (old == null) {
			return null;
		}
		player.removeAttached(WORN);
		player.removeAttached(UNMASKED);
		SecretIdentity.update(player);
		return CostumeItem.of(old);
	}

	public static boolean takeOff(ServerPlayer player) {
		CostumeDesign old = worn(player);
		if (old == null) {
			return false;
		}
		player.removeAttached(WORN);
		player.removeAttached(UNMASKED);
		player.getInventory().placeItemBackInInventory(CostumeItem.of(old), Prediction.SERVER_ONLY);
		SecretIdentity.update(player);
		rustle(player);
		return true;
	}

	private static void rustle(Player player) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	/** The dye colours' names, for tooltips and the designer. */
	public static Component colourName(DyeColor colour) {
		return Component.translatable("color.minecraft." + colour.getName());
	}
}
