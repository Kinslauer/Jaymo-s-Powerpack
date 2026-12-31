package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * The hanging mantle (Black Panther port, row A16; Andy, 2026-11-27: "yes for mages, because i dont think they have a way to
 * fly"). Ported in idea from the Black Panther Mod's levitation cloak (Riley, CC0 1.0, {@code licenses/black-panther-mod/});
 * the name, look and rules are ours.
 * <p>
 * A cloak worn on the chest, woven with the working that lets a staff hang in the air. Worn by a <b>Mage</b>, a double tap of
 * Jump (on the ground or in the air) takes them up into a hover, and another double tap lets them down: the client moves
 * them the way Thessaly's wings do ({@code MageMantleClient}: WASD drifts, Jump rises, Sneak sinks), no higher than
 * {@link #HEIGHT} above the ground under them, so it lifts a Mage over a wall or a gap but never into the sky. Here, on the
 * server: no fall damage while aloft, {@link #UPKEEP} mana a second, and a slow drift down when the mana runs out. Anyone
 * else who wears it has a light cloak and nothing more. A Mage whose Thessaly wings are spread hovers on those instead.
 * <p>
 * A court wizard teaches a Mage the weaving ({@link Restoration#services}); the cloak is dyeable like leather. Its look is a
 * dyed leather coat for now: a cloak of its own is art for the art agent.
 */
public final class MageMantle {
	/** Mana a second aloft. */
	static final float UPKEEP = 1.5F;
	/** Blocks above the ground the mantle holds at most, the drift speed and the rise and sink speed (blocks a tick). */
	public static final double HEIGHT = 6.0, SPEED = 0.3, RISE = 0.2;
	/** Two presses of Jump this close together (ticks) are a double tap. */
	public static final int DOUBLE_TAP = 7;
	/** The slow fall when the mana runs out (ticks). */
	static final int FADE_FALL_TICKS = 100;
	/** What a court wizard asks to teach the weaving (emeralds' worth). */
	static final int LESSON_EMERALDS = 12;
	/** The undyed cloak's colour: a deep night blue. */
	public static final int COLOUR = 0x2E2A6B;
	/** The motes it sheds aloft. */
	static final int MOTE_COLOUR = 0x9C8CFF;
	private static final int DURABILITY = 8, ENCHANT = 15;
	static final ArmorMaterial CLOTH = new ArmorMaterial(DURABILITY, ArmorMaterials.makeDefense(0, 0, 2, 0, 2), ENCHANT,
		SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F, ItemTags.WOOL, EquipmentAssets.LEATHER);

	public static Item MANTLE;
	static final ResourceKey<Recipe<?>> RECIPE = ResourceKey.create(Registries.RECIPE, JaymosKingdoms.id("hanging_mantle"));

	/** Whether a player is held up by the mantle now (synced to everyone, for the hover sway). */
	public static final AttachmentType<Boolean> ALOFT = AttachmentRegistry.create(JaymosKingdoms.id("mantle_aloft"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client to server: "I took off" ({@code on}) or "I came down". */
	public record Aloft(boolean on) implements CustomPacketPayload {
		public static final Type<Aloft> TYPE = new Type<>(JaymosKingdoms.id("mantle_aloft"));
		public static final StreamCodec<ByteBuf, Aloft> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Aloft::on, Aloft::new);

		@Override
		public Type<Aloft> type() {
			return TYPE;
		}
	}

	/** Server to client: the mana ran out, come down. */
	public record Fade() implements CustomPacketPayload {
		public static final Fade INSTANCE = new Fade();
		public static final Type<Fade> TYPE = new Type<>(JaymosKingdoms.id("mantle_fade"));
		public static final StreamCodec<ByteBuf, Fade> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Fade> type() {
			return TYPE;
		}
	}

	private MageMantle() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("hanging_mantle"));
		MANTLE = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).humanoidArmor(CLOTH, ArmorType.CHESTPLATE)
			.component(DataComponents.DYED_COLOR, new DyedItemColor(COLOUR))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.insertAfter(Items.LEATHER_CHESTPLATE, MANTLE));
		PayloadTypeRegistry.serverboundPlay().register(Aloft.TYPE, Aloft.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Fade.TYPE, Fade.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Aloft.TYPE, (payload, context) -> set(context.player(), payload.on()));
		ServerTickEvents.END_SERVER_TICK.register(MageMantle::tick);
	}

	/** Whether {@code player} wears the mantle. Either side. */
	public static boolean wears(Player player) {
		return MANTLE != null && player.getItemBySlot(EquipmentSlot.CHEST).is(MANTLE);
	}

	/** Whether the mantle would hold {@code player} up: a Mage wearing it. Either side (the class is synced to its owner). */
	public static boolean holds(Player player) {
		return wears(player) && Classes.is(player, PlayerClass.MAGE) && !player.isSpectator();
	}

	/** Whether {@code player} is held up by the mantle now. Either side. */
	public static boolean aloft(Player player) {
		return player.getAttachedOrElse(ALOFT, false);
	}

	/** Whether {@code player} has been taught the weaving. */
	static boolean knows(ServerPlayer player) {
		return player.getRecipeBook().contains(RECIPE);
	}

	/** A court wizard's lesson: the weaving goes in the recipe book. */
	static void teach(ServerPlayer player) {
		player.awardRecipesByKey(List.of(RECIPE));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mantle.taught").withStyle(ChatFormatting.LIGHT_PURPLE));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	private static void set(ServerPlayer player, boolean on) {
		if (on == aloft(player)) {
			return;
		}
		if (!on) {
			player.removeAttached(ALOFT);
			return;
		}
		if (!holds(player) || !Mana.afford(player, UPKEEP)) {
			ServerPlayNetworking.send(player, Fade.INSTANCE);
			return;
		}
		WaterTakeOff.begin(player);
		player.setAttached(ALOFT, true);
		player.resetFallDistance();
		ServerLevel level = player.level();
		Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.0F, MOTE_COLOUR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.4F);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!aloft(player)) {
				continue;
			}
			if (!holds(player) || player.isPassenger() || player.getAbilities().flying || WaterTakeOff.ends(player) || player.isInLava()) {
				player.removeAttached(ALOFT);
				continue;
			}
			// held up by the mantle, a fall never builds
			player.resetFallDistance();
			long now = player.level().getGameTime();
			if ((now + player.getId()) % 20L != 0L) {
				continue;
			}
			if (!player.isCreative()) {
				float price = Mana.price(player, UPKEEP);
				if (Mana.current(player) < price) {
					player.removeAttached(ALOFT);
					ServerPlayNetworking.send(player, Fade.INSTANCE);
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mantle.fade").withStyle(ChatFormatting.GRAY));
					// the cloth gives way slowly: a drift down, never a drop
					player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, FADE_FALL_TICKS, 0, false, false));
					continue;
				}
				Mana.set(player, Mana.current(player) - price);
			}
			ServerLevel level = player.level();
			level.sendParticles(Fx.wisp(MOTE_COLOUR, 0.8F), player.getX(), player.getY() + 0.4, player.getZ(), 2, 0.3, 0.2, 0.3, 0.01);
		}
	}
}
