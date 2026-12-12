package com.jaymospowers.mixin;

import com.jaymospowers.core.SelectorTypeScan;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A level's entity lookup keeps, per entity type, the same id-to-entity entries as its {@code byId} map, in the same
 * order. A datapack {@code @e[type=X]} selector ({@link SelectorTypeScan}) then walks only the entities of that type,
 * where vanilla walks every loaded entity in every level and type-tests each one. Those walks for selectors were about
 * 2% of the Deck server's tick in the sea profile (datapacks such as Stellarity and Hostile Mobs run hundreds of
 * selector scans a second; about three in four name a single type).
 * <p>
 * Kept exact: each per-type map holds precisely the {@code byId} entries whose entity is of that type, under the same
 * key, in {@code byId}'s order. It is built from {@code byId} the first time a selector asks, then changed only from the
 * results of {@code byId}'s own put and remove (so a duplicate UUID, a reused id, or an entity whose id changed are
 * mirrored as vanilla does them). An entity's type is fixed ({@code Entity.type} is final). Lookups nobody asks
 * (the client's) never build one.
 */
@Mixin(EntityLookup.class)
abstract class EntityTypeIndexMixin<T extends EntityAccess> {
	@Shadow
	@Final
	private Int2ObjectMap<T> byId;

	/** Per type, {@code byId}'s entries of that type in {@code byId}'s order; null until a selector first asks. */
	@Unique
	private Reference2ObjectOpenHashMap<EntityType<?>, Int2ObjectLinkedOpenHashMap<Entity>> jaymospowers$byType;
	/** Set if this lookup ever held something that isn't an {@link Entity}; it then always walks {@code byId}. */
	@Unique
	private boolean jaymospowers$unindexable;

	@WrapOperation(method = "add(Lnet/minecraft/world/level/entity/EntityAccess;)V",
		at = @At(value = "INVOKE", remap = false, target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;put(ILjava/lang/Object;)Ljava/lang/Object;"))
	private Object jaymospowers$indexAdd(Int2ObjectMap<T> map, int id, Object value, Operation<Object> original) {
		Object previous = original.call(map, id, value);
		if (this.jaymospowers$byType != null) {
			this.jaymospowers$indexPut(id, value, previous);
		}
		return previous;
	}

	@WrapOperation(method = "remove(Lnet/minecraft/world/level/entity/EntityAccess;)V",
		at = @At(value = "INVOKE", remap = false, target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;remove(I)Ljava/lang/Object;"))
	private Object jaymospowers$indexRemove(Int2ObjectMap<T> map, int id, Operation<Object> original) {
		Object removed = original.call(map, id);
		if (this.jaymospowers$byType != null && removed != null) {
			if (removed instanceof Entity entity) {
				Int2ObjectLinkedOpenHashMap<Entity> ofType = this.jaymospowers$byType.get(entity.getType());
				if (ofType != null) {
					ofType.remove(id);
				}
			} else {
				this.jaymospowers$giveUp();
			}
		}
		return removed;
	}

	@SuppressWarnings("unchecked")
	@Inject(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/util/AbortableIterationConsumer;)V",
		at = @At("HEAD"), cancellable = true)
	private void jaymospowers$scanOneType(EntityTypeTest<T, ?> test, AbortableIterationConsumer<?> consumer, CallbackInfo ci) {
		if (!SelectorTypeScan.claim(test) || this.jaymospowers$unindexable) {
			return;
		}
		if (this.jaymospowers$byType == null && !this.jaymospowers$rebuild()) {
			return;
		}
		ci.cancel();
		Int2ObjectLinkedOpenHashMap<Entity> ofType = this.jaymospowers$byType.get(test);
		if (ofType == null) {
			return;
		}
		// The same loop as vanilla's over byId, on the entries tryCast would have let through.
		EntityTypeTest<Object, Object> cast = (EntityTypeTest<Object, Object>) (EntityTypeTest<?, ?>) test;
		AbortableIterationConsumer<Object> sink = (AbortableIterationConsumer<Object>) consumer;
		for (Entity entity : ofType.values()) {
			Object matched = cast.tryCast(entity);
			if (matched != null && sink.accept(matched).shouldAbort()) {
				return;
			}
		}
	}

	/** Mirrors {@code byId.put(id, value)}, which returned {@code previous}. */
	@Unique
	private void jaymospowers$indexPut(int id, Object value, Object previous) {
		if (!(value instanceof Entity entity) || previous != null && !(previous instanceof Entity)) {
			this.jaymospowers$giveUp();
			return;
		}
		EntityType<?> type = entity.getType();
		if (previous == null || ((Entity) previous).getType() == type) {
			// A new id goes last in byId and in its type's map; a replaced one keeps its place in both.
			jaymospowers$ofType(this.jaymospowers$byType, type).put(id, entity);
		} else {
			// An id taken over by an entity of another type keeps its old place in byId, which the new type's map
			// can't take by a put: rebuild. Only a reused entity id does this.
			this.jaymospowers$rebuild();
		}
	}

	/** Builds the per-type maps from byId, in its order. False if byId holds something that isn't an Entity. */
	@Unique
	private boolean jaymospowers$rebuild() {
		Reference2ObjectOpenHashMap<EntityType<?>, Int2ObjectLinkedOpenHashMap<Entity>> index = new Reference2ObjectOpenHashMap<>();
		for (Int2ObjectMap.Entry<T> entry : this.byId.int2ObjectEntrySet()) {
			if (!(entry.getValue() instanceof Entity entity)) {
				this.jaymospowers$giveUp();
				return false;
			}
			jaymospowers$ofType(index, entity.getType()).put(entry.getIntKey(), entity);
		}
		this.jaymospowers$byType = index;
		return true;
	}

	@Unique
	private void jaymospowers$giveUp() {
		this.jaymospowers$byType = null;
		this.jaymospowers$unindexable = true;
	}

	@Unique
	private static Int2ObjectLinkedOpenHashMap<Entity> jaymospowers$ofType(
		Reference2ObjectOpenHashMap<EntityType<?>, Int2ObjectLinkedOpenHashMap<Entity>> index, EntityType<?> type) {
		Int2ObjectLinkedOpenHashMap<Entity> ofType = index.get(type);
		if (ofType == null) {
			ofType = new Int2ObjectLinkedOpenHashMap<>();
			index.put(type, ofType);
		}
		return ofType;
	}
}
