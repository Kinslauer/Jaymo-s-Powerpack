package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Reaper;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * Death's Raiment, death's fifth art (Andy, 2027-01-01, of Dark Scythe's own scythe and suit: "it should be a mode you can activate as a
 * death sorcerer or a death magic spell", and not craftable). A Death Sorcerer grown to the summon's level has it on the skill bar; anyone
 * else with death magic learns it from its scroll and casts it from a staff, as death's other four ({@link SevenArts}).
 * <p>
 * For {@link #LASTS} ticks its caster wears the Suit of Death and holds the Dark Scythe, with all they do. What they wore and held waits
 * ({@link #WORN}, saved) and comes back when it ends: by time, by casting it again, by taking a piece off, on going down, or on leaving.
 * The pieces are its caster's alone ({@link #TAG}): dropped, or in anyone else's hands, they come apart.
 * <p>
 * The suit and the scythe are the Dark Scythe mod's, so without it in the pack the art doesn't take.
 */
public final class DeathsRaiment {
	public static final String ID = "deaths_raiment";
	/** How long it lasts, its wait (both in ticks, the wait from when it is put on), and its mana. */
	static final int LASTS = 20 * 180, WAIT = 20 * 360;
	static final float MANA = 60.0F;
	static final String TAG = "jaymoskingdoms_raiment";
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final String[] PIECES = {"death_helmet", "death_chestplate", "death_leggings", "death_boots"};
	private static final String SCYTHE = "dark_scythe";

	/** What {@code SLOTS} and then the main hand held before, and the game time it ends. */
	record Worn(List<ItemStack> was, long until) {
		static final Codec<Worn> CODEC = RecordCodecBuilder.create(i -> i.group(
			ItemStack.OPTIONAL_CODEC.listOf().fieldOf("was").forGetter(Worn::was),
			Codec.LONG.fieldOf("until").forGetter(Worn::until)).apply(i, Worn::new));
	}

	/** On a caster while it lasts. Saved, kept through death, so what waits can't be lost with the world closed on it. */
	static final AttachmentType<Worn> WORN = AttachmentRegistry.create(JaymosKingdoms.id("deaths_raiment"), b -> b.persistent(Worn.CODEC).copyOnDeath());

	private DeathsRaiment() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if ((player.tickCount + player.getId()) % 10 == 0) {
					look(player);
				}
			}
		});
		// a piece let fall comes apart
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && ours(item.getItem())) {
				level.sendParticles(ParticleTypes.SOUL, item.getX(), item.getY() + 0.2, item.getZ(), 4, 0.1, 0.1, 0.1, 0.02);
				item.discard();
			}
		});
		// one who dies in it (the going down below ends it first, where the pack has that): what waited lies with them
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && player.getAttached(WORN) != null) {
				ends(player, false);
				if (!player.getInventory().isEmpty() && player.level() instanceof ServerLevel level
					&& !level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) {
					player.getInventory().dropAll();
				}
			}
		});
	}

	/** The art's cast: on. */
	static boolean cast(ServerLevel level, Player caster) {
		if (!(caster instanceof ServerPlayer player) || player.getAttached(WORN) != null || !FabricLoader.getInstance().isModLoaded("darkscythe")) {
			return false;
		}
		List<ItemStack> was = new ArrayList<>();
		for (EquipmentSlot slot : SLOTS) {
			was.add(player.getItemBySlot(slot).copy());
		}
		was.add(player.getMainHandItem().copy());
		player.setAttached(WORN, new Worn(List.copyOf(was), level.getGameTime() + LASTS));
		for (int i = 0; i < SLOTS.length; i++) {
			player.setItemSlot(SLOTS[i], make(player, PIECES[i]));
		}
		player.setItemSlot(EquipmentSlot.MAINHAND, make(player, SCYTHE));
		shows(level, player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.5F, 0.5F);
		return true;
	}

	/** Cast again while it lasts: off, at no cost and with no wait. False when it isn't on. */
	static boolean off(ServerPlayer player) {
		if (player.getAttached(WORN) == null) {
			return false;
		}
		ends(player, true);
		return true;
	}

	private static ItemStack make(ServerPlayer player, String piece) {
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("darkscythe", piece)));
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(TAG, player.getUUID().toString()));
		stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymoskingdoms.deaths_raiment.desc").withStyle(ChatFormatting.GRAY))));
		return stack;
	}

	private static boolean ours(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().contains(TAG);
	}

	private static boolean theirs(ServerPlayer player, ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && player.getUUID().toString().equals(data.copyTag().getStringOr(TAG, ""));
	}

	/** Twice a second: whether it goes on, and a piece in the wrong hands comes apart. */
	private static void look(ServerPlayer player) {
		Worn worn = player.getAttached(WORN);
		if (worn == null) {
			unmake(player, true);
			return;
		}
		boolean whole = true;
		for (EquipmentSlot slot : SLOTS) {
			whole &= theirs(player, player.getItemBySlot(slot));
		}
		if (!player.isAlive()) {
			return;
		}
		if (!whole || player.isSpectator() || Downed.isDowned(player) || player.level().getGameTime() >= worn.until()) {
			ends(player, true);
		}
	}

	/** Every piece {@code player} carries comes apart; with {@code all} false, only what isn't their own. */
	private static void unmake(ServerPlayer player, boolean all) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && ours(stack) && (all || !theirs(player, stack))) {
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
		if (ours(player.containerMenu.getCarried())) {
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	/** It ends: the suit and the scythe are gone, and what waited is back where it was, or wherever there is room. */
	private static void ends(ServerPlayer player, boolean seen) {
		Worn worn = player.removeAttached(WORN);
		unmake(player, true);
		if (worn == null) {
			return;
		}
		for (int i = 0; i < worn.was().size(); i++) {
			ItemStack was = worn.was().get(i).copy();
			EquipmentSlot slot = i < SLOTS.length ? SLOTS[i] : EquipmentSlot.MAINHAND;
			if (was.isEmpty()) {
				continue;
			}
			if (player.getItemBySlot(slot).isEmpty()) {
				player.setItemSlot(slot, was);
			} else {
				player.getInventory().placeItemBackInInventory(was, Prediction.SERVER_ONLY);
			}
		}
		if (seen && player.level() instanceof ServerLevel level) {
			shows(level, player);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2F, 0.7F);
		}
	}

	private static void shows(ServerLevel level, ServerPlayer player) {
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.8F), player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.4, 0.8, 0.4, 0.02);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.8, 0.4, 0.03);
		Fx.sigil(level, player.position().add(0.0, 0.05, 0.0), 1.6F, Reaper.RED, 24);
	}
}
