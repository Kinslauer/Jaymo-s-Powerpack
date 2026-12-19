# early guns load from any nugget
- **Arquebus and handgonne**: any nugget (iron, gold, copper, lead, steel or any other `#c:nuggets` / `*_nugget`) plus a pinch of gunpowder loads a ball. Before, only an iron nugget or a musket round counted.
- **Blunderbuss**: a nugget plus a pinch of gunpowder now loads as one shot; a fistful of shot still loads without powder.
- Tooltips say "any nugget". TaczFlintlocks.nugget/isBall, shooter passed to the slot view (TaczFlintlocks.loading), TaczScriptBulletAmmoMixin takes the powder per nugget.
- Game tests (EarlyGunTests, survival FakePlayer with TaCZ + Overhaul) cover nugget kinds, powder needed, and a full in-hand reload. Not played in a real client or with Kingdoms loaded.
