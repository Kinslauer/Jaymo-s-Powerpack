package com.jaymospowers.power.blindness;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.resonance.ResonancePower;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.Scars;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-11-11): "The especially devout opt to don a blindfold or carve out their eyes granting a new type of sight
 * ... the ultimate granting them an almost birds eye view." Blindness is a condition now ({@link Blind}); the sight
 * belongs to Resonance holders who take the dark on.
 * <ul>
 * <li>The <b>blindfold</b> (black wool and string), worn on the head: whoever wears it can't see. A powerless survival
 * player who keeps it on for {@link #VIGIL_SECONDS} s in a row has kept the vigil: while it stays on, striking a Tuning
 * Fork awakens them to Resonance.</li>
 * <li><b>Carving out the eyes</b>: sneak and use shears on nothing, twice within {@link #CONFIRM_TICKS} (the first
 * use only warns). The eyes are gone for the rest of that life ({@link Scars.Kind#CARVED_EYES}). Andy: "you must bandage
 * your eyes to prevent bleeding out, but your vision is gone even after they heal. leaving sockets where your eyes
 * were." The fresh sockets ({@link #FRESH}) bleed as hard as a stump and never close by themselves until a bandage (or a
 * rag) goes on the head; then they're healed for good, empty sockets on the face (drawn by {@code BlindnessSockets}).</li>
 * <li>A Resonance holder who can't see is <b>devout</b>: the dark thins and living things near them burn through it
 * (drawn on their own screen), and an ascended one can rise into Sky Sight ({@code ResonanceSight}).</li>
 * </ul>
 */
public final class BlindnessDevotion {
	/** Seconds in a row the blindfold must be worn to call Blindness. */
	public static final int VIGIL_SECONDS = 300;
	/** Ticks the second cut has to follow the first use (the warning). */
	static final int CONFIRM_TICKS = 100;
	/** What carving the eyes costs in health (never the last point), and how long a blindfold's wearer stays blind after each check. */
	static final float CARVE_DAMAGE = 6.0F;
	static final int BLINDFOLD_BLIND_TICKS = 60;
	/** How far a devout holder sees living things through the dark, and how far in Sky Sight (blocks). */
	public static final double SIGHT_RANGE = 16.0, SKY_SIGHT_RANGE = 32.0;

	public static final ResourceKey<EquipmentAsset> ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosPowers.id("blindfold"));
	public static Item BLINDFOLD;
	/** The sockets are fresh: they bleed until bandaged. Saved; a death ends it (whoever gets up again is healed). */
	public static final AttachmentType<Boolean> FRESH = AttachmentRegistry.create(JaymosPowers.id("blindness_fresh_sockets"),
		builder -> builder.persistent(Codec.BOOL));

	/** Seconds in a row each powerless player has worn the blindfold, and the day it last called them. */
	private static final Map<UUID, Integer> VIGIL = new HashMap<>();
	/** Whoever kept the vigil and still has the blindfold on: a struck Tuning Fork awakens them to Resonance. */
	private static final Set<UUID> KEPT = new HashSet<>();
	/** The tick each player was warned (first use of the shears). */
	private static final Map<UUID, Long> WARNED = new HashMap<>();

	private BlindnessDevotion() {
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("blindfold"));
		BLINDFOLD = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)
			.component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD)
				.setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER)
				.setAsset(ASSET)
				.setAllowedEntities(EntityTypes.PLAYER)
				.build())));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(BLINDFOLD));
		ServerTickEvents.END_SERVER_TICK.register(BlindnessDevotion::tick);
		Bleeding.holdOpen((body, part) -> part == BodyPart.HEAD && body.hasAttached(FRESH));
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer server) || !player.isShiftKeyDown()
				|| !player.getItemInHand(hand).is(Items.SHEARS)) {
				return InteractionResult.PASS;
			}
			return carve(server, hand) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			VIGIL.remove(handler.player.getUUID());
			KEPT.remove(handler.player.getUUID());
			WARNED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			VIGIL.clear();
			KEPT.clear();
			WARNED.clear();
		});
	}

	/** Whether {@code entity} has the blindfold on. */
	public static boolean blindfolded(LivingEntity entity) {
		return BLINDFOLD != null && entity.getItemBySlot(EquipmentSlot.HEAD).is(BLINDFOLD);
	}

	/** Whether this player took their blindness on: blindfolded, or the eyes carved out. Both sides (the scars and the head slot are synced). */
	public static boolean devout(Player player) {
		return blindfolded(player) || Scars.has(player, Scars.Kind.CARVED_EYES);
	}

	/** Whether {@code player} kept the blindfold's vigil and still wears it. */
	static boolean vigilKept(ServerPlayer player) {
		return blindfolded(player) && KEPT.contains(player.getUUID());
	}

	/** Once a second: the blindfold blinds whoever wears it without the power, and keeps the powerless one's vigil. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// the sockets heal once the head stops bleeding (a bandage on it)
			if (player.hasAttached(FRESH) && (Bleeding.bleeding(player) & 1 << BodyPart.HEAD.ordinal()) == 0) {
				player.removeAttached(FRESH);
				player.sendSystemMessage(Component.translatable("message.jaymospowers.blindness.sockets_healed").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			}
			if (!blindfolded(player)) {
				VIGIL.remove(player.getUUID());
				KEPT.remove(player.getUUID());
				continue;
			}
			// a Resonance holder hears through it (the thin dark is drawn on their own screen); anyone else just can't see
			if (!Powers.has(player, ResonancePower.INSTANCE)) {
				player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLINDFOLD_BLIND_TICKS, 0, true, false, false));
			}
			if (player.getAttached(Powers.POWER) != null || player.isCreative() || player.isSpectator() || KEPT.contains(player.getUUID())) {
				continue;
			}
			int seconds = VIGIL.merge(player.getUUID(), 1, Integer::sum);
			if (seconds >= VIGIL_SECONDS) {
				VIGIL.remove(player.getUUID());
				KEPT.add(player.getUUID());
				player.sendSystemMessage(Component.translatable("message.jaymospowers.blindness.vigil_kept").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
			}
		}
	}

	/** Sneak + shears on nothing: warns the first time, carves the eyes out the second. True when it did either. */
	private static boolean carve(ServerPlayer player, InteractionHand hand) {
		if (Scars.has(player, Scars.Kind.CARVED_EYES)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long warned = WARNED.get(player.getUUID());
		if (warned == null || now - warned > CONFIRM_TICKS) {
			WARNED.put(player.getUUID(), now);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.blindness.carve_warn").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
			return true;
		}
		WARNED.remove(player.getUUID());
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0F, 0.6F);
		player.hurtServer(level, player.damageSources().generic(), Math.min(CARVE_DAMAGE, player.getHealth() - 1.0F));
		player.getItemInHand(hand).hurtAndBreak(1, player, hand);
		Blind.takeEye(player, Blind.BOTH);
		MagicFx.spectacle("A15", level, player.position(), "pierre02/benediction", 0.085F, 0xDBC189, 36, MagicFx.SIGIL, Vec3.ZERO, 1.4F); // A15
		return true;
	}
}
