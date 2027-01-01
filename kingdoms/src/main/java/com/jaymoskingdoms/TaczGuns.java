package com.jaymoskingdoms;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * Jaymo's flintlocks on TaCZ: a gunpack Jaymo's Powers ships (its armory/TaczGuns and TaczFlintlocks: the musket and the
 * blunderbuss, the bayonet muskets, the musketoon, and the handgonne and arquebus of {@link EarlyGuns}). TaCZ guns and ammo are one item each, told apart by an id in their custom data, so they're made
 * and recognised here by item id: nothing of TaCZ (or Powers) is compiled against. Empty stacks when TaCZ isn't in.
 */
public final class TaczGuns {
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("tacz") && FabricLoader.getInstance().isModLoaded("jaymospowers");
	/** Powers' namespace, which our guns' ids are in ({@code jaymospowers:musket}). */
	static final String OURS = "jaymospowers:";

	private TaczGuns() {
	}

	/** One of our guns ({@code musket}, {@code blunderbuss}), loaded and ready. */
	public static ItemStack gun(String name) {
		CompoundTag tag = new CompoundTag();
		tag.putString("GunId", OURS + name);
		tag.putString("GunFireMode", "SEMI");
		tag.putInt("GunCurrentAmmoCount", 1);
		return make("modern_kinetic_gun", 1, tag);
	}

	/** Whether {@code stack} is our gun {@code name} ({@code musket}). */
	public static boolean is(ItemStack stack, String name) {
		if (!LOADED || stack.isEmpty() || !stack.is(item("modern_kinetic_gun"))) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && (OURS + name).equals(data.copyTag().getStringOr("GunId", ""));
	}

	/** Whether {@code stack} is one of our bayonet muskets ({@code musket_bayonet_iron}), of any metal. */
	public static boolean bayonet(ItemStack stack) {
		return name(stack).startsWith("musket_bayonet_");
	}

	/** Our gun's name ({@code musket}), or "" for anything else. */
	public static String name(ItemStack stack) {
		if (!LOADED || stack.isEmpty() || !stack.is(item("modern_kinetic_gun"))) {
			return "";
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String id = data == null ? "" : data.copyTag().getStringOr("GunId", "");
		return id.startsWith(OURS) ? id.substring(OURS.length()) : "";
	}

	/** Rounds in a TaCZ gun {@code stack}: its magazine and the one in its barrel. */
	public static int rounds(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return 0;
		}
		CompoundTag tag = data.copyTag();
		return tag.getIntOr("GunCurrentAmmoCount", 0) + (tag.getBooleanOr("HasBulletInBarrel", false) ? 1 : 0);
	}

	/** Sets the rounds in a TaCZ gun {@code stack}'s magazine to {@code n} (none in its barrel). */
	public static void setRounds(ItemStack stack, int n) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putInt("GunCurrentAmmoCount", Math.max(0, n));
			tag.remove("HasBulletInBarrel");
		});
	}

	/** Whether {@code stack} is any TaCZ gun, ours or TaCZ's own. */
	public static boolean any(ItemStack stack) {
		return LOADED && !stack.isEmpty() && stack.is(item("modern_kinetic_gun"));
	}

	/** Our flintlocks, the guns a wet pan can fail: the muskets, the blunderbuss, the pistol and the musketoon. */
	public static boolean flintlock(ItemStack stack) {
		String name = name(stack);
		return switch (name) {
			case "musket", "blunderbuss", "flintlock_pistol", "musketoon" -> true;
			default -> name.startsWith("musket_bayonet_");
		};
	}

	/** One round spent out of a TaCZ gun {@code stack} (the barrel's first); false if it was empty. */
	public static boolean spend(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
		if (tag.getBooleanOr("HasBulletInBarrel", false)) {
			CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.remove("HasBulletInBarrel"));
			return true;
		}
		int n = tag.getIntOr("GunCurrentAmmoCount", 0);
		if (n <= 0) {
			return false;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putInt("GunCurrentAmmoCount", n - 1));
		return true;
	}

	/** On a TaCZ gun: how many times as fast its reload goes (Jaymo's Powers' TaczReloadPace reads it). */
	static final String PACE = "JaymoReloadPace";

	/** Writes how many times as fast {@code gun}'s reload goes ({@code pace}; under 1 slower, 1: as TaCZ has it). */
	static void setPace(ItemStack gun, double pace) {
		CustomData data = gun.get(DataComponents.CUSTOM_DATA);
		float had = data == null ? 1.0F : data.copyTag().getFloatOr(PACE, 1.0F);
		float want = (float) Math.round(Math.max(0.25, pace) * 100.0) / 100.0F;
		if (had == want) {
			return;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> {
			if (want == 1.0F) {
				t.remove(PACE);
			} else {
				t.putFloat(PACE, want);
			}
		});
	}

	/** On a TaCZ gun: what the time it takes to come up to the eye is multiplied by (Jaymo's Powers' TaczReloadPace reads it). */
	static final String HASTE = "JaymoAimHaste";

	/** Writes what the time {@code gun} takes to come up to the eye is multiplied by ({@code haste}; 1: as TaCZ has it). */
	public static void setHaste(ItemStack gun, float haste) {
		CustomData data = gun.get(DataComponents.CUSTOM_DATA);
		float had = data == null ? 1.0F : data.copyTag().getFloatOr(HASTE, 1.0F);
		float want = Math.round(Math.min(1.0F, Math.max(0.1F, haste)) * 100.0F) / 100.0F;
		if (had == want) {
			return;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> {
			if (want == 1.0F) {
				t.remove(HASTE);
			} else {
				t.putFloat(HASTE, want);
			}
		});
	}

	private static @org.jspecify.annotations.Nullable Class<?> bulletClass;
	private static boolean bulletLooked;

	/** Jaymo's Powers' lead ball, which an old gun on TaCZ fires in place of TaCZ's bullet. */
	private static final Identifier LEAD_SHOT = Identifier.fromNamespaceAndPath("jaymospowers", "lead_shot");

	/** Whether {@code entity} is a TaCZ gun's shot in flight: TaCZ's bullet, or an old gun's lead ball. */
	public static boolean bullet(net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity entity) {
		if (!LOADED || entity == null) {
			return false;
		}
		if (LEAD_SHOT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) {
			return true;
		}
		if (!bulletLooked) {
			bulletLooked = true;
			try {
				bulletClass = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find TaCZ's bullet: {}", e.toString());
			}
		}
		return bulletClass != null && bulletClass.isInstance(entity);
	}

	private static java.lang.reflect.@org.jspecify.annotations.Nullable Method operatorOf, canReload, reload;
	private static boolean reloadLooked;

	/**
	 * Starts {@code who}'s reload of the TaCZ gun in hand, as R would: rounds taken from the pack as TaCZ takes them, at
	 * whatever pace the gun has been given. False if it can't (full, no rounds to hand, TaCZ not answering).
	 */
	static boolean reload(net.minecraft.world.entity.LivingEntity who, ItemStack gun) {
		if (!any(gun)) {
			return false;
		}
		try {
			if (!reloadLooked) {
				reloadLooked = true;
				Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
				operatorOf = operator.getMethod("fromLivingEntity", net.minecraft.world.entity.LivingEntity.class);
				reload = operator.getMethod("reload");
				canReload = Class.forName("com.tacz.guns.api.item.gun.AbstractGunItem").getMethod("canReload",
					net.minecraft.world.entity.LivingEntity.class, ItemStack.class);
			}
			if (operatorOf == null || reload == null || canReload == null || !Boolean.TRUE.equals(canReload.invoke(gun.getItem(), who, gun))) {
				return false;
			}
			reload.invoke(operatorOf.invoke(null, who));
			return true;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't start a TaCZ reload: {}", e.toString());
			return false;
		}
	}

	/**
	 * Listens to TaCZ's event {@code event} (its {@code CALLBACK} field), handing each one to {@code handler}; nothing of
	 * TaCZ compiled against. Never gets in the way of the event itself.
	 */
	static void listen(String event, java.util.function.Consumer<Object> handler) {
		if (!LOADED) {
			return;
		}
		try {
			Class<?> type = Class.forName(event);
			Class<?> callback = Class.forName(event + "$Callback");
			Object listener = java.lang.reflect.Proxy.newProxyInstance(TaczGuns.class.getClassLoader(), new Class<?>[] {callback}, (proxy, method, args) -> {
				if (method.getDeclaringClass() == Object.class) {
					return switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(proxy);
						case "equals" -> proxy == args[0];
						default -> "TaczGuns";
					};
				}
				try {
					handler.accept(args[0]);
				} catch (RuntimeException e) {
					// never get in the way of the gun
				}
				return null;
			});
			@SuppressWarnings("unchecked")
			net.fabricmc.fabric.api.event.Event<Object> hook = (net.fabricmc.fabric.api.event.Event<Object>) type.getField("CALLBACK").get(null);
			hook.register(listener);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't listen to TaCZ's {}: {}", event, e.toString());
		}
	}

	private static ItemStack make(String id, int n, CompoundTag tag) {
		Item item = LOADED ? item(id) : Items.AIR;
		if (item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item, n);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	private static Item item(String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("tacz", id));
	}
}
