package com.jaymoskingdoms.client.nethermaw;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.AnimationState;

/** What one frame of a Nethermaw needs, read from it once per frame ({@link NethermawRenderer#extractRenderState}). */
public final class NethermawRenderState extends LivingEntityRenderState {
	float mouthOpen, dock, phase, warning, intensity, yawn, flare, blink, bob, pitch, roll, glow;
	/** The tail's lag behind the body's turning (tail_1..3) and the head's lead. */
	float lagTail1, lagTail2, lagTail3, lead;
	final float[] pupilX = new float[2], pupilY = new float[2];
	final AnimationState dive = new AnimationState(), breach = new AnimationState(), shake = new AnimationState();
}
