package com.jaymospowers.past;

/** On every loaded chunk: which of its sections need no more copies today ({@code mixin.past.LevelChunkPastMixin}). */
public interface PastMark {
	/** The day this chunk's marks are for. */
	int jaymospowers$pastDay();

	/** A new day for its marks; {@code none}: nothing in it is worth a copy today, so all are marked. */
	void jaymospowers$pastTurn(int day, boolean none);

	boolean jaymospowers$pastKept(int index);

	void jaymospowers$pastKeep(int index);
}
