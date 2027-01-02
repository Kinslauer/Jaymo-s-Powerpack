package com.jaymospowers.client.mixin;

import com.jaymospowers.client.StateChanges;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.Map;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hundreds of our poses and looks say of every body in every picture that they aren't on it: {@code setData(KEY, null)}. Fabric keeps each of
 * those, in a map that grows step by step to hold them, and every question after is a search in it. A null that says what the map says
 * already is left out; one over something that was there is kept as it was. (Fabric's own mixin lays these methods down: this one comes after it.)
 */
@Mixin(value = EntityRenderState.class, priority = 1500)
abstract class StateDataMixin implements StateChanges {
	@Unique
	private int jaymospowers$changes, jaymospowers$posedAt;
	@Unique
	private boolean jaymospowers$posed;

	@WrapWithCondition(method = "setData", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", remap = false),
		remap = false, require = 0)
	private boolean jaymospowers$says(Map<Object, Object> data, Object key, Object value) {
		if (value == null && !data.containsKey(key)) {
			return false;
		}
		this.jaymospowers$changes++;
		return true;
	}

	@WrapWithCondition(method = "clearExtraData", at = @At(value = "INVOKE", target = "Ljava/util/Map;clear()V", remap = false), remap = false, require = 0)
	private boolean jaymospowers$cleared(Map<Object, Object> data) {
		this.jaymospowers$changes++;
		return true;
	}

	@Override
	public int jaymospowers$changes() {
		return this.jaymospowers$changes;
	}

	@Override
	public int jaymospowers$posedAt() {
		return this.jaymospowers$posedAt;
	}

	@Override
	public boolean jaymospowers$posed() {
		return this.jaymospowers$posed;
	}

	@Override
	public void jaymospowers$posed(int at, boolean posed) {
		this.jaymospowers$posedAt = at;
		this.jaymospowers$posed = posed;
	}
}
