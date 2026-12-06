package com.jaymospowers.power.darktide;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Oddities;
import com.jaymospowers.power.arsenal.Summoned;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.zfighter.ZFighterKi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ProblemReporter;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * C and Z. Ascended: sneak + C <b>Tide Arms</b> (bare hands draw your own best blade; a real knife → a katana of dark
 * water of its tier, a real katana → twin daggers of its tier, then either way the tide fists (cestus on both hands:
 * short, heavy, the string's fourth blow throws the foe up, {@link DarktideMarks}), then back; your real items are
 * stored and come back). A quick tap, so it swaps inside a string, which keeps its place ({@code combat.SwapString}). While corrupted, Z on a Jaymo's Kitchen corpse takes its shadow; ascended, <b>Necromancy</b>: tap C
 * to raise one (or the wave set in the soul menu, {@link DarktideSouls}), which follows and defends you until the corruption
 * lifts, when it sinks back among your shadows; only one that dies is gone (a villager rises as itself: a guard fights for
 * you, anyone else goes back to its life, not quite right). Corrupted, not ascended: C is <b>Drown</b>, a
 * sphere of water around a target.
 */
final class DarktideTide {
	// ---- Tide Arms ----
	static final int ARMS_SWAP_COOLDOWN = 10;
	/** The {@link Summoned} batch that marks Tide Arms' conjured blades (they can't be dropped, stored or traded). */
	static final int TIDE_BATCH = 0x7D1DE;
	// ---- Necromancy ----
	static final double HARVEST_REACH = 5.0;
	static final int HARVEST_TICKS = 30;
	static final int MAX_SHADOWS = 15, MAX_RISEN = 3;
	/** Before ascending, only this many may be up at once. */
	static final int MAX_RISEN_FIRST = 1;
	/** Ascended, one more may be up at once for each of these counts of shadows taken over a life. */
	static final int[] MORE_RISEN_AT = {100, 300};
	static final double RISE_REACH = 10.0;
	/** (0.16.24) The films (ticks): pushing in on a shadow as it rises, and on a drowning as it opens. */
	static final int RISE_FILM_TICKS = 36, DROWN_FILM_TICKS = 30;
	static final double RISEN_FOLLOW = 5.0, RISEN_TELEPORT = 20.0, RISEN_LEASH = 48.0;
	static final double RISEN_SPEED = 1.25;
	/** How long a risen shadow keeps after what you fought (ticks). */
	static final int ENEMY_MEMORY = 200;
	static final int RAISE_COOLDOWN = 20;
	/** Sneak + Z, the order: how far you can send them (blocks), how long they keep at it (ticks), and how soon a second
	 * call to heel sends them back into the dark instead (ticks). */
	static final double ORDER_REACH = 32.0;
	static final int ORDER_MEMORY = 400, SINK_ALL_WINDOW = 40;
	/** Ascended: risen within this many blocks of their master take less harm and slowly heal. */
	static final double PRESENCE_RADIUS = 10.0;
	/** No call to heel yet. */
	static final long NEVER = -1_000_000L;
	/** A villager's shadow keeps its whole saved data up to this long (characters; Kitchen's own cap). */
	static final int MAX_LOOK = 30000;
	// ---- Drown ----
	static final double DROWN_REACH = 24.0, DROWN_RADIUS = 6.0;
	static final int DROWN_TICKS = 80, DROWN_COOLDOWN = 900, DROWN_EVERY = 10;
	static final float DROWN_DAMAGE = 2.0F;
	/** The water ball is a plain orb this colour, swelling to full size over this many ticks. */
	static final int DROWN_COLOR = 0x1E5AB4, DROWN_SWELL = 8;

	/** Jaymo's Kitchen leaves no corpse for an entity carrying this tag. */
	static final String NO_CORPSE_TAG = "jaymoskitchen.no_corpse";

	private record Zone(ServerPlayer owner, ServerLevel level, Vec3 center, long until) {
	}

	private record Enemy(int id, long until) {
	}

	private static final List<Zone> ZONES = new ArrayList<>();
	/** Risen shadow → its master. */
	private static final Map<UUID, UUID> RISEN_OWNER = new HashMap<>();
	private static final List<Mob> RISEN = new ArrayList<>();
	/** Risen shadow → the shadow it was raised from (its record: kills, name, orders, gear), so one that sinks back is not lost. */
	private static final Map<UUID, DarktideShadow> RISEN_SHADOW = new HashMap<>();
	/** Risen shadow → where it rose (what it holds or guards under those orders). */
	private static final Map<UUID, Vec3> RISEN_HOME = new HashMap<>();
	private static final Map<UUID, Enemy> ENEMIES = new HashMap<>();

	private DarktideTide() {
	}

	// ---- keys ---------------------------------------------------------------------------------------------------------

	/**
	 * C. Ascended: sneaking, Tide Arms; held {@link DarktideMaelstrom#HOLD_TICKS}, the Maelstrom; let go sooner, a tap,
	 * which raises a shadow while corrupted (cured, the shadows are dormant). Not ascended: Drown while corrupted.
	 */
	static void ultimateKey(ServerPlayer player, boolean down) {
		boolean ascended = Fate.isAscended(player);
		boolean corrupted = DarktidePower.corrupted(player);
		DarktideLive live = DarktidePower.live(player);
		if (!ascended) {
			if (down && corrupted) {
				if (!drownOpen(player)) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.drown_locked").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
					return;
				}
				drownKey(player, true);
			}
			return;
		}
		if (down) {
			// held or tapped: decided when it's let go, or by tickHold once it's been down long enough
			live.ultimateDown = player.level().getGameTime();
			return;
		}
		if (live.ultimateDown < 0L) {
			// already the Maelstrom, or the press was Tide Arms'
			return;
		}
		live.ultimateDown = -1L;
		if (!corrupted) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadows_dormant").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		} else if (DarktideState.save(player).shadows().isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_shadows").withStyle(ChatFormatting.GRAY));
		} else {
			raise(player);
		}
	}

	/**
	 * Whether Drown answers (both sides): all four abilities unlocked. Darktide starts corrupted, so without this its
	 * ultimate was there from the first minute (Andy, 2026-11-30: "gate it properly").
	 */
	public static boolean drownOpen(net.minecraft.world.entity.player.Player player) {
		return com.jaymospowers.core.Mastery.unlocked(player) >= com.jaymospowers.core.Mastery.ALL;
	}

	/** How many risen shadows {@code player} may have at once. */
	static int mostRisen(ServerPlayer player) {
		if (!Fate.isAscended(player)) {
			return MAX_RISEN_FIRST;
		}
		// the army grows with the shadows taken over a life
		int taken = DarktideSouls.takenCount(player);
		int most = MAX_RISEN;
		for (int at : MORE_RISEN_AT) {
			if (taken >= at) {
				most++;
			}
		}
		return most;
	}

	/** C still down after {@link DarktideMaelstrom#HOLD_TICKS}: the Maelstrom. */
	static void tickHold(ServerPlayer player, DarktideLive live) {
		if (live.ultimateDown >= 0L && player.level().getGameTime() - live.ultimateDown >= DarktideMaelstrom.HOLD_TICKS) {
			live.ultimateDown = -1L;
			DarktideMaelstrom.key(player);
		}
	}

	/**
	 * Z while corrupted (ascended or not): hold on a corpse. Andy (2026-11-30): "allow the darktide to raise the corpses". A body
	 * whose shadow a kill of yours already gave up gets up where it lies (that shadow goes back into it); so does any other,
	 * before ascending, with none up yet. Otherwise its shadow is taken, to be raised later.
	 */
	static void modeKey(ServerPlayer player, boolean down) {
		DarktideLive live = DarktidePower.live(player);
		live.modeDown = down;
		if (!down) {
			if (live.harvesting >= 0) {
				live.harvesting = -1;
				DarktideMove.clear(player);
			}
			return;
		}
		Entity corpse = aimedCorpse(player);
		if (corpse == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_corpse").withStyle(ChatFormatting.GRAY));
			return;
		}
		boolean taken = DarktideSouls.taken(corpse);
		EntityType<?> kind = KitchenCompat.freeCorpseOf(corpse);
		if (!taken && DarktideArmy.lingered(corpse)) {
			// its shadow has long since left it
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_gone").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (taken && (kind == null || !DarktideShadow.hasType(DarktideState.save(player).shadows(), BuiltInRegistries.ENTITY_TYPE.getKey(kind).toString()))) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_gone").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (taken && risenShadows(player).size() >= mostRisen(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.risen_full").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!taken && DarktideState.save(player).shadows().size() + risenShadows(player).size() >= MAX_SHADOWS) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadows_full").withStyle(ChatFormatting.GRAY));
			return;
		}
		live.harvesting = corpse.getId();
		live.harvestStart = player.level().getGameTime();
		DarktideMove.play(player, DarktideMove.CAST, HARVEST_TICKS, 1);
	}

	/** Drown (C, corrupted and not ascended). */
	static void drownKey(ServerPlayer player, boolean down) {
		if (!down || !DarktidePower.ready(player, DarktideState.DROWN)) {
			return;
		}
		ServerLevel level = player.level();
		LivingEntity target = DarktideMoves.pick(player, DROWN_REACH);
		Vec3 center;
		if (target != null) {
			center = target.position().add(0.0, target.getBbHeight() / 2.0, 0.0);
		} else {
			Vec3 eye = player.getEyePosition();
			BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(DROWN_REACH)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.MISS) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_target").withStyle(ChatFormatting.GRAY));
				return;
			}
			center = hit.getLocation().add(0.0, 1.0, 0.0);
		}
		ZONES.add(new Zone(player, level, center, level.getGameTime() + DROWN_TICKS));
		com.jaymospowers.core.UltimateFilm.play(player, com.jaymospowers.core.UltimateFilm.PUSH_IN, DROWN_FILM_TICKS, center, target, 0.0);
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 2);
		MagicFx.spectacle("A5", level, center, "magicalxspiral/water_impact", 1.25F, 24); // A5
		level.playSound(null, center.x, center.y, center.z, SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.8F, 0.6F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 1.5F, 0.4F);
		DarktidePower.cooldown(player, DarktideState.DROWN, DROWN_COOLDOWN);
	}

	// ---- Tide Arms ----------------------------------------------------------------------------------------------------

	private static boolean conjured(ItemStack stack, ServerPlayer player) {
		Summoned s = Summoned.of(stack);
		return s != null && s.batch() == TIDE_BATCH && s.ownedBy(player.getUUID());
	}

	private static ItemStack mark(ItemStack stack, ServerPlayer player) {
		stack.set(Summoned.TYPE, new Summoned(player.getUUID(), Long.MAX_VALUE, TIDE_BATCH));
		return stack;
	}

	/**
	 * Picks a Tide Weapon form from the Tab toolbelt wheel ({@link DarktideState#ARMS_BARE}..{@link DarktideState#ARMS_FISTS},
	 * or {@code -1} to quick-swap between the current form and {@link DarktideLive#lastArms}). Works from the start with
	 * or without a physical Balkon blade; uses WeaponMod models with the tide recolor (falling back to {@link DarktideBlade}).
	 */
	static void selectForm(ServerPlayer player, int requested) {
		DarktideLive live = DarktidePower.live(player);
		ServerLevel level = player.level();
		if (level.getGameTime() < live.armsSwapAt) {
			return;
		}
		boolean holdingBlade = DarktideBlade.is(player.getMainHandItem());
		int current = live.arms != DarktideState.ARMS_BARE ? live.arms : holdingBlade ? DarktideState.ARMS_KATANA : DarktideState.ARMS_BARE;
		int next = requested;
		if (requested < 0) {
			int fallback = current == DarktideState.ARMS_KATANA ? DarktideState.ARMS_DAGGERS : DarktideState.ARMS_KATANA;
			next = live.lastArms != DarktideState.ARMS_BARE && live.lastArms != current ? live.lastArms : fallback;
		}
		if (next < DarktideState.ARMS_BARE || next > DarktideState.ARMS_FISTS) {
			return;
		}
		if (next == DarktideState.ARMS_BARE) {
			DarktideBlade.dismiss(player, true);
			if (live.arms == DarktideState.ARMS_TRIDENT) {
				DarktideMaelstrom.endMode(player, live);
			} else if (live.arms != DarktideState.ARMS_BARE) {
				revertArms(player, true);
			}
			return;
		}
		if (next == live.arms && !holdingBlade) {
			return;
		}
		if (current == DarktideState.ARMS_KATANA || current == DarktideState.ARMS_DAGGERS || current == DarktideState.ARMS_FISTS) {
			live.lastArms = current;
		}
		if (live.arms == DarktideState.ARMS_TRIDENT) {
			DarktideMaelstrom.endMode(player, live);
		}
		DarktideBlade.dismiss(player, false);
		Inventory inventory = player.getInventory();
		ItemStack original = live.arms == DarktideState.ARMS_BARE ? player.getItemInHand(InteractionHand.MAIN_HAND) : stored(player).get(0);
		String tier = DarktideWeapons.tierOf(original);
		if (live.arms == DarktideState.ARMS_BARE) {
			ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND).copy();
			ItemStack off = player.getItemInHand(InteractionHand.OFF_HAND).copy();
			if (!main.isEmpty() || !off.isEmpty()) {
				player.setAttached(DarktideState.SAVE, DarktideState.save(player).withStored(ItemContainerContents.fromItems(List.of(main, off)),
					inventory.getSelectedSlot()));
			}
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		} else {
			removeConjured(player);
		}
		switch (next) {
			case DarktideState.ARMS_DAGGERS -> {
				ItemStack mainKnife = DarktideWeapons.conjure("knife", tier);
				ItemStack offKnife = DarktideWeapons.conjure("knife", tier);
				if (mainKnife.isEmpty()) {
					mainKnife = new ItemStack(DarktideBlade.BLADE);
					offKnife = new ItemStack(DarktideBlade.BLADE);
				}
				player.setItemInHand(InteractionHand.MAIN_HAND, mark(mainKnife, player));
				player.setItemInHand(InteractionHand.OFF_HAND, mark(offKnife, player));
			}
			case DarktideState.ARMS_KATANA -> {
				ItemStack katana = DarktideWeapons.conjure("katana", tier);
				if (katana.isEmpty()) {
					katana = new ItemStack(DarktideBlade.BLADE);
				}
				player.setItemInHand(InteractionHand.MAIN_HAND, mark(katana, player));
				restoreOffhand(player);
			}
			case DarktideState.ARMS_FISTS -> {
				player.setItemInHand(InteractionHand.MAIN_HAND, mark(fists(tier), player));
				player.setItemInHand(InteractionHand.OFF_HAND, mark(fists(tier), player));
			}
		}
		live.arms = next;
		live.armsSwapAt = level.getGameTime() + ARMS_SWAP_COOLDOWN;
		DarktidePower.cooldown(player, DarktideState.ARMS, ARMS_SWAP_COOLDOWN);
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 3);
		Vec3 hand = player.position().add(0.0, 1.0, 0.0);
		level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), hand.x, hand.y, hand.z, 12, 0.35, 0.3, 0.35, 0.15);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), hand.x, hand.y, hand.z, 12, 0.3, 0.3, 0.3, 0.03);
		MagicFx.spectacle("A5", level, hand, "magicalxspiral/topwater1", 0.55F, 14);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 0.9F, 0.6F);
	}

	static void cycleArms(ServerPlayer player) {
		if (!DarktideWeapons.loaded()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_weaponmod").withStyle(ChatFormatting.GRAY));
			return;
		}
		DarktideLive live = DarktidePower.live(player);
		ServerLevel level = player.level();
		if (live.arms == DarktideState.ARMS_TRIDENT || level.getGameTime() < live.armsSwapAt || !DarktidePower.ready(player, DarktideState.ARMS)) {
			// (Maelstrom mode's trident stays in hand till the mode ends)
			return;
		}
		// the guard's own blade of dark water is no blade of yours: it goes, and the hands count as empty
		DarktideBlade.dismiss(player, false);
		Inventory inventory = player.getInventory();
		if (live.arms == DarktideState.ARMS_BARE) {
			ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
			if (held.isEmpty()) {
				// bare hands: draw your own best blade into your hand first
				drawBlade(player, live);
				return;
			}
			if (!DarktideWeapons.isKnife(held) && !DarktideWeapons.isKatana(held)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.arms_need_blade").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
				return;
			}
		}
		// the real blade in hand sets the tier and the other kind comes first: a knife becomes a katana, a katana twin
		// daggers, and the next press breaks it back down into what you held
		ItemStack original = live.arms == DarktideState.ARMS_BARE ? player.getItemInHand(InteractionHand.MAIN_HAND) : stored(player).get(0);
		String tier = DarktideWeapons.tierOf(original);
		// the three tide arms in turn, leaving out the kind you really hold: a knife goes katana, fists; a katana daggers, fists
		int next;
		if (live.arms == DarktideState.ARMS_BARE) {
			next = DarktideWeapons.isKnife(original) ? DarktideState.ARMS_KATANA : DarktideState.ARMS_DAGGERS;
		} else if (live.arms == DarktideState.ARMS_KATANA || live.arms == DarktideState.ARMS_DAGGERS) {
			next = DarktideState.ARMS_FISTS;
		} else {
			next = DarktideState.ARMS_BARE;
		}
		if (live.arms == DarktideState.ARMS_BARE) {
			// put the real things away
			ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND).copy();
			ItemStack off = player.getItemInHand(InteractionHand.OFF_HAND).copy();
			player.setAttached(DarktideState.SAVE, DarktideState.save(player).withStored(ItemContainerContents.fromItems(List.of(main, off)),
				inventory.getSelectedSlot()));
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		} else {
			removeConjured(player);
		}
		switch (next) {
			case DarktideState.ARMS_DAGGERS -> {
				player.setItemInHand(InteractionHand.MAIN_HAND, mark(DarktideWeapons.conjure("knife", tier), player));
				player.setItemInHand(InteractionHand.OFF_HAND, mark(DarktideWeapons.conjure("knife", tier), player));
			}
			case DarktideState.ARMS_KATANA -> {
				player.setItemInHand(InteractionHand.MAIN_HAND, mark(DarktideWeapons.conjure("katana", tier), player));
				restoreOffhand(player);
			}
			case DarktideState.ARMS_FISTS -> {
				player.setItemInHand(InteractionHand.MAIN_HAND, mark(fists(tier), player));
				player.setItemInHand(InteractionHand.OFF_HAND, mark(fists(tier), player));
			}
			default -> restoreStored(player);
		}
		live.arms = next;
		live.armsSwapAt = level.getGameTime() + ARMS_SWAP_COOLDOWN;
		DarktidePower.cooldown(player, DarktideState.ARMS, ARMS_SWAP_COOLDOWN);
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 3);
		Vec3 hand = player.position().add(0.0, 1.0, 0.0);
		level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), hand.x, hand.y, hand.z, 12, 0.35, 0.3, 0.35, 0.15);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), hand.x, hand.y, hand.z, 12, 0.3, 0.3, 0.3, 0.03);
		MagicFx.spectacle("A5", level, hand, "magicalxspiral/topwater1", 0.55F, 14); // A5
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 0.9F, 0.6F);
		if (next == DarktideState.ARMS_BARE) {
			// the water blade dissolves back into what you held
			Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.5, 0.0);
			level.sendParticles(MagicFx.mote(DarktideLooks.DROP, 0.7F), at.x, at.y, at.z, 10, 0.25, 0.3, 0.25, 0.0);
			level.sendParticles(MagicFx.wisp(0x0A1838, 1.4F), at.x, at.y, at.z, 16, 0.2, 0.3, 0.2, 0.0);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.8F, 1.3F);
		}
	}

	/**
	 * Bare hands: your own Balkon katana or knife (hotbar first, then the rest of the inventory; the highest tier among
	 * several) is moved into the selected slot. With none, only a hint.
	 */
	private static void drawBlade(ServerPlayer player, DarktideLive live) {
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		int best = -1;
		int bestRank = Integer.MIN_VALUE;
		for (int pass = 0; pass < 2 && best < 0; pass++) {
			int from = pass == 0 ? 0 : Inventory.SELECTION_SIZE;
			int to = pass == 0 ? Inventory.SELECTION_SIZE : Inventory.INVENTORY_SIZE;
			for (int slot = from; slot < to; slot++) {
				ItemStack stack = inventory.getItem(slot);
				if (slot == selected || conjured(stack, player) || !DarktideWeapons.isKatana(stack) && !DarktideWeapons.isKnife(stack)) {
					continue;
				}
				int rank = DarktideWeapons.tierRank(DarktideWeapons.tierOf(stack));
				if (rank > bestRank) {
					bestRank = rank;
					best = slot;
				}
			}
		}
		if (best < 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.arms_no_blade").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
			return;
		}
		ServerLevel level = player.level();
		ItemStack blade = inventory.getItem(best);
		inventory.setItem(best, ItemStack.EMPTY);
		inventory.setItem(selected, blade);
		live.armsSwapAt = level.getGameTime() + ARMS_SWAP_COOLDOWN;
		DarktidePower.cooldown(player, DarktideState.ARMS, ARMS_SWAP_COOLDOWN);
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 3);
		level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.3, 0.3, 0.3, 0.1);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
	}

	/** The tide fists: a cestus of the blade's tier (steel from diamond up, iron from iron, leather below). */
	private static ItemStack fists(@Nullable String tier) {
		int rank = DarktideWeapons.tierRank(tier == null ? DarktideWeapons.DEFAULT_TIER : tier);
		net.minecraft.world.item.Item cestus = rank >= DarktideWeapons.tierRank("diamond") ? com.jaymospowers.boxing.BoxingGear.STEEL_CESTUS
			: rank >= DarktideWeapons.tierRank("iron") ? com.jaymospowers.boxing.BoxingGear.IRON_CESTUS : com.jaymospowers.boxing.BoxingGear.LEATHER_CESTUS;
		return new ItemStack(cestus);
	}

	private static void removeConjured(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (conjured(inventory.getItem(slot), player)) {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
		if (conjured(player.containerMenu.getCarried(), player)) {
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	private static boolean holdsConjured(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (conjured(inventory.getItem(slot), player)) {
				return true;
			}
		}
		return conjured(player.containerMenu.getCarried(), player);
	}

	private static NonNullList<ItemStack> stored(ServerPlayer player) {
		NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
		DarktideState.save(player).stored().copyInto(items);
		return items;
	}

	private static void restoreOffhand(ServerPlayer player) {
		NonNullList<ItemStack> items = stored(player);
		if (!items.get(1).isEmpty()) {
			give(player, items.get(1), InteractionHand.OFF_HAND, -1);
			player.setAttached(DarktideState.SAVE, DarktideState.save(player).withStored(ItemContainerContents.fromItems(List.of(items.get(0), ItemStack.EMPTY)),
				DarktideState.save(player).storedSlot()));
		}
	}

	private static void restoreStored(ServerPlayer player) {
		NonNullList<ItemStack> items = stored(player);
		DarktideState.Save save = DarktideState.save(player);
		give(player, items.get(0), InteractionHand.MAIN_HAND, save.storedSlot());
		give(player, items.get(1), InteractionHand.OFF_HAND, -1);
		player.setAttached(DarktideState.SAVE, save.withStored(ItemContainerContents.EMPTY, -1));
	}

	/** Back where it was if that's free, else anywhere in the inventory, else on the ground at your feet. */
	private static void give(ServerPlayer player, ItemStack stack, InteractionHand hand, int slot) {
		if (stack.isEmpty()) {
			return;
		}
		Inventory inventory = player.getInventory();
		if (hand == InteractionHand.OFF_HAND && player.getItemInHand(InteractionHand.OFF_HAND).isEmpty()) {
			player.setItemInHand(InteractionHand.OFF_HAND, stack);
			return;
		}
		if (slot >= 0 && slot < inventory.getContainerSize() && inventory.getItem(slot).isEmpty()) {
			inventory.setItem(slot, stack);
			return;
		}
		if (!inventory.add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/**
	 * Maelstrom mode starts: whatever was in the hands is put away (Tide Arms' blades go first) and the trident of the deep
	 * is in the main hand ({@link DarktideMaelstrom#trident}).
	 */
	static void tridentOn(ServerPlayer player, ItemStack trident) {
		DarktideLive live = DarktidePower.live(player);
		if (live.arms != DarktideState.ARMS_BARE) {
			revertArms(player, false);
		}
		DarktideBlade.dismiss(player, false);
		ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND).copy();
		ItemStack off = player.getItemInHand(InteractionHand.OFF_HAND).copy();
		player.setAttached(DarktideState.SAVE, DarktideState.save(player).withStored(ItemContainerContents.fromItems(List.of(main, off)),
			player.getInventory().getSelectedSlot()));
		player.setItemInHand(InteractionHand.MAIN_HAND, mark(trident, player));
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		live.arms = DarktideState.ARMS_TRIDENT;
	}

	/** Whether {@code stack} is one of {@code player}'s conjured arms (Tide Arms, the Maelstrom's trident). */
	static boolean conjuredBy(ItemStack stack, ServerPlayer player) {
		return conjured(stack, player);
	}

	/** Tide Arms ends: the conjured blades go, the real things come back. */
	static void revertArms(ServerPlayer player, boolean effects) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		boolean stored = DarktideState.save(player).storedSlot() >= 0 || !DarktideState.save(player).stored().equals(ItemContainerContents.EMPTY);
		if ((live == null || live.arms == DarktideState.ARMS_BARE) && !stored && !holdsConjured(player)) {
			return;
		}
		removeConjured(player);
		restoreStored(player);
		if (live != null) {
			live.arms = DarktideState.ARMS_BARE;
		}
		if (effects) {
			player.level().sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.3, 0.3, 0.3, 0.1);
		}
	}

	// ---- Necromancy ---------------------------------------------------------------------------------------------------

	static @Nullable Entity aimedCorpse(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Entity best = null;
		double bestDot = 0.93;
		for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(HARVEST_REACH))) {
			if (KitchenCompat.freeCorpseOf(entity) == null) {
				continue;
			}
			Vec3 to = entity.getBoundingBox().getCenter().subtract(eye);
			if (to.length() > HARVEST_REACH + 1.0) {
				continue;
			}
			double dot = to.normalize().dot(look);
			if (dot > bestDot) {
				bestDot = dot;
				best = entity;
			}
		}
		return best;
	}

	private static void tickHarvest(ServerPlayer player, DarktideLive live) {
		ServerLevel level = player.level();
		Entity corpse = level.getEntity(live.harvesting);
		EntityType<?> type = corpse == null ? null : KitchenCompat.freeCorpseOf(corpse);
		if (type == null || !live.modeDown || corpse.distanceTo(player) > HARVEST_REACH + 1.5 || !DarktidePower.corrupted(player)) {
			live.harvesting = -1;
			DarktideMove.clear(player);
			return;
		}
		long t = level.getGameTime() - live.harvestStart;
		// soul sand streaming from the corpse into the outstretched hand
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.7)).add(0.0, -0.35, 0.0);
		Vec3 from = corpse.getBoundingBox().getCenter();
		Vec3 flow = hand.subtract(from);
		var random = level.getRandom();
		for (int i = 0; i < 4; i++) {
			Vec3 p = from.add((random.nextDouble() - 0.5) * corpse.getBbWidth(), (random.nextDouble() - 0.5) * 0.4, (random.nextDouble() - 0.5) * corpse.getBbWidth());
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SOUL_SAND.defaultBlockState()), p.x, p.y, p.z, 0,
				flow.x, flow.y + 0.2, flow.z, 0.12);
			level.sendParticles(ParticleTypes.SOUL, p.x, p.y, p.z, 0, flow.x, flow.y, flow.z, 0.08);
		}
		if (t % 10 == 0) {
			level.playSound(null, from.x, from.y, from.z, SoundEvents.SOUL_SAND_BREAK, SoundSource.PLAYERS, 0.8F, 0.6F);
		}
		if (t < HARVEST_TICKS) {
			return;
		}
		boolean taken = DarktideSouls.taken(corpse);
		List<String> shadows = DarktideState.mutable(DarktideState.save(player).shadows());
		String plain = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
		boolean room = risenShadows(player).size() < mostRisen(player);
		String kept = taken && room ? DarktideShadow.removeType(shadows, plain) : null;
		if (taken && kept == null) {
			// (its shadow was raised or lost while this went on)
			player.sendOverlayMessage(Component.translatable(room ? "message.jaymospowers.darktide.shadow_gone" : "message.jaymospowers.darktide.risen_full")
				.withStyle(ChatFormatting.GRAY));
			live.harvesting = -1;
			DarktideMove.clear(player);
			return;
		}
		// a great body or a villager fights to keep its shadow: three tries, and then it's gone
		String look = taken ? null : villagerLook(level, corpse, type);
		if (!taken && !DarktideArmy.arises(player, live, level, corpse, type, look != null)) {
			live.harvesting = -1;
			DarktideMove.clear(player);
			return;
		}
		// the corpse crumbles; its shadow is yours
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SOUL_SAND.defaultBlockState()), from.x, from.y, from.z, 40,
			corpse.getBbWidth() / 2.0, 0.3, corpse.getBbWidth() / 2.0, 0.1);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
		BlockPos lay = corpse.blockPosition();
		corpse.discard();
		// a villager's shadow is the villager itself (its whole saved data), so the same one rises
		String shadow = kept != null ? kept : DarktideShadow.fresh(plain, look).write();
		if (kept == null) {
			DarktideSouls.counted(player);
		}
		boolean rises = taken || !Fate.isAscended(player) && room;
		if (!rises) {
			shadows.add(shadow);
		}
		player.setAttached(DarktideState.SAVE, DarktideState.save(player).withShadows(shadows));
		live.harvesting = -1;
		DarktideMove.clear(player);
		if (rises) {
			// it gets up where it lay
			raiseOne(player, live, level, shadow, lay);
			DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 4);
		}
	}

	/** The corpse's look, if it was a villager's (vanilla or MCA) and the look kept its saved data; null otherwise. */
	private static @Nullable String villagerLook(ServerLevel level, Entity corpse, EntityType<?> type) {
		String look = KitchenCompat.lookOf(corpse);
		if (look == null || !look.startsWith("{") || look.length() > MAX_LOOK) {
			return null;
		}
		return type.create(level, EntitySpawnReason.LOAD) instanceof AbstractVillager ? look : null;
	}

	/** The villager saved in {@code look}, back on its feet at {@code at} (not yet in the world), or null. */
	private static @Nullable Mob rebuild(ServerLevel level, String look, BlockPos at, float yaw) {
		CompoundTag tag;
		try {
			tag = TagParser.parseCompoundFully(look);
		} catch (Exception e) {
			return null;
		}
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.tryParse(tag.getStringOr("id", "")));
		if (type == null || !(type.create(level, EntitySpawnReason.LOAD) instanceof Mob mob)) {
			return null;
		}
		mob.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		// the same villager, by the same id (its family, its home, what the realm knows of it), unless that's taken
		if (level.getEntity(mob.getUUID()) != null) {
			mob.setUUID(UUID.randomUUID());
		}
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setHealth(mob.getMaxHealth());
		mob.deathTime = 0;
		mob.hurtTime = 0;
		mob.clearFire();
		mob.setTarget(null);
		return mob;
	}

	/**
	 * One of the realm's guards or archers (vanilla or MCA profession; a realm's drafted guards take the job): a guard's
	 * shadow fights for you like any other.
	 */
	static boolean guard(Entity entity) {
		if (!(entity instanceof Villager v) || v.isBaby()) {
			return false;
		}
		Identifier job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value());
		return job != null && (job.getPath().equals("guard") || job.getPath().equals("archer"));
	}

	/** Whether {@code entity} is a villager raised as itself and gone back to its life ({@link DarktideState#HOLLOW}). */
	static boolean hollow(Entity entity) {
		return entity.getAttached(DarktideState.HOLLOW) != null;
	}

	/**
	 * A tap of C: the wave set in the soul menu rises, as much of it as is not up yet ({@link DarktideSouls#pending}); with
	 * no wave set (or all of it up), the last shadow taken.
	 */
	private static void raise(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		ServerLevel level = player.level();
		if (!DarktidePower.ready(player, DarktideState.RAISE)) {
			return;
		}
		live.risen.removeIf(id -> !(level.getEntity(id) instanceof Mob mob) || !mob.isAlive());
		int most = mostRisen(player);
		if (risenShadows(player).size() >= most) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.risen_full").withStyle(ChatFormatting.GRAY));
			return;
		}
		List<String> shadows = DarktideState.mutable(DarktideState.save(player).shadows());
		List<String> wave = DarktideSouls.pending(player, shadows, most - risenShadows(player).size());
		if (wave.isEmpty()) {
			wave = List.of(shadows.removeLast());
		}
		player.setAttached(DarktideState.SAVE, DarktideState.save(player).withShadows(shadows));
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(RISE_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		BlockPos at = hit.getType() == HitResult.Type.MISS ? BlockPos.containing(eye.add(player.getLookAngle().scale(3.0))) : hit.getBlockPos().relative(hit.getDirection());
		for (int i = 0; i < wave.size(); i++) {
			// side by side, the first where you look
			raiseOne(player, live, level, wave.get(i), at.relative(player.getDirection().getClockWise(), i % 2 == 1 ? (i + 1) / 2 : -(i / 2)));
		}
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 4);
		DarktidePower.cooldown(player, DarktideState.RAISE, RAISE_COOLDOWN);
	}

	private static void raiseOne(ServerPlayer player, DarktideLive live, ServerLevel level, String id, BlockPos at) {
		raiseOne(player, live, level, id, at, true);
	}

	private static void raiseOne(ServerPlayer player, DarktideLive live, ServerLevel level, String id, BlockPos at, boolean film) {
		DarktideShadow shadow = DarktideShadow.read(id);
		if (!id.startsWith(DarktideShadow.MARK)) {
			// kept the old way: it gets a record and a key of its own as it rises
			shadow = DarktideShadow.fresh(shadow.type, shadow.look);
		}
		Entity spawned;
		if (shadow.look != null) {
			// a villager's shadow: the very one that died
			Mob villager = rebuild(level, shadow.look, at, player.getYRot() + 180.0F);
			spawned = villager != null && level.addFreshEntity(villager) ? villager : null;
		} else {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.tryParse(shadow.type));
			spawned = type == null ? null : type.spawn(level, at, EntitySpawnReason.MOB_SUMMONED);
		}
		if (!(spawned instanceof Mob mob)) {
			if (spawned != null) {
				spawned.discard();
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_lost").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (film) {
			com.jaymospowers.core.UltimateFilm.play(player, com.jaymospowers.core.UltimateFilm.PUSH_IN, RISE_FILM_TICKS, mob.position(), mob, 0.0);
		}
		// a shadow leaves no Kitchen corpse, even if it somehow dies instead of melting
		mob.addTag(NO_CORPSE_TAG);
		if (mob instanceof AbstractVillager && !guard(mob)) {
			// (0.11.103) a villager who wasn't a guard gets up as itself and goes back to its life, not to war: it follows no
			// one, fights no one, and doesn't melt at dawn. But it isn't right, and the townsfolk can tell (Kingdoms reads the
			// mark: they stare, talk, and some run)
			mob.setAttached(DarktideState.HOLLOW, true);
			Oddities.mark(mob, Oddities.RISEN);
			mob.setTarget(null);
			mob.clearFire();
			level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), mob.getX(), mob.getY() + 0.3, mob.getZ(), 15, 0.4, 0.2, 0.4, 0.05);
			level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + 0.5, mob.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SOUL_SAND.defaultBlockState()), mob.getX(), mob.getY(), mob.getZ(),
				30, 0.4, 0.1, 0.4, 0.1);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 0.5F, 1.6F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.hollow_rises", mob.getDisplayName())
				.withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
			return;
		}
		mob.setAttached(DarktideState.RISEN, player.getId());
		// a mount's shadow rises broken to you (saddle it and ride), a pet's as your pet
		if (mob instanceof AbstractHorse horse) {
			horse.tameWithName(player);
		} else if (mob instanceof TamableAnimal pet) {
			pet.tame(player);
		}
		// a piglin or hoglin shadow is the shadow of what it was, wherever it walks
		if (mob instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin) {
			piglin.setImmuneToZombification(true);
		} else if (mob instanceof net.minecraft.world.entity.monster.hoglin.Hoglin hoglin) {
			hoglin.setImmuneToZombification(true);
		}
		// a risen boss walks at your side, not over everyone's screen
		if (mob instanceof WitherBoss wither) {
			((com.jaymospowers.power.darktide.mixin.DarktideWitherBarAccessor) wither).jaymospowers$bossEvent().setVisible(false);
		}
		RISEN_OWNER.put(mob.getUUID(), player.getUUID());
		RISEN_SHADOW.put(mob.getUUID(), shadow);
		RISEN_HOME.put(mob.getUUID(), mob.position());
		DarktideArmy.dress(mob, shadow, level);
		RISEN.add(mob);
		live.risen.add(mob.getId());
		mob.setTarget(null);
		mob.clearFire();
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), mob.getX(), mob.getY() + 0.3, mob.getZ(), 20, 0.4, 0.2, 0.4, 0.05);
		level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + 0.5, mob.getZ(), 16, 0.3, 0.5, 0.3, 0.02);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SOUL_SAND.defaultBlockState()), mob.getX(), mob.getY(), mob.getZ(),
			30, 0.4, 0.1, 0.4, 0.1);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 0.6F, 1.4F);
	}

	/** The master of the risen shadow {@code entity} if they are here, or null. */
	static @Nullable ServerPlayer masterOf(Entity entity, @Nullable MinecraftServer server) {
		UUID owner = RISEN_OWNER.get(entity.getUUID());
		return owner == null || server == null ? null : server.getPlayerList().getPlayer(owner);
	}

	/** The keys ({@link DarktideShadow#key}) of the shadows {@code player}'s risen were raised from, and of those set to guard someone. */
	static List<String> risenShadows(ServerPlayer player) {
		List<String> out = new ArrayList<>();
		for (Mob mob : RISEN) {
			DarktideShadow shadow = RISEN_SHADOW.get(mob.getUUID());
			if (shadow != null && mob.isAlive() && risenOf(mob, player)) {
				out.add(shadow.key);
			}
		}
		out.addAll(DarktideArmy.bondKeys(player));
		return out;
	}

	/** {@code player}'s risen shadows that are up. */
	static List<Mob> risenMobs(ServerPlayer player) {
		List<Mob> out = new ArrayList<>();
		for (Mob mob : RISEN) {
			if (mob.isAlive() && risenOf(mob, player)) {
				out.add(mob);
			}
		}
		return out;
	}

	/** The record of the risen shadow {@code mob}, or null. */
	static @Nullable DarktideShadow shadowOf(Entity mob) {
		return RISEN_SHADOW.get(mob.getUUID());
	}

	/** Where the risen shadow {@code mob} rose, or null. */
	static @Nullable Vec3 homeOf(Entity mob) {
		return RISEN_HOME.get(mob.getUUID());
	}

	/**
	 * Takes {@code mob} out of the risen without a trace (no melt, no return to its master's shadows) and gives back its
	 * record, up to date (its gear). For the guard bond, which keeps the shadow itself.
	 */
	static @Nullable DarktideShadow lift(Mob mob) {
		DarktideShadow shadow = RISEN_SHADOW.get(mob.getUUID());
		if (shadow != null) {
			DarktideArmy.undress(mob, shadow);
		}
		RISEN.remove(mob);
		RISEN_OWNER.remove(mob.getUUID());
		RISEN_SHADOW.remove(mob.getUUID());
		RISEN_HOME.remove(mob.getUUID());
		return shadow;
	}

	/** {@code player}'s newest risen shadow sinks back into the dark, not lost ({@link DarktideSouls#upkeep}). True if one did. */
	static boolean sinkNewest(ServerPlayer player) {
		for (int i = RISEN.size() - 1; i >= 0; i--) {
			Mob mob = RISEN.get(i);
			if (risenOf(mob, player)) {
				RISEN.remove(i);
				sink(mob, player);
				return true;
			}
		}
		return false;
	}

	/**
	 * A risen shadow that did not die goes back among its master's shadows, and melts. It always has its place there (it
	 * was counted when it was taken), so nothing it was handed is lost.
	 */
	private static void sink(Mob mob, @Nullable ServerPlayer owner) {
		DarktideShadow shadow = RISEN_SHADOW.get(mob.getUUID());
		if (owner != null && shadow != null && mob.isAlive()) {
			DarktideArmy.undress(mob, shadow);
			List<String> shadows = DarktideState.mutable(DarktideState.save(owner).shadows());
			shadows.add(shadow.write());
			owner.setAttached(DarktideState.SAVE, DarktideState.save(owner).withShadows(shadows));
		}
		melt(mob);
	}

	/** The id of the master of the risen shadow {@code entity}, here or not, or null. */
	static @Nullable UUID ownerId(Entity entity) {
		return RISEN_OWNER.get(entity.getUUID());
	}

	/** Whether {@code entity} is one of {@code player}'s risen shadows. */
	static boolean risenOf(Entity entity, ServerPlayer player) {
		UUID owner = RISEN_OWNER.get(entity.getUUID());
		return owner != null && owner.equals(player.getUUID());
	}

	/** Whether {@code mob} is a risen shadow that must leave {@code target} alone: its master, or its master's other shadows. */
	static boolean spares(Entity mob, @Nullable Entity target) {
		if (mob instanceof net.minecraft.world.entity.monster.Vex vex && vex.getOwner() instanceof Mob caster && RISEN_OWNER.containsKey(caster.getUUID())) {
			// an evoker shadow's vexes are its own: they spare its master, the master's shadows, and every other player the
			// master isn't fighting
			UUID master = RISEN_OWNER.get(caster.getUUID());
			if (target instanceof net.minecraft.world.entity.player.Player player && !player.getUUID().equals(master)) {
				Enemy enemy = ENEMIES.get(master);
				return enemy == null || enemy.id != player.getId();
			}
			mob = caster;
		}
		UUID owner = target == null ? null : RISEN_OWNER.get(mob.getUUID());
		return owner != null && (owner.equals(target.getUUID()) || owner.equals(RISEN_OWNER.get(target.getUUID())));
	}

	/** Whether the player {@code owner} is fighting {@code entity} (it's what their shadows go for now). */
	static boolean fighting(UUID owner, Entity entity) {
		Enemy enemy = ENEMIES.get(owner);
		return enemy != null && enemy.id == entity.getId();
	}

	/** What the risen go for: what hurt you, or what you hit. */
	static void enemy(ServerPlayer player, LivingEntity entity) {
		if (risenOf(entity, player) || !entity.isAlive()) {
			return;
		}
		ENEMIES.put(player.getUUID(), new Enemy(entity.getId(), player.level().getGameTime() + ENEMY_MEMORY));
	}

	/**
	 * Sneak + Z with shadows up: aimed at a creature, all of them go for it ({@link #ORDER_MEMORY}, or until it falls); aimed at
	 * nothing, they break off and come to heel, and a second call within {@link #SINK_ALL_WINDOW} sends them back into the
	 * dark (not lost). False with none up, so the key does what it did before.
	 */
	static boolean order(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		if (risenShadows(player).isEmpty()) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		LivingEntity target = DarktideMoves.pick(player, ORDER_REACH);
		if (target != null && DarktideArmy.friend(player, target)) {
			// at a friend: one of them goes to watch over them
			if (!DarktideArmy.bond(player, target)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_shadows").withStyle(ChatFormatting.GRAY));
			}
			return true;
		}
		if (target != null) {
			ENEMIES.put(player.getUUID(), new Enemy(target.getId(), now + ORDER_MEMORY));
			live.heelAt = NEVER;
			Vec3 at = target.getBoundingBox().getCenter();
			MagicFx.stroke(level, player.getEyePosition().add(0.0, -0.3, 0.0), at, 0.06F, DarktideLooks.INK);
			level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.4F), at.x, at.y, at.z, 10, 0.3, 0.4, 0.3, 0.02);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.4F, 1.6F);
			DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 1);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.order_attack", target.getDisplayName())
				.withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
			return true;
		}
		ENEMIES.remove(player.getUUID());
		if (now - live.heelAt <= SINK_ALL_WINDOW) {
			live.heelAt = NEVER;
			meltAll(player);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.order_sink").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
			return true;
		}
		live.heelAt = now;
		for (Mob mob : RISEN) {
			if (risenOf(mob, player) && mob.isAlive()) {
				mob.setTarget(null);
				mob.getNavigation().moveTo(player, RISEN_SPEED);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.6F, 1.2F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.order_heel").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		return true;
	}

	/** The risen shadow of {@code player}'s nearest the crosshair within {@code range} that they can see, or null (Undertow's swap). */
	static @Nullable Mob aimedRisen(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Mob best = null;
		double bestOff = Double.MAX_VALUE;
		for (Mob mob : RISEN) {
			if (!risenOf(mob, player) || !mob.isAlive() || mob.level() != player.level() || mob.isVehicle() && mob.hasPassenger(player)) {
				continue;
			}
			Vec3 to = mob.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along <= 0.0 || along > range) {
				continue;
			}
			// how far off the line of sight, allowing for the body's own width
			double off = to.subtract(look.scale(along)).length() - mob.getBbWidth() * 0.5;
			if (off < 1.0 && off < bestOff && player.hasLineOfSight(mob)) {
				best = mob;
				bestOff = off;
			}
		}
		return best;
	}

	private static void melt(Mob mob) {
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), mob.getX(), mob.getY() + mob.getBbHeight() / 2.0, mob.getZ(), 15, 0.3, 0.5, 0.3, 0.04);
			level.sendParticles(MagicFx.wisp(0x050510, 1.6F), mob.getX(), mob.getY() + 0.5, mob.getZ(), 20, 0.3, 0.5, 0.3, 0.0);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.6F, 0.6F);
		}
		RISEN_OWNER.remove(mob.getUUID());
		RISEN_SHADOW.remove(mob.getUUID());
		RISEN_HOME.remove(mob.getUUID());
		DarktideArmy.forget(mob);
		mob.discard();
	}

	static void meltAll(ServerPlayer player) {
		for (Iterator<Mob> it = RISEN.iterator(); it.hasNext(); ) {
			Mob mob = it.next();
			if (risenOf(mob, player)) {
				it.remove();
				sink(mob, player);
			}
		}
		DarktideArmy.releaseBonds(player);
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live != null) {
			live.risen.clear();
		}
	}

	/** A risen shadow never dies into loot or a corpse: it melts. */
	static boolean allowDeath(LivingEntity entity, DamageSource source, float amount) {
		if (entity instanceof Mob mob && (RISEN_OWNER.containsKey(mob.getUUID()) || hollow(mob))) {
			RISEN.remove(mob);
			DarktideArmy.fallen(mob, RISEN_SHADOW.get(mob.getUUID()), RISEN_OWNER.get(mob.getUUID()));
			melt(mob);
			return false;
		}
		return true;
	}

	private static void tickRisen(MinecraftServer server) {
		for (Iterator<Mob> it = RISEN.iterator(); it.hasNext(); ) {
			Mob mob = it.next();
			UUID ownerId = RISEN_OWNER.get(mob.getUUID());
			ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
			if (mob.isRemoved() || !mob.isAlive()) {
				it.remove();
				RISEN_OWNER.remove(mob.getUUID());
				RISEN_SHADOW.remove(mob.getUUID());
				RISEN_HOME.remove(mob.getUUID());
				DarktideArmy.forget(mob);
				continue;
			}
			// one set to guard someone stays by them, however far its master is
			LivingEntity ward = DarktideArmy.wardOf(mob);
			// they melt when the corruption lifts (sunrise, for a cured master), and without their master near
			if (owner == null || owner.level() != mob.level() || !DarktidePower.has(owner) || !DarktidePower.corrupted(owner)
				|| ward == null && mob.distanceTo(owner) > RISEN_LEASH) {
				it.remove();
				// it melts, but it did not die: its shadow is its master's still
				sink(mob, owner);
				continue;
			}
			if (ward != null && mob.distanceTo(owner) > RISEN_LEASH) {
				// its master is far off: it goes back under the ward's shadow rather than be left where the world may unload it
				it.remove();
				DarktideArmy.submerge(mob, owner, ward);
				continue;
			}
			mob.clearFire();
			if (spares(mob, mob.getTarget())) {
				// (a mob that picks targets through its brain, not setTarget: a piglin, a hoglin, a breeze)
				mob.setTarget(null);
				mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
				mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
			}
			if (mob.tickCount % 20 == 0 && Fate.isAscended(owner) && mob.distanceTo(owner) <= PRESENCE_RADIUS) {
				// the master's presence: hidden effects, no swirl over them
				mob.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, 0, true, false), owner);
				mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 40, 0, true, false), owner);
			}
			if (mob.hasPassenger(owner)) {
				// ridden: it goes where it's ridden, not after anyone
				if (mob.getTarget() != null) {
					mob.setTarget(null);
				}
				continue;
			}
			DarktideArmy.casters(mob, owner);
			if (ward != null) {
				if (DarktideArmy.tickWarded(mob, owner, ward)) {
					// calm again: back into the ward's shadow
					it.remove();
					DarktideArmy.submerge(mob, owner, ward);
				}
				continue;
			}
			DarktideShadow shadow = RISEN_SHADOW.get(mob.getUUID());
			int order = shadow == null ? DarktideShadow.FOLLOW : shadow.order;
			int temper = shadow == null ? DarktideShadow.DEFEND : shadow.temper;
			Vec3 home = order == DarktideShadow.FOLLOW ? owner.position() : RISEN_HOME.getOrDefault(mob.getUUID(), mob.position());
			LivingEntity foe = null;
			if (temper != DarktideShadow.CALM) {
				Enemy enemy = ENEMIES.get(owner.getUUID());
				if (enemy != null && mob.level().getGameTime() < enemy.until && mob.level().getEntity(enemy.id) instanceof LivingEntity target
					&& target.isAlive() && target != mob && !risenOf(target, owner)) {
					foe = target;
				}
				if (foe == null && (temper == DarktideShadow.FIERCE || order == DarktideShadow.GUARD)) {
					// it goes for any monster near you (or near the spot it guards) on its own
					foe = DarktideArmy.monsterNear(mob, owner, home);
				}
			}
			if (mob.getTarget() != foe) {
				mob.setTarget(foe);
			}
			if (foe == null) {
				double d = mob.position().distanceTo(home);
				if (order == DarktideShadow.FOLLOW) {
					if (d > RISEN_TELEPORT) {
						mob.snapTo(owner.getX(), owner.getY(), owner.getZ());
						mob.getNavigation().stop();
					} else if (d > RISEN_FOLLOW && mob.tickCount % 10 == 0) {
						mob.getNavigation().moveTo(owner, RISEN_SPEED);
					}
				} else if (d > RISEN_TELEPORT) {
					mob.snapTo(home.x, home.y, home.z);
					mob.getNavigation().stop();
				} else if (d > 1.5 && mob.tickCount % 10 == 0) {
					mob.getNavigation().moveTo(home.x, home.y, home.z, RISEN_SPEED);
				}
			}
			if (mob.tickCount % 8 == 0 && mob.level() instanceof ServerLevel level) {
				level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 1, 0.2, 0.3, 0.2, 0.0);
			}
		}
	}

	/** Puts {@code mob} (taken out of the risen with {@link #lift}) back among them, for its master, guarding where it stands. */
	static void rejoin(Mob mob, ServerPlayer owner, DarktideShadow shadow) {
		mob.setAttached(DarktideState.RISEN, owner.getId());
		RISEN_OWNER.put(mob.getUUID(), owner.getUUID());
		RISEN_SHADOW.put(mob.getUUID(), shadow);
		RISEN_HOME.put(mob.getUUID(), mob.position());
		RISEN.add(mob);
		DarktidePower.live(owner).risen.add(mob.getId());
	}

	/** Raises {@code stored} at {@code at} for {@code owner} and gives back the risen body, or null (the guard bond's surfacing). */
	static @Nullable Mob raiseAt(ServerPlayer owner, String stored, BlockPos at) {
		DarktideLive live = DarktidePower.live(owner);
		int before = live.risen.size();
		raiseOne(owner, live, (ServerLevel) owner.level(), stored, at, false);
		if (live.risen.size() > before && owner.level().getEntity(live.risen.getLast()) instanceof Mob mob) {
			return mob;
		}
		return null;
	}

	// ---- ticking ------------------------------------------------------------------------------------------------------

	static void tick(ServerPlayer player, DarktideLive live) {
		if (live.harvesting >= 0) {
			tickHarvest(player, live);
		}
		DarktideState.Save save = DarktideState.save(player);
		if (live.arms != DarktideState.ARMS_BARE && live.arms != DarktideState.ARMS_TRIDENT && !holdsConjured(player)) {
			// the blades were lost somehow (dropped, dissolved): the real things come back
			revertArms(player, true);
		} else if (live.arms == DarktideState.ARMS_BARE && save.storedSlot() >= 0) {
			// stored items left from before a restart
			revertArms(player, false);
		} else if (live.arms != DarktideState.ARMS_BARE && !Fate.isAscended(player)) {
			revertArms(player, true);
		}
		if (player.tickCount % 20 == 0) {
			live.risen.removeIf(id -> !(player.level().getEntity(id) instanceof Mob mob) || !mob.isAlive());
		}
	}

	static void tickWorld(MinecraftServer server) {
		if (!RISEN.isEmpty()) {
			tickRisen(server);
		}
		if (ZONES.isEmpty()) {
			return;
		}
		for (Iterator<Zone> it = ZONES.iterator(); it.hasNext(); ) {
			Zone zone = it.next();
			ServerLevel level = zone.level;
			long now = level.getGameTime();
			if (now >= zone.until || zone.owner.isRemoved()) {
				it.remove();
				// it lets go: the water drops and runs out over the ground
				Vec3 floor = zone.center.add(0.0, -AbilityPower.size(zone.owner, DROWN_RADIUS), 0.0);
				DarktideLooks.spray(level, floor, (float) AbilityPower.size(zone.owner, DROWN_RADIUS) * 1.4F);
				DarktideLooks.pool(level, floor, (float) AbilityPower.size(zone.owner, DROWN_RADIUS), DarktideLooks.POOL_TICKS);
				continue;
			}
			// a ball of dark water, drawn as a slow, wobbling see-through orb (ZFighterOrbs)
			float swell = Math.min(1.0F, (now - (zone.until - DROWN_TICKS) + 1) / (float)DROWN_SWELL);
			ZFighterKi.waterOrb(level, -(zone.owner.getId() * 4 + 3), zone.center, AbilityPower.size(zone.owner, DROWN_RADIUS) * 2.0 * (1.0 - (1.0 - swell) * (1.0 - swell)),
				DROWN_COLOR);
			var random = level.getRandom();
			for (int i = 0; i < 8; i++) {
				// bubbles through it, a shimmering skin
				Vec3 dir = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
				Vec3 skin = zone.center.add(dir.scale(AbilityPower.size(zone.owner, DROWN_RADIUS)));
				level.sendParticles(MagicFx.mote(DarktideLooks.DROP, 0.7F), skin.x, skin.y, skin.z, 1, 0.0, 0.0, 0.0, 0.0);
				Vec3 inside = zone.center.add(dir.scale(random.nextDouble() * AbilityPower.size(zone.owner, DROWN_RADIUS)));
				level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.6F), inside.x, inside.y, inside.z, 1, 0.0, 0.0, 0.0, 0.0);
				if (i % 3 == 0) {
					level.sendParticles(MagicFx.wisp(0x0C2450, 1.5F), inside.x, inside.y, inside.z, 1, 0.1, 0.1, 0.1, 0.0);
				}
			}
			for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(zone.center, zone.center).inflate(AbilityPower.size(zone.owner, DROWN_RADIUS) + 1.0),
					e -> e.isAlive() && !e.isSpectator() && e != zone.owner && !risenOf(e, zone.owner))) {
				Vec3 off = victim.position().add(0.0, victim.getBbHeight() / 2.0, 0.0).subtract(zone.center);
				double d = off.length();
				if (d > AbilityPower.size(zone.owner, DROWN_RADIUS) + 0.5) {
					continue;
				}
				// can't swim out: pulled back from the skin, and held low in the water
				if (d > AbilityPower.size(zone.owner, DROWN_RADIUS) - 1.2) {
					Vec3 back = off.normalize().scale(-0.25);
					victim.setDeltaMovement(back.x, Math.min(back.y, 0.02), back.z);
					victim.syncVelocity = true;
				} else {
					// hanging helpless in the water: no footing, drifting up toward its middle
					Vec3 v = victim.getDeltaMovement();
					victim.setDeltaMovement(v.x * 0.5, off.y < 0.0 ? 0.08 : Math.min(0.0, v.y * 0.5), v.z * 0.5);
				}
				victim.syncVelocity = true;
				victim.resetFallDistance();
				if (now % DROWN_EVERY == 0 && !(victim instanceof net.minecraft.world.entity.player.Player)) {
					DarktideStatus.stun(victim, DROWN_EVERY + 2);
				}
				victim.setAirSupply(Math.max(-19, victim.getAirSupply() - 6));
				victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 2), zone.owner);
				if (now % DROWN_EVERY == 0) {
					victim.setInvulnerableTime(0);
					victim.hurtServer(level, level.damageSources().drown(), DROWN_DAMAGE);
				}
			}
		}
	}

	static void clear() {
		ZONES.clear();
		for (Mob mob : RISEN) {
			mob.discard();
		}
		RISEN.clear();
		RISEN_OWNER.clear();
		RISEN_SHADOW.clear();
		RISEN_HOME.clear();
		DarktideArmy.clear();
		ENEMIES.clear();
	}
}
