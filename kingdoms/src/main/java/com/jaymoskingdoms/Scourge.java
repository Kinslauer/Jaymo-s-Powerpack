package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.registry.FabricBrewingRecipeRegistryBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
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
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;

/**
 * The scourge, the plague that eats the Solmeri's strength (Andy's picks, 2026-12-24, rows "A plague that eats the Solmeri's
 * strength" and "Bottle blood from a Solmeri's stain"). Ported from baranhan's Viltrumite (All Rights Reserved; used with the
 * author's written leave, licenses/viltrumite/PERMISSION.md): its ScourgeVirusEffect (the pulses, the slowness, the powers failing
 * at random, only the Viltrumites taking it), its blood samples and its brewing (six samples and three fermented spider eyes make
 * a concentrate; it brews into an awkward potion; redstone makes it last, glowstone makes it stronger).
 * <ul>
 * <li><b>Who takes it</b>: only one with {@link Gravitas}, a Solmeri, one of their blood, or a throne winner. Anyone else shrugs it
 * off at once.</li>
 * <li><b>While it lasts</b>: a pulse every three seconds (faster when stronger) does a point of harm, never the last one; at each
 * pulse, as often as not, the gold fails until the next ({@link #failing}): bare arms, no Gravitas moves (Powers asks), and a
 * flight brought down. 15% slower on foot. Their view turns green and stutters (client {@code ScourgeClient}).</li>
 * <li><b>Dying with it</b> takes the gold away for good (Andy's row): the plates, the flight, the moves. A new life (a child lived
 * on as) is born whole again.</li>
 * <li><b>The blood</b>: a Solmeri who is hurt leaves fresh blood where they stood ({@link #STAINS}); a glass bottle used on it
 * there, while it is fresh, fills a Solmeri blood sample.</li>
 * </ul>
 */
public final class Scourge {
	// ---- tuning (Viltrumite's own numbers) ----
	/** Ticks between pulses at the weakest, halved for each amplifier, never under the least. */
	static final int PULSE = 60, PULSE_LEAST = 20;
	/** The harm of a pulse, plus one per amplifier; a pulse never takes the last of it. */
	static final float HARM = 1.0F;
	/** Slower on foot by this share. */
	static final double SLOW = -0.15;
	/** The potions' lengths (ticks): plain, long, strong (amplifier 1). */
	static final int PLAIN = 600, LONG = 1800, STRONG = 300;
	/** Fresh blood: how long a stain can still be bottled (ticks), how near the bottle must be (blocks), how many are kept. */
	static final long FRESH = 20L * 60L * 5L;
	static final double NEAR = 1.6;
	static final int STAINS_KEPT = 64;
	/** The plague's green. */
	public static final int COLOUR = 0x4CDF4C;

	public static Holder<MobEffect> SCOURGE;
	public static Holder<Potion> POTION, LONG_POTION, STRONG_POTION;
	public static Item SAMPLE, CONCENTRATE;

	/** On someone with the gold: till when it fails (game time). Synced to all, so the plates show bare. */
	static final AttachmentType<Long> FAILS = AttachmentRegistry.create(JaymosKingdoms.id("scourge_fails"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** On a player: the scourge took their gold for good. */
	static final AttachmentType<Boolean> BURNT = AttachmentRegistry.create(JaymosKingdoms.id("scourge_burnt"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** A Solmeri's fresh blood: where, whose (name, who) and when. */
	private record Stain(ResourceKey<Level> world, BlockPos at, String name, UUID who, long when) {
	}

	private static final Deque<Stain> STAINS = new ArrayDeque<>();

	private Scourge() {
	}

	static void register() {
		SCOURGE = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKingdoms.id("scourge"), new Plague()
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("scourge"), SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		POTION = potion("scourge", new MobEffectInstance(SCOURGE, PLAIN));
		LONG_POTION = potion("long_scourge", new MobEffectInstance(SCOURGE, LONG));
		STRONG_POTION = potion("strong_scourge", new MobEffectInstance(SCOURGE, STRONG, 1));
		SAMPLE = item("solmeri_blood_sample");
		CONCENTRATE = item("scourge_concentrate");
		FabricBrewingRecipeRegistryBuilder.BUILD.register(builder -> {
			builder.addMix(Potions.AWKWARD, CONCENTRATE, POTION);
			builder.addMix(POTION, Items.REDSTONE, LONG_POTION);
			builder.addMix(POTION, Items.GLOWSTONE_DUST, STRONG_POTION);
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && Gravitas.of(entity) != null && entity.level() instanceof ServerLevel level) {
				bled(level, entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && player.hasEffect(SCOURGE) && Gravitas.of(player) != null) {
				burn(player);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer p) || !p.getItemInHand(hand).is(Items.GLASS_BOTTLE) || p.isSpectator()) {
				return InteractionResult.PASS;
			}
			return bottle(p, hand, hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STAINS.clear());
	}

	private static Holder<Potion> potion(String name, MobEffectInstance effect) {
		return Registry.registerForHolder(BuiltInRegistries.POTION, JaymosKingdoms.id(name), new Potion("scourge", effect));
	}

	private static Item item(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(16)));
	}

	// ---- the plague ----------------------------------------------------------------------------------------------------------

	/** The scourge itself: pulses on one with the gold, nothing on anyone else. */
	static final class Plague extends MobEffect {
		Plague() {
			super(MobEffectCategory.HARMFUL, COLOUR);
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			int every = Math.max(PULSE_LEAST, PULSE >> Math.max(0, amplifier));
			return duration % every == 0;
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
			// only the Solmeri take it (Viltrumite's "Only affects Viltrumites"): anyone else is rid of it
			if (Gravitas.of(entity) == null) {
				entity.removeAttached(FAILS);
				return false;
			}
			if (entity.getHealth() > 1.0F) {
				entity.hurtServer(level, level.damageSources().magic(), Math.min(HARM + amplifier, entity.getHealth() - 1.0F));
			}
			long now = level.getGameTime();
			if (entity.getRandom().nextBoolean()) {
				// the gold fails till the next pulse
				entity.setAttached(FAILS, now + Math.max(PULSE_LEAST, PULSE >> Math.max(0, amplifier)) + 1L);
				if (entity instanceof ServerPlayer player) {
					GravitasPlayers.failed(player);
				}
			} else {
				entity.removeAttached(FAILS);
			}
			return true;
		}
	}

	/** Whether {@code e}'s gold fails now: the scourge's pulse, or burnt out for good. Called by Powers too (reflection). */
	public static boolean failing(LivingEntity e) {
		if (e.getAttachedOrElse(BURNT, false)) {
			return true;
		}
		Long until = e.getAttached(FAILS);
		return until != null && e.level().getGameTime() < until;
	}

	/** Whether the scourge took {@code player}'s gold for good. */
	public static boolean burnt(Player player) {
		return player.getAttachedOrElse(BURNT, false);
	}

	/** {@code player} died with the scourge in them: the gold is gone for good. */
	private static void burn(ServerPlayer player) {
		player.setAttached(BURNT, true);
		player.removeAttached(FAILS);
		GravitasPlayers.strip(player);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.scourge.burnt").withStyle(ChatFormatting.DARK_GREEN));
	}

	/** A new life (a child lived on as) is born whole: whatever the scourge took is theirs again. */
	static void newLife(Player player) {
		player.removeAttached(BURNT);
		player.removeAttached(FAILS);
	}

	// ---- the blood -----------------------------------------------------------------------------------------------------------

	/** {@code e}, who has the gold, bled where they stand. */
	private static void bled(ServerLevel level, LivingEntity e) {
		BlockPos at = e.blockPosition();
		Stain last = STAINS.peekLast();
		long now = level.getGameTime();
		if (last != null && last.who().equals(e.getUUID()) && last.at().equals(at) && now - last.when() < 20L) {
			return;
		}
		STAINS.addLast(new Stain(level.dimension(), at, CharacterNames.nameOf(e).getString(), e.getUUID(), now));
		while (STAINS.size() > STAINS_KEPT) {
			STAINS.removeFirst();
		}
	}

	/** A glass bottle in {@code hand} used on {@code pos}: a sample from a Solmeri's fresh blood there, if there is any. */
	private static boolean bottle(ServerPlayer player, InteractionHand hand, BlockPos pos) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Stain found = null;
		List<Stain> stale = new ArrayList<>();
		for (Stain s : STAINS) {
			if (now - s.when() > FRESH) {
				stale.add(s);
			} else if (s.world().equals(level.dimension()) && s.at().getCenter().distanceTo(pos.above().getCenter()) <= NEAR + 1.0) {
				found = s;
			}
		}
		STAINS.removeAll(stale);
		if (found == null) {
			return false;
		}
		STAINS.remove(found);
		player.getItemInHand(hand).shrink(1);
		ItemStack sample = new ItemStack(SAMPLE);
		sample.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.solmeri_blood_sample.of", found.name()));
		player.getInventory().placeItemBackInInventory(sample, net.minecraft.util.Prediction.SERVER_ONLY);
		level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 0.8F, 0.7F);
		return true;
	}
}
