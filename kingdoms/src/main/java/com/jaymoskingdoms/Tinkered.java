package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JavaOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What a Jaymo's Tinkering tool or part is made of, read off its data components by their ids, so Kingdoms needs none of its
 * classes. Materials are named as Kingdoms' lists have them: no namespace, and no variant (oak's wood is "wood").
 */
public final class Tinkered {
	/** The namespace of Tinkers' own tools, parts and stations. */
	public static final String NAMESPACE = "tconstruct";
	private static final Identifier TOOL = Identifier.fromNamespaceAndPath(NAMESPACE, "materials"), PART = Identifier.fromNamespaceAndPath(NAMESPACE, "material");
	/** Components read before (they never change once made) and what they said. */
	private static final Map<Object, List<String>> READ = Collections.synchronizedMap(new WeakHashMap<>());

	private Tinkered() {
	}

	/** The materials {@code stack}, a built tool, is made of, its head's first; empty for anything else. */
	public static List<String> materials(ItemStack stack) {
		return read(stack, TOOL);
	}

	/** A built tool's head material, or null for anything else. */
	public static @Nullable String head(ItemStack stack) {
		List<String> made = materials(stack);
		return made.isEmpty() ? null : made.getFirst();
	}

	/** The material of a tool part, or null for anything else. */
	public static @Nullable String part(ItemStack stack) {
		List<String> made = read(stack, PART);
		return made.isEmpty() ? null : made.getFirst();
	}

	private static List<String> read(ItemStack stack, Identifier id) {
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id);
		return type == null || stack.isEmpty() ? List.of() : read(stack, type);
	}

	private static <T> List<String> read(ItemStack stack, DataComponentType<T> type) {
		T value = stack.get(type);
		if (value == null) {
			return List.of();
		}
		List<String> known = READ.get(value);
		if (known == null) {
			known = named(value, type.codec());
			READ.put(value, known);
		}
		return known;
	}

	private static <T> List<String> named(T value, @Nullable Codec<T> codec) {
		Object out = codec == null ? null : codec.encodeStart(JavaOps.INSTANCE, value).result().orElse(null);
		List<String> names = new ArrayList<>();
		for (Object one : out instanceof List<?> list ? list : out == null ? List.of() : List.of(out)) {
			if (one instanceof String material) {
				int variant = material.indexOf('#');
				names.add(material.substring(material.indexOf(':') + 1, variant < 0 ? material.length() : variant));
			}
		}
		return List.copyOf(names);
	}
}
