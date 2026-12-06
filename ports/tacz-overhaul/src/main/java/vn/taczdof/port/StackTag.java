package vn.taczdof.port;

import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/**
 * An item stack's own data, kept in its custom data component (26.3 has no per-stack NBT tag). Reads hand back a copy;
 * every write goes through {@link CustomData#update}, so the stack sees the change.
 */
public final class StackTag {
	private StackTag() {
	}

	/** A copy of the stack's data, or null when it has none. */
	public static @Nullable CompoundTag get(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : data.copyTag();
	}

	/** A copy of the stack's data, empty when it has none. */
	public static CompoundTag read(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? new CompoundTag() : data.copyTag();
	}

	public static boolean has(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && !data.isEmpty();
	}

	public static void edit(ItemStack stack, Consumer<CompoundTag> change) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, change);
	}

	/** Replaces the stack's data with {@code tag} (null or empty clears it). */
	public static void set(ItemStack stack, @Nullable CompoundTag tag) {
		if (tag == null || tag.isEmpty()) {
			stack.remove(DataComponents.CUSTOM_DATA);
		} else {
			stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag.copy()));
		}
	}

	public static void putInt(ItemStack stack, String key, int value) {
		edit(stack, tag -> tag.putInt(key, value));
	}

	public static void putLong(ItemStack stack, String key, long value) {
		edit(stack, tag -> tag.putLong(key, value));
	}

	public static void putFloat(ItemStack stack, String key, float value) {
		edit(stack, tag -> tag.putFloat(key, value));
	}

	public static void putDouble(ItemStack stack, String key, double value) {
		edit(stack, tag -> tag.putDouble(key, value));
	}

	public static void putString(ItemStack stack, String key, String value) {
		edit(stack, tag -> tag.putString(key, value));
	}

	public static void putBoolean(ItemStack stack, String key, boolean value) {
		edit(stack, tag -> tag.putBoolean(key, value));
	}

	public static void put(ItemStack stack, String key, Tag value) {
		edit(stack, tag -> tag.put(key, value));
	}

	public static void remove(ItemStack stack, String key) {
		if (has(stack)) {
			edit(stack, tag -> tag.remove(key));
		}
	}

	public static int getInt(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag == null ? 0 : tag.getIntOr(key, 0);
	}

	public static long getLong(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag == null ? 0L : tag.getLongOr(key, 0L);
	}

	public static float getFloat(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag == null ? 0.0F : tag.getFloatOr(key, 0.0F);
	}

	public static double getDouble(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag == null ? 0.0 : tag.getDoubleOr(key, 0.0);
	}

	public static String getString(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag == null ? "" : tag.getStringOr(key, "");
	}

	public static boolean getBoolean(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag != null && tag.getBooleanOr(key, false);
	}

	public static boolean contains(ItemStack stack, String key) {
		CompoundTag tag = get(stack);
		return tag != null && tag.contains(key);
	}
}
