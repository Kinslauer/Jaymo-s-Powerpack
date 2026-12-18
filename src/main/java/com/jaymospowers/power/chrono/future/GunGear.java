package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.core.fx.MagicFx;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * The future's gun gear (Andy's Ragdolls and Cover picks, after Raiiiden's Fracture Point, TaCZ Tracers &amp; Flash and
 * TaCZ Magazines; nothing of theirs copied). Andy (2026-11-17): tracers both ways, the spec's magazine sizes, all three
 * at once, and none of it craftable: it comes only off the future's dead and echoes, like their guns
 * ({@link FutureGuns}), so it's in no creative tab either.
 * <ul>
 * <li><b>Tracers.</b> About one ordinary shot in four from a future gun ({@link #TRACER_CHANCE}) leaves a glowing amber
 * streak along its path and lights the muzzle for a moment; tracer rounds, right-clicked onto a loaded gun in the
 * inventory, take the place of that many of its rounds (which come back to you) and always streak.</li>
 * <li><b>Magazines.</b> One for each gun, holding what that gun really holds (Andy, 2026-11-17: "they should all be the
 * real capacity", snipers too). Right-click rounds onto one to load it; right-click it onto its gun to swap: the gun
 * takes its rounds and the magazine takes the gun's. TaCZ's own reload from loose rounds still works.</li>
 * <li><b>Plate carrier.</b> Chest armour some gunners wear, taken only by looting their bodies; with Kingdoms and Armor Model API it is drawn as a 3D carrier ({@code FutureGearClient}).</li>
 * </ul>
 */
public final class GunGear {
	/** Andy (2026-11-17): an ordinary round from a future gun streaks about 1 in 4 shots. */
	static final float TRACER_CHANCE = 0.25F;
	/** The streak: amber, this wide, held this long. */
	static final int TRACER_COLOR = 0xF5A623, TRACER_TICKS = 20;
	static final float TRACER_WIDTH = 0.08F;
	/** How far a player's shot is traced when the gun isn't one we know. */
	static final double TRACER_RANGE = 64.0;
	/** (ad_trail) Every other shot's wisp: pale grey, thin, and gone almost at once. */
	static final int TRAIL_COLOR = 0xB8B8B8, TRAIL_TICKS = 5;
	static final float TRAIL_WIDTH = 0.025F;
	/** (ad_splash) A shot going into water: drops thrown up, the ring of ripples (radius, colour, ticks) and the splash's sound. */
	static final int SPLASH_DROPS = 14, RIPPLE_COLOR = 0xDCEEFF, RIPPLE_TICKS = 16;
	static final float RIPPLE_RADIUS = 0.9F, SPLASH_VOLUME = 0.35F;
	/** (ad_splash) A gunner's shot into water stops this far under its surface (blocks). */
	static final double UNDERWATER_REACH = 2.5;
	/** The muzzle light a tracer gives: this bright, fading out over this many ticks. */
	static final int LIGHT_LEVEL = 12, LIGHT_TICKS = 8;
	/** Empty magazines stack this high; tracer rounds this high. */
	static final int MAGAZINE_STACK = 6, TRACER_STACK = 16;
	/** A gunner wears a carrier this often; it never drops on its own, it is taken by looting the body (Andy, 2026-12-18). */
	static final float CARRIER_CHANCE = 0.25F, CARRIER_DROP = 0.0F;
	/** A dead gunner drops a magazine for its gun this often (loaded up to this share); tracer rounds this often (1 up to this many). */
	static final float MAGAZINE_DROP = 0.25F, MAGAZINE_FILL = 0.5F, TRACER_DROP = 0.15F;
	static final int TRACER_DROP_MAX = 4;
	/** The plate carrier: iron's chest armour, a little toughness, durability 18 x 16 = 288. */
	static final int CARRIER_ARMOR = 5, CARRIER_DURABILITY = 18, CARRIER_ENCHANTABILITY = 10;
	static final float CARRIER_TOUGHNESS = 2.0F;

	/** In a gun's custom data: how many of its rounds are tracers (fired first). In a magazine's: its gun, ammo, rounds and tracers. */
	static final String TRACERS = "JaymosTracers", GUN = "MagGun", AMMO = "MagAmmo", ROUNDS = "MagRounds";

	public static final ResourceKey<EquipmentAsset> CARRIER_ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosPowers.id("plate_carrier"));

	public static Item PLATE_CARRIER, MAGAZINE, TRACER_ROUND;
	private static @Nullable ArmorMaterial carrier;

	/** Lit muzzles (dimension and block) and when each was lit. */
	private static final Map<Lit, Long> LIT = new HashMap<>();

	private record Lit(ResourceKey<Level> dimension, BlockPos pos) {
	}

	private GunGear() {
	}

	static void init() {
		PLATE_CARRIER = item("plate_carrier", Item::new, p -> p.humanoidArmor(carrierMaterial(), ArmorType.CHESTPLATE)
			.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.plate_carrier.lore")
				.withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)))));
		MAGAZINE = item("magazine", Magazine::new, p -> p.stacksTo(MAGAZINE_STACK));
		TRACER_ROUND = item("tracer_round", TracerRound::new, p -> p.stacksTo(TRACER_STACK)
			.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.tracer_round.lore")
				.withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)))));
		ServerTickEvents.END_LEVEL_TICK.register(GunGear::fadeLights);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerLevel level : server.getAllLevels()) {
				LIT.keySet().removeIf(lit -> lit.dimension() == level.dimension() && unlight(level, lit.pos()));
			}
			LIT.clear();
		});
	}

	private static Item item(String id, Function<Item.Properties, Item> factory, Function<Item.Properties, Item.Properties> props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.apply(new Item.Properties().setId(key))));
	}

	private static ArmorMaterial carrierMaterial() {
		if (carrier == null) {
			Map<ArmorType, Integer> defense = new EnumMap<>(ArmorType.class);
			for (ArmorType type : ArmorType.values()) {
				defense.put(type, type == ArmorType.CHESTPLATE ? CARRIER_ARMOR : 0);
			}
			carrier = new ArmorMaterial(CARRIER_DURABILITY, defense, CARRIER_ENCHANTABILITY, SoundEvents.ARMOR_EQUIP_IRON, CARRIER_TOUGHNESS, 0.0F,
				ItemTags.REPAIRS_IRON_ARMOR, CARRIER_ASSET);
		}
		return carrier;
	}

	// ---- loot ----

	/** A gunner just armed ({@link FutureGuns#arm}) may wear a carrier, if its chest is bare. */
	static void dress(Mob mob, RandomSource random) {
		if (random.nextFloat() < CARRIER_CHANCE && mob.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(PLATE_CARRIER));
			mob.setDropChance(EquipmentSlot.CHEST, CARRIER_DROP);
		}
	}

	/** What a dead gunner carrying {@code gun} may drop besides its gun and rounds: a magazine for it, tracer rounds. */
	static void drops(ServerLevel level, Mob mob, FutureGuns.@Nullable Gun gun) {
		if (gun == null) {
			return;
		}
		RandomSource random = level.getRandom();
		if (!gun.ammo().isEmpty() && random.nextFloat() < MAGAZINE_DROP) {
			int rounds = random.nextInt(Math.round(gun.magazine() * MAGAZINE_FILL) + 1);
			ItemStack overhaul = overhaulMagazine(gun, rounds);
			mob.spawnAtLocation(level, overhaul.isEmpty() ? magazine(gun, rounds) : overhaul);
		}
		if (random.nextFloat() < TRACER_DROP) {
			mob.spawnAtLocation(level, new ItemStack(TRACER_ROUND, 1 + random.nextInt(TRACER_DROP_MAX)));
		}
	}

	/** A magazine for {@code gun} holding {@code rounds} of its ammo. */
	static ItemStack magazine(FutureGuns.Gun gun, int rounds) {
		ItemStack stack = new ItemStack(MAGAZINE);
		CompoundTag tag = new CompoundTag();
		tag.putString(GUN, gun.id());
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		fill(stack, gun.ammo(), rounds, 0);
		return stack;
	}

	/**
	 * {@code rounds} of {@code gun}'s ammo as they're handed out (Andy, 2026-12-18: "come inside loaded mags not loose
	 * rounds", only full ones, the rest loose): as many full TaCZ Overhaul magazines for it as they fill, and what's left
	 * over as loose rounds, in stacks. A gun that takes no Overhaul magazine (a shotgun, a tube or clip loader, or with
	 * Overhaul's magazines off) gets them all loose. Empty without TaCZ or ammo.
	 */
	static List<ItemStack> packed(FutureGuns.Gun gun, int rounds) {
		List<ItemStack> out = new java.util.ArrayList<>();
		if (gun.ammo().isEmpty() || rounds <= 0) {
			return out;
		}
		ItemStack full = overhaulMagazine(gun, Integer.MAX_VALUE);
		int capacity = full.isEmpty() ? 0 : intIn(full, "Capacity");
		if (capacity > 0) {
			for (; rounds >= capacity; rounds -= capacity) {
				out.add(out.isEmpty() ? full : full.copy());
			}
		}
		while (rounds > 0) {
			ItemStack loose = TaczGuns.modernAmmo(gun.ammo(), 1);
			if (loose.isEmpty()) {
				break;
			}
			int n = Math.min(rounds, loose.getMaxStackSize());
			loose.setCount(n);
			out.add(loose);
			rounds -= n;
		}
		return out;
	}

	/** TaCZ Overhaul's magazine item: its gun, ammo and rounds are in its custom data (GunId, AmmoId, Rounds). */
	static final net.minecraft.resources.Identifier OVERHAUL_MAGAZINE = net.minecraft.resources.Identifier.fromNamespaceAndPath("taczoverhaul", "magazine");

	/** The ammo id an Overhaul magazine {@code stack} holds ({@code tacz:308}), or "" if it isn't one. */
	static String overhaulAmmo(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(OVERHAUL_MAGAZINE) ? stringIn(stack, "AmmoId") : "";
	}

	/** The rounds in an Overhaul magazine {@code stack}. */
	static int overhaulRounds(ItemStack stack) {
		return intIn(stack, "Rounds");
	}

	/** Leaves {@code rounds} in an Overhaul magazine {@code stack}. */
	static void setOverhaulRounds(ItemStack stack, int rounds) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("Rounds", Math.max(0, rounds)));
	}

	private static boolean overhaulLooked;
	private static java.lang.reflect.@Nullable Method overhaulLoot;

	/**
	 * With TaCZ Overhaul loaded and its magazine system on, a gun that takes Overhaul magazines reloads only from those,
	 * so the dead drop one of those (holding {@code rounds}) instead of ours. Empty if Overhaul isn't loaded, the gun
	 * doesn't take its magazines, or the call fails. Overhaul is called by reflection (vn.taczdof.mag.MagData.loot).
	 */
	static ItemStack overhaulMagazine(FutureGuns.Gun gun, int rounds) {
		if (!overhaulLooked) {
			overhaulLooked = true;
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("taczoverhaul")) {
				try {
					overhaulLoot = Class.forName("vn.taczdof.mag.MagData").getMethod("loot", String.class, int.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosPowers.LOGGER.warn("TaCZ Overhaul is loaded but its magazine loot call isn't there; the future's dead drop our magazines", e);
				}
			}
		}
		if (overhaulLoot == null) {
			return ItemStack.EMPTY;
		}
		try {
			return overhaulLoot.invoke(null, gun.id(), rounds) instanceof ItemStack stack ? stack : ItemStack.EMPTY;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return ItemStack.EMPTY;
		}
	}

	// ---- tracers ----

	/**
	 * A shot from the future gun {@code gun}, from its muzzle to where it stopped: a loaded tracer round, or about one
	 * ordinary round in four, streaks and lights the muzzle.
	 */
	static void shot(ServerLevel level, ItemStack gun, Vec3 muzzle, Vec3 end) {
		if (!FutureGuns.BY_ID.containsKey(TaczGuns.gunId(gun))) {
			return;
		}
		splash(level, muzzle, end);
		int tracers = intIn(gun, TRACERS);
		if (tracers > 0) {
			CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putInt(TRACERS, tracers - 1));
		} else if (level.getRandom().nextFloat() >= TRACER_CHANCE) {
			// (ad_trail) not a tracer: a thin grey wisp of disturbed air along the line, gone at once
			MagicFx.stroke(level, muzzle, end, null, TRAIL_WIDTH, TRAIL_COLOR, TRAIL_TICKS);
			return;
		}
		MagicFx.stroke(level, muzzle, end, null, TRACER_WIDTH, TRACER_COLOR, TRACER_TICKS);
		light(level, muzzle);
	}

	/**
	 * (ad_splash) A shot that goes into water on its way from {@code muzzle} to {@code end}: a splash and a ring of
	 * ripples where it goes in. Nothing if it was fired from under water.
	 */
	static void splash(ServerLevel level, Vec3 muzzle, Vec3 end) {
		if (!level.getFluidState(BlockPos.containing(muzzle)).isEmpty()) {
			return;
		}
		BlockHitResult hit = level.clip(new ClipContext(muzzle, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, CollisionContext.empty()));
		if (hit.getType() != HitResult.Type.BLOCK || !level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) {
			return;
		}
		Vec3 at = hit.getLocation();
		level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.05, at.z, SPLASH_DROPS, 0.12, 0.05, 0.12, 0.25);
		level.sendParticles(ParticleTypes.BUBBLE, at.x, at.y - 0.3, at.z, SPLASH_DROPS / 3, 0.1, 0.2, 0.1, 0.05);
		MagicFx.ring(level, at.add(0.0, 0.02, 0.0), null, RIPPLE_RADIUS, RIPPLE_COLOR, RIPPLE_TICKS);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, SPLASH_VOLUME, 1.6F + level.getRandom().nextFloat() * 0.3F);
	}

	/**
	 * (ad_splash) The end of a gunner's shot from {@code from} to {@code end}, cut short {@link #UNDERWATER_REACH} under the
	 * water if it goes in: a bullet slows to nothing a few blocks down. Fired from under water, it isn't cut.
	 */
	static Vec3 underwater(ServerLevel level, Vec3 from, Vec3 end) {
		if (!level.getFluidState(BlockPos.containing(from)).isEmpty()) {
			return end;
		}
		BlockHitResult hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, CollisionContext.empty()));
		if (hit.getType() != HitResult.Type.BLOCK || !level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) {
			return end;
		}
		Vec3 in = hit.getLocation();
		Vec3 cut = in.add(end.subtract(from).normalize().scale(UNDERWATER_REACH));
		return from.distanceToSqr(cut) < from.distanceToSqr(end) ? cut : end;
	}

	/** A light at the muzzle for a moment, if there's air there. */
	private static void light(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		Lit lit = new Lit(level.dimension(), pos.immutable());
		if (level.getBlockState(pos).isAir() || LIT.containsKey(lit) && level.getBlockState(pos).is(Blocks.LIGHT)) {
			level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, LIGHT_LEVEL), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			LIT.put(lit, level.getGameTime());
		}
	}

	/** The muzzle lights dim and go out. */
	private static void fadeLights(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Map.Entry<Lit, Long>> it = LIT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Lit, Long> entry = it.next();
			if (entry.getKey().dimension() != level.dimension()) {
				continue;
			}
			BlockPos pos = entry.getKey().pos();
			long age = now - entry.getValue();
			if (age >= LIGHT_TICKS || !level.getBlockState(pos).is(Blocks.LIGHT)) {
				unlight(level, pos);
				it.remove();
				continue;
			}
			int bright = Math.max(1, (int)(LIGHT_LEVEL * (LIGHT_TICKS - age) / LIGHT_TICKS));
			if (level.getBlockState(pos).getValue(LightBlock.LEVEL) != bright) {
				level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, bright), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	private static boolean unlight(ServerLevel level, BlockPos pos) {
		if (level.getBlockState(pos).is(Blocks.LIGHT)) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		return true;
	}

	// ---- data ----

	private static int intIn(ItemStack stack, String key) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? 0 : data.copyTag().getIntOr(key, 0);
	}

	private static String stringIn(ItemStack stack, String key) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr(key, "");
	}

	/** Sets what a magazine holds; an empty one forgets its ammo and stacks again. */
	private static void fill(ItemStack magazine, String ammo, int rounds, int tracers) {
		CustomData.update(DataComponents.CUSTOM_DATA, magazine, tag -> {
			if (rounds > 0) {
				tag.putString(AMMO, ammo);
				tag.putInt(ROUNDS, rounds);
			} else {
				tag.remove(AMMO);
				tag.remove(ROUNDS);
			}
			if (rounds > 0 && tracers > 0) {
				tag.putInt(TRACERS, Math.min(tracers, rounds));
			} else {
				tag.remove(TRACERS);
			}
		});
		if (rounds > 0) {
			magazine.set(DataComponents.MAX_STACK_SIZE, 1);
		} else {
			// (back to the item's own size: remove() would leave it at 1)
			magazine.set(DataComponents.MAX_STACK_SIZE, MAGAZINE_STACK);
		}
	}

	/** The ammo id of loose TaCZ rounds, or "". */
	private static String roundsOf(ItemStack stack) {
		return looseRounds(stack) ? stringIn(stack, "AmmoId") : "";
	}

	/** {@code stack} is loose TaCZ rounds ({@code tacz:ammo}), one round an item: not an ammo box, which keeps its ammo the same way. */
	static boolean looseRounds(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("tacz", "ammo"));
	}

	/** Rounds given back to {@code player} (by the server; the client is told). */
	private static void giveBack(Player player, ItemStack stack) {
		if (!stack.isEmpty()) {
			player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		}
	}

	/** The gun a magazine is for, or null. */
	private static FutureGuns.@Nullable Gun gunOf(ItemStack magazine) {
		return FutureGuns.BY_ID.get(stringIn(magazine, GUN));
	}

	/** A magazine for one gun: load it by hand, swap it into the gun. */
	static final class Magazine extends Item {
		Magazine(Item.Properties properties) {
			super(properties);
		}

		/** Rounds right-clicked onto it go in, up to what it holds. */
		@Override
		public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
			if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
				return false;
			}
			String ammo = roundsOf(other);
			FutureGuns.Gun gun = gunOf(self);
			int rounds = intIn(self, ROUNDS);
			if (other.isEmpty() && gun != null && rounds > 0 && self.getCount() == 1) {
				// (Andy, 2026-12-18: "like bundles") nothing carried: a stack of its rounds comes out onto the cursor
				ItemStack out = TaczGuns.modernAmmo(gun.ammo(), 1);
				if (out.isEmpty()) {
					return false;
				}
				out.setCount(Math.min(rounds, out.getMaxStackSize()));
				fill(self, gun.ammo(), rounds - out.getCount(), intIn(self, TRACERS));
				access.set(out);
				slot.setChanged();
				player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1.2F);
				return true;
			}
			if (ammo.isEmpty() || gun == null || !ammo.equals(gun.ammo())) {
				return false;
			}
			int n = Math.min(gun.magazine() - rounds, other.getCount());
			if (n <= 0) {
				return true;
			}
			ItemStack one = self;
			if (self.getCount() > 1) {
				// one off a stack of empties: it's loaded on its own
				one = self.split(1);
			}
			other.shrink(n);
			fill(one, ammo, rounds + n, intIn(one, TRACERS));
			if (one != self) {
				giveBack(player, one);
			}
			slot.setChanged();
			player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1.2F);
			return true;
		}

		/**
		 * Right-clicked onto its gun: the gun takes its rounds and it takes the gun's (past its size they come back
		 * loose: TaCZ's own reload can leave a round in the barrel on top).
		 */
		@Override
		public boolean overrideStackedOnOther(ItemStack self, Slot slot, ClickAction action, Player player) {
			if (action != ClickAction.SECONDARY || self.getCount() != 1 || !slot.allowModification(player)) {
				return false;
			}
			ItemStack gun = slot.getItem();
			FutureGuns.Gun known = FutureGuns.BY_ID.get(TaczGuns.gunId(gun));
			int rounds = intIn(self, ROUNDS);
			FutureGuns.Gun mine = gunOf(self);
			if (mine != null && known == null) {
				return bundleOnto(self, mine, rounds, slot, player);
			}
			if (known == null || known != mine) {
				return false;
			}
			int had = intIn(gun, "GunCurrentAmmoCount"), hadTracers = intIn(gun, TRACERS), tracers = intIn(self, TRACERS);
			int in = Math.min(rounds, known.magazine());
			CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> {
				tag.putInt("GunCurrentAmmoCount", in);
				tag.putInt(TRACERS, Math.min(tracers, in));
			});
			int out = had + rounds - in;
			int kept = Math.min(out, known.magazine());
			fill(self, known.ammo(), kept, hadTracers + Math.max(0, tracers - in));
			if (out > kept) {
				giveBack(player, TaczGuns.modernAmmo(known.ammo(), out - kept));
			}
			slot.setChanged();
			player.playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.8F, 1.4F);
			return true;
		}

		/**
		 * (Andy, 2026-12-18: "like bundles") carried and right-clicked onto its gun's loose rounds: as many as fit go in;
		 * onto an empty slot: a stack of its rounds comes out into it.
		 */
		private static boolean bundleOnto(ItemStack self, FutureGuns.Gun gun, int rounds, Slot slot, Player player) {
			ItemStack there = slot.getItem();
			if (there.isEmpty()) {
				ItemStack out = rounds > 0 ? TaczGuns.modernAmmo(gun.ammo(), 1) : ItemStack.EMPTY;
				if (out.isEmpty()) {
					return false;
				}
				out.setCount(Math.min(rounds, out.getMaxStackSize()));
				if (!slot.mayPlace(out)) {
					return false;
				}
				fill(self, gun.ammo(), rounds - out.getCount(), intIn(self, TRACERS));
				slot.set(out);
				player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1.2F);
				return true;
			}
			if (!gun.ammo().equals(roundsOf(there))) {
				return false;
			}
			int n = Math.min(gun.magazine() - rounds, there.getCount());
			if (n > 0) {
				ItemStack took = slot.safeTake(there.getCount(), n, player);
				if (!took.isEmpty()) {
					fill(self, gun.ammo(), rounds + took.getCount(), intIn(self, TRACERS));
					player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1.2F);
				}
			}
			slot.setChanged();
			return true;
		}

		@Override
		public Component getName(ItemStack stack) {
			FutureGuns.Gun gun = gunOf(stack);
			if (gun == null) {
				return super.getName(stack);
			}
			// the gun's own name, as TaCZ gives it (its id without TaCZ)
			ItemStack named = TaczGuns.modernGun(gun.id().substring("tacz:".length()), 0);
			return Component.translatable("item.jaymospowers.magazine.for", named.isEmpty() ? Component.literal(gun.id()) : named.getHoverName());
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			FutureGuns.Gun gun = gunOf(stack);
			int rounds = intIn(stack, ROUNDS);
			if (gun != null) {
				String ammo = gun.ammo();
				builder.accept(rounds > 0
					? Component.translatable("item.jaymospowers.magazine.rounds", rounds, gun.magazine(), ammo.substring(ammo.indexOf(':') + 1)).withStyle(ChatFormatting.GRAY)
					: Component.translatable("item.jaymospowers.magazine.empty", gun.magazine()).withStyle(ChatFormatting.GRAY));
			}
			builder.accept(Component.translatable("item.jaymospowers.magazine.hint").withStyle(ChatFormatting.DARK_GRAY));
			builder.accept(Component.translatable("item.jaymospowers.magazine.lore").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
		}
	}

	/** Tracer rounds: right-clicked onto a loaded future gun, they take the place of that many of its rounds. */
	static final class TracerRound extends Item {
		TracerRound(Item.Properties properties) {
			super(properties);
		}

		@Override
		public boolean overrideStackedOnOther(ItemStack self, Slot slot, ClickAction action, Player player) {
			if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
				return false;
			}
			ItemStack gun = slot.getItem();
			FutureGuns.Gun known = FutureGuns.BY_ID.get(TaczGuns.gunId(gun));
			if (known == null) {
				return false;
			}
			int tracers = intIn(gun, TRACERS);
			int n = Math.min(self.getCount(), TaczGuns.ammo(gun) - tracers);
			if (n <= 0) {
				return true;
			}
			CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putInt(TRACERS, tracers + n));
			self.shrink(n);
			if (!known.ammo().isEmpty()) {
				giveBack(player, TaczGuns.modernAmmo(known.ammo(), n));
			}
			slot.setChanged();
			player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1.5F);
			return true;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.tracer_round.hint").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
