# flying over saved land no longer freezes the server on a structure
- FrozenLib looks up every tick which structures each player stands in, and the look-up fetched the chunk each one starts in. Flying fast over land already saved, that chunk was often not loaded yet and **the whole server waited for it**: 30% of its time on one test flight, with a single 11.9 second freeze.
- It now keeps what it last knew about a player until those chunks have arrived (`mixin/frozenlib/StructureStatusMixin`, `Loaded.structureStarts`). Its structure music and weather may come a moment later on a fast flight, and are the same otherwise.
- Reason only. Found on a cloud test server; built, not played.
