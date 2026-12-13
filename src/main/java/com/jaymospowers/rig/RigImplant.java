package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-06): "like the rig core that the octaworms come out of. When you hide the chest piece, that single core
 * should be craftable and implanted through the chest". The Reactor Implant (docs/OctoImplant-Plan.md): an Octo Core set in
 * the chest itself. A Tinkerer studies it as a notebook gadget and builds it at a bench (Kingdoms' {@code Mimic.REACTOR}); it
 * goes in by being used on yourself ({@link Implant}, held), on another player, or by the Mad Tinkerer for his fee.
 * <ul>
 * <li>In, it is an Octo Core no slot holds ({@link #CORE}, kept through death): {@link Rig#core} finds it first, it counts
 * as the suit's Core, and a second Core is refused while it's in ({@link #refuseSecond}).</li>
 * <li>Four thin panels run from the reactor round the chest to the back, and the arms unfold from where they meet
 * (the client's {@code RigOctoClient}); the panels go over a chestplate.</li>
 * <li>Out: cut from a downed body with a blade (the body menu), or from a dead one in Jaymo's Kitchen's search screen
 * (alongside the arms, legs and head). A player who died respawns with theirs only if nobody cut it from their body: each
 * implant has a serial ({@link #SERIAL}), and one taken out anywhere is gone everywhere ({@link #GONE}).</li>
 * <li>A forged Octo Core of a higher grade, used while implanted, is absorbed and raises the implant to its grade
 * ({@link #absorb}).</li>
 * </ul>
 */
public final class RigImplant {
	// ===== the knobs ================================================================================================
	/** Held on yourself this long (ticks), it goes in. */
	public static final int IMPLANT_TICKS = 40;
	/** Cutting it out of a downed body takes this long (ticks). */
	public static final int CUT_TICKS = 80;
	/** What going in and being cut out of the living hurts (health). */
	static final float IMPLANT_HURT = 4.0F, CUT_HURT = 6.0F;
	/** The Mad Tinkerer's fee to put one in, without Jaymo's Kingdoms (emeralds; with it he asks his silver). */
	public static final int FEE_EMERALDS = 12;
	/** Torn out with bare hands in a grab: the Might it takes (Kingdoms, 0 to 100; Andy: "50+"), and what it does to them. */
	public static final int RIP_MIGHT = 50;
	static final float RIP_HURT = 10.0F;
	// ================================================================================================================

	/** On a player: the implant, an Octo Core (server's own, kept through death; never synced, never replaced in place). */
	public static final AttachmentType<ItemStack> CORE = AttachmentRegistry.create(JaymosPowers.id("rig_implant"),
		builder -> builder.persistent(ItemStack.CODEC).copyOnDeath());
	/** On a player: a copy of {@link #CORE} for every client, sent again whenever the implant changes (its charge, grade...). */
	public static final AttachmentType<ItemStack> SHOWN = AttachmentRegistry.create(JaymosPowers.id("rig_implant_shown"),
		builder -> builder.syncWith(ItemStack.OPTIONAL_STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** On a body (Jaymo's Kitchen's corpse): the implant still in it, until someone cuts it out. */
	public static final AttachmentType<ItemStack> IN_BODY = AttachmentRegistry.create(JaymosPowers.id("rig_implant_body"),
		builder -> builder.persistent(ItemStack.CODEC));
	/** On the overworld: the serials of implants that have been taken out, from a body or from the living, so no copy stays in. */
	public static final AttachmentType<List<UUID>> GONE = AttachmentRegistry.create(JaymosPowers.id("rig_implant_gone"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()));

	/** On an implant (the Core in the chest): which one it is, so the copy left in a body and the one respawned with are one. */
	public static DataComponentType<UUID> SERIAL;
	public static Item ITEM;

	/** Jaymo's Kitchen's tools that butcher (its tag); with any sword or axe, what cuts an implant out. */
	private static final TagKey<Item> BUTCHERING = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymoskitchen", "butchering_tools"));
	/** Shared for Jaymo's Kitchen (it doesn't depend on this mod): whether a body still has an implant in it, a {@code Predicate<Entity>}. */
	public static final String SHARE_IN = "jaymospowers:reactor_in";
	/** Shared for Jaymo's Kitchen: takes the implant out of a body, cut by a player, a {@code BiFunction<Entity, Player, ItemStack>}. */
	public static final String SHARE_OUT = "jaymospowers:reactor_out";

	/** Who is cutting an implant out of whom, and how far they've got (ticks). */
	private record Cutting(UUID patient, int ticks) {
	}

	private static final Map<UUID, Cutting> CUTTING = new HashMap<>();
	/** Players already told a second Core is refused (told once a strapping). */
	private static final Map<UUID, Boolean> TOLD = new HashMap<>();

	private RigImplant() {
	}

	static void init() {
		SERIAL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_implant_serial"),
			DataComponentType.<UUID>builder().persistent(UUIDUtil.CODEC).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("reactor_implant"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new Implant(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE)
			.component(Rig.CHARGE, Rig.NEW_CORE_CHARGE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(ITEM));
		ServerTickEvents.END_SERVER_TICK.register(RigImplant::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CUTTING.clear();
			TOLD.clear();
		});
		com.jaymospowers.core.BodyMenu.add("jaymospowers:cut_reactor", 85,
			(surgeon, body) -> body instanceof ServerPlayer patient && patient != surgeon && com.jaymospowers.core.wounds.Downed.isDowned(patient)
				&& in(patient),
			RigImplant::cutStep);
		FabricLoader.getInstance().getObjectShare().put(SHARE_IN, (java.util.function.Predicate<Entity>) body -> body.hasAttached(IN_BODY));
		FabricLoader.getInstance().getObjectShare().put(SHARE_OUT,
			(java.util.function.BiFunction<Entity, Player, ItemStack>) RigImplant::outOfBody);
		hookCorpses();
	}

	// ---- what's in ----------------------------------------------------------------------------------------------------

	/** The implant in {@code player}'s chest (an Octo Core), or empty. Both sides: the server's own, a client's synced copy. */
	public static ItemStack of(Player player) {
		ItemStack core = player.getAttached(player.level().isClientSide() ? SHOWN : CORE);
		return core == null ? ItemStack.EMPTY : core;
	}

	/** Whether {@code player} has one in (both sides). */
	public static boolean in(Player player) {
		return !of(player).isEmpty();
	}

	/**
	 * Whether folk can see it (Kingdoms' gear talk): in, and no chestplate drawn over the chest. The panels go over a
	 * chestplate on the body (Andy), but plate hides what's under it from talk.
	 */
	public static boolean shows(Player player) {
		return in(player) && (player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
			|| com.jaymospowers.core.HiddenArmor.hidden(player, EquipmentSlot.CHEST));
	}

	/** Whether {@code stack} is a Reactor Implant item (not yet in). */
	public static boolean is(ItemStack stack) {
		return ITEM != null && stack.is(ITEM);
	}

	// ---- in -----------------------------------------------------------------------------------------------------------

	/**
	 * Who may put one in: a Tinkerer with the Implant perk (Kingdoms' class tree), anyone in creative, and anyone at all
	 * when Jaymo's Kingdoms isn't in the pack (there are no Tinkerers then).
	 */
	public static boolean mayImplant(ServerPlayer surgeon) {
		return surgeon.isCreative() || com.jaymospowers.compat.KingdomsCompat.implanter(surgeon);
	}

	/** Why {@code patient} can't take one now (a message key), or null if they can. */
	public static @Nullable String refusal(ServerPlayer patient) {
		if (in(patient)) {
			return "message.jaymospowers.reactor_implant.already";
		}
		if (!patient.isAlive()) {
			return "message.jaymospowers.reactor_implant.dead";
		}
		return null;
	}

	/**
	 * {@code item} (a Reactor Implant) goes into {@code patient}'s chest, put there by {@code by} (themselves, another player
	 * or the Mad Tinkerer): it becomes an Octo Core no slot holds, with its charge, grade and the rest. One is used up.
	 */
	public static void implant(LivingEntity by, ServerPlayer patient, ItemStack item) {
		ItemStack core = item.transmuteCopy(Rig.CORE, 1);
		RigOcto.make(core);
		core.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.reactor_implant"));
		core.set(SERIAL, UUID.randomUUID());
		item.consume(1, by instanceof Player p ? p : null);
		patient.setAttached(CORE, core);
		patient.setAttached(SHOWN, core.copy());
		TOLD.remove(patient.getUUID());
		refuseSecond(patient);
		if (!patient.isCreative()) {
			patient.hurtServer(patient.level(), patient.damageSources().generic(), IMPLANT_HURT);
		}
		ServerLevel level = patient.level();
		Vec3 chest = chest(patient);
		MagicFx.ring(level, chest, patient.getLookAngle(), 0.5F, RigOcto.FX, 12);
		MagicFx.blast(level, chest, 0.35F, RigOcto.FX, 8);
		level.playSound(null, patient.getX(), patient.getY(), patient.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.6F);
		level.playSound(null, patient.getX(), patient.getY(), patient.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
		patient.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.in").withStyle(ChatFormatting.AQUA));
		if (by != patient && by instanceof ServerPlayer surgeon) {
			surgeon.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.put_in", patient.getDisplayName()));
		}
	}

	/** Where the reactor sits on {@code entity}: the middle of the chest, a little in front. */
	static Vec3 chest(LivingEntity entity) {
		Vec3 look = Vec3.directionFromRotation(0.0F, entity.yBodyRot);
		return entity.position().add(0.0, entity.getBbHeight() * 0.7, 0.0).add(look.scale(entity.getBbWidth() * 0.5));
	}

	/**
	 * A second Core is refused while the implant is in (Andy): a Rig Core in the chest slot comes off into the pack, and an
	 * Octo Core strapped on the back slot comes off too.
	 */
	static void refuseSecond(ServerPlayer player) {
		boolean refused = false;
		ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
		if (Rig.CORE != null && chest.is(Rig.CORE)) {
			player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
			player.getInventory().placeItemBackInInventory(chest, net.minecraft.util.Prediction.SERVER_ONLY);
			refused = true;
		}
		List<ItemStack> worn = com.jaymospowers.baubles.Baubles.worn(player);
		ItemStack back = worn.get(com.jaymospowers.baubles.Baubles.BACK_SLOT);
		if (RigOcto.is(back)) {
			worn.set(com.jaymospowers.baubles.Baubles.BACK_SLOT, ItemStack.EMPTY);
			com.jaymospowers.baubles.Baubles.setWorn(player, worn);
			player.getInventory().placeItemBackInInventory(back, net.minecraft.util.Prediction.SERVER_ONLY);
			refused = true;
		}
		if (refused && TOLD.put(player.getUUID(), true) == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.second").withStyle(ChatFormatting.RED));
		}
	}

	/**
	 * Absorbing a forged Octo Core (Andy's "absorbing a new rig", B): used while implanted, a Core of a higher grade gives the
	 * implant its grade and is used up; its charge tops the implant's up. False if it can't (none in, or not a higher grade).
	 */
	static boolean absorb(ServerPlayer player, ItemStack octo) {
		ItemStack core = of(player);
		if (core.isEmpty() || !RigOcto.is(octo)) {
			return false;
		}
		int grade = RigTiers.of(octo);
		if (grade <= RigTiers.of(core)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.absorb_low", RigTiers.of(core)));
			return false;
		}
		RigTiers.stamp(core, grade);
		core.set(Rig.CHARGE, Math.min(Rig.maxCharge(core), core.getOrDefault(Rig.CHARGE, 0) + octo.getOrDefault(Rig.CHARGE, 0)));
		octo.consume(1, player);
		ServerLevel level = player.level();
		Vec3 chest = chest(player);
		MagicFx.ring(level, chest, player.getLookAngle(), 0.7F, RigOcto.FX, 14);
		MagicFx.blast(level, chest, 0.5F, RigOcto.FX, 10);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.9F, 1.3F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.absorbed", grade).withStyle(ChatFormatting.AQUA));
		return true;
	}

	// ---- out ----------------------------------------------------------------------------------------------------------

	/** The Reactor Implant item an implant (an Octo Core in the chest) comes out as: the same charge, grade, Mind and the rest. */
	static ItemStack asItem(ItemStack core) {
		ItemStack out = core.transmuteCopy(ITEM, 1);
		out.remove(RigOcto.OCTO);
		out.remove(DataComponents.ITEM_NAME);
		out.remove(DataComponents.ITEM_MODEL);
		out.remove(DataComponents.EQUIPPABLE);
		out.remove(SERIAL);
		return out;
	}

	/** Takes the implant out of the living {@code patient}; what came out (empty if none was in). Its serial is gone everywhere. */
	public static ItemStack takeOut(ServerPlayer patient) {
		ItemStack core = patient.getAttached(CORE);
		if (core == null || core.isEmpty()) {
			return ItemStack.EMPTY;
		}
		patient.removeAttached(CORE);
		patient.removeAttached(SHOWN);
		gone(patient.level().getServer(), core.get(SERIAL));
		return asItem(core);
	}

	/**
	 * Andy (2026-12-07): "At a certain might threshold 50+ you can rip it out of a living enemy during a grab". Use (not
	 * sneaking) while holding someone in the grapple ({@code combat.Seize}) with an implant in tears it out of their chest
	 * with your bare hands, if your Might (Kingdoms) is at least {@link #RIP_MIGHT}; anyone in creative. True if it came out
	 * (the grab then lets them go); false, saying why, if it didn't.
	 */
	public static boolean rip(ServerPlayer holder, LivingEntity foe) {
		if (!(foe instanceof ServerPlayer victim) || !in(victim)) {
			return false;
		}
		int might = com.jaymospowers.compat.KingdomsCompat.might(holder);
		if (!holder.isCreative() && might < RIP_MIGHT) {
			holder.sendOverlayMessage(Component.translatable(might < 0 ? "message.jaymospowers.reactor_implant.rip_no_might"
				: "message.jaymospowers.reactor_implant.rip_weak", RIP_MIGHT, Math.max(0, might)));
			return false;
		}
		ItemStack out = takeOut(victim);
		if (!victim.isCreative()) {
			victim.hurtServer(victim.level(), victim.damageSources().playerAttack(holder), RIP_HURT);
		}
		Vec3 at = chest(victim);
		cutFx(victim.level(), at);
		MagicFx.ring(victim.level(), at, victim.getLookAngle(), 0.6F, RigOcto.FX, 10);
		victim.level().playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.5F);
		holder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (!holder.getInventory().add(out)) {
			holder.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		holder.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.ripped", victim.getDisplayName()).withStyle(ChatFormatting.AQUA));
		victim.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.ripped_from").withStyle(ChatFormatting.RED));
		return true;
	}

	/** What cuts one out: a blade or an axe (any sword or axe, or one of Jaymo's Kitchen's butchering tools). */
	public static boolean cuts(ItemStack held) {
		return held.is(ItemTags.SWORDS) || held.is(ItemTags.AXES) || held.is(BUTCHERING);
	}

	/** One tick of cutting an implant out of a downed {@code body} (the body menu's step): true while it goes on. */
	private static boolean cutStep(ServerPlayer surgeon, LivingEntity body) {
		if (!(body instanceof ServerPlayer patient) || !in(patient) || !com.jaymospowers.core.wounds.Downed.isDowned(patient)) {
			CUTTING.remove(surgeon.getUUID());
			return false;
		}
		ItemStack blade = surgeon.getMainHandItem();
		if (!cuts(blade)) {
			surgeon.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.need_blade"));
			CUTTING.remove(surgeon.getUUID());
			return false;
		}
		Cutting was = CUTTING.get(surgeon.getUUID());
		int ticks = was != null && was.patient().equals(patient.getUUID()) ? was.ticks() + 1 : 1;
		if (ticks % 10 == 0) {
			patient.level().playSound(null, patient.getX(), patient.getY(), patient.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.5F,
				1.1F + patient.getRandom().nextFloat() * 0.3F);
		}
		if (ticks < CUT_TICKS) {
			CUTTING.put(surgeon.getUUID(), new Cutting(patient.getUUID(), ticks));
			com.jaymospowers.core.HudBar.hold(surgeon, "cut_reactor", ticks / (float)CUT_TICKS, com.jaymospowers.core.HudBar.RED,
				Component.translatable("bar.jaymospowers.cut_reactor", patient.getDisplayName()), true);
			return true;
		}
		CUTTING.remove(surgeon.getUUID());
		ItemStack out = takeOut(patient);
		blade.hurtAndBreak(1, surgeon, InteractionHand.MAIN_HAND);
		if (!patient.isCreative()) {
			patient.hurtServer(patient.level(), patient.damageSources().playerAttack(surgeon), CUT_HURT);
		}
		cutFx(patient.level(), chest(patient));
		if (!surgeon.getInventory().add(out)) {
			surgeon.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		surgeon.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.cut_out", patient.getDisplayName()));
		patient.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.lost").withStyle(ChatFormatting.RED));
		return false;
	}

	private static void cutFx(ServerLevel level, Vec3 at) {
		MagicFx.blast(level, at, 0.3F, RigOcto.FX, 6);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8F, 1.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 0.8F);
	}

	// ---- bodies -------------------------------------------------------------------------------------------------------

	/** Jaymo's Kitchen tells us of each new body: an implant in the dead stays in their body, until cut out. */
	@SuppressWarnings("unchecked")
	private static void hookCorpses() {
		if (!FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return;
		}
		try {
			((List<java.util.function.BiConsumer<LivingEntity, Entity>>) Class.forName("com.jaymoskitchen.corpse.Corpses").getField("ON_BODY").get(null))
				.add(RigImplant::toBody);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no body hook (older Kitchen?): bodies won't keep their Reactor Implant", e);
		}
	}

	private static void toBody(LivingEntity dead, Entity body) {
		if (dead instanceof ServerPlayer player) {
			ItemStack core = player.getAttached(CORE);
			if (core != null && !core.isEmpty()) {
				body.setAttached(IN_BODY, core.copy());
			}
		}
	}

	/**
	 * (Jaymo's Kitchen, through {@link #SHARE_OUT}) {@code cutter} has cut the implant out of {@code body}: what came out, or
	 * empty if it was already taken out of its owner, living or from another body. Whoever has it in now (the owner,
	 * respawned) loses it, now or when they're next here.
	 */
	private static ItemStack outOfBody(Entity body, Player cutter) {
		ItemStack core = body.getAttached(IN_BODY);
		if (core == null) {
			return ItemStack.EMPTY;
		}
		body.removeAttached(IN_BODY);
		MinecraftServer server = body.level().getServer();
		UUID serial = core.get(SERIAL);
		if (server == null || serial != null && isGone(server, serial)) {
			return ItemStack.EMPTY;
		}
		gone(server, serial);
		if (body.level() instanceof ServerLevel level) {
			cutFx(level, body.position().add(0.0, 0.3, 0.0));
		}
		return asItem(core);
	}

	private static boolean isGone(MinecraftServer server, UUID serial) {
		List<UUID> gone = server.overworld().getAttached(GONE);
		return gone != null && gone.contains(serial);
	}

	private static void gone(@Nullable MinecraftServer server, @Nullable UUID serial) {
		if (server == null || serial == null || isGone(server, serial)) {
			return;
		}
		List<UUID> gone = new ArrayList<>(server.overworld().getAttachedOrElse(GONE, List.of()));
		gone.add(serial);
		server.overworld().setAttached(GONE, gone);
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		List<UUID> gone = server.overworld().getAttached(GONE);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack core = player.getAttached(CORE);
			if (core == null || core.isEmpty()) {
				if (player.hasAttached(SHOWN)) {
					player.removeAttached(SHOWN);
				}
				continue;
			}
			UUID serial = core.get(SERIAL);
			if (gone != null && serial != null && gone.contains(serial)) {
				// cut out of the body they left behind: it isn't in them any more
				player.removeAttached(CORE);
				player.removeAttached(SHOWN);
				player.sendSystemMessage(Component.translatable("message.jaymospowers.reactor_implant.taken_from_body").withStyle(ChatFormatting.RED));
				continue;
			}
			if ((server.getTickCount() + player.getId()) % 10 == 0) {
				refuseSecond(player);
			}
			// the clients' copy follows the implant (its charge, grade, Mind...): sent again only when it differs
			ItemStack shown = player.getAttached(SHOWN);
			if (shown == null || !ItemStack.isSameItemSameComponents(shown, core)) {
				player.setAttached(SHOWN, core.copy());
			}
		}
	}

	// ---- the Mad Tinkerer ---------------------------------------------------------------------------------------------

	/**
	 * The Mad Tinkerer puts one in for anyone who brings it, for his fee (Kingdoms' silver; emeralds without Kingdoms).
	 * What he says back, as a lang key.
	 */
	public static String madTinkererImplant(ServerPlayer player, LivingEntity tinkerer) {
		String refused = refusal(player);
		if (refused != null) {
			return "talk.jaymospowers.tinkerer.implant.already";
		}
		int slot = -1;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (is(player.getInventory().getItem(i))) {
				slot = i;
				break;
			}
		}
		if (slot < 0) {
			return "talk.jaymospowers.tinkerer.implant.none";
		}
		if (!player.isCreative() && !pay(player)) {
			return "talk.jaymospowers.tinkerer.implant.poor";
		}
		implant(tinkerer, player, player.getInventory().getItem(slot));
		return "talk.jaymospowers.tinkerer.implant.done";
	}

	/** The Mad Tinkerer's fee, as {@code player} would pay it: Kingdoms' coin of the place, or emeralds without Kingdoms. */
	public static Component fee(ServerPlayer player) {
		Object price = com.jaymospowers.compat.KingdomsCompat.call("tinker.MimicBench", "implantPrice", new Class<?>[] {ServerPlayer.class}, null, player);
		return price instanceof Component text ? text : Component.translatable("talk.jaymospowers.tinkerer.implant.fee_emeralds", FEE_EMERALDS);
	}

	/** Takes the Mad Tinkerer's fee: Kingdoms' silver ({@code MimicBench.implantFee}), or {@link #FEE_EMERALDS} emeralds without it. */
	private static boolean pay(ServerPlayer player) {
		Object paid = com.jaymospowers.compat.KingdomsCompat.call("tinker.MimicBench", "implantFee", new Class<?>[] {ServerPlayer.class}, null, player);
		if (paid instanceof Boolean b) {
			return b;
		}
		if (player.getInventory().countItem(Items.EMERALD) < FEE_EMERALDS) {
			return false;
		}
		int left = FEE_EMERALDS;
		for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Items.EMERALD)) {
				int take = Math.min(left, stack.getCount());
				stack.shrink(take);
				left -= take;
			}
		}
		return true;
	}

	/** The item: held on yourself it goes in, used on another player it goes into them (a Tinkerer with the Implant perk). */
	public static final class Implant extends Item {
		Implant(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer server)) {
				// (the client holds it too, so letting go early stops it; the server says whether it may go in)
				player.startUsingItem(hand);
				return InteractionResult.CONSUME;
			}
			if (!mayImplant(server)) {
				server.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.unskilled"));
				return InteractionResult.FAIL;
			}
			String refused = refusal(server);
			if (refused != null) {
				server.sendOverlayMessage(Component.translatable(refused));
				return InteractionResult.FAIL;
			}
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return IMPLANT_TICKS;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.BRUSH;
		}

		@Override
		public void onUseTick(Level level, LivingEntity user, ItemStack stack, int ticksRemaining) {
			if (level instanceof ServerLevel server && ticksRemaining % 8 == 0) {
				MagicFx.ring(server, chest(user), user.getLookAngle(), 0.25F + 0.3F * (1.0F - ticksRemaining / (float)IMPLANT_TICKS), RigOcto.FX, 6);
			}
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
			if (user instanceof ServerPlayer player && mayImplant(player) && refusal(player) == null) {
				implant(player, player, stack);
			}
			return stack;
		}

		@Override
		public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
			if (!(target instanceof ServerPlayer patient) || !(player instanceof ServerPlayer surgeon)) {
				return target instanceof Player ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			if (!mayImplant(surgeon)) {
				surgeon.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.unskilled"));
				return InteractionResult.FAIL;
			}
			// they hold still for it (sneaking), or can't stop it (downed)
			if (!patient.isShiftKeyDown() && !com.jaymospowers.core.wounds.Downed.isDowned(patient)) {
				surgeon.sendOverlayMessage(Component.translatable("message.jaymospowers.reactor_implant.hold_still", patient.getDisplayName()));
				return InteractionResult.FAIL;
			}
			String refused = refusal(patient);
			if (refused != null) {
				surgeon.sendOverlayMessage(Component.translatable(refused + "_other", patient.getDisplayName()));
				return InteractionResult.FAIL;
			}
			implant(surgeon, patient, stack);
			return InteractionResult.SUCCESS_SERVER;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> builder,
			TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymospowers.reactor_implant.what").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("tooltip.jaymospowers.reactor_implant.use").withStyle(ChatFormatting.DARK_AQUA));
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.tier", RigTiers.of(stack), RigTiers.MAX_TIER).withStyle(ChatFormatting.DARK_AQUA));
			builder.accept(Component.translatable("tooltip.jaymospowers.rig.charge", Math.round(stack.getOrDefault(Rig.CHARGE, 0) * 100.0F
				/ (Rig.MAX_CHARGE + RigOcto.GRADE_CHARGE * (RigTiers.of(stack) - 1)))).withStyle(ChatFormatting.AQUA));
			builder.accept(Component.translatable("tooltip.jaymospowers.reactor_implant.out").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
