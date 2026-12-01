package com.jaymoskitchen.corpse;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "there was no loot menu for the corpse, so i couldnt extract the cybernetic arm". What a dead
 * villager wore of the Frostborn's work, or a smith's limb (Jaymo's Kingdoms' {@code FrostTech}: a scouter, a made arm or
 * leg, an iron or wooden limb), is drawn on its body but was never an item on it, so a body with nothing else on it read as
 * bare and the loot screen never opened. Here it is found on the body rebuilt from its look ({@code FrostTech.piecesOn},
 * by name: Kitchen never compiles against Kingdoms), shown on the loot screen beside the harness, and taken off by marking
 * the look with Kingdoms' tag for it ({@code FrostTech.TAKEN_TAG} and the piece's bit), so the body is drawn without it.
 */
final class CorpseFitted {
	/** The pieces in Kingdoms' order, by their bits: the scouter, the right arm, left arm, right leg, left leg. */
	static final int[] BITS = {1, 2, 4, 8, 16};
	private static final String TAKEN_TAG = "jaymoskingdoms_tech_off_";
	/** The look's entity tags (vanilla's own key for them in a mob's saved data). */
	private static final String TAGS = "Tags";

	private static @Nullable MethodHandle piecesOn;
	private static boolean looked;

	private CorpseFitted() {
	}

	/** What {@code body} wears of it, in {@link #BITS} order, empty where nothing (all empty without Kingdoms or Powers). */
	static ItemStack[] on(@Nullable Entity body) {
		ItemStack[] none = new ItemStack[BITS.length];
		java.util.Arrays.fill(none, ItemStack.EMPTY);
		if (body == null) {
			return none;
		}
		if (!looked) {
			looked = true;
			try {
				piecesOn = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.FrostTech"), "piecesOn",
					MethodType.methodType(ItemStack[].class, Entity.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				// no Kingdoms (or an older one): nothing of the kind is ever worn
			}
		}
		if (piecesOn == null) {
			return none;
		}
		try {
			ItemStack[] pieces = (ItemStack[]) piecesOn.invoke(body);
			for (int i = 0; i < none.length && i < pieces.length; i++) {
				none[i] = pieces[i] == null ? ItemStack.EMPTY : pieces[i];
			}
		} catch (Throwable e) {
			com.jaymoskitchen.JaymosKitchen.LOGGER.warn("Couldn't read what a {} corpse wears of the Frostborn's work: {}", body.getType(), e.toString());
		}
		return none;
	}

	/** The bits of the pieces in {@code pieces} ({@link #on}'s order) that are there. */
	static int mask(ItemStack[] pieces) {
		int mask = 0;
		for (int i = 0; i < BITS.length && i < pieces.length; i++) {
			if (!pieces[i].isEmpty()) {
				mask |= BITS[i];
			}
		}
		return mask;
	}

	/** Marks the piece {@code bit} taken off in {@code look} (one of {@link #BITS}): the rebuilt body is drawn without it. */
	static void take(CompoundTag look, int bit) {
		String mark = TAKEN_TAG + bit;
		ListTag tags = look.get(TAGS) instanceof ListTag list ? list : new ListTag();
		for (Tag tag : tags) {
			if (tag instanceof StringTag(String value) && value.equals(mark)) {
				return;
			}
		}
		tags.add(StringTag.valueOf(mark));
		look.put(TAGS, tags);
	}
}
