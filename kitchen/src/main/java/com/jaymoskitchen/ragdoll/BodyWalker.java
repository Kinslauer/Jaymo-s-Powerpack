package com.jaymoskitchen.ragdoll;

/**
 * Something that walks into bodies ({@link BodyBlocks}), as Entity is made to carry it: how high it may step up this move
 * (lower than its own step beside a heap or a big body), and the last tick it stood on a body.
 */
public interface BodyWalker {
	/** How high it may step up this move (blocks), or NaN for its own step. */
	float jaymoskitchen$stepCap();

	void jaymoskitchen$setStepCap(float cap);

	/** The tick ({@code tickCount}) it last stood on a body. */
	int jaymoskitchen$onBodyAt();

	void jaymoskitchen$setOnBodyAt(int tick);
}
