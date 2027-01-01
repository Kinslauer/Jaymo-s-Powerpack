package com.jaymospowers.test.flesh;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.test.flesh.FleshMoves.Cannot;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

/** Test-only: a player's body, a worn look and a held thing of the census (tools/flesh/census.py), put on in the game. */
final class FleshBodies {
	private static final String POWERS = "com.jaymospowers.", KINGDOMS = "com.jaymoskingdoms.";
	private static final String[][] FORMS = {{KINGDOMS + "BioBuilt", "FORM"}, {KINGDOMS + "HeritageVariants", "VARIANT"}, {KINGDOMS + "Heritage", "HERITAGE"},
		{KINGDOMS + "nightforms.NightForms", "FORM"}, {KINGDOMS + "Druids", "FORM"}, {KINGDOMS + "Bodies", "BODY"}, {KINGDOMS + "Harness", "WORN"},
		{POWERS + "power.xenoform.XenoformState", "FORM"}, {POWERS + "power.web.WebSymbiote", "STATE"}, {POWERS + "costume.Costume", "WORN"},
		{POWERS + "core.Meditate", "STATE"}, {POWERS + "power.web.WebExecutions", "EXECUTING"}, {POWERS + "power.web.WebPower", "POSE"}};

	private FleshBodies() {
	}

	private static final String MCA = "net.conczin.mca.", BRIDGE = KINGDOMS + "McaBridge";
	private static boolean looked;

	/** MCA's look, a new villager's as Kingdoms draws one, grown to the middle of every gene; its hair to the shoulder blades. */
	private static void mca(final ServerPlayer player, final int gender) {
		if (!Mods.has(BRIDGE) || !Mods.has(MCA + "MCAClient")) {
			throw new Cannot("MCA isn't there");
		}
		looked = true;
		if (!Boolean.TRUE.equals(Mods.call(BRIDGE, "fateLook", player, gender, null))) {
			throw new Cannot("MCA gave no look");
		}
		final net.minecraft.nbt.CompoundTag look = ((net.minecraft.nbt.CompoundTag) Mods.on(Mods.call(MCA + "server.world.data.PlayerSaveData", "get", player), "getEntityData")).copy();
		final net.minecraft.nbt.CompoundTag own = look.contains("MCAData") ? look.getCompoundOrEmpty("MCAData") : look;
		for (String gene : List.copyOf(own.keySet())) {
			if (gene.startsWith("Gene") && !gene.equals("Gender")) {
				own.putFloat(gene, 0.5F);
			}
		}
		Mods.must(BRIDGE, "setLook", player, look);
	}

	/** (drawing thread) the plain skin again. */
	static void plainSeen(final java.util.UUID who) {
		if (Mods.has(MCA + "MCAClient")) {
			((Map<?, ?>) Mods.field(MCA + "MCAClient", "playerData")).remove(who);
		}
	}

	/** Loose, straight hair to the shoulder blades on whoever has none of their own (MCA's folk have). */
	private static void hair(final LivingEntity body) {
		if (!(body instanceof ServerPlayer player)) {
			return;
		}
		if (!Mods.has(KINGDOMS + "HairGrowth") || !Boolean.TRUE.equals(Mods.field(KINGDOMS + "HairGrowth", "IHG"))) {
			throw new Cannot("Immersive Hair Growth isn't there");
		}
		Mods.must(KINGDOMS + "HairGrowth", "pick", player, Mods.make(KINGDOMS + "HairGrowth$Pick", 12.0F, 0, Mods.make(KINGDOMS + "HairGrowth$Shape", "straight", 0, 0, -1, 0x5A3A22)));
	}

	/** Plain again, whatever the last case made of them. */
	static void plain(final ServerPlayer player) {
		if (looked) {
			looked = false;
			final Object saved = Mods.call(MCA + "server.world.data.PlayerSaveData", "get", player);
			Mods.on(saved, "resetEntityData");
			Mods.on(saved, "setEntityDataSet", false);
		}
		for (String[] each : FORMS) {
			if (Mods.has(each[0])) {
				Mods.attach(player, each[0], each[1], null);
			}
		}
		if (Mods.has(POWERS + "power.nanite.server.NanoServer")) {
			nano(player, "human");
		}
		for (String type : new String[] {"LivingRagdolls:stand", "GetUp:clear"}) {
			final String[] bits = type.split(":");
			if (bits[1].equals("clear")) {
				Mods.call("com.jaymoskitchen.ragdoll." + bits[0], bits[1], player);
			}
		}
	}

	/** All that hung on the player when the world was new: their life's story and the like. */
	private static Map<net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>, Object> first;

	private static Map<net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>, Object> hung(final ServerPlayer player) {
		try {
			final Object all = Class.forName("net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl").getMethod("fabric_getAttachments").invoke(player);
			final Map<net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>, Object> copy = new java.util.IdentityHashMap<>();
			if (all != null) {
				((Map<?, ?>) all).forEach((type, value) -> copy.put((net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) type, value));
			}
			return copy;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static void remember(final ServerPlayer player) {
		first = hung(player);
	}

	/**
	 * As they came into the world: a wound of the case before bleeds on into this one, legs too hurt to stand crawl, and a guard,
	 * a hold or a broken posture may last. What either pack hangs on a player since then comes off, and what they lost is back.
	 */
	@SuppressWarnings("unchecked")
	static void heal(final ServerPlayer player) {
		player.stopRiding();
		player.stopUsingItem();
		if (Mods.POWERS) {
			Mods.call(POWERS + "core.wounds.Wounds", "healAll", player);
			Mods.call(POWERS + "core.wounds.Tripped", "clear", player);
		}
		if (first != null) {
			final net.fabricmc.fabric.api.attachment.v1.AttachmentTarget on = (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) player;
			hung(player).keySet().stream().filter(type -> !first.containsKey(type) && type.identifier().getNamespace().startsWith("jaymo")).forEach(type -> on.removeAttached(type));
			first.forEach((type, value) -> {
				if (!value.equals(on.getAttached(type))) {
					on.setAttached((net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object>) type, value);
				}
			});
		}
		player.removeAllEffects();
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, -1, 4, true, false));
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SATURATION, -1, 0, true, false));
		player.clearFire();
		player.setTicksFrozen(0);
		player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
		player.setHealth(player.getMaxHealth());
	}

	/** What {@link #dress} put on comes off. */
	static void undress(final ServerPlayer player) {
		if (player.getAbilities().mayfly) {
			player.getAbilities().mayfly = false;
			player.getAbilities().flying = false;
			player.onUpdateAbilities();
		}
		if (!Mods.POWERS || !dressed) {
			return;
		}
		dressed = false;
		for (int i = 0; i < 3; i++) {
			Mods.call(POWERS + "baubles.HandPlace", "set", player, ItemStack.EMPTY);
		}
		suit(player, false);
	}

	private static boolean dressed;

	/** (Powers) "suit": the nanite suit, whole; or an item worn on the hands (claws, web shooters). */
	static void dress(final ServerPlayer player, final String what) {
		dressed = true;
		if (what.equals("suit")) {
			suit(player, true);
			return;
		}
		final Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(what)).orElseThrow(() -> new IllegalStateException("No item " + what));
		Mods.must(POWERS + "baubles.HandPlace", "wear", player, new ItemStack(item));
		if (((ItemStack) Mods.call(POWERS + "baubles.HandPlace", "get", player)).isEmpty()) {
			throw new IllegalStateException("It didn't go on: " + what);
		}
	}

	private static void suit(final ServerPlayer player, final boolean on) {
		final Object state = Mods.call(POWERS + "power.nanite.form.NanoAttachments", "get", player);
		Mods.call(POWERS + "power.nanite.server.NanoServer", "setForm", player, Mods.on(Mods.on(state, "withAbsorbed", on), "withSuited", on));
	}

	private static void nano(final ServerPlayer player, final String form) {
		final Object state = Mods.call(POWERS + "power.nanite.form.NanoAttachments", "get", player);
		Mods.call(POWERS + "power.nanite.server.NanoServer", "setForm", player, Mods.on(state, "withForm", Mods.constant(POWERS + "power.nanite.form.NanoForm", form)));
	}

	/** Makes {@code player} the census's {@code body} ("heritage.orc"); how long the change takes to show (ticks). */
	static int become(final ServerPlayer player, final String body) {
		final int dot = body.indexOf('.');
		final String kind = dot < 0 ? body : body.substring(0, dot), form = dot < 0 ? "" : body.substring(dot + 1);
		switch (kind) {
			case "slim", "wide" -> Force.arms = kind.equals("slim") ? PlayerModelType.SLIM : PlayerModelType.WIDE;
			case "mca" -> {
				Force.arms = form.endsWith("slim") ? PlayerModelType.SLIM : PlayerModelType.WIDE;
				mca(player, form.startsWith("female") ? 1 : 0);
				return 10;
			}
			case "heritage" -> attach(player, KINGDOMS + "Heritage", "HERITAGE", form);
			case "biobuilt" -> {
				final String[] bits = form.split("\\.");
				attach(player, KINGDOMS + "Heritage", "HERITAGE", "biobuilt");
				if (!bits[0].equals("seamed")) {
					attach(player, KINGDOMS + "HeritageVariants", "VARIANT", bits[0]);
				}
				attach(player, KINGDOMS + "BioBuilt", "FORM", Integer.parseInt(bits[1]));
			}
			case "night" -> attach(player, KINGDOMS + "nightforms.NightForms", "FORM", form);
			case "druid" -> attach(player, KINGDOMS + "Druids", "FORM", form);
			case "body" -> attach(player, KINGDOMS + "Bodies", "BODY", form);
			case "xenoform" -> attach(player, POWERS + "power.xenoform.XenoformState", "FORM", form);
			case "nano" -> {
				if (form.equals("mob")) {
					throw new Cannot("a copy of a mob needs the mob");
				}
				nano(player, form);
				return 10;
			}
			case "symbiote" -> {
				if (form.equals("xanu")) {
					attach(player, POWERS + "power.web.ReefKing", "WINGED", true);
					return 20;
				}
				if (form.startsWith("nano.")) {
					// (one module of the nanite gear, on the plain player)
					final String gear = POWERS + "power.web.WebNanoGear", bit = switch (form.substring(5)) {
						case "nano_suit" -> "BIT_SUIT";
						case "nano_suit_jetpack" -> "BIT_JETPACK";
						case "nano_dragonfly_wings" -> "BIT_WINGS";
						case "nano_eye_module" -> "BIT_EYE";
						case "nano_blade" -> "BIT_BLADE";
						default -> throw new Cannot("no module " + form);
					};
					attach(player, gear, "ACTIVE", Mods.field(gear, bit));
					return 30;
				}
				Force.suit = Mods.constant(POWERS + "client.power.web.model.SymbioteModelSpec", form);
				// (bonded, the suit and its armour and tendrils out, the bond whole)
				attach(player, POWERS + "power.web.WebSymbiote", "STATE", Mods.make(POWERS + "power.web.WebSymbioteState", true, 100, 0, 0, 1 | 2 | 32, 0, 100, 0));
				return 30;
			}
			case "rig" -> {
				for (Object piece : pieces(POWERS + "rig.Rig$Piece")) {
					final ItemStack stack = new ItemStack((Item) Mods.on(piece, "item"));
					stamp(stack, POWERS + "rig.Rig", "FRAME", form);
					player.setItemSlot((EquipmentSlot) Mods.get(piece, "slot"), stack);
				}
				return 10;
			}
			default -> throw new Cannot("no way to become " + body);
		}
		return 3;
	}

	private static void attach(final Object to, final String type, final String name, final Object value) {
		if (!Mods.has(type)) {
			throw new Cannot("no " + type);
		}
		Mods.attach(to, type, name, value);
	}

	private static Object[] pieces(final String type) {
		try {
			return Class.forName(type).getEnumConstants();
		} catch (ClassNotFoundException e) {
			throw new Cannot("no " + type);
		}
	}

	@SuppressWarnings("unchecked")
	private static void stamp(final ItemStack stack, final String type, final String name, final Object value) {
		stack.set((DataComponentType<Object>) Mods.field(type, name), value);
	}

	// ---- held

	static ItemStack held(final String name) {
		for (Item item : BuiltInRegistries.ITEM) {
			final Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (Names.same(id.getNamespace() + "." + id.getPath(), name)) {
				return new ItemStack(item);
			}
		}
		throw new Cannot("the game has no item " + name);
	}

	// ---- worn

	/** What to put on for a look: pieces in their places, or something done to the body. */
	static final class Look {
		final Map<EquipmentSlot, ItemStack> pieces = new LinkedHashMap<>();
		java.util.function.Consumer<LivingEntity> put = NOTHING;
	}

	/** On the drawing thread: some looks are only known there. */
	static Look look(final JsonObject one, final String name, final boolean isPlayer) {
		if (!one.has("worn_of")) {
			return look(name, text(one, "worn_source"), isPlayer);
		}
		// (two at once: what both want in one place, the first has)
		final Look both = new Look();
		for (com.google.gson.JsonElement each : one.getAsJsonArray("worn_of")) {
			final Look look = look(each.getAsString(), "", isPlayer);
			look.pieces.forEach(both.pieces::putIfAbsent);
			both.put = both.put.andThen(look.put);
		}
		return both;
	}

	private static Look look(final String name, final String source, final boolean isPlayer) {
		final Look look = new Look();
		switch (name) {
			case "back.backpack" -> {
				if (!isPlayer) {
					throw new Cannot("only players wear a backpack");
				}
				look.put = body -> Mods.must(POWERS + "backpack.Backpack", "putOn", body, new ItemStack((Item) Mods.field(POWERS + "backpack.Backpack", "ITEM")));
				return look;
			}
			case "cape.player" -> {
				if (!isPlayer) {
					throw new Cannot("a player's cape");
				}
				Force.cape = true;
				return look;
			}
			case "hair" -> {
				look.put = FleshBodies::hair;
				return look;
			}
			default -> { }
		}
		if (!name.contains(".")) {
			throw new Cannot("no way to put on " + name);
		}
		final int dot = name.indexOf('.');
		final String kind = name.substring(0, dot), rest = name.substring(dot + 1);
		switch (kind) {
			case "eq" -> {
				final String beast = rest.replaceAll("^.*\\.(?=\\w+_(body|saddle)$)", ""), asset = beast.equals(rest) ? rest : rest.substring(0, rest.length() - beast.length() - 1);
				for (Item item : BuiltInRegistries.ITEM) {
					final Equippable worn = item.components().get(DataComponents.EQUIPPABLE);
					if (worn != null && worn.assetId().isPresent()) {
						final Identifier id = worn.assetId().get().identifier();
						if (Names.same(id.getNamespace() + "." + id.getPath(), asset)) {
							look.pieces.putIfAbsent(worn.slot(), new ItemStack(item));
						}
					}
				}
				final java.util.regex.Matcher file = java.util.regex.Pattern.compile("assets/([^/]+)/equipment/(.+)\\.json$").matcher(source);
				if (look.pieces.isEmpty() && file.find() && beast.equals(rest)) {
					// (a look only a stack's own components give, as a tinkered plate's: on leather's pieces)
					final net.minecraft.resources.ResourceKey<net.minecraft.world.item.equipment.EquipmentAsset> key = net.minecraft.resources.ResourceKey.create(
						net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(file.group(1), file.group(2)));
					for (Item item : List.of(net.minecraft.world.item.Items.LEATHER_HELMET, net.minecraft.world.item.Items.LEATHER_CHESTPLATE, net.minecraft.world.item.Items.LEATHER_LEGGINGS,
						net.minecraft.world.item.Items.LEATHER_BOOTS)) {
						final EquipmentSlot slot = item.components().get(DataComponents.EQUIPPABLE).slot();
						final ItemStack stack = new ItemStack(item);
						stack.set(DataComponents.EQUIPPABLE, Equippable.builder(slot).setAsset(key).build());
						look.pieces.put(slot, stack);
					}
				}
			}
			case "set" -> {
				for (Item item : BuiltInRegistries.ITEM) {
					final Object of = Mods.call(KINGDOMS + "client.ArmoryLayer", "lookOf", item);
					if (of != null && Names.same((String) Mods.get(of, "shape"), rest)) {
						put(look, item);
					}
				}
			}
			case "code" -> {
				// (pieces drawn by a renderer of our own, by that renderer's class)
				for (Item item : BuiltInRegistries.ITEM) {
					final Object by = Mods.call("net.fabricmc.fabric.impl.client.rendering.ArmorRendererRegistryImpl", "get", item);
					if (by != null && by.getClass().getName().toLowerCase(java.util.Locale.ROOT).replaceAll("^.*\\.", "").startsWith(rest)) {
						put(look, item);
					}
				}
			}
			case "bb", "geo" -> mesh(look, kind, rest);
			case "look" -> {
				if (!isPlayer) {
					throw new Cannot("a bauble shows on players only");
				}
				Force.bauble = Identifier.fromNamespaceAndPath(rest.substring(0, rest.indexOf('.')), rest.substring(rest.indexOf('.') + 1));
				return look;
			}
			case "costume" -> {
				final String part = rest.substring(0, rest.indexOf('.')), of = rest.substring(rest.indexOf('.') + 1);
				final String design = switch (part) {
					case "cut", "mask", "cape" -> "{\"" + part + "\":\"" + of + "\"}";
					case "metal" -> "{\"kit\":{\"plates\":{\"head\":\"" + of + "\",\"chest\":\"" + of + "\",\"legs\":\"" + of + "\",\"feet\":\"" + of + "\"}}}";
					default -> "{\"kit\":{\"" + part + "\":\"" + of + "\"}}";
				};
				final Object made = ((Codec<?>) Mods.field(POWERS + "costume.CostumeDesign", "CODEC")).parse(JsonOps.INSTANCE, JsonParser.parseString(design))
					.getOrThrow(why -> new Cannot("no costume " + name + ": " + why));
				look.put = body -> Mods.attach(body, POWERS + "costume.Costume", "WORN", made);
				return look;
			}
			default -> throw new Cannot("no way to put on " + name);
		}
		if (look.pieces.isEmpty() && look.put == NOTHING) {
			throw new Cannot("no item of the game is worn as " + name);
		}
		return look;
	}

	private static final java.util.function.Consumer<LivingEntity> NOTHING = body -> { };

	private static void put(final Look look, final Item item) {
		final Equippable worn = item.components().get(DataComponents.EQUIPPABLE);
		if (worn != null) {
			look.pieces.putIfAbsent(worn.slot(), new ItemStack(item));
		}
	}

	private static void mesh(final Look look, final String kind, final String name) {
		look.put = NOTHING;
		if (name.startsWith("heraldry_") && Mods.has(KINGDOMS + "HeraldryArmour")) {
			for (Object piece : ((Map<?, ?>) Mods.field(KINGDOMS + "HeraldryArmour", "PIECES")).values()) {
				if (Names.same("heraldry_" + Mods.get(piece, "name"), name) || Names.same((String) Mods.get(piece, "model"), name)) {
					final ItemStack stack = new ItemStack((Item) Mods.get(piece, "item"));
					final Object slot = Mods.get(piece, "slot");
					if (slot == null) {
						put(look, stack.getItem());
					} else {
						look.put = body -> Mods.must(KINGDOMS + "Harness", "set", body, slot, stack);
					}
					return;
				}
			}
		} else if (name.startsWith("blossom.")) {
			for (Map.Entry<?, ?> each : ((Map<?, ?>) Mods.field(KINGDOMS + "BlossomArmour", "LOOKS")).entrySet()) {
				if (Names.same((String) Mods.get(each.getValue(), "model"), name.substring(8))) {
					put(look, (Item) each.getKey());
				}
			}
		} else if (name.startsWith("golem_gear_")) {
			look.put = body -> Mods.attach(body, KINGDOMS + "GolemGear", "WORN", Mods.make(KINGDOMS + "GolemGear$Worn", name.substring(11), 63, 0x3A5A8C));
		} else if (name.startsWith("future.")) {
			for (Object piece : pieces(KINGDOMS + "FutureGear$Piece")) {
				final Item item = (Item) Mods.on(piece, "item");
				if (item != null && Names.same((String) Mods.get(piece, "model"), name.substring(7))) {
					put(look, item);
				}
			}
		} else {
			// (the rest by name: the pieces whose own names begin with the model's)
			for (Item item : BuiltInRegistries.ITEM) {
				if (Names.part(BuiltInRegistries.ITEM.getKey(item).getPath()).startsWith(name)) {
					put(look, item);
				}
			}
			if (look.pieces.isEmpty() && name.contains("_")) {
				// (or with its first or its last word, as Reverent Warplate's are reverent_helmet and so on; what's really drawn is checked: FleshCensus)
				for (String word : new String[] {name.substring(0, name.indexOf('_')), name.substring(name.lastIndexOf('_') + 1)}) {
					for (Item item : BuiltInRegistries.ITEM) {
						if (look.pieces.size() < 4 && BuiltInRegistries.ITEM.getKey(item).getPath().startsWith(word + "_")) {
							put(look, item);
						}
					}
				}
			}
		}
	}

	static void wear(final LivingEntity body, final Look look) {
		look.pieces.forEach((slot, stack) -> body.setItemSlot(slot, stack.copy()));
		look.put.accept(body);
	}

	/** What {@code body} has on, as a dump says it. */
	static String armour(final LivingEntity body) {
		final List<String> on = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot != EquipmentSlot.MAINHAND && slot != EquipmentSlot.OFFHAND && !body.getItemBySlot(slot).isEmpty()) {
				on.add(String.valueOf(BuiltInRegistries.ITEM.getKey(body.getItemBySlot(slot).getItem())));
			}
		}
		return String.join(",", on);
	}

	static String text(final JsonObject from, final String key) {
		return from.has(key) ? from.get(key).getAsString() : "";
	}
}
