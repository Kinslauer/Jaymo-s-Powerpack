# flying over saved land no longer stops the server to ask which structure you're in
- Every second the game asks which structure each player stands in, for the advancements that hang on it, and reads the answer in the chunk that structure starts in, up to 8 chunks off. Flying fast, that chunk often isn't loaded yet, and the whole server waited for it: 12% of its time and one 3.2 second tick on a test flight over saved land.
- Until that chunk is loaded the place counts as outside the structure (`WhereYouStandMixin`); the next look a second later settles it. The same look-up for each mob about to spawn no longer waits either (`StructureMobsMixin`): the land's own mobs spawn until it is there.
- Game test `WhereYouStandTests`. Reason only. Built; not played.
