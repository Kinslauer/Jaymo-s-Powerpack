package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.alchemy.Alchemy;
import com.jaymospowers.alchemy.picks.Dampening;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.Level;

/**
 * Silence: a gift gone quiet until somebody cures it. Whoever's silenced ({@link #put}) has no power: no keys, no passive tick, and
 * whatever a gifted villager does with theirs. The Farwatch's wreaths won't work for them either, and Kingdoms' spells go by the
 * {@code jaymospowers:silenced} effect as they do by the snuffer's. What isn't a gift is left alone: the Xeno-Band, nanites, the
 * Tinkerer's gear, and a Solmeri's own strength and flight.
 * <p>
 * It doesn't wear off, and neither death nor milk ends it. A Verdant heals it, or their own kind do at home ({@link #use}), or the
 * {@link #WAKING_DRAUGHT} does, whose makings have to be gone and found. A great foe shrugs most of it off, as with {@link Dampening}.
 */
public final class Silence {
	/** What a great foe has instead of it (ticks). */
	public static final int GREAT_TICKS = 20 * 30;
	/** How often the sign of it is seen to (ticks). */
	private static final int EVERY = 40;

	/** On anybody silenced. Kept through death; everybody's told, since a wreath's flight is worked out on both sides. */
	public static final AttachmentType<Boolean> SILENT = AttachmentRegistry.create(JaymosPowers.id("silenced"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	public static Holder<MobEffect> SILENCED;
	public static Item WAKING_DRAUGHT;

	private Silence() {
	}

	/** From {@link Alchemy}, with the other draughts. */
	public static void init() {
		SILENCED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ResourceKey.create(Registries.MOB_EFFECT, JaymosPowers.id("silenced")), new Sign());
		WAKING_DRAUGHT = Alchemy.item("waking_draught", p -> new Waking(p.stacksTo(16).usingConvertsTo(Items.GLASS_BOTTLE)
			.component(DataComponents.CONSUMABLE, Consumables.DEFAULT_DRINK)));
		Powers.addSilencer(Silence::shut);
		Powers.addPauser(Silence::shut);
		ServerTickEvents.END_SERVER_TICK.register(Silence::tick);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> player instanceof ServerPlayer patient ? use(patient, hand, entity) : InteractionResult.PASS);
	}

	/** Whether {@code who} is silenced (either side). */
	public static boolean is(Entity who) {
		return who.hasAttached(SILENT);
	}

	/** Whether {@code who}'s gift is quiet just now, for good or, for a great foe, for a moment. */
	public static boolean quiet(LivingEntity who) {
		return is(who) || SILENCED != null && who.hasEffect(SILENCED);
	}

	/** Whether {@code player}'s power is one of those shut away by it: the Xeno-Band is worn, not born with. */
	private static boolean shut(ServerPlayer player) {
		return is(player) && Powers.of(player) != XenoformPower.INSTANCE;
	}

	/**
	 * Silences {@code who}: until they're cured, or for a moment if they're too great for it. Called by name from Jaymo's Kingdoms. Whether
	 * there was anything to silence.
	 */
	public static boolean put(LivingEntity who) {
		if (!(who.level() instanceof ServerLevel level) || is(who)) {
			return false;
		}
		if (!(who instanceof ServerPlayer) && Dampening.great(who)) {
			who.addEffect(new MobEffectInstance(SILENCED, GREAT_TICKS));
			return true;
		}
		if (who instanceof ServerPlayer player) {
			Powers.releaseKeys(player);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.silenced").withStyle(ChatFormatting.GRAY));
		} else if (Gifted.of(who) == null) {
			return false;
		}
		who.setAttached(SILENT, true);
		sign(who);
		level.playSound(null, who.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0F, 1.4F);
		level.sendParticles(MagicFx.PALE, who.getX(), who.getY(0.6), who.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
		return true;
	}

	/** Ends it. Whether there was any to end. */
	public static boolean cure(LivingEntity who) {
		if (!is(who)) {
			return false;
		}
		who.removeAttached(SILENT);
		who.removeEffect(SILENCED);
		if (who.level() instanceof ServerLevel level) {
			level.playSound(null, who.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.5F);
			level.sendParticles(MagicFx.PALE, who.getX(), who.getY(0.6), who.getZ(), 30, 0.5, 0.7, 0.5, 0.06);
			if (who instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.unsilenced").withStyle(ChatFormatting.GREEN));
			}
		}
		return true;
	}

	private static void sign(LivingEntity who) {
		who.addEffect(new MobEffectInstance(SILENCED, MobEffectInstance.INFINITE_DURATION, 0, false, false, true));
	}

	/** The sign of it stays on whoever has it, whatever they drink. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (is(player) && !player.hasEffect(SILENCED)) {
				sign(player);
			} else if (!is(player) && player.hasEffect(SILENCED)) {
				player.removeEffect(SILENCED);
			}
		}
	}

	/** A silenced one asks a Verdant for help, with an empty hand. */
	private static InteractionResult use(ServerPlayer patient, InteractionHand hand, Entity entity) {
		if (hand != InteractionHand.MAIN_HAND || !is(patient) || !patient.getMainHandItem().isEmpty() || !(entity instanceof Villager healer) || healer.isBaby()
			|| ZFighterLineage.race(healer) != ZFighterLineage.VERDANT) {
			return InteractionResult.PASS;
		}
		healer.getLookControl().setLookAt(patient, 30.0F, 30.0F);
		healer.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return cure(patient) ? InteractionResult.SUCCESS : InteractionResult.PASS;
	}

	/** Drunk, it wakes a silenced gift. */
	private static final class Waking extends Item {
		Waking(Item.Properties properties) {
			super(properties);
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
			ItemStack left = super.finishUsingItem(stack, level, entity);
			if (level instanceof ServerLevel) {
				cure(entity);
			}
			return left;
		}
	}

	/** Only an icon and a name; what it does is asked of {@link #is}. */
	private static final class Sign extends MobEffect {
		Sign() {
			super(MobEffectCategory.HARMFUL, 0xB9C2CC);
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
			return true;
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			return false;
		}
	}
}
