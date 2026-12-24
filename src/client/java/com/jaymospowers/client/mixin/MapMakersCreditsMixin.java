package com.jaymospowers.client.mixin;

import java.io.Reader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.WinScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The people whose maps are in the pack come first in the credits (after the End, and from the title screen's "Credits &
 * attribution"): several gave leave on condition of it. The names are in {@code texts/credits.json}, written as vanilla's
 * own file of that name is.
 */
@Mixin(WinScreen.class)
abstract class MapMakersCreditsMixin {
	@Unique
	private static final Identifier jaymospowers$CREDITS = Identifier.fromNamespaceAndPath("jaymospowers", "texts/credits.json");
	@Unique
	private boolean jaymospowers$reading;

	@Shadow
	private void addCreditsFile(Reader reader) {
		throw new AssertionError();
	}

	@Inject(method = "addCreditsFile", at = @At("HEAD"))
	private void jaymospowers$mapMakers(Reader reader, CallbackInfo ci) {
		if (this.jaymospowers$reading) {
			return;
		}
		this.jaymospowers$reading = true;
		try (Reader ours = Minecraft.getInstance().getResourceManager().openAsReader(jaymospowers$CREDITS)) {
			this.addCreditsFile(ours);
		} catch (Exception e) {
			LoggerFactory.getLogger("jaymospowers").warn("Couldn't read the pack's own credits", e);
		} finally {
			this.jaymospowers$reading = false;
		}
	}
}
