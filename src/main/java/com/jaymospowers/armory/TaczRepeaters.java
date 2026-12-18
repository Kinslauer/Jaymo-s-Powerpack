package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.table.TinkerTableMenu;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ranged.BoxCrossbow;
import com.jaymospowers.tinkering.ranged.BoxCrossbowItem;
import com.jaymospowers.tinkering.ranged.Ranged;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jspecify.annotations.Nullable;

/**
 * The repeaters on TaCZ (Andy, 2026-12-18: "move only the repeaters"): the cyclebow ({@link Cyclebow}) and the box-fed
 * crossbow ({@link BoxCrossbow}) are guns of our gunpack ({@code tools/gen_tacz_flintlocks.py}), reloaded with R from
 * the bolts in your pack, magazine-fed. TaCZ's own round is a puff; what flies is still the bolt that went in, its kind
 * and its oil, loosed here on TaCZ's shot ({@link #fired}) and picked up again where it lands.
 * <ul>
 * <li>The bolts a reload takes out of the pack are noted on the gun in the order they went in ({@link #BOLTS}): the
 * first in is the first loosed.</li>
 * <li>The cyclebow: a full cartridge on you fills an empty drum with its three in its order, twice as fast as by hand,
 * as it always did ({@link #fromCartridge}).</li>
 * <li>The box-fed crossbow keeps its forged parts (Andy, 2026-12-18, "TaCZ gun keeping its forged parts"): the forged
 * crossbow rides in the gun ({@link #FORGED}), so its materials still set how hard and true it shoots (Ranged), how fast
 * it loads (its draw speed and Quick Charge, {@link #paceFor}), Multishot, its traits and its wear; it shows its
 * durability and breaks as it did. At a tinker table (or an enchanting table, anvil or grindstone) it turns back into the
 * forged crossbow, so it's mended, modified and enchanted there as before, and goes back onto TaCZ when the table's
 * closed ({@code TaczFlintlocks}' sweep).</li>
 * </ul>
 */
public final class TaczRepeaters {
	/** Our gunpack's guns, and the bolts' TaCZ ammo (which any bolt in the pack counts as; nobody carries it). */
	public static final String CYCLEBOW = "cyclebow", BOX_CROSSBOW = "box_crossbow", BOLT_AMMO = "bolt";
	/** On a repeater's custom data while it reloads: how many times as fast as its gunpack's reload (TaczReloadPace). */
	public static final String PACE_KEY = "JaymoGunPace";
	/** An empty cyclebow filled from a cartridge loads this many times as fast as by hand (1.4 s against 2.9). */
	static final float CARTRIDGE_PACE = 2.0F;
	/** The box-fed crossbow's empty reload in its gunpack, in ticks: its forged draw speed (and Quick Charge) scale it. */
	static final int BOX_RELOAD_TICKS = 50;
	/** A crossbow bolt's speed and spread (vanilla's crossbow), which a box crossbow's materials scale. */
	static final float BOX_SPEED = 3.15F, BOX_SPREAD = 1.0F;
	/** Degrees between Multishot's bolts. */
	static final float MULTISHOT_ANGLE = 10.0F;
	/** How often (ticks) carried box crossbows are tended (their Overslime, a raw one's parts built in). */
	static final int TEND_TICKS = 20;
	/** Bolts a repeater holds, at most. */
	static final int MOST = 8;

	/** The bolts in a repeater, the next to fly first. */
	public static DataComponentType<List<ItemStackTemplate>> BOLTS;
	/** The forged box crossbow a TaCZ one is. */
	public static DataComponentType<ItemStackTemplate> FORGED;

	private TaczRepeaters() {
	}

	static void init() {
		BOLTS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("repeater_bolts"),
			DataComponentType.<List<ItemStackTemplate>>builder().persistent(ItemStackTemplate.CODEC.listOf())
				.networkSynchronized(ItemStackTemplate.STREAM_CODEC.apply(ByteBufCodecs.list(MOST))).build());
		FORGED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("forged_crossbow"),
			DataComponentType.<ItemStackTemplate>builder().persistent(ItemStackTemplate.CODEC)
				.networkSynchronized(ItemStackTemplate.STREAM_CODEC).build());
		if (TaczGuns.LOADED) {
			hookReloads();
			ServerTickEvents.END_SERVER_TICK.register(TaczRepeaters::tick);
		}
	}

	/** Our TaCZ cyclebow. */
	public static boolean cyclebow(ItemStack gun) {
		return CYCLEBOW.equals(TaczGuns.flintlockName(gun));
	}

	/** Our TaCZ box-fed crossbow. */
	public static boolean boxCrossbow(ItemStack gun) {
		return BOX_CROSSBOW.equals(TaczGuns.flintlockName(gun));
	}

	/** Either repeater. */
	public static boolean repeater(ItemStack gun) {
		String name = TaczGuns.flintlockName(gun);
		return CYCLEBOW.equals(name) || BOX_CROSSBOW.equals(name);
	}

	/** The forged crossbow a TaCZ box crossbow is (empty for any other stack). */
	public static ItemStack forged(ItemStack gun) {
		ItemStackTemplate inner = gun.get(FORGED);
		return inner == null ? ItemStack.EMPTY : inner.create();
	}

	// ---- loading ----------------------------------------------------------------------------------------------------

	/**
	 * What TaCZ sees for {@code stack} as rounds for the repeater {@code gun}: any bolt as as many of our bolts; and, while it
	 * only asks whether there are any ({@code taking} false), a full cartridge for a cyclebow as three (it's never taken out
	 * that way: {@link #fromCartridge}). Anything else is no round.
	 */
	public static ItemStack asAmmo(ItemStack stack, ItemStack gun, boolean taking) {
		if (stack.getItem() instanceof BoltItem) {
			ItemStack bolts = TaczGuns.modernAmmo(JaymosPowers.MOD_ID + ":" + BOLT_AMMO, stack.getCount());
			return bolts.isEmpty() ? stack : bolts;
		}
		if (!taking && cyclebow(gun) && fullCartridge(stack)) {
			ItemStack bolts = TaczGuns.modernAmmo(JaymosPowers.MOD_ID + ":" + BOLT_AMMO, Cyclebow.CHAMBERS);
			return bolts.isEmpty() ? stack : bolts;
		}
		return stack;
	}

	private static boolean fullCartridge(ItemStack stack) {
		return Cyclebow.CARTRIDGE != null && stack.is(Cyclebow.CARTRIDGE) && Cyclebow.clip(stack).full();
	}

	/** The first full cartridge {@code who} carries, or empty. */
	private static ItemStack cartridge(@Nullable LivingEntity who) {
		if (who instanceof Player player) {
			Inventory pack = player.getInventory();
			for (int i = 0; i < pack.getContainerSize(); i++) {
				if (fullCartridge(pack.getItem(i))) {
					return pack.getItem(i);
				}
			}
		}
		return ItemStack.EMPTY;
	}

	/**
	 * As a reload of {@code gun} starts taking its rounds: an empty cyclebow with a full cartridge on {@code who} takes the
	 * cartridge's three, in its order (the cartridge left empty, to be filled again); returns how many went in (0: none,
	 * load from the pack).
	 */
	public static int fromCartridge(ItemStack gun, @Nullable LivingEntity who, int needed) {
		if (!cyclebow(gun) || needed <= 0 || TaczGuns.ammo(gun) > 0) {
			return 0;
		}
		ItemStack cartridge = cartridge(who);
		if (cartridge.isEmpty()) {
			return 0;
		}
		List<ItemStackTemplate> bolts = List.copyOf(Cyclebow.clip(cartridge).bolts());
		cartridge.set(Cyclebow.CLIP, Cyclebow.Clip.EMPTY);
		gun.set(BOLTS, bolts);
		return Math.min(needed, bolts.size());
	}

	/** What {@code who} carries before a reload of a repeater takes its bolts (each slot's bolts; null: not a repeater). */
	public static @Nullable List<ItemStack> before(ItemStack gun, @Nullable LivingEntity who) {
		if (!repeater(gun) || !(who instanceof Player player)) {
			return null;
		}
		Inventory pack = player.getInventory();
		List<ItemStack> out = new ArrayList<>(pack.getContainerSize());
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			out.add(stack.getItem() instanceof BoltItem ? stack.copy() : ItemStack.EMPTY);
		}
		return out;
	}

	/** After the reload took them: the bolts gone from {@code who}'s pack go onto the end of what's in {@code gun}. */
	public static void after(ItemStack gun, @Nullable LivingEntity who, List<ItemStack> before) {
		if (!(who instanceof Player player)) {
			return;
		}
		Inventory pack = player.getInventory();
		List<ItemStackTemplate> bolts = new ArrayList<>(gun.getOrDefault(BOLTS, List.of()));
		for (int i = 0; i < before.size() && i < pack.getContainerSize(); i++) {
			ItemStack was = before.get(i);
			if (was.isEmpty()) {
				continue;
			}
			ItemStack now = pack.getItem(i);
			int left = ItemStack.isSameItemSameComponents(was, now) ? now.getCount() : 0;
			ItemStackTemplate one = ItemStackTemplate.fromNonEmptyStack(was.copyWithCount(1));
			for (int n = left; n < was.getCount() && bolts.size() < MOST; n++) {
				bolts.add(one);
			}
		}
		gun.set(BOLTS, List.copyOf(bolts));
	}

	/** A reload of a repeater is starting: how fast it goes, written on the gun ({@link #PACE_KEY}). */
	static void reloading(LivingEntity who, ItemStack gun) {
		if (!repeater(gun)) {
			return;
		}
		float pace = paceFor(who, gun);
		CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> {
			if (pace == 1.0F) {
				tag.remove(PACE_KEY);
			} else {
				tag.putFloat(PACE_KEY, pace);
			}
		});
	}

	/** How many times as fast as its gunpack's reload {@code who} reloads the repeater {@code gun} now. */
	static float paceFor(LivingEntity who, ItemStack gun) {
		if (cyclebow(gun)) {
			return TaczGuns.ammo(gun) == 0 && !cartridge(who).isEmpty() ? CARTRIDGE_PACE : 1.0F;
		}
		ItemStack inner = forged(gun);
		if (!(inner.getItem() instanceof BoxCrossbowItem box)) {
			return 1.0F;
		}
		return BOX_RELOAD_TICKS / (float)Math.max(1, box.loadTicks(inner, who));
	}

	// ---- the shot ---------------------------------------------------------------------------------------------------

	/**
	 * TaCZ's shot from a repeater (on the server): the next bolt in it loosed, as its own {@link BoltProjectile}; a box
	 * crossbow's with its materials' speed and spread, Multishot's copies, and its wear. Without a noted bolt (one put in some
	 * other way) a plain one flies, which can't be picked up.
	 */
	public static void fired(LivingEntity who, ItemStack gun) {
		if (!(who.level() instanceof ServerLevel level)) {
			return;
		}
		List<ItemStackTemplate> bolts = gun.getOrDefault(BOLTS, List.of());
		boolean noted = !bolts.isEmpty();
		ItemStack bolt = noted ? bolts.getFirst().create() : new ItemStack(Bolts.Kind.PLAIN.plain);
		gun.set(BOLTS, noted ? List.copyOf(bolts.subList(1, bolts.size())) : List.of());
		if (!(bolt.getItem() instanceof BoltItem item)) {
			return;
		}
		boolean infinite = who instanceof Player player && player.hasInfiniteMaterials();
		ItemStack inner = boxCrossbow(gun) ? forged(gun) : ItemStack.EMPTY;
		ItemStack weapon = inner.isEmpty() ? gun : inner;
		int count = inner.isEmpty() ? 1 : EnchantmentHelper.processProjectileCount(level, inner, who, 1);
		for (int i = 0; i < count; i++) {
			ItemStack shot = i == 0 ? bolt : bolt.copyWithCount(1);
			if (i > 0) {
				shot.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
			}
			float angle = i == 0 ? 0.0F : (i % 2 == 1 ? 1 : -1) * MULTISHOT_ANGLE * ((i + 1) / 2);
			AbstractArrow arrow = item.createArrow(level, shot, who, weapon);
			float speed = Cyclebow.SPEED, spread = Cyclebow.SPREAD;
			if (!inner.isEmpty()) {
				speed = Ranged.power(inner, arrow, BOX_SPEED);
				spread = Ranged.uncertainty(inner, arrow, BOX_SPREAD);
			}
			arrow.pickup = i > 0 || infinite || !noted ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
			arrow.setOwner(who);
			arrow.setPos(who.getX(), who.getEyeY() - 0.1, who.getZ());
			arrow.shootFromRotation(who, who.getXRot(), who.getYRot() + angle, 0.0F, speed, spread);
			level.addFreshEntity(arrow);
		}
		if (!inner.isEmpty()) {
			wear(level, who, gun, inner, count);
		}
		if (cyclebow(gun) && !gun.getOrDefault(BOLTS, List.of()).isEmpty()) {
			// the drum turning the next one round
			level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.5F, 1.4F);
		}
	}

	/** Whether {@code gun} is a box crossbow worn through (it won't shoot, as the forged one wouldn't). */
	public static boolean broken(ItemStack gun) {
		return boxCrossbow(gun) && ToolStats.isBroken(forged(gun));
	}

	/** A shot's wear on the forged crossbow inside (its traits may spare it), shown on the gun. */
	private static void wear(ServerLevel level, LivingEntity who, ItemStack gun, ItemStack inner, int shots) {
		int worn = ToolStats.wear(inner, shots, level, who instanceof ServerPlayer player ? player : null);
		if (worn <= 0 || !inner.isDamageableItem()) {
			return;
		}
		inner.setDamageValue(Math.min(inner.getMaxDamage(), inner.getDamageValue() + worn));
		gun.set(FORGED, ItemStackTemplate.fromNonEmptyStack(inner));
		mirror(gun, inner);
	}

	/** The forged crossbow's durability shown on the TaCZ gun. */
	static void mirror(ItemStack gun, ItemStack inner) {
		if (inner.isDamageableItem()) {
			gun.set(DataComponents.MAX_DAMAGE, inner.getMaxDamage());
			gun.set(DataComponents.DAMAGE, inner.getDamageValue());
		}
		if (inner.has(DataComponents.ENCHANTMENTS)) {
			gun.set(DataComponents.ENCHANTMENTS, inner.get(DataComponents.ENCHANTMENTS));
		}
		if (inner.has(DataComponents.CUSTOM_NAME)) {
			gun.set(DataComponents.CUSTOM_NAME, inner.get(DataComponents.CUSTOM_NAME));
		}
	}

	// ---- the old items ------------------------------------------------------------------------------------------------

	/** What the old cyclebow or forged box crossbow {@code stack} becomes on TaCZ (its bolts kept), or null. */
	static @Nullable ItemStack replacement(ItemStack stack) {
		if (Cyclebow.CYCLEBOW != null && stack.is(Cyclebow.CYCLEBOW)) {
			Cyclebow.Load load = Cyclebow.load(stack);
			ItemStack out = TaczGuns.flintlock(CYCLEBOW, load.rounds());
			if (out.isEmpty()) {
				return null;
			}
			out.set(BOLTS, List.copyOf(load.bolts()));
			if (stack.has(DataComponents.CUSTOM_NAME)) {
				out.set(DataComponents.CUSTOM_NAME, stack.get(DataComponents.CUSTOM_NAME));
			}
			return out;
		}
		if (stack.getItem() instanceof BoxCrossbowItem) {
			List<ItemStackTemplate> bolts = new ArrayList<>();
			for (ItemStack on : stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).itemCopies().toList()) {
				// (Multishot's copies on the string aren't bolts of their own)
				if (!on.has(DataComponents.INTANGIBLE_PROJECTILE) && on.getItem() instanceof BoltItem) {
					bolts.add(ItemStackTemplate.fromNonEmptyStack(on.copyWithCount(1)));
				}
			}
			bolts.addAll(BoxCrossbowItem.box(stack));
			ItemStack out = TaczGuns.flintlock(BOX_CROSSBOW, bolts.size());
			if (out.isEmpty()) {
				return null;
			}
			ItemStack inner = stack.copyWithCount(1);
			inner.remove(DataComponents.CHARGED_PROJECTILES);
			inner.remove(BoxCrossbow.BOX);
			out.set(FORGED, ItemStackTemplate.fromNonEmptyStack(inner));
			out.set(BOLTS, List.copyOf(bolts));
			mirror(out, inner);
			return out;
		}
		return null;
	}

	/** A TaCZ box crossbow as the forged one again, for a tinker table (the bolts in it on its string and in its box). */
	static @Nullable ItemStack unwrapped(ItemStack gun) {
		if (!boxCrossbow(gun)) {
			return null;
		}
		ItemStack inner = forged(gun);
		if (inner.isEmpty()) {
			return null;
		}
		List<ItemStackTemplate> bolts = gun.getOrDefault(BOLTS, List.of());
		if (!bolts.isEmpty()) {
			inner.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(List.of(bolts.getFirst().create())));
			if (bolts.size() > 1) {
				inner.set(BoxCrossbow.BOX, List.copyOf(bolts.subList(1, Math.min(bolts.size(), BoxCrossbow.LOAD))));
			}
		}
		return inner;
	}

	/**
	 * Whether {@code player} is at a tinker table, or an enchanting table, anvil or grindstone, where box crossbows stay
	 * forged ones (to be mended, modified or enchanted as before).
	 */
	static boolean atTable(ServerPlayer player) {
		var menu = player.containerMenu;
		return menu instanceof TinkerTableMenu || menu instanceof net.minecraft.world.inventory.EnchantmentMenu
			|| menu instanceof net.minecraft.world.inventory.AnvilMenu || menu instanceof net.minecraft.world.inventory.GrindstoneMenu;
	}

	/** Every tick: at a tinker table, a player's TaCZ box crossbows become the forged ones; now and then, carried ones are tended. */
	private static void tick(MinecraftServer server) {
		boolean tend = server.getTickCount() % TEND_TICKS == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean table = atTable(player);
			if (!table && !tend) {
				continue;
			}
			Inventory pack = player.getInventory();
			for (int i = 0; i < pack.getContainerSize(); i++) {
				ItemStack stack = pack.getItem(i);
				if (stack.isEmpty() || !boxCrossbow(stack)) {
					continue;
				}
				if (table) {
					ItemStack forged = unwrapped(stack);
					if (forged != null) {
						pack.setItem(i, forged);
					}
					continue;
				}
				ItemStack inner = forged(stack);
				if (inner.getItem() instanceof TinkerTool) {
					int damage = inner.getDamageValue();
					TinkerTool.tick(inner, player.level(), player);
					if (inner.getDamageValue() != damage) {
						stack.set(FORGED, ItemStackTemplate.fromNonEmptyStack(inner));
						mirror(stack, inner);
					}
				}
			}
		}
	}

	/** TaCZ's GunReloadEvent: a repeater's reload starting ({@link #reloading}), on whichever side posts it. */
	private static void hookReloads() {
		try {
			Class<?> event = Class.forName("com.tacz.guns.api.event.common.GunReloadEvent");
			Class<?> callback = Class.forName("com.tacz.guns.api.event.common.GunReloadEvent$Callback");
			Method entity = event.getMethod("getEntity"), stack = event.getMethod("getGunItemStack");
			Object listener = Proxy.newProxyInstance(TaczRepeaters.class.getClassLoader(), new Class<?>[] {callback}, (proxy, method, args) -> {
				if (method.getDeclaringClass() == Object.class) {
					return switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(proxy);
						case "equals" -> proxy == args[0];
						default -> "TaczRepeaters";
					};
				}
				try {
					if (entity.invoke(args[0]) instanceof LivingEntity who && stack.invoke(args[0]) instanceof ItemStack gun) {
						reloading(who, gun);
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// never get in the way of the reload itself
				}
				return null;
			});
			@SuppressWarnings("unchecked")
			Event<Object> hook = (Event<Object>) event.getField("CALLBACK").get(null);
			hook.register(listener);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't hook TaCZ's reloads for the repeaters: {}", e.toString());
		}
	}
}
